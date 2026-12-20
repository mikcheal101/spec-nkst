package com.mikkytrionze.churchmanagement.member.api;

import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * T044 (019-member-mobile-onboarding): P1–P4 member profile endpoints
 * ({@code contracts/profile-contract.md} sections 3–6).
 *
 * <ul>
 *   <li>P1 {@code PUT /api/v1/members/me/profile/draft} — partial save, always
 *   {@code 200} with {@code completionState} plus {@code missingFields}; never
 *   changes verification status.</li>
 *   <li>P2 {@code GET /api/v1/members/me/profile/draft} — read-only resume,
 *   {@code 200} even for a member with no draft (empty state).</li>
 *   <li>P3 {@code POST /api/v1/members/me/profile/photo} (multipart) — one
 *   passport photo, always {@code 201} with the numeric {@code photoId}
 *   (the persisted {@code member_media_assets} primary key), {@code sizeBytes},
 *   {@code mediaType} and preview reference. Idempotent retries with the same
 *   {@code idempotencyKey} return the first {@code photoId} with a byte-identical
 *   body and create no second media object.</li>
 *   <li>P4 {@code POST /api/v1/members/me/profile/submit} — server-authoritative
 *   validation, {@code 200} with {@code pending_verification}; the profile locks
 *   at once against further edits. Retries with the same
 *   {@code idempotencyKey} return the one stored result byte-for-byte.</li>
 * </ul>
 *
 * <p>Member identity and church scope come from server-side claims only
 * ({@link SecurityUtils}); no client-supplied church identifier is accepted.
 * A principal with no member row is unauthenticated (fail-closed, no
 * auto-provisioning). Errors render the contract envelope via the scoped
 * {@link MemberProfileControllerAdvice}; locked-while-pending denials
 * ({@code 403 STATUS_LOCKED}) and the exact status codes above are pinned by
 * the T037/T038 gate suites.
 *
 * <p>Explicit assumptions:
 * <ul>
 *   <li>P3 persistence is the durable system of record for idempotency: a
 *   keyed upload derives a deterministic storage-reference token from the
 *   tenant-scoped {@code churchId:memberId:idempotencyKey}, and every keyed
 *   retry first looks that token up in the persisted asset rows. A retry
 *   after a process restart therefore returns the first {@code photoId}
 *   with the identical body and creates no second media object (FR-116).
 *   The in-memory maps remain as same-process fast paths only.</li>
   *   <li>T103 (FR-116/T080): pre-ledger keyed rows keep a random reference;
   *   a keyed retry that misses the ledger adopt-or-migrates the single
 *   unmigrated owner row to the token form in place (first photoId, 201,
 *   no second object); a multi-row cohort is left alone (accepted).</li>
 *   <li>The response bodies carry no timestamps, so idempotent replays are
 *   byte-identical as the contract requires.</li>
 *   <li>A {@code verified} profile is locked for P3 exactly like a
 *   {@code pending_verification} one (edits and resubmits are already locked
 *   for both by the T042 service).</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/members/me/profile")
@RequiredArgsConstructor
@Transactional
public class MemberProfileController {

    private final MemberProfileService profileService;
    private final MemberMediaService mediaService;
    private final MediaAssetRepository mediaAssetRepository;
    private final MemberProfileRepository memberProfileRepository;
    private final MemberVerificationStatusRepository verificationStatusRepository;
    private final SecurityUtils securityUtils;
    private final JdbcTemplate jdbcTemplate;

    /**
     * Same-process P3 idempotency fast path: tenant-scoped
     * {@code churchId:memberId:idempotencyKey} to the persisted asset id.
     * Authoritative replay always consults the persisted asset rows first
     * ({@link #findKeyedAsset}), so this map warming is never required for
     * correctness across restarts.
     */
    private final ConcurrentHashMap<String, Long> photoIdempotency = new ConcurrentHashMap<>();

    /**
     * Fixed stripe locks serializing concurrent first-persists for the same
     * tenant-scoped idempotency key (bounded: no per-key lock leak).
     */
    private static final Object[] PHOTO_KEY_LOCKS;

    static {
        PHOTO_KEY_LOCKS = new Object[64];
        for (int i = 0; i < PHOTO_KEY_LOCKS.length; i++) {
            PHOTO_KEY_LOCKS[i] = new Object();
        }
    }

    // ---------------------------------------------------------------------------------
    // P1 — Save draft
    // ---------------------------------------------------------------------------------

