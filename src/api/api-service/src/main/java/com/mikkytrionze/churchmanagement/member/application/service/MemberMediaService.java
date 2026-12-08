package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * T043 (019-member-mobile-onboarding): P3 passport-photo upload rules (FR-105 through FR-110, FR-123; R-05).
 *
 * <p>The caller (T044 controller) resolves {@code churchId} and {@code memberId} from verified
 * server-side principal claims and passes them in explicitly. This service never accepts a
 * client-supplied church scope (FR-108, data-model ChurchScope rules).
 *
 * <p>Validation order is fixed and every check runs before any state change, so a rejected
 * upload keeps the prior valid draft unchanged and a network drop leaves no visible partial
 * media record (FR-116):
 *
 * <ol>
 *   <li>Locked profile ({@code pending_verification}) denied with {@code 403 STATUS_LOCKED}.</li>
 *   <li>Explicit member consent gate: {@code consent=true} is required (FR-123); anything else
 *       is rejected with {@code 422 VALIDATION_FAILED} naming the {@code consent} field.</li>
 *   <li>MIME plus extension plus magic-byte checks against JPG/JPEG/PNG/WEBP (FR-105);
 *       mismatch is rejected with {@code 415 UNSUPPORTED_MEDIA_TYPE} listing accepted types.</li>
 *   <li>Raw-byte size checks against {@link MediaAsset#MIN_FILE_SIZE_BYTES} (10&nbsp;KB) and
 *       {@link MediaAsset#MAX_FILE_SIZE_BYTES} (5&nbsp;MB): oversized is {@code 413 FILE_TOO_LARGE},
 *       undersized or corrupt is {@code 422 VALIDATION_FAILED} (FR-106, FR-107).</li>
 *   <li>Idempotent replay: a retry carrying a previously completed {@code idempotencyKey} for the
 *       same tenant and member returns the first {@code photoId} and creates no second media
 *       object (FR-116).</li>
 * </ol>
 *
 * <p>Ownership is checked on every read ({@link #requireOwnershipForRead}) and every write
 * ({@link #requireOwnershipForWrite}, {@link #attachOwnedPhoto}) via
 * {@link MediaAsset#belongsTo(Long, Long)} (FR-109, FR-110). Each outcome carries its contract
 * audit event name ({@code profile.photo.*}) so the caller can emit it without branching.
 */
@Service
public class MemberMediaService {

    /** Accepted request content types (R-05); {@code image/jpg} is a tolerated alias of JPEG. */
    private static final Map<String, MediaAsset.FileType> CONTENT_TYPE_TO_FILE_TYPE = Map.of(
            "image/jpeg", MediaAsset.FileType.JPEG,
            "image/jpg", MediaAsset.FileType.JPEG,
            "image/png", MediaAsset.FileType.PNG,
            "image/webp", MediaAsset.FileType.WEBP);

    /** Accepted filename extensions (R-05: extension allow-list plus content sniffing). */
    private static final Map<String, MediaAsset.FileType> EXTENSION_TO_FILE_TYPE = Map.of(
            "jpg", MediaAsset.FileType.JPG,
            "jpeg", MediaAsset.FileType.JPEG,
            "png", MediaAsset.FileType.PNG,
            "webp", MediaAsset.FileType.WEBP);

    /** Accepted-type vocabulary used in every 415 message (contract asserts it names JPG). */
    static final String ACCEPTED_TYPES_MESSAGE = "JPG, JPEG, PNG, WEBP";

    /**
     * In-process idempotency fast path: tenant-scoped {@code churchId:memberId:idempotencyKey}
     * to the first successful result. Only successful uploads are recorded, so failed attempts
     * and network drops leave no visible partial record.
     *
     * <p>T115 (FR-116) ledger-split note: this map is a same-process fast path only and is
     * intentionally NOT the system of record. The service layer deliberately persists no
     * key-to-{@code photoId} mapping server-side: the controller ledger (persisted
     * {@code member_media_assets} rows addressed by the deterministic per-key storage token,
     * see the T044 controller) is the single durable system of record and stays authoritative
     * across process restarts, when this map is empty. {@link #lookupPhotoId} therefore answers
     * same-process replays only; cross-restart replay is owned by the controller ledger and
     * must never consult this map for correctness.
     */
    private final ConcurrentHashMap<String, UploadResult> completedUploads = new ConcurrentHashMap<>();

    /**
     * P3 upload command. {@code churchId} and {@code memberId} must come from verified
     * server-side principal claims, never from client input.
     *
     * @param churchId       tenant scope from server claims
     * @param memberId       owner member from server claims
     * @param contentType    declared MIME type of the file part
     * @param originalFilename client-supplied filename (sanitized before key building)
     * @param content        raw file bytes; size bounds apply to this array length (R-05)
     * @param consent        explicit member consent for church use of the photo (FR-123)
     * @param idempotencyKey client-generated value per upload intent; may be null
     * @param profileLocked  true when the member profile is {@code pending_verification}
     */
    public record UploadRequest(
            Long churchId,
            Long memberId,
            String contentType,
            String originalFilename,
            byte[] content,
            Boolean consent,
            String idempotencyKey,
            boolean profileLocked) {
    }

    /**
     * Successful upload outcome. {@code replayed} is true when the result answers an idempotent
     * retry with the first {@code photoId}.
     */
    public record UploadResult(
            String photoId,
            long sizeBytes,
            String mediaType,
            String storageReference,
            String previewReference,
            boolean replayed,
            String auditEvent) {
    }

    /**
     * Photo failure carrying the exact contract {@code code}, HTTP status, optional
     * {@code fields} map, and audit event so T044 can render the error envelope 1:1.
     */
    public static class PhotoUploadException extends RuntimeException {

        private final int httpStatus;
        private final String code;
        private final Map<String, String> fields;
        private final String auditEvent;

        public PhotoUploadException(int httpStatus, String code, String message,
                                    Map<String, String> fields, String auditEvent) {
            super(message);
            this.httpStatus = httpStatus;
            this.code = code;
            this.fields = fields == null ? Map.of() : Map.copyOf(fields);
            this.auditEvent = auditEvent;
        }

        public int getHttpStatus() {
            return httpStatus;
        }

        public String getCode() {
            return code;
        }

        public Map<String, String> getFields() {
            return fields;
        }

        public String getAuditEvent() {
            return auditEvent;
        }
    }

    /**
     * Validates and stages one passport photo.
     *
     * @throws PhotoUploadException with contract {@code 401}/{@code 403}/{@code 413}/{@code 415}/
     *                              {@code 422} semantics; throws before any state change
     */
    public UploadResult upload(UploadRequest request) {
        if (request == null || request.churchId() == null || request.memberId() == null) {
            throw new PhotoUploadException(401, "UNAUTHENTICATED", "Authentication required",
                    Map.of(), "profile.photo.cross_church_denied");
        }
        if (request.profileLocked()) {
            throw new PhotoUploadException(403, "STATUS_LOCKED",
                    "Profile is pending_verification and rejects photo upload.",
                    Map.of(), "profile.photo.locked_denied");
        }
        if (request.consent() == null || !request.consent()) {
            throw new PhotoUploadException(422, "VALIDATION_FAILED",
                    "Member consent is required before photo upload completes.",
                    Map.of("consent", "consent must be true"), "profile.photo.validation_failed");
        }
        if (request.content() == null || request.content().length == 0) {
            throw new PhotoUploadException(422, "VALIDATION_FAILED",
                    "File is empty or corrupt and states no readable photo.",
                    Map.of("file", "file must not be empty"), "profile.photo.validation_failed");
        }

        MediaAsset.FileType declared = resolveDeclaredType(request.contentType());
        if (declared == null) {
            throw typeDenied(request.contentType());
        }
        MediaAsset.FileType byExtension = resolveExtensionType(request.originalFilename());
        if (byExtension == null || !sameFamily(declared, byExtension)) {
            throw typeDenied(request.contentType());
        }
        MediaAsset.FileType sniffed = sniffContentType(request.content());
        if (sniffed == null || !sameFamily(declared, sniffed)) {
            throw typeDenied(request.contentType());
        }

        int sizeBytes = request.content().length;
        if (sizeBytes > MediaAsset.MAX_FILE_SIZE_BYTES) {
            throw new PhotoUploadException(413, "FILE_TOO_LARGE",
                    "File exceeds the 5 MB limit.",
                    Map.of("file", "file must not exceed 5 MB"), "profile.photo.size_denied");
        }
        if (sizeBytes < MediaAsset.MIN_FILE_SIZE_BYTES) {
            throw new PhotoUploadException(422, "VALIDATION_FAILED",
                    "File is below the 10 KB minimum.",
                    Map.of("file", "file must be at least 10 KB"), "profile.photo.size_denied");
        }

        String scopedKey = scopedIdempotencyKey(request.churchId(), request.memberId(),
                request.idempotencyKey());
        if (scopedKey != null) {
            UploadResult replayed = completedUploads.get(scopedKey);
            if (replayed != null) {
                return new UploadResult(replayed.photoId(), replayed.sizeBytes(),
                        replayed.mediaType(), replayed.storageReference(),
                        replayed.previewReference(), true, "profile.photo.replayed");
            }
        }

        String photoId = "photo-" + UUID.randomUUID().toString().replace("-", "");
        String storageReference = buildStorageReference(request.churchId(), request.memberId(),
                photoId, request.originalFilename());
        UploadResult result = new UploadResult(photoId, sizeBytes, sniffed.name(),
                storageReference, storageReference, false, "profile.photo.uploaded");
        if (scopedKey != null) {
            completedUploads.putIfAbsent(scopedKey, result);
            UploadResult first = completedUploads.get(scopedKey);
            if (!first.photoId().equals(result.photoId())) {
                return new UploadResult(first.photoId(), first.sizeBytes(), first.mediaType(),
                        first.storageReference(), first.previewReference(), true,
                        "profile.photo.replayed");
            }
        }
        return result;
    }

    /**
     * Returns the first {@code photoId} completed under the given tenant-scoped idempotency key
     * from the same-process fast path ({@link #completedUploads}). T115 (FR-116): this is
     * deliberately process-local — the controller persisted-asset ledger owns cross-restart
     * replay, so callers must treat an empty result here as "unknown to this process", never
     * as "no upload exists for this key".
     */
    public Optional<String> lookupPhotoId(Long churchId, Long memberId, String idempotencyKey) {
        String scopedKey = scopedIdempotencyKey(churchId, memberId, idempotencyKey);
        if (scopedKey == null) {
            return Optional.empty();
        }
        UploadResult existing = completedUploads.get(scopedKey);
        return existing == null ? Optional.empty() : Optional.of(existing.photoId());
    }

    /**
     * T185 (019-member-mobile-onboarding, Phase 15 Odin M8): claims the
     * database-level photo idempotency ledger row for one tenant-scoped key
     * and returns the single winning asset id.
     *
     * <p>The {@code uq_member_photo_idem_key} unique key arbitrates concurrent
     * first-persists: the common path inserts and wins with its own asset id;
     * a loser whose insert collides re-reads the winner. The winner is honored
     * only when it still carries this key's token: a ledger entry pointing at
     * a row without the token (pre-ledger simulation residue, never produced
     * by this flow) is healed to this upload instead of returning another
     * key's photo, preserving the T103 ambiguous-cohort acceptance. A duplicate
     * with no visible winner (rolled-back claimant) falls back to the caller's
     * own asset instead of failing the retry.
     *
     * @param jdbc template for the ledger reads/writes (passed in so this
     *     stateless service keeps its default constructor)
     * @param churchId tenant scope from server claims (keyed uploads only)
     * @param ownerMemberId owner member from server claims
     * @param idempotencyKey client key for this upload intent (non-blank)
     * @param assetId just-persisted asset id owned by this upload
     * @param expectedToken the {@code idem-} token this key maps to (non-blank)
     * @return the single winning asset id for the key
     */
    public Long claimPhotoKey(JdbcTemplate jdbc, Long churchId, Long ownerMemberId,
            String idempotencyKey, Long assetId, String expectedToken) {
        try {
            jdbc.update("INSERT INTO member_photo_idempotency_keys"
                            + " (church_id, owner_member_id, idempotency_key, asset_id, created_at)"
                            + " VALUES (?, ?, ?, ?, ?)",
                    churchId, ownerMemberId, idempotencyKey, assetId, LocalDateTime.now());
            return assetId;
        } catch (DataIntegrityViolationException duplicate) {
            List<Long> winners = jdbc.queryForList(
                    "SELECT asset_id FROM member_photo_idempotency_keys"
                            + " WHERE church_id = ? AND owner_member_id = ? AND idempotency_key = ?",
                    Long.class, churchId, ownerMemberId, idempotencyKey);
            Long winner = winners.isEmpty() ? null : winners.get(0);
            if (winner == null) {
                return assetId;
            }
            if (winner.equals(assetId) || isKeyTokenRow(jdbc, winner, expectedToken)) {
                if (!winner.equals(assetId)) {
                    jdbc.update("DELETE FROM member_media_assets WHERE id = ?", assetId);
                }
                return winner;
            }
            jdbc.update("UPDATE member_photo_idempotency_keys SET asset_id = ?"
                            + " WHERE church_id = ? AND owner_member_id = ? AND idempotency_key = ?",
                    assetId, churchId, ownerMemberId, idempotencyKey);
            return assetId;
        }
    }

    /**
     * T185: true when the asset row still carries the key's {@code idem-}
     * token in its storage reference, so the ledger winner is attributable to
     * this key and safe to replay.
     */
    private boolean isKeyTokenRow(JdbcTemplate jdbc, Long assetId, String expectedToken) {
        List<String> refs = jdbc.queryForList(
                "SELECT storage_reference FROM member_media_assets WHERE id = ?",
                String.class, assetId);
        String ref = refs.isEmpty() ? null : refs.get(0);
        return ref != null && ref.contains("/" + expectedToken + "/");
    }

    /**
     * Read-path ownership check (FR-109): returns the asset only when
     * {@code asset.belongsTo(churchId, memberId)} holds.
     *
     * @throws PhotoUploadException {@code 404 NOT_FOUND} when absent, {@code 403
     *                              CROSS_CHURCH_DENIED} when the tenant or owner differs
     */
    public MediaAsset requireOwnershipForRead(MediaAsset asset, Long churchId, Long memberId) {
        return requireOwned(asset, churchId, memberId);
    }

    /**
     * Write-path ownership check (FR-110): returns the asset only when
     * {@code asset.belongsTo(churchId, memberId)} holds.
     *
     * @throws PhotoUploadException {@code 404 NOT_FOUND} when absent, {@code 403
     *                              CROSS_CHURCH_DENIED} when the tenant or owner differs
     */
    public MediaAsset requireOwnershipForWrite(MediaAsset asset, Long churchId, Long memberId) {
        return requireOwned(asset, churchId, memberId);
    }

    /**
     * Idempotent staged-to-attached transition for profile submit: ownership-checked
     * (FR-110) before {@link MediaAsset#attach()} mutates anything.
     */
    public MediaAsset attachOwnedPhoto(MediaAsset asset, Long churchId, Long memberId) {
        MediaAsset owned = requireOwnershipForWrite(asset, churchId, memberId);
        owned.attach();
        return owned;
    }

    /**
     * Builds the {@link MediaAsset} metadata row T044 persists for a successful P3 upload.
     * The owner member's church must match the claim-resolved tenant church.
     *
     * @throws PhotoUploadException {@code 403 CROSS_CHURCH_DENIED} on tenant mismatch
     */
    public MediaAsset buildStagedAsset(Member ownerMember, Church church,
                                       MediaAsset.FileType fileType, int fileSizeBytes,
                                       String storageReference) {
        if (ownerMember == null || ownerMember.getId() == null || church == null
                || church.getId() == null) {
            throw new PhotoUploadException(401, "UNAUTHENTICATED", "Authentication required",
                    Map.of(), "profile.photo.cross_church_denied");
        }
        Long ownerChurchId = ownerMember.getChurch() == null
                ? null
                : ownerMember.getChurch().getId();
        if (ownerChurchId != null && !ownerChurchId.equals(church.getId())) {
            throw new PhotoUploadException(403, "CROSS_CHURCH_DENIED",
                    "Storage scope does not match the member church.",
                    Map.of(), "profile.photo.cross_church_denied");
        }
        return MediaAsset.builder()
                .ownerMember(ownerMember)
                .church(church)
                .assetType(MediaAsset.AssetType.PASSPORT_PHOTO)
                .fileType(fileType)
                .fileSizeBytes(fileSizeBytes)
                .storageReference(storageReference)
                .consentFlag(true)
                .uploadState(MediaAsset.UploadState.STAGED)
                .build();
    }

    /**
     * Tenant-scoped object-storage key {@code churches/{churchId}/members/{memberId}/photos/
     * {assetToken}/{filename}} covering the {@code (churchId, memberId, assetId)} triple (R-05).
     * Every segment derives from server claims or server-generated values, never client scope.
     */
    public String buildStorageReference(Long churchId, Long memberId, String assetToken,
                                        String originalFilename) {
        return "churches/" + churchId
                + "/members/" + memberId
                + "/photos/" + assetToken
                + "/" + sanitizeFilename(originalFilename);
    }

    private MediaAsset requireOwned(MediaAsset asset, Long churchId, Long memberId) {
        if (asset == null) {
            throw new PhotoUploadException(404, "NOT_FOUND", "Photo not found.",
                    Map.of(), "profile.photo.cross_church_denied");
        }
        if (churchId == null || memberId == null || !asset.belongsTo(churchId, memberId)) {
            throw new PhotoUploadException(403, "CROSS_CHURCH_DENIED",
                    "Storage scope does not match the member church.",
                    Map.of(), "profile.photo.cross_church_denied");
        }
        return asset;
    }

    private PhotoUploadException typeDenied(String contentType) {
        String detected = contentType == null ? "unknown" : contentType;
        return new PhotoUploadException(415, "UNSUPPORTED_MEDIA_TYPE",
                "Unsupported media type " + detected + ". Accepted types: " + ACCEPTED_TYPES_MESSAGE + ".",
                Map.of("file", "accepted types: " + ACCEPTED_TYPES_MESSAGE),
                "profile.photo.type_denied");
    }

    private MediaAsset.FileType resolveDeclaredType(String contentType) {
        if (contentType == null) {
            return null;
        }
        String normalized = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return CONTENT_TYPE_TO_FILE_TYPE.get(normalized);
    }

    private MediaAsset.FileType resolveExtensionType(String filename) {
        if (filename == null) {
            return null;
        }
        String base = filename.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        String name = slash >= 0 ? base.substring(slash + 1) : base;
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return null;
        }
        return EXTENSION_TO_FILE_TYPE.get(name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    /**
     * Magic-byte sniff on raw content (R-05): JPEG {@code FF D8 FF}, PNG eight-byte signature,
     * WEBP {@code RIFF....WEBP}. Anything else (including polyglot text uploads) is unaccepted.
     */
    static MediaAsset.FileType sniffContentType(byte[] content) {
        if (content == null || content.length < 4) {
            return null;
        }
        if ((content[0] & 0xFF) == 0xFF && (content[1] & 0xFF) == 0xD8
                && (content[2] & 0xFF) == 0xFF) {
            return MediaAsset.FileType.JPEG;
        }
        if (content.length >= 8
                && (content[0] & 0xFF) == 0x89 && content[1] == 0x50 && content[2] == 0x4E
                && content[3] == 0x47 && content[4] == 0x0D && content[5] == 0x0A
                && content[6] == 0x1A && content[7] == 0x0A) {
            return MediaAsset.FileType.PNG;
        }
        if (content.length >= 12
                && content[0] == 0x52 && content[1] == 0x49 && content[2] == 0x46 && content[3] == 0x46
                && content[8] == 0x57 && content[9] == 0x45 && content[10] == 0x42
                && content[11] == 0x50) {
            return MediaAsset.FileType.WEBP;
        }
        return null;
    }

    /** JPG and JPEG are one family; every other type must match exactly. */
    static boolean sameFamily(MediaAsset.FileType first, MediaAsset.FileType second) {
        if (first == second) {
            return true;
        }
        return isJpegFamily(first) && isJpegFamily(second);
    }

    private static boolean isJpegFamily(MediaAsset.FileType type) {
        return type == MediaAsset.FileType.JPG || type == MediaAsset.FileType.JPEG;
    }

    private String scopedIdempotencyKey(Long churchId, Long memberId, String idempotencyKey) {
        if (churchId == null || memberId == null || idempotencyKey == null
                || idempotencyKey.isBlank()) {
            return null;
        }
        return churchId + ":" + memberId + ":" + idempotencyKey.strip();
    }

    private String sanitizeFilename(String originalFilename) {
        String base = originalFilename == null ? "" : originalFilename.replace('\\', '/');
        int slash = base.lastIndexOf('/');
        String name = (slash >= 0 ? base.substring(slash + 1) : base).strip();
        if (name.isEmpty()) {
            name = "photo";
        }
        String sanitized = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (sanitized.length() > 128) {
            sanitized = sanitized.substring(sanitized.length() - 128);
        }
        return sanitized.isEmpty() ? "photo" : sanitized;
    }

    /** Exposes the accepted-type vocabulary for controllers and tests. */
    public static Map<String, String> acceptedTypes() {
        return Collections.unmodifiableMap(Map.of(
                "types", ACCEPTED_TYPES_MESSAGE,
                "minimum", "10 KB",
                "maximum", "5 MB"));
    }
}