    @PutMapping("/draft")
    public ResponseEntity<Map<String, Object>> saveDraft(
            @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> view = profileService.saveDraft(body == null ? Map.of() : body);
        return ResponseEntity.ok(view);
    }

    // ---------------------------------------------------------------------------------
    // P2 — Resume draft
    // ---------------------------------------------------------------------------------

    @GetMapping("/draft")
    @Transactional(readOnly = true)
    public ResponseEntity<Map<String, Object>> resumeDraft() {
        return ResponseEntity.ok(profileService.resumeDraft());
    }

    // ---------------------------------------------------------------------------------
    // P3 — Upload photo
    // ---------------------------------------------------------------------------------

    @PostMapping(value = "/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> uploadPhoto(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "consent", required = false) Boolean consent,
            @RequestParam(value = "idempotencyKey", required = false) String idempotencyKey) {
        Member member = requireMember();
        Long churchId = member.getChurch().getId();
        Long memberId = member.getId();

        byte[] content = readBytes(file);
        String contentType = file == null ? null : file.getContentType();
        String filename = file == null ? null : file.getOriginalFilename();

        String scopedKey = scopedPhotoKey(churchId, memberId, idempotencyKey);
        if (scopedKey == null) {
            boolean locked = isLocked(memberId);
            MemberMediaService.UploadResult validated = mediaService.upload(
                    new MemberMediaService.UploadRequest(churchId, memberId, contentType,
                            filename, content, consent, idempotencyKey, locked));
            MediaAsset.FileType fileType = MediaAsset.FileType.valueOf(validated.mediaType());
            MediaAsset staged = mediaService.buildStagedAsset(member, member.getChurch(),
                    fileType, (int) validated.sizeBytes(), validated.storageReference());
            MediaAsset saved = mediaAssetRepository.saveAndFlush(staged);
            log.info("Photo uploaded for member {} asset {}", memberId, saved.getId());
            return ResponseEntity.status(HttpStatus.CREATED).body(uploadedPhoto(saved, member));
        }
        // Keyed uploads serialize on the stripe lock; validation runs inside
        // after the lock re-check so a profile that locked between the first
        // read and the lock acquisition is still denied (T194, Odin L7).
        // The 201 plus first-photoId response shape is unchanged (T072 hold).
        synchronized (photoStripeLock(scopedKey)) {
            if (isLocked(memberId)) {
                throw new MemberMediaService.PhotoUploadException(403, "STATUS_LOCKED",
                        "Profile is pending_verification and rejects photo upload.",
                        Map.of(), "profile.photo.locked_denied");
            }
            MemberMediaService.UploadResult validated = mediaService.upload(
                    new MemberMediaService.UploadRequest(churchId, memberId, contentType,
                            filename, content, consent, idempotencyKey, false));
            // T080 (FR-116): keyed uploads replay from the persisted rows, never
            // from memory alone, so a retry after a process restart returns the
            // first photoId with the identical body and persists no second media
            // object.
            Optional<MediaAsset> replayed = findKeyedAsset(churchId, memberId, scopedKey);
            if (replayed.isPresent()) {
                photoIdempotency.putIfAbsent(scopedKey, replayed.get().getId());
                mediaService.claimPhotoKey(jdbcTemplate, churchId, memberId, idempotencyKey,
                        replayed.get().getId(), photoTokenForKey(scopedKey));
                log.info("Photo upload replay for member {}", memberId);
                return ResponseEntity.status(HttpStatus.CREATED)
                        .body(uploadedPhoto(replayed.get(), member));
            }
            // T103 (FR-116): pre-ledger keyed rows keep a random reference the
            // ledger lookup above cannot see. Adopt-or-migrate the single
            // unmigrated row for this owner to the idem- token form in place
            // and return the first photoId with 201; a multi-row cohort falls
            // through to a fresh persist (documented acceptance, see below).
            Optional<MediaAsset> migrated = migrateLegacyKeyedAsset(churchId, memberId, scopedKey);
            if (migrated.isPresent()) {
                photoIdempotency.putIfAbsent(scopedKey, migrated.get().getId());
                mediaService.claimPhotoKey(jdbcTemplate, churchId, memberId, idempotencyKey,
                        migrated.get().getId(), photoTokenForKey(scopedKey));
                log.info("Photo upload legacy key migrated for member {}", memberId);
                return ResponseEntity.status(HttpStatus.CREATED)
                        .body(uploadedPhoto(migrated.get(), member));
            }
            MediaAsset.FileType fileType = MediaAsset.FileType.valueOf(validated.mediaType());
            String durableReference = mediaService.buildStorageReference(
                    churchId, memberId, photoTokenForKey(scopedKey), filename);
            MediaAsset staged = mediaService.buildStagedAsset(member, member.getChurch(),
                    fileType, (int) validated.sizeBytes(), durableReference);
            MediaAsset saved = mediaAssetRepository.saveAndFlush(staged);
            // T185 (Phase 15 Odin M8): database-level guard for the photo
            // idempotency token. The unique ledger key arbitrates concurrent
            // first-persists; a loser deletes its duplicate row and replays
            // the winner, so two same-key uploads leave one media row with an
            // identical photoId.
            Long effectiveId = mediaService.claimPhotoKey(
                    jdbcTemplate, churchId, memberId, idempotencyKey, saved.getId(),
                    photoTokenForKey(scopedKey));
            MediaAsset effective = mediaAssetRepository.findById(effectiveId)
                    .filter(asset -> isOwned(asset, churchId, memberId))
                    .orElse(saved);
            photoIdempotency.putIfAbsent(scopedKey, effective.getId());
            log.info("Photo uploaded for member {} asset {}", memberId, effective.getId());
            return ResponseEntity.status(HttpStatus.CREATED).body(uploadedPhoto(effective, member));
        }
    }

    // ---------------------------------------------------------------------------------
    // P4 — Submit profile
    // ---------------------------------------------------------------------------------

    @PostMapping("/submit")
    public ResponseEntity<Map<String, Object>> submitProfile(
            @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> request = body == null ? Map.of() : body;
        Map<String, Object> replayed = idempotentSubmitReplay(request);
        if (replayed != null) {
            return ResponseEntity.ok(replayed);
        }
        return ResponseEntity.ok(profileService.submitProfile(request));
    }

    /**
     * P4 idempotent replay answered at the edge with the one stored result.
     *
     * <p>The T042 service locks a {@code pending_verification} profile before
     * its own replay branch, so a network-drop retry (same key, already
     * committed to pending) would otherwise be denied as locked instead of
     * returning the stored result. This mirrors the service replay semantics
     * exactly — same key held by this member, still pending, already complete —
     * and builds the identical result shape (field order included) so retries
     * are byte-identical. Anything else falls through to the service, which
     * stays authoritative for validation, conflicts, and locked denials.
     */
    private Map<String, Object> idempotentSubmitReplay(Map<String, Object> request) {
        Object rawKey = request.get("idempotencyKey");
        if (!(rawKey instanceof String requestKey) || requestKey.isBlank()) {
            return null;
        }
        final Member member;
        try {
            member = requireMember();
        } catch (MemberProfileService.UnauthenticatedException unauthenticated) {
            return null;
        }
        Optional<MemberProfile> holder =
                memberProfileRepository.findByIdempotencyKey(requestKey);
        if (holder.isEmpty()
                || !Objects.equals(holder.get().getMemberId(), member.getId())) {
            return null;
        }
        String status = verificationStatusRepository.findById(member.getId())
                .map(MemberVerificationStatus::getStatus)
                .orElse(MemberVerificationStatus.ONBOARDING_INCOMPLETE);
        if (!MemberVerificationStatus.PENDING_VERIFICATION.equals(status)
                || !holder.get().isCompletionFlag()) {
            return null;
        }
        MemberProfile profile = holder.get();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("profileId", profile.getId());
        result.put("verificationStatus", MemberVerificationStatus.PENDING_VERIFICATION);
        LocalDateTime submittedAt =
                profile.getUpdatedAt() != null ? profile.getUpdatedAt() : profile.getCreatedAt();
        result.put("submittedAt", submittedAt != null ? submittedAt.toString() : null);
        result.put("memberId", member.getId());
        result.put("churchId", member.getChurch().getId());
        log.info("Submit replay for member {}", member.getId());
        return result;
    }

    // ---------------------------------------------------------------------------------
    // Identity, scope and state (server claims only; strict, no auto-provisioning)
    // ---------------------------------------------------------------------------------

    private Member requireMember() {
        final Member member;
        try {
            member = securityUtils.getLoggedInUser();
        } catch (RuntimeException notFound) {
            throw new MemberProfileService.UnauthenticatedException();
        }
        if (member == null || member.getChurch() == null
                || member.getChurch().getId() == null) {
            throw new MemberProfileService.UnauthenticatedException();
        }
        return member;
    }

    private boolean isLocked(Long memberId) {
        String status = verificationStatusRepository.findById(memberId)
                .map(MemberVerificationStatus::getStatus)
                .orElse(MemberVerificationStatus.ONBOARDING_INCOMPLETE);
        return MemberVerificationStatus.PENDING_VERIFICATION.equals(status)
                || MemberVerificationStatus.VERIFIED.equals(status);
    }

    private byte[] readBytes(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return null;
        }
        try {
            return file.getBytes();
        } catch (java.io.IOException unreadable) {
            throw new MemberMediaService.PhotoUploadException(422, "VALIDATION_FAILED",
                    "File is empty or corrupt and states no readable photo.",
                    Map.of("file", "file must not be empty"), "profile.photo.validation_failed");
        }
    }

    /**
     * T080 (FR-116): durable key-to-first-asset lookup. A keyed P3 upload
     * persists under a deterministic storage-reference token (see
     * {@link #photoTokenForKey}), so the first asset for a tenant-scoped
     * idempotency key is found here even after a process restart, when both
     * in-memory ledgers are empty. The lowest asset id wins: it is the first
     * persist for this key.
     *
     * <p>T113 (FR-109): the returned row passes the media-service read guard
     * ({@link MemberMediaService#requireOwnershipForRead}) instead of an inline
     * {@code belongsTo} filter, so every media read shares one ownership predicate.
     */
    private Optional<MediaAsset> findKeyedAsset(
            Long churchId, Long memberId, String scopedKey) {
        String prefix = "churches/" + churchId + "/members/" + memberId
                + "/photos/" + photoTokenForKey(scopedKey) + "/";
        List<Long> ids = jdbcTemplate.queryForList(
                "SELECT id FROM member_media_assets WHERE church_id = ?"
                        + " AND owner_member_id = ? AND storage_reference LIKE ? ESCAPE '!'"
                        + " AND deleted = false ORDER BY id ASC",
                Long.class, churchId, memberId, escapeLike(prefix) + "%");
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        return mediaAssetRepository.findById(ids.get(0))
                .filter(asset -> isOwned(asset, churchId, memberId));
    }

    /**
     * T103 (FR-116/T080) adopt-or-migrate: a keyed retry that misses the
     * {@code idem-} ledger (see {@link #findKeyedAsset}) may still address a
     * row persisted before the ledger existed, whose random reference encodes
     * no key. When exactly one unmigrated row exists for the owner, its
     * storage reference is rewritten to this key's {@code idem-} token form
     * in place — conditional on the previously read value, so concurrent
     * distinct-key retries cannot both claim it — and the same row (the
     * first {@code photoId}) is returned with {@code 201}. No second media
     * object is created, and every later retry replays from the ledger
     * byte-identically. The {@code 201} plus first-{@code photoId} shape is
     * unchanged (T072 HELD: no {@code 409}).
     *
     * <p>When zero rows, or several unmigrated rows, exist for the owner
     * this returns empty and the caller persists a fresh {@code idem-} row:
     * with several indistinguishable legacy rows no single row can be
     * attributed to the retry key safely, so a second object for that
     * ambiguous cohort is accepted rather than risk returning another key's
     * photo.
     */
    private Optional<MediaAsset> migrateLegacyKeyedAsset(
            Long churchId, Long memberId, String scopedKey) {
        String base = "churches/" + churchId + "/members/" + memberId + "/photos/";
        List<Long> legacyIds = jdbcTemplate.queryForList(
                "SELECT id FROM member_media_assets WHERE church_id = ?"
                        + " AND owner_member_id = ? AND storage_reference LIKE ? ESCAPE '!'"
                        + " AND storage_reference NOT LIKE ? ESCAPE '!'"
                        + " AND deleted = false ORDER BY id ASC",
                Long.class, churchId, memberId,
                escapeLike(base) + "%", escapeLike(base) + "idem-%");
        if (legacyIds.size() != 1) {
            return Optional.empty();
        }
        Long assetId = legacyIds.get(0);
        String current = jdbcTemplate.queryForObject(
                "SELECT storage_reference FROM member_media_assets WHERE id = ?",
                String.class, assetId);
        if (current == null || current.isBlank()) {
            return Optional.empty();
        }
        String migratedReference = mediaService.buildStorageReference(
                churchId, memberId, photoTokenForKey(scopedKey), trailingSegment(current));
        int claimed = jdbcTemplate.update(
                "UPDATE member_media_assets SET storage_reference = ?"
                        + " WHERE id = ? AND storage_reference = ?",
                migratedReference, assetId, current);
        if (claimed != 1) {
            return Optional.empty();
        }
        return mediaAssetRepository.findById(assetId)
                .filter(asset -> isOwned(asset, churchId, memberId));
    }

    /**
     * T113 (FR-109): single ownership predicate for the controller media reads.
     * Delegates to {@link MemberMediaService#requireOwnershipForRead} so the
     * inline {@code belongsTo} checks this replaces cannot drift from the
     * service guard; a foreign or missing asset simply fails the filter.
     */
    private boolean isOwned(MediaAsset asset, Long churchId, Long memberId) {
        try {
            mediaService.requireOwnershipForRead(asset, churchId, memberId);
            return true;
        } catch (MemberMediaService.PhotoUploadException denied) {
            return false;
        }
    }

    /** Trailing filename segment of a storage reference, preserved across migration. */
    private String trailingSegment(String storageReference) {
        int slash = storageReference.lastIndexOf('/');
        String name = slash >= 0 ? storageReference.substring(slash + 1) : storageReference;
        return name.isBlank() ? "photo" : name.strip();
    }

    /**
     * T193 (019-member-mobile-onboarding, Phase 15 Odin L6): deterministic
     * per-key storage token ({@code idem-} plus the SHA-256 hex of the full
     * tenant-scoped key). Hashing the full key instead of trimming to the last
     * 64 characters keeps long keys that share a suffix distinct, so retries —
     * however many restarts apart — address the same persisted row while
     * distinct keys never share a token. Unkeyed uploads keep the random
     * validator reference, which can never collide with this prefix.
     */
    private String photoTokenForKey(String scopedKey) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(
                    scopedKey.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return "idem-" + hex;
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    /** Escapes {@code LIKE} wildcards with a portable {@code '!'} escape. */
    private String escapeLike(String literal) {
        return literal.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    private static Object photoStripeLock(String scopedKey) {
        return PHOTO_KEY_LOCKS[(scopedKey.hashCode() & 0x7fffffff) % PHOTO_KEY_LOCKS.length];
    }

    private String scopedPhotoKey(Long churchId, Long memberId, String idempotencyKey) {
        if (churchId == null || memberId == null || idempotencyKey == null
                || idempotencyKey.isBlank()) {
            return null;
        }
        return churchId + ":" + memberId + ":" + idempotencyKey.strip();
    }

    private Map<String, Object> photoBody(MediaAsset asset) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("photoId", asset.getId());
        body.put("sizeBytes", asset.getFileSizeBytes());
        body.put("mediaType", asset.getFileType() == null ? null : asset.getFileType().name());
        body.put("storageReference", asset.getStorageReference());
        body.put("previewReference", asset.getStorageReference());
        return body;
    }

    // ---------------------------------------------------------------------------------
    // Self-service profile (028 US1: GET/PATCH /api/v1/members/me/profile)
    // ---------------------------------------------------------------------------------

    /**
     * Reads the member's own profile (FR-016) in the same principal-scoped
     * contract view the update returns. Identity and church scope come from
     * server claims only: the path and body carry no member or church
     * identifier, and the body exposes no administered or secret fields.
     */
    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<Map<String, Object>> getMyProfile() {
        return ResponseEntity.ok(profileService.getSelfProfile());
    }

    /**
     * Updates the member's own contact fields (FR-016). The service owns the
     * allow-list, normalization, and uniqueness; the principal's member row is
     * the only scope, so no member or church identifier is accepted here.
     */
    @org.springframework.web.bind.annotation.PatchMapping
    public ResponseEntity<Map<String, Object>> updateMyProfile(
            @RequestBody(required = false) Map<String, Object> body) {
        return ResponseEntity.ok(
                profileService.updateSelfProfile(body == null ? Map.of() : body));
    }

    /**
     * Links a stored photo to the member's own profile row (replace
     * semantics) and renders the P3 body. A missing profile row is fine: the
     * onboarding draft or submit links the photo later. A profile row from
     * another church is never touched.
     */
    private Map<String, Object> uploadedPhoto(MediaAsset asset, Member member) {
        linkProfilePhoto(member, asset.getId());
        return photoBody(asset);
    }

    private void linkProfilePhoto(Member member, Long assetId) {
        if (member == null || member.getId() == null || member.getChurch() == null
                || member.getChurch().getId() == null || assetId == null) {
            return;
        }
        Long churchId = member.getChurch().getId();
        memberProfileRepository.findByMemberId(member.getId()).ifPresent(profile -> {
            if (!churchId.equals(profile.getChurchId())) {
                return;
            }
            profile.setPhotoAssetId(assetId);
            memberProfileRepository.saveAndFlush(profile);
        });
    }
}
