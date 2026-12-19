package com.mikkytrionze.churchmanagement.member.application.service;

import com.mikkytrionze.churchmanagement.member.domain.model.MediaAsset;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * T042 (019-member-mobile-onboarding): P1/P2 draft save and resume plus
 * server-authoritative P4 submit validation.
 *
 * <p>Depends on the T040 {@link MemberProfile} entity. Responsibilities:
 *
 * <ul>
 *   <li>P1 save draft (FR-111, FR-113): partial writes allowed; omitted fields
 *   mean no change and are never treated as a reset; malformed present fields
 *   are rejected with {@link ProfileValidationException} and the last good
 *   draft is kept; retries with the same {@code idempotencyKey} apply once
 *   (first write wins) and return the stored result without rewriting.</li>
 *   <li>P2 resume draft (FR-114): read-only; returns saved values, the saved
 *   photo reference, {@code completionState} and {@code missingFields}. A
 *   member with no draft receives a 200 empty state with every field missing.</li>
 *   <li>P4 submit (FR-112, FR-115, FR-116, FR-121): the server re-validates
 *   every field and is authoritative. The transition to
 *   {@code pending_verification} is deterministic and happens only from a
 *   complete and valid state; invalid submits change no verification state. A
 *   retry with the same {@code idempotencyKey} returns the one stored result
 *   byte-for-byte and creates no duplicate profile and no duplicate media.</li>
 *   <li>Global canonical uniqueness (FR-117, FR-118, FR-121): one phone/email
 *   may exist only once across ALL churches, including soft-deleted rows
  *   (T117: contact identity is never recycled). Phones are compared after digit
 *   canonicalization (spaces, dashes, dots, brackets, parentheses and a
 *   leading plus are formatting only); emails after trim plus lower-case. A
 *   duplicate anywhere returns {@link ContactConflictException} naming the
 *   conflicting field with a message stating the value already exists — never
 *   "in this church". Cross-church reuse is rejected, not allowed. The
 *   application pre-check reads the indexed canonical columns ({@code
 *   canonical_tel}/{@code canonical_email} on {@code members}, populated on
 *   every JPA write by the entity callback); the database unique constraints
 *   on those columns arbitrate concurrent races, and the constraint-violation
 *   catch attributes the loser without JPA re-queries (which would re-fire the
 *   failed flush) so the 409 shape survives races.</li>
 *   <li>Canonical echo (T146, profile-contract section 3): contact values
 *   are stored in canonical form (digit-only phone, trim plus lower-case
 *   email) and draft/resume views echo those stored canonical values, not
 *   the verbatim request input. Contract request examples are
 *   pre-canonicalization inputs; the success shape pins
 *   {@code completionState}/{@code missingFields}, never byte echo. No
 *   raw-plus-canonical pair is stored — canonical-echo is the documented
 *   contract reading.</li>
 * </ul>
 *
 * <p>Ownership and tenant scope come from server claims only: the member is
 * resolved from the verified principal ({@link SecurityUtils}), and the church
 * scope is the member's own church row. No client-supplied church identifier
 * is accepted or trusted. The photo reference is ownership-checked on submit
 * (must exist, belong to the member, and sit in the member church scope).
 *
 * <p>Envelope contract for the T044 controller (profile-contract sections
 * 2.x): every error body is {@code status}, {@code error} (the code below),
 * {@code message}, {@code requestId}; validation errors add {@code fields}
 * (field to message); conflicts add {@code conflictingField}. Mapping:
 *
 * <ul>
 *   <li>{@link UnauthenticatedException} to {@code 401 UNAUTHENTICATED}.</li>
 *   <li>{@link ProfileLockedException} to {@code 403 STATUS_LOCKED}; the
 *   message always names the locking status (for example it contains
 *   {@code pending_verification}). No state change has occurred.</li>
 *   <li>{@link CrossChurchException} to {@code 403 CROSS_CHURCH_DENIED}.</li>
 *   <li>{@link ContactConflictException} to {@code 409} with
 *   {@code error} {@code PHONE_CONFLICT}/{@code EMAIL_CONFLICT}/
 *   {@code IDEMPOTENCY_CONFLICT} and the matching {@code conflictingField}.</li>
 *   <li>{@link ProfileValidationException} to {@code 422 VALIDATION_FAILED}
 *   with {@code fields} listing each missing or invalid field.</li>
 * </ul>
 *
 * <p>Explicit assumptions (019 data-model and contract gaps):
 *
 * <ul>
 *   <li>Contact identity (phone/email) is stored on the {@code members} row,
 *   which is the only contact store in the schema; saving a draft or
 *   submitting persists the validated canonical values there.</li>
 *   <li>{@code postalCode} is required at submit exactly when the selected
 *   country uses postal codes (FR-102): optional length-checked text in
 *   drafts and for countries without a postcode system (see
 *   {@code COUNTRIES_WITHOUT_POSTAL_CODES}), required with a {@code 422}
 *   field error otherwise. Unknown countries fail closed (required) so a
 *   missing code is never silently accepted.</li>
 *   <li>{@code photoId} must be the numeric asset id of a passport photo that
 *   exists, is owned by the member, and sits in the member church scope;
 *   opaque non-numeric references are rejected as invalid because
 *   {@code member_profiles.photo_asset_id} is a numeric foreign key.</li>
 *   <li>A principal with no member row is unauthenticated for these
 *   operations (fail-closed; member rows are created by provisioning, never by
 *   self-asserted onboarding calls).</li>
 *   <li>Audit rows ({@code member_audit_events}): T093 (FR-115, FR-315)
 *   writes exactly one {@code STATUS_CHANGE onboarding_incomplete to
 *   pending_verification} row on the P4 first-commit only, matching the
 *   V3/V4/V5 exact-count behavior. Idempotent replays write zero rows (the
 *   controller edge replay and the service replay branch both return before
 *   any write), invalid submits write zero rows, and a {@code rejected to
 *   pending_verification} move writes zero rows here — the V5 resubmit owns
 *   that audit. The P4 row keys its idempotency column as {@code "p4:"} plus
 *   the submit key so a later V5 resubmit reusing the same client key can
 *   never mistake the P4 row for its own replay.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class MemberProfileService {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private static final int MAX_DISPLAY_NAME = 255;
    private static final int MAX_STREET = 255;
    private static final int MAX_CITY = 128;
    private static final int MAX_STATE = 128;
    private static final int MAX_COUNTRY = 128;
    private static final int MAX_POSTAL_CODE = 32;
    private static final int MAX_EMAIL = 320;
    private static final int MAX_PLACE = 255;

    /**
     * T079 (019-member-mobile-onboarding): FR-102 postal-code conditional.
     * Normalized (trimmed, lower-cased, collapsed whitespace) country names
     * plus ISO-3166 alpha-2/alpha-3 codes for countries whose postal system
     * does not use postcodes (initial UPU-derived subset: Hong Kong, Uganda,
     * Ghana and the United Arab Emirates have no national postcode system and
     * address via P.O. Box or digital addressing instead). Every other
     * country — including unrecognized values — is treated as using postal
     * codes (fail-closed): a missing {@code postalCode} at submit is a
     * deterministic {@code 422 VALIDATION_FAILED} naming {@code postalCode}
     * rather than a silently accepted incomplete address. Extend this set
     * (never the default) when the product ships to more no-postcode
     * countries; do not loosen the default without FR-102 approval.
     */
    private static final java.util.Set<String> COUNTRIES_WITHOUT_POSTAL_CODES =
            java.util.Set.of(
                    "hong kong", "hongkong", "hk", "hkg",
                    "uganda", "ug", "uga",
                    "ghana", "gh", "gha",
                    "united arab emirates", "uae", "ae", "are");

    private static final String COMPLETE = "complete";
    private static final String INCOMPLETE = "incomplete";

    private final MemberProfileRepository profileRepository;
    private final MemberVerificationStatusRepository verificationStatusRepository;
    private final MemberRepository memberRepository;
    private final MediaAssetRepository mediaAssetRepository;
    private final MemberMediaService memberMediaService;
    private final SecurityUtils securityUtils;
    private final PhoneNumberNormalizer phoneNumberNormalizer;
    private final JdbcTemplate jdbcTemplate;
    @org.springframework.beans.factory.annotation.Autowired
    private com.mikkytrionze.churchmanagement.search.application.service.SearchOutboxService searchOutboxService;

    // ---------------------------------------------------------------------------------
    // P1 — Save draft
    // ---------------------------------------------------------------------------------

    /**
     * Saves a partial draft. Omitted fields are left unchanged. Never changes
     * verification status.
     *
     * @param body raw JSON-compatible request map (all fields optional)
     * @return deterministic draft view with {@code completionState} and
     *     {@code missingFields}
     */
    public Map<String, Object> saveDraft(Map<String, Object> body) {
        Member member = requireMember();
        String status = currentStatus(member.getId());
        assertEditable(status);

        Map<String, Object> request = body == null ? Map.of() : body;
        String requestKey = textOrNull(request.get("idempotencyKey"));

        Optional<MemberProfile> existing = profileRepository.findByMemberId(member.getId());
        if (requestKey != null && !requestKey.isBlank() && existing.isPresent()
                && requestKey.equals(existing.get().getIdempotencyKey())) {
            return viewOf(member, existing.get());
        }
        if (requestKey != null && !requestKey.isBlank()) {
            assertKeyNotTakenByAnotherMember(member.getId(), requestKey);
        }

        ParsedFields parsed = parsePresentFields(request);
        if (!parsed.fieldErrors.isEmpty()) {
            throw new ProfileValidationException(parsed.fieldErrors);
        }
        checkGlobalUniqueness(member, parsed.phone, parsed.email);

        Long photoAssetId = existing.map(MemberProfile::getPhotoAssetId).orElse(null);
        if (request.containsKey("photoId") && request.get("photoId") != null) {
            photoAssetId = resolveOwnedPhoto(member, request.get("photoId"));
        }

        try {
            MemberProfile profile = existing.orElseGet(() -> MemberProfile.builder()
                    .memberId(member.getId())
                    .churchId(member.getChurch().getId())
                    .idempotencyKey(UUID.randomUUID().toString())
                    .build());
            if (requestKey != null && !requestKey.isBlank()) {
                profile.setIdempotencyKey(requestKey);
            }
            applyParsed(profile, member, parsed, photoAssetId,
                    request.containsKey("photoId"));
            profile.setChurchId(member.getChurch().getId());
            profile.setCompletionFlag(computeMissing(member, profile).isEmpty());
            MemberProfile saved = profileRepository.saveAndFlush(profile);
            memberRepository.saveAndFlush(member);
            return viewOf(member, saved);
        } catch (DataIntegrityViolationException duplicate) {
            log.warn("Draft save conflict for member {}", member.getId());
            throw attributeConflict(member, duplicate, parsed.phone, parsed.email);
        }
    }

    // ---------------------------------------------------------------------------------
    // P2 — Resume draft
    // ---------------------------------------------------------------------------------

    /**
     * Reads the latest saved draft. Read-only: never creates state and never
     * changes verification status. Allowed in every status, including while
     * pending (the contract locks edits and resubmits, not reads).
     *
     * @return draft view, or a 200 empty state when the member has no draft
     */
    @Transactional(readOnly = true)
    public Map<String, Object> resumeDraft() {
        Member member = requireMember();
        return viewOf(member,
                profileRepository.findByMemberId(member.getId()).orElse(null));
    }

    // ---------------------------------------------------------------------------------
    // P4 — Submit profile
    // ---------------------------------------------------------------------------------

    /**
     * Validates the full profile on the server and deterministically moves it
     * to {@code pending_verification} from a complete and valid state only.
     * An idempotent retry with the same {@code idempotencyKey} returns the one
     * stored result without writing.
     *
     * @param body raw JSON-compatible request map (all submit fields required,
     *     except where the contract marks them conditional)
     * @return deterministic submit result with {@code verificationStatus},
     *     {@code profileId} and {@code submittedAt}
     */
    public Map<String, Object> submitProfile(Map<String, Object> body) {
        Member member = requireMember();
        String status = currentStatus(member.getId());

        Map<String, Object> request = body == null ? Map.of() : body;
        String requestKey = textOrNull(request.get("idempotencyKey"));
        if (requestKey == null || requestKey.isBlank()) {
            throw new ProfileValidationException(
                    Map.of("idempotencyKey", "idempotencyKey is required"));
        }

        Optional<MemberProfile> existing = profileRepository.findByMemberId(member.getId());
        if (existing.isPresent()
                && requestKey.equals(existing.get().getIdempotencyKey())
                && MemberVerificationStatus.PENDING_VERIFICATION.equals(status)
                && existing.get().isCompletionFlag()) {
            return submitResult(member, existing.get());
        }
        assertEditable(status);
        assertKeyNotTakenByAnotherMember(member.getId(), requestKey);

        ParsedFields parsed = parseSubmitFields(request);
        if (!parsed.fieldErrors.isEmpty()) {
            throw new ProfileValidationException(parsed.fieldErrors);
        }
        checkGlobalUniqueness(member, parsed.phone, parsed.email);
        Long photoAssetId = resolveOwnedPhoto(member, request.get("photoId"));

        try {
            if (parsed.phone != null && !parsed.phone.equals(member.getTel())) {
                member.setTel(parsed.phone);
            }
            if (parsed.email != null && !parsed.email.equals(member.getEmailAddress())) {
                member.setEmailAddress(parsed.email);
            }
            memberRepository.saveAndFlush(member);

            MemberProfile profile = existing.orElseGet(() -> MemberProfile.builder()
                    .memberId(member.getId())
                    .churchId(member.getChurch().getId())
                    .idempotencyKey(requestKey)
                    .build());
            profile.setChurchId(member.getChurch().getId());
            profile.setIdempotencyKey(requestKey);
            applyParsed(profile, member, parsed, photoAssetId, true);
            profile.setCompletionFlag(true);
            MemberProfile saved = profileRepository.saveAndFlush(profile);

            attachPhoto(photoAssetId, member);
            // T093 (FR-115, FR-315): the deterministic pending move commits
            // together with exactly one audit row on first-commit only. The
            // status and the audit share one timestamp so a round-trip formats
            // back identically, and both commit in the same local transaction
            // (the T052 crash-window assumption applies unchanged).
            // T131 (Constitution IX) risk acceptance, sign-off GRANTED 2026-12-07: the
            // crash window is the sub-second gap between the two inserts in
            // one local transaction; no outbox. Proposed owner Hirekaan
            // Micheal Hemen, review by 2027-03-07, production default unchanged.
            LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
            upsertVerificationStatus(member, MemberVerificationStatus.PENDING_VERIFICATION, now);
            if (MemberVerificationStatus.ONBOARDING_INCOMPLETE.equals(status)) {
                long auditId = insertSubmitAudit(member, status, requestKey, saved.getId(), now);
                linkStatusAudit(member.getId(), auditId);
            }
            return submitResult(member, saved);
        } catch (DataIntegrityViolationException duplicate) {
            log.warn("Submit conflict for member {}", member.getId());
            throw attributeConflict(member, duplicate, parsed.phone, parsed.email);
        }
    }

    // ---------------------------------------------------------------------------------
    // Identity, scope and state
    // ---------------------------------------------------------------------------------

    private Member requireMember() {
        final Member member;
        try {
            member = securityUtils.getLoggedInUser();
        } catch (RuntimeException notFound) {
            if (notFound instanceof org.springframework.dao.DataAccessException dataAccess) throw dataAccess;
            throw new UnauthenticatedException();
        }
        if (member == null || member.getChurch() == null || member.getChurch().getId() == null) {
            throw new UnauthenticatedException();
        }
        return member;
    }

    private String currentStatus(Long memberId) {
        // T192 (019-member-mobile-onboarding, Phase 15 Odin L5): unknown stored
        // values normalize to onboarding_incomplete, mirroring the
        // verification reads, so drafts stay editable and submits valid.
        return verificationStatusRepository.findById(memberId)
                .map(MemberVerificationStatus::getStatus)
                .filter(MemberProfileService::isKnownStatus)
                .orElse(MemberVerificationStatus.ONBOARDING_INCOMPLETE);
    }

    private static boolean isKnownStatus(String status) {
        return MemberVerificationStatus.ONBOARDING_INCOMPLETE.equals(status)
                || MemberVerificationStatus.PENDING_VERIFICATION.equals(status)
                || MemberVerificationStatus.VERIFIED.equals(status)
                || MemberVerificationStatus.REJECTED.equals(status);
    }

    private void assertEditable(String status) {
        if (MemberVerificationStatus.PENDING_VERIFICATION.equals(status)
                || MemberVerificationStatus.VERIFIED.equals(status)) {
            throw new ProfileLockedException(status);
        }
    }

    private void assertKeyNotTakenByAnotherMember(Long memberId, String key) {
        Optional<MemberProfile> holder = profileRepository.findByIdempotencyKey(key);
        if (holder.isPresent() && !Objects.equals(holder.get().getMemberId(), memberId)) {
            throw new ContactConflictException(
                    "IDEMPOTENCY_CONFLICT", "idempotencyKey", "idempotencyKey already exists");
        }
    }

    private void upsertVerificationStatus(Member member, String status, LocalDateTime now) {
        MemberVerificationStatus row = verificationStatusRepository
                .findById(member.getId())
                .orElseGet(() -> MemberVerificationStatus.builder()
                        .memberId(member.getId())
                        .build());
        row.setStatus(status);
        row.setEffectiveAt(now);
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        row.setActorId(actorId != null ? actorId : member.getUserId());
        verificationStatusRepository.saveAndFlush(row);
    }

    /**
     * T093 (FR-115, FR-315): inserts the single {@code STATUS_CHANGE
     * onboarding_incomplete to pending_verification} audit row for a P4
     * first-commit, mirroring the {@code MemberVerificationService} write
     * shape (same columns, same {@code SUCCESS} outcome).
     *
     * <p>The row keys {@code idempotency_key} as {@code "p4:"} plus the submit
     * key: a later V5 resubmit replays on exact key plus target-status match,
     * so sharing the raw key would let the resubmit mistake this P4 row for
     * its own replay and skip a real {@code rejected to pending_verification}
     * move. The status row keeps the link through {@code audit_reference}.
     *
     * @return the generated audit event id
     */
    private long insertSubmitAudit(Member member, String priorStatus, String requestKey,
            Long profileId, LocalDateTime eventAt) {
        KeyHolder keys = new GeneratedKeyHolder();
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        final Long actor = actorId != null ? actorId : member.getUserId();
        final String key = "p4:" + requestKey;
        final String reason = "{\"profileId\":" + profileId + "}";
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO member_audit_events (event_type, actor_id,"
                            + " subject_member_id, church_id, prior_status, new_status,"
                            + " outcome, reason_text, idempotency_key, event_at)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, "STATUS_CHANGE");
            setNullableLong(statement, 2, actor);
            statement.setLong(3, member.getId());
            setNullableLong(statement, 4, member.getChurch().getId());
            statement.setString(5, priorStatus);
            statement.setString(6, MemberVerificationStatus.PENDING_VERIFICATION);
            statement.setString(7, "SUCCESS");
            statement.setString(8, reason);
            statement.setString(9, key);
            statement.setTimestamp(10, Timestamp.valueOf(eventAt));
            return statement;
        }, keys);
        Number generated = keys.getKey();
        if (generated == null) {
            throw new IllegalStateException("Submit audit insert did not generate an event id");
        }
        return generated.longValue();
    }

    private void linkStatusAudit(Long memberId, long auditId) {
        verificationStatusRepository.findById(memberId).ifPresent(row -> {
            row.setAuditReference(auditId);
            verificationStatusRepository.saveAndFlush(row);
        });
    }

    private static void setNullableLong(PreparedStatement statement, int index, Long value)
            throws java.sql.SQLException {
        if (value == null) {
            statement.setNull(index, Types.BIGINT);
        } else {
            statement.setLong(index, value);
        }
    }

    // ---------------------------------------------------------------------------------
    // Parsing and validation
    // ---------------------------------------------------------------------------------

    private ParsedFields parsePresentFields(Map<String, Object> request) {
        ParsedFields parsed = new ParsedFields();
        if (request.containsKey("displayName")) {
            parsed.displayName = requiredText(
                    request.get("displayName"), "displayName", MAX_DISPLAY_NAME, parsed);
            parsed.displayNamePresent = true;
        }
        if (request.containsKey("phone")) {
            parsed.phone = optionalPhone(request.get("phone"), parsed);
            parsed.phonePresent = true;
        }
        if (request.containsKey("email")) {
            parsed.email = optionalEmail(request.get("email"), parsed);
            parsed.emailPresent = true;
        }
        if (request.containsKey("street")) {
            parsed.street = requiredText(request.get("street"), "street", MAX_STREET, parsed);
            parsed.streetPresent = true;
        }
        if (request.containsKey("city")) {
            parsed.city = requiredText(request.get("city"), "city", MAX_CITY, parsed);
            parsed.cityPresent = true;
        }
        if (request.containsKey("state")) {
            parsed.state = requiredText(request.get("state"), "state", MAX_STATE, parsed);
            parsed.statePresent = true;
        }
        if (request.containsKey("country")) {
            parsed.country = requiredText(request.get("country"), "country", MAX_COUNTRY, parsed);
            parsed.countryPresent = true;
        }
        if (request.containsKey("postalCode")) {
            parsed.postalCode = optionalBoundedText(
                    request.get("postalCode"), "postalCode", MAX_POSTAL_CODE, parsed);
            parsed.postalCodePresent = true;
        }
        if (request.containsKey("baptismStatus")) {
            parsed.baptismStatus = optionalBaptismStatus(request.get("baptismStatus"), parsed);
            parsed.baptismStatusPresent = true;
        }
        if (request.containsKey("baptismDate")) {
            parsed.baptismDate = optionalPastDate(request.get("baptismDate"), "baptismDate", parsed);
            parsed.baptismDatePresent = true;
        }
        if (request.containsKey("baptismPlace")) {
            parsed.baptismPlace = optionalBoundedText(
                    request.get("baptismPlace"), "baptismPlace", MAX_PLACE, parsed);
            parsed.baptismPlacePresent = true;
        }
        if (request.containsKey("communicantStatus")) {
            parsed.communicantStatus =
                    optionalCommunicantStatus(request.get("communicantStatus"), parsed);
            parsed.communicantStatusPresent = true;
        }
        if (request.containsKey("communicantDate")) {
            parsed.communicantDate =
                    optionalPastDate(request.get("communicantDate"), "communicantDate", parsed);
            parsed.communicantDatePresent = true;
        }
        if (request.containsKey("communicantPlace")) {
            parsed.communicantPlace = optionalBoundedText(
                    request.get("communicantPlace"), "communicantPlace", MAX_PLACE, parsed);
            parsed.communicantPlacePresent = true;
        }
        return parsed;
    }

    private ParsedFields parseSubmitFields(Map<String, Object> request) {
        ParsedFields parsed = parsePresentFields(request);
        requirePresent(request, "displayName", parsed,
                () -> parsed.displayName = requiredText(
                        request.get("displayName"), "displayName", MAX_DISPLAY_NAME, parsed));
        requirePresent(request, "phone", parsed,
                () -> parsed.phone = optionalPhone(request.get("phone"), parsed));
        requirePresent(request, "email", parsed,
                () -> parsed.email = optionalEmail(request.get("email"), parsed));
        requirePresent(request, "street", parsed,
                () -> parsed.street = requiredText(
                        request.get("street"), "street", MAX_STREET, parsed));
        requirePresent(request, "city", parsed,
                () -> parsed.city = requiredText(request.get("city"), "city", MAX_CITY, parsed));
        requirePresent(request, "state", parsed,
                () -> parsed.state = requiredText(request.get("state"), "state", MAX_STATE, parsed));
        requirePresent(request, "country", parsed,
                () -> parsed.country = requiredText(
                        request.get("country"), "country", MAX_COUNTRY, parsed));
        // T079 (FR-102): postal code is required at submit exactly when the
        // selected country uses postal codes; otherwise it stays optional
        // (length-checked when present by parsePresentFields above).
        if (countryUsesPostalCodes(parsed.country)) {
            requirePresent(request, "postalCode", parsed,
                    () -> parsed.postalCode = optionalBoundedText(
                            request.get("postalCode"), "postalCode", MAX_POSTAL_CODE, parsed));
        }
        requirePresent(request, "baptismStatus", parsed,
                () -> parsed.baptismStatus = optionalBaptismStatus(
                        request.get("baptismStatus"), parsed));
        requirePresent(request, "communicantStatus", parsed,
                () -> parsed.communicantStatus = optionalCommunicantStatus(
                        request.get("communicantStatus"), parsed));

        boolean baptized = parsed.baptismStatus == MemberProfile.BaptismStatus.BAPTIZED
                || !request.containsKey("baptismStatus")
                || request.get("baptismStatus") == null;
        if (baptized) {
            requirePresent(request, "baptismDate", parsed,
                    () -> parsed.baptismDate = optionalPastDate(
                            request.get("baptismDate"), "baptismDate", parsed));
            requirePresent(request, "baptismPlace", parsed,
                    () -> parsed.baptismPlace = optionalBoundedText(
                            request.get("baptismPlace"), "baptismPlace", MAX_PLACE, parsed));
        } else if (request.containsKey("baptismDate") && parsed.baptismDate == null
                && !parsed.fieldErrors.containsKey("baptismDate")) {
            parsed.baptismDate = optionalPastDate(
                    request.get("baptismDate"), "baptismDate", parsed);
        }

        boolean communicant = parsed.communicantStatus
                == MemberProfile.CommunicantStatus.COMMUNICANT
                || !request.containsKey("communicantStatus")
                || request.get("communicantStatus") == null;
        if (communicant) {
            requirePresent(request, "communicantDate", parsed,
                    () -> parsed.communicantDate = optionalPastDate(
                            request.get("communicantDate"), "communicantDate", parsed));
            requirePresent(request, "communicantPlace", parsed,
                    () -> parsed.communicantPlace = optionalBoundedText(
                            request.get("communicantPlace"), "communicantPlace", MAX_PLACE, parsed));
        } else if (request.containsKey("communicantDate") && parsed.communicantDate == null
                && !parsed.fieldErrors.containsKey("communicantDate")) {
            parsed.communicantDate = optionalPastDate(
                    request.get("communicantDate"), "communicantDate", parsed);
        }

        if (!request.containsKey("photoId") || request.get("photoId") == null) {
            parsed.fieldErrors.putIfAbsent("photoId", "photoId is required");
        }
        return parsed;
    }

    private void requirePresent(Map<String, Object> request, String field,
            ParsedFields parsed, Runnable validator) {
        if (!request.containsKey(field) || request.get(field) == null
                || (request.get(field) instanceof String text && text.isBlank())) {
            parsed.fieldErrors.putIfAbsent(field, field + " is required");
            return;
        }
        validator.run();
    }

    private String requiredText(Object raw, String field, int max, ParsedFields parsed) {
        if (!(raw instanceof String text) || text.isBlank()) {
            parsed.fieldErrors.putIfAbsent(field, field + " is required");
            return null;
        }
        if (text.length() > max) {
            parsed.fieldErrors.putIfAbsent(
                    field, field + " must be at most " + max + " characters");
            return null;
        }
        return text;
    }

    private String optionalBoundedText(Object raw, String field, int max, ParsedFields parsed) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof String text) || text.isBlank()) {
            parsed.fieldErrors.putIfAbsent(field, field + " is required");
            return null;
        }
        if (text.length() > max) {
            parsed.fieldErrors.putIfAbsent(
                    field, field + " must be at most " + max + " characters");
            return null;
        }
        return text;
    }

    /**
     * T079 (FR-102): true when the selected country uses postal codes, so a
     * submit without {@code postalCode} must fail with a {@code 422} field
     * error. A blank or unparseable country yields false (the missing/invalid
     * {@code country} error already covers it); unknown countries fail closed
     * (true) via the deny-list default. Package-visible for tests.
     */
    static boolean countryUsesPostalCodes(String country) {
        if (country == null || country.isBlank()) {
            return false;
        }
        String normalized = country.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        return !COUNTRIES_WITHOUT_POSTAL_CODES.contains(normalized);
    }

    /**
     * T146 (019-member-mobile-onboarding, profile-contract section 3): parses
     * an optional phone to its canonical digit form (spaces, dashes, dots,
     * brackets, parentheses and a leading plus are formatting only, mirroring
     * {@code PhoneNumberNormalizer}). The canonical value is what is stored
     * and later echoed by {@link #viewOf} — never the verbatim request input.
     * Contract fixtures such as {@code "+256700100200"} are
     * pre-canonicalization inputs; the success shape pins
     * {@code completionState}/{@code missingFields}, never byte echo, so
     * canonical-echo is the contract reading (no raw-plus-canonical pair is
     * stored). Malformed input is a {@code 422} field error, never a stored
     * null collision.
     */
    private String optionalPhone(Object raw, ParsedFields parsed) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof String text) || text.isBlank()) {
            parsed.fieldErrors.putIfAbsent("phone", "phone is required");
            return null;
        }
        try {
            String canonical = phoneNumberNormalizer.normalize(text);
            if (canonical.isEmpty()) {
                parsed.fieldErrors.putIfAbsent("phone", "phone is required");
                return null;
            }
            return canonical;
        } catch (IllegalArgumentException malformed) {
            parsed.fieldErrors.putIfAbsent(
                    "phone", "phone must contain digits and formatting only");
            return null;
        }
    }

    /**
     * T146 (019-member-mobile-onboarding, profile-contract section 3): parses
     * an optional email to its canonical form (trim plus lower-case). The
     * canonical value is what is stored and later echoed by {@link #viewOf} —
     * never the verbatim request input. Over-long or misshapen input is a
     * {@code 422} field error.
     */
    private String optionalEmail(Object raw, ParsedFields parsed) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof String text) || text.isBlank()) {
            parsed.fieldErrors.putIfAbsent("email", "email is required");
            return null;
        }
        String canonical = text.trim().toLowerCase(Locale.ROOT);
        if (canonical.length() > MAX_EMAIL || !EMAIL_PATTERN.matcher(canonical).matches()) {
            parsed.fieldErrors.putIfAbsent("email", "email must be a valid email address");
            return null;
        }
        return canonical;
    }

    private MemberProfile.BaptismStatus optionalBaptismStatus(Object raw, ParsedFields parsed) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof String text) {
            if (text.equalsIgnoreCase("baptized")) {
                return MemberProfile.BaptismStatus.BAPTIZED;
            }
            if (text.equalsIgnoreCase("not_baptized")) {
                return MemberProfile.BaptismStatus.NOT_BAPTIZED;
            }
        }
        parsed.fieldErrors.putIfAbsent(
                "baptismStatus", "baptismStatus must be baptized or not_baptized");
        return null;
    }

    private MemberProfile.CommunicantStatus optionalCommunicantStatus(
            Object raw, ParsedFields parsed) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof String text) {
            if (text.equalsIgnoreCase("communicant")) {
                return MemberProfile.CommunicantStatus.COMMUNICANT;
            }
            if (text.equalsIgnoreCase("not_communicant")) {
                return MemberProfile.CommunicantStatus.NOT_COMMUNICANT;
            }
        }
        parsed.fieldErrors.putIfAbsent(
                "communicantStatus", "communicantStatus must be communicant or not_communicant");
        return null;
    }

    private LocalDate optionalPastDate(Object raw, String field, ParsedFields parsed) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof String text) || text.isBlank()) {
            parsed.fieldErrors.putIfAbsent(field, field + " is required");
            return null;
        }
        final LocalDate date;
        try {
            date = LocalDate.parse(text.trim());
        } catch (RuntimeException unparseable) {
            parsed.fieldErrors.putIfAbsent(
                    field, field + " must be a valid date (yyyy-MM-dd)");
            return null;
        }
        if (date.isAfter(LocalDate.now())) {
            parsed.fieldErrors.putIfAbsent(field, field + " must not be in the future");
            return null;
        }
        return date;
    }

    // ---------------------------------------------------------------------------------
    // Global canonical uniqueness (FR-117, FR-118, FR-121)
    // ---------------------------------------------------------------------------------

    /**
     * T117 (019-member-mobile-onboarding, FR-117): application pre-check against the
     * indexed canonical columns. The database unique constraints on {@code
     * canonical_tel}/{@code canonical_email} arbitrate the residual race
     * window; the {@code DataIntegrityViolationException} catch attributes the
     * loser without JPA re-queries (which would re-fire the failed flush and
     * escape as a shapeless 409).
     *
     * <p>Soft-delete decision: the pre-check covers every row, including
     * soft-deleted members, exactly like the database unique constraints do
     * (there is no partial-index alternative — MySQL/MariaDB, the production
     * target, do not support {@code WHERE}-clause unique indexes — so contact
     * identity is never recycled). A phone/email held by a soft-deleted row
     * therefore conflicts here with {@code PHONE_CONFLICT}/{@code
     * EMAIL_CONFLICT} instead of passing the check and failing at flush. The
     * caller's own row stays excluded so unchanged resubmits never self-conflict.
     */
    private void checkGlobalUniqueness(Member self, String phone, String email) {
        if (phone != null && canonicalTakenByAnother("canonical_tel", phone, self.getId())) {
            throw new ContactConflictException(
                    "PHONE_CONFLICT", "phone", "phone already exists");
        }
        if (email != null && canonicalTakenByAnother("canonical_email", email, self.getId())) {
            throw new ContactConflictException(
                    "EMAIL_CONFLICT", "email", "email already exists");
        }
    }

    /**
     * T097/T117: indexed canonical lookup excluding the caller's own row. A fixed
     * column name from the two constants above is interpolated (never client
     * input). The lookup intentionally covers soft-deleted rows (no {@code
     * deleted} predicate): the database uniques cover all rows too, and the
     * T117 product decision keeps it that way (contact identity is never
     * recycled), so the pre-check and the constraint agree instead of the
     * check passing and the flush failing. Rows whose canonical column is null
     * (legacy or natively bulk inserted rows predating the backfill) never
     * match; they are covered by the migration backfill, not by this check.
     */
    private boolean canonicalTakenByAnother(String column, String value, Long selfId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM members WHERE " + column + " = ? AND id <> ?",
                Integer.class, value, selfId);
        return count != null && count > 0;
    }

    /**
     * T097: attributes a write-path unique violation to the conflicting field
     * so concurrent losers keep the exact 409 shape ({@code PHONE_CONFLICT}/
     * {@code EMAIL_CONFLICT} with {@code conflictingField} and an "already
     * exists" message).
     *
     * <p>Attribution order is deliberate. First the database's own error text:
     * the fired constraint name ({@code uq_members_canonical_tel},
     * {@code uq_members_canonical_email}, or the literal {@code tel}/
     * {@code email_address} uniques) is authoritative and needs no row
     * visibility, so it stays correct even while the winner's commit is still
     * in flight. Then a canonical lookup for the committed-winner case.
     * Anything else falls back to the pre-existing idempotency attribution.
     * No JPA query runs here: the persistence context just failed a flush and
     * any auto-flush re-query would re-fire the violation and escape as a
     * shapeless generic 409.
     */
    private ContactConflictException attributeConflict(Member self,
            DataIntegrityViolationException duplicate, String phone, String email) {
        String hint = constraintHint(duplicate);
        if (hint == null) {
            try {
                if (phone != null
                        && canonicalTakenByAnother("canonical_tel", phone, self.getId())) {
                    hint = "phone";
                } else if (email != null
                        && canonicalTakenByAnother("canonical_email", email, self.getId())) {
                    hint = "email";
                }
            } catch (RuntimeException lookupFailed) {
                log.warn("Conflict attribution lookup failed for member {}", self.getId(),
                        lookupFailed);
            }
        }
        if ("phone".equals(hint)) {
            return new ContactConflictException(
                    "PHONE_CONFLICT", "phone", "phone already exists");
        }
        if ("email".equals(hint)) {
            return new ContactConflictException(
                    "EMAIL_CONFLICT", "email", "email already exists");
        }
        return new ContactConflictException(
                "IDEMPOTENCY_CONFLICT", "idempotencyKey", "idempotencyKey already exists");
    }

    /**
     * T097: reads the fired constraint name from the database error text.
     * H2 reports the named constraint/index (for example {@code
     * ...UQ_MEMBERS_CANONICAL_TEL... ON PUBLIC.MEMBERS(CANONICAL_TEL...)}),
     * MySQL reports {@code ... for key 'uq_members_canonical_tel'}; the
     * literal backstops surface as {@code MEMBERS(TEL...)} on H2 and {@code
     * 'tel'}/{@code 'email_address'} key references on MySQL. Matching is
     * case-insensitive and canonical names are tested before the {@code tel}
     * substring they contain.
     */
    private String constraintHint(DataIntegrityViolationException duplicate) {
        Throwable specific = duplicate.getMostSpecificCause();
        String raw = (specific != null ? String.valueOf(specific.getMessage())
                : String.valueOf(duplicate.getMessage())).toLowerCase(Locale.ROOT);
        if (raw.contains("canonical_tel")) {
            return "phone";
        }
        if (raw.contains("canonical_email")) {
            return "email";
        }
        if (raw.contains("email_address")) {
            return "email";
        }
        if (raw.contains("members(tel") || raw.contains("members (tel")
                || raw.contains("`tel`") || raw.contains("'tel'")) {
            return "phone";
        }
        return null;
    }

    // ---------------------------------------------------------------------------------
    // Photo ownership (FR-109, FR-110)
    // ---------------------------------------------------------------------------------

    /**
     * T113 (FR-109) plus T183 (019-member-mobile-onboarding, Phase 15 Odin
     * M6): resolves a member-supplied {@code photoId} through the
     * media-service read guard, so the ownership predicate lives in exactly one
     * place. A missing asset and a foreign asset share one uniform {@code 422}
     * shape naming {@code photoId} (never a 403 for foreign references, so a
     * missing versus foreign id is indistinguishable).
     */
    private Long resolveOwnedPhoto(Member member, Object raw) {
        if (raw == null) {
            return null;
        }
        final Long assetId;
        if (raw instanceof Number number) {
            assetId = number.longValue();
        } else if (raw instanceof String text && !text.isBlank()) {
            try {
                assetId = Long.parseLong(text.trim());
            } catch (NumberFormatException notNumeric) {
                throw new ProfileValidationException(
                        Map.of("photoId", "photoId must reference an uploaded passport photo"));
            }
        } else {
            throw new ProfileValidationException(
                    Map.of("photoId", "photoId must reference an uploaded passport photo"));
        }
        MediaAsset asset = mediaAssetRepository.findById(assetId).orElse(null);
        if (asset == null) {
            throw new ProfileValidationException(
                    Map.of("photoId", "photoId must reference an uploaded passport photo"));
        }
        try {
            memberMediaService.requireOwnershipForRead(
                    asset, member.getChurch().getId(), member.getId());
        } catch (MemberMediaService.PhotoUploadException denied) {
            throw new ProfileValidationException(
                    Map.of("photoId", "photoId must reference an uploaded passport photo"));
        }
        return assetId;
    }

    /**
     * T113/T114 (FR-110) plus T183 (Phase 15 Odin M6): ownership-checked
     * staged-to-attached transition for profile submit. The media-service
     * write guard ({@link MemberMediaService#attachOwnedPhoto}) runs first,
     * then the durable UPDATE repeats the ownership as {@code owner_member_id}/
     * {@code church_id} predicates. A missing or foreign photo is a uniform
     * {@code 422} field error (same shape as the draft/submit ownership
     * check, never 403); only a lost update between the check and the write
     * (row re-owned or soft-deleted mid-submit) still fails closed with
     * {@code CROSS_CHURCH_DENIED} and rolls the submit back.
     */
    private void attachPhoto(Long assetId, Member member) {
        if (assetId == null) {
            return;
        }
        Long churchId = member.getChurch().getId();
        MediaAsset asset = mediaAssetRepository.findById(assetId).orElse(null);
        try {
            memberMediaService.attachOwnedPhoto(asset, churchId, member.getId());
        } catch (MemberMediaService.PhotoUploadException denied) {
            throw new ProfileValidationException(
                    Map.of("photoId", "photoId must reference an uploaded passport photo"));
        }
        int attached = jdbcTemplate.update(
                "UPDATE member_media_assets SET upload_state = 'ATTACHED', updated_at = ?"
                        + " WHERE id = ? AND owner_member_id = ? AND church_id = ?"
                        + " AND deleted = false",
                LocalDateTime.now(), assetId, member.getId(), churchId);
        if (attached != 1) {
            throw new CrossChurchException();
        }
    }

    // ---------------------------------------------------------------------------------
    // Views and results
    // ---------------------------------------------------------------------------------

    /**
     * T146 (019-member-mobile-onboarding, profile-contract section 3) plus
     * T184 (Phase 15 Odin M7): copies the parsed draft/submit fields onto the
     * profile and the member contact row. Phone/email are persisted in
     * canonical form (see {@link #optionalPhone} and {@link #optionalEmail});
     * reads therefore echo canonical values, which is the documented contract
     * reading — no raw-plus-canonical pair is stored.
     *
     * <p>Explicit nulls never silently clear: an explicit {@code null} for an
     * optional field (postal code, baptism/communicant date/place/status) is
     * ignored like phone/email, keeping the last saved value. Required fields
     * with explicit nulls fail earlier with a {@code 422} field error, so they
     * never reach this copy.
     */
    private void applyParsed(MemberProfile profile, Member member, ParsedFields parsed,
            Long photoAssetId, boolean photoTouched) {
        if (parsed.displayNamePresent) {
            profile.setDisplayName(parsed.displayName);
        }
        if (parsed.streetPresent) {
            profile.setStreet(parsed.street);
        }
        if (parsed.cityPresent) {
            profile.setCity(parsed.city);
        }
        if (parsed.statePresent) {
            profile.setStateOrRegion(parsed.state);
        }
        if (parsed.countryPresent) {
            profile.setCountry(parsed.country);
        }
        if (parsed.postalCodePresent && parsed.postalCode != null) {
            profile.setPostalCode(parsed.postalCode);
        }
        if (parsed.baptismStatusPresent && parsed.baptismStatus != null) {
            profile.setBaptismStatus(parsed.baptismStatus);
        }
        if (parsed.baptismDatePresent && parsed.baptismDate != null) {
            profile.setBaptismDate(parsed.baptismDate);
        }
        if (parsed.baptismPlacePresent && parsed.baptismPlace != null) {
            profile.setBaptismPlace(parsed.baptismPlace);
        }
        if (parsed.communicantStatusPresent && parsed.communicantStatus != null) {
            profile.setCommunicantStatus(parsed.communicantStatus);
        }
        if (parsed.communicantDatePresent && parsed.communicantDate != null) {
            profile.setCommunicantDate(parsed.communicantDate);
        }
        if (parsed.communicantPlacePresent && parsed.communicantPlace != null) {
            profile.setCommunicantPlace(parsed.communicantPlace);
        }
        if (photoTouched) {
            profile.setPhotoAssetId(photoAssetId);
        }
        if (parsed.phonePresent && parsed.phone != null
                && !parsed.phone.equals(member.getTel())) {
            member.setTel(parsed.phone);
        }
        if (parsed.emailPresent && parsed.email != null
                && !parsed.email.equals(member.getEmailAddress())) {
            member.setEmailAddress(parsed.email);
        }
    }

    private List<String> computeMissing(Member member, MemberProfile profile) {
        List<String> missing = new ArrayList<>();
        String displayName = profile == null ? null : profile.getDisplayName();
        if (displayName == null || displayName.isBlank()) {
            missing.add("displayName");
        }
        if (member.getTel() == null || member.getTel().isBlank()) {
            missing.add("phone");
        }
        if (member.getEmailAddress() == null || member.getEmailAddress().isBlank()) {
            missing.add("email");
        }
        if (profile == null || profile.getStreet() == null || profile.getStreet().isBlank()) {
            missing.add("street");
        }
        if (profile == null || profile.getCity() == null || profile.getCity().isBlank()) {
            missing.add("city");
        }
        if (profile == null || profile.getStateOrRegion() == null
                || profile.getStateOrRegion().isBlank()) {
            missing.add("state");
        }
        if (profile == null || profile.getCountry() == null || profile.getCountry().isBlank()) {
            missing.add("country");
        }
        // T079 (FR-102): mirror the submit rule so completionState only reads
        // complete when a required postal code is present; no-postcode
        // countries (and an undetermined country) add nothing here.
        String country = profile == null ? null : profile.getCountry();
        if (countryUsesPostalCodes(country)
                && (profile == null || profile.getPostalCode() == null
                        || profile.getPostalCode().isBlank())) {
            missing.add("postalCode");
        }
        MemberProfile.BaptismStatus baptismStatus =
                profile == null ? null : profile.getBaptismStatus();
        if (baptismStatus == null) {
            missing.add("baptismStatus");
            missing.add("baptismDate");
            missing.add("baptismPlace");
        } else if (baptismStatus == MemberProfile.BaptismStatus.BAPTIZED) {
            if (profile.getBaptismDate() == null) {
                missing.add("baptismDate");
            }
            if (profile.getBaptismPlace() == null || profile.getBaptismPlace().isBlank()) {
                missing.add("baptismPlace");
            }
        }
        MemberProfile.CommunicantStatus communicantStatus =
                profile == null ? null : profile.getCommunicantStatus();
        if (communicantStatus == null) {
            missing.add("communicantStatus");
            missing.add("communicantDate");
            missing.add("communicantPlace");
        } else if (communicantStatus == MemberProfile.CommunicantStatus.COMMUNICANT) {
            if (profile.getCommunicantDate() == null) {
                missing.add("communicantDate");
            }
            if (profile.getCommunicantPlace() == null
                    || profile.getCommunicantPlace().isBlank()) {
                missing.add("communicantPlace");
            }
        }
        if (profile == null || profile.getPhotoAssetId() == null) {
            missing.add("photoId");
        }
        return missing;
    }

    /**
     * T146 (019-member-mobile-onboarding, profile-contract section 3): renders
     * the deterministic draft view. {@code phone} and {@code email} echo the
     * stored canonical contact values (digits-only phone, trim plus
     * lower-case email), not the verbatim request input — canonical-echo is
     * the contract reading and every contract suite pins only
     * {@code completionState}/{@code missingFields} plus saved address fields,
     * never byte echo, so this stays green by construction.
     */
    private Map<String, Object> viewOf(Member member, MemberProfile profile) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("displayName", profile == null ? null : profile.getDisplayName());
        view.put("phone", member.getTel());
        view.put("email", member.getEmailAddress());
        view.put("street", profile == null ? null : profile.getStreet());
        view.put("city", profile == null ? null : profile.getCity());
        view.put("state", profile == null ? null : profile.getStateOrRegion());
        view.put("country", profile == null ? null : profile.getCountry());
        view.put("postalCode", profile == null ? null : profile.getPostalCode());
        view.put("baptismStatus", renderBaptismStatus(
                profile == null ? null : profile.getBaptismStatus()));
        view.put("baptismDate",
                profile == null || profile.getBaptismDate() == null
                        ? null : profile.getBaptismDate().toString());
        view.put("baptismPlace", profile == null ? null : profile.getBaptismPlace());
        view.put("communicantStatus", renderCommunicantStatus(
                profile == null ? null : profile.getCommunicantStatus()));
        view.put("communicantDate",
                profile == null || profile.getCommunicantDate() == null
                        ? null : profile.getCommunicantDate().toString());
        view.put("communicantPlace", profile == null ? null : profile.getCommunicantPlace());
        view.put("photoId", profile == null ? null : profile.getPhotoAssetId());
        view.put("idempotencyKey", profile == null ? null : profile.getIdempotencyKey());
        List<String> missing = computeMissing(member, profile);
        view.put("completionState", missing.isEmpty() ? COMPLETE : INCOMPLETE);
        view.put("missingFields", missing);
        return view;
    }

    private Map<String, Object> submitResult(Member member, MemberProfile profile) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("profileId", profile.getId());
        result.put("verificationStatus", MemberVerificationStatus.PENDING_VERIFICATION);
        LocalDateTime submittedAt = profile.getUpdatedAt() != null
                ? profile.getUpdatedAt() : profile.getCreatedAt();
        result.put("submittedAt", submittedAt != null ? submittedAt.toString() : null);
        result.put("memberId", member.getId());
        result.put("churchId", member.getChurch().getId());
        return result;
    }

    private String renderBaptismStatus(MemberProfile.BaptismStatus status) {
        if (status == null) {
            return null;
        }
        return status == MemberProfile.BaptismStatus.BAPTIZED ? "baptized" : "not_baptized";
    }

    private String renderCommunicantStatus(MemberProfile.CommunicantStatus status) {
        if (status == null) {
            return null;
        }
        return status == MemberProfile.CommunicantStatus.COMMUNICANT
                ? "communicant" : "not_communicant";
    }

    private String textOrNull(Object raw) {
        if (raw instanceof String text && !text.isBlank()) {
            return text;
        }
        return null;
    }

    // ---------------------------------------------------------------------------------
    // Parsed field holder
    // ---------------------------------------------------------------------------------

    private static final class ParsedFields {
        final Map<String, String> fieldErrors = new LinkedHashMap<>();
        String displayName;
        boolean displayNamePresent;
        String phone;
        boolean phonePresent;
        String email;
        boolean emailPresent;
        String street;
        boolean streetPresent;
        String city;
        boolean cityPresent;
        String state;
        boolean statePresent;
        String country;
        boolean countryPresent;
        String postalCode;
        boolean postalCodePresent;
        MemberProfile.BaptismStatus baptismStatus;
        boolean baptismStatusPresent;
        LocalDate baptismDate;
        boolean baptismDatePresent;
        String baptismPlace;
        boolean baptismPlacePresent;
        MemberProfile.CommunicantStatus communicantStatus;
        boolean communicantStatusPresent;
        LocalDate communicantDate;
        boolean communicantDatePresent;
        String communicantPlace;
        boolean communicantPlacePresent;
    }

    // ---------------------------------------------------------------------------------
    // Contract exceptions (mapped to the profile-contract error envelope by T044)
    // ---------------------------------------------------------------------------------

    /** No member identity for the verified principal: map to {@code 401 UNAUTHENTICATED}. */
    public static final class UnauthenticatedException extends RuntimeException {
        public UnauthenticatedException() {
            super("Authentication required");
        }
    }

    /**
     * The profile is locked for member edits ({@code pending_verification} or
     * {@code verified}) with no state change: map to {@code 403 STATUS_LOCKED}.
     */
    public static final class ProfileLockedException extends RuntimeException {
        private final String status;

        public ProfileLockedException(String status) {
            super("Profile is " + status + " and cannot be edited");
            this.status = status;
        }

        public String getStatus() {
            return status;
        }
    }

    /** A referenced object sits outside the member church scope: map to
     * {@code 403 CROSS_CHURCH_DENIED}. */
    public static final class CrossChurchException extends RuntimeException {
        public CrossChurchException() {
            super("Request targets a church outside the member scope");
        }
    }

    /**
     * Global uniqueness or idempotency-key conflict: map to {@code 409} with
     * {@code error} {@code PHONE_CONFLICT}/{@code EMAIL_CONFLICT}/
     * {@code IDEMPOTENCY_CONFLICT} and {@code conflictingField} naming
     * {@code phone}, {@code email} or {@code idempotencyKey}. The message
     * always states that the value already exists.
     */
    public static final class ContactConflictException extends RuntimeException {
        private final String code;
        private final String conflictingField;

        public ContactConflictException(String code, String conflictingField, String message) {
            super(message);
            this.code = code;
            this.conflictingField = conflictingField;
        }

        public String getCode() {
            return code;
        }

        public String getConflictingField() {
            return conflictingField;
        }
    }

    /** Missing or invalid fields with no state change: map to
     * {@code 422 VALIDATION_FAILED} with {@code fields} listing each field. */
    public static final class ProfileValidationException extends RuntimeException {
        private final Map<String, String> fields;

        public ProfileValidationException(Map<String, String> fields) {
            super("Profile validation failed");
            this.fields = Map.copyOf(fields);
        }

        public Map<String, String> getFields() {
            return fields;
        }
    }

    // ---------------------------------------------------------------------------------
    // Self-service profile update (028 US1: PATCH /api/v1/members/me/profile)
    // ---------------------------------------------------------------------------------

    private static final java.util.Set<String> SELF_EDITABLE_FIELDS =
            java.util.Set.of("phone", "email", "address");

    private static final java.util.Set<String> ADMIN_CONTROLLED_FIELDS = java.util.Set.of(
            "firstName", "lastName", "middleName", "memberClass", "role", "churchId",
            "church", "status", "tier", "isAdmin", "userId", "userType", "gender",
            "verificationStatus", "suspended", "revoked");

    private static final int MAX_ADDRESS = 500;

    /**
     * Member self-service update of the admin-created base profile (FR-016).
     *
     * <p>Only {@code phone}, {@code email}, and {@code address} are accepted.
     * Every other key is rejected before any write: administered identity
     * fields (name, member class, role, church, status) cannot be mass
     * assigned, and unknown fields are not silently ignored. Phone stays
     * mandatory and is stored in one canonical form. A blank email stores
     * null. Address is optional free text with the 500-character limit.
     *
     * <p>Scope is the principal's own member row from server claims
     * ({@link #requireMember()}); the request carries no member or church
     * identifier. Contact uniqueness reuses the global canonical checks, and
     * the database constraints arbitrate races through the shared conflict
     * attribution.
     *
     * @param body raw JSON-compatible request map
     * @return the updated MemberProfile view for the caller
     */
    public Map<String, Object> updateSelfProfile(Map<String, Object> body) {
        Member member = requireMember();
        Map<String, Object> request = body == null ? Map.of() : body;
        rejectNonEditableFields(request);
        ParsedFields parsed = new ParsedFields();
        String phone = request.containsKey("phone") ? selfPhone(request.get("phone"), parsed) : null;
        boolean emailPresent = request.containsKey("email");
        String email = emailPresent ? selfEmail(request.get("email"), parsed) : null;
        boolean addressPresent = request.containsKey("address");
        String address = addressPresent ? selfAddress(request.get("address"), parsed) : null;
        if (!parsed.fieldErrors.isEmpty()) {
            throw new ProfileValidationException(parsed.fieldErrors);
        }
        checkGlobalUniqueness(member, phone, email);
        try {
            boolean changed = applySelfUpdate(member, phone, emailPresent, email,
                    addressPresent, address);
            if (!changed) {
                // Nothing to persist: no flush, no outbox row, no reindex churn.
                return selfView(member);
            }
            memberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException duplicate) {
            log.warn("Self-update conflict for member {}", member.getId());
            throw attributeConflict(member, duplicate, phone, email);
        }
        enqueueSearchUpsert(member);
        return selfView(member);
    }

    /**
     * Keeps the member search index in step with self-service contact edits.
     * Runs in the caller's transaction, so an enqueue failure rolls the
     * update back instead of leaving the index silently stale. The outbox is
     * a required production collaborator: a changed member without it is a
     * wiring failure, not a reason to return a successful stale-index result.
     */
    private void enqueueSearchUpsert(Member member) {
        if (searchOutboxService == null) {
            throw new IllegalStateException("SearchOutboxService is required: member "
                    + member.getId() + " changed without an index update");
        }
        searchOutboxService.enqueueUpsert(
                com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType.MEMBER,
                member.getId(), System.currentTimeMillis(),
                org.slf4j.MDC.get("correlationId"));
    }

    /** Allow-list gate: administered and unknown keys are field errors, never writes. */
    private void rejectNonEditableFields(Map<String, Object> request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (String field : request.keySet()) {
            if (SELF_EDITABLE_FIELDS.contains(field)) {
                continue;
            }
            errors.put(field, ADMIN_CONTROLLED_FIELDS.contains(field)
                    ? field + " is admin-controlled and cannot be changed"
                    : field + " is not an allowed profile field");
        }
        if (!errors.isEmpty()) {
            throw new ProfileValidationException(errors);
        }
    }

    private String selfPhone(Object raw, ParsedFields parsed) {
        if (raw == null || (raw instanceof String text && text.isBlank())) {
            parsed.fieldErrors.putIfAbsent("phone", "phone is required");
            return null;
        }
        if (!(raw instanceof String text)) {
            parsed.fieldErrors.putIfAbsent("phone", "phone must be a string");
            return null;
        }
        try {
            String canonical = phoneNumberNormalizer.normalize(text);
            if (canonical.length() < 7 || canonical.length() > 50) {
                parsed.fieldErrors.putIfAbsent("phone", "phone must be 7 to 50 digits");
                return null;
            }
            return canonical;
        } catch (IllegalArgumentException malformed) {
            parsed.fieldErrors.putIfAbsent("phone",
                    "phone must contain digits and formatting only");
            return null;
        }
    }

    private String selfEmail(Object raw, ParsedFields parsed) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof String text)) {
            parsed.fieldErrors.putIfAbsent("email", "email must be a string or null");
            return null;
        }
        String canonical = text.trim().toLowerCase(Locale.ROOT);
        if (canonical.isEmpty()) {
            return null;
        }
        if (canonical.length() > MAX_EMAIL || !EMAIL_PATTERN.matcher(canonical).matches()) {
            parsed.fieldErrors.putIfAbsent("email", "email must be a valid email address");
            return null;
        }
        return canonical;
    }

    private String selfAddress(Object raw, ParsedFields parsed) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof String text)) {
            parsed.fieldErrors.putIfAbsent("address", "address must be a string or null");
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_ADDRESS) {
            parsed.fieldErrors.putIfAbsent("address",
                    "address must be at most " + MAX_ADDRESS + " characters");
            return null;
        }
        return trimmed;
    }

    private boolean applySelfUpdate(Member member, String phone, boolean emailPresent, String email,
            boolean addressPresent, String address) {
        boolean changed = false;
        if (phone != null && !phone.equals(member.getTel())) {
            member.setTel(phone);
            changed = true;
        }
        if (emailPresent && !Objects.equals(email, member.getEmailAddress())) {
            member.setEmailAddress(email);
            changed = true;
        }
        if (addressPresent && !Objects.equals(address, member.getAddress())) {
            member.setAddress(address);
            changed = true;
        }
        return changed;
    }

    /**
     * Renders the contract MemberProfile view. Administered fields are
     * read-only outputs: member class is the stored tier, role is the stored
     * user type (or the admin flag), status is the verification state, and the
     * photo id comes from the member's own profile row.
     */
    private Map<String, Object> selfView(Member member) {
        MemberProfile profile = profileRepository.findByMemberId(member.getId()).orElse(null);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", member.getId());
        view.put("firstName", member.getFirstName());
        view.put("lastName", member.getLastName());
        view.put("memberClass", member.getTier() == null ? null : member.getTier().name());
        view.put("role", selfRole(member));
        view.put("churchId", member.getChurch().getId());
        view.put("status", currentStatus(member.getId()));
        view.put("phone", member.getTel());
        view.put("email", member.getEmailAddress());
        view.put("address", member.getAddress());
        view.put("photoId", profile == null ? null : profile.getPhotoAssetId());
        return view;
    }

    private static String selfRole(Member member) {
        String userType = member.getUserType();
        if (userType != null && !userType.isBlank()) {
            return userType.trim().toUpperCase(Locale.ROOT);
        }
        return member.isAdmin() ? "ADMIN" : "MEMBER";
    }

    /**
     * Reads the caller's own profile (FR-016): the read counterpart of
     * {@link #updateSelfProfile}. Scope is the principal's member row from
     * server claims ({@link #requireMember()}); no member or church identifier
     * is accepted from the client, and the view is the same contract
     * MemberProfile shape the update returns (administered fields read-only,
     * no secrets, no raw storage paths).
     *
     * @return the contract MemberProfile view for the caller
     */
    @Transactional(readOnly = true)
    public Map<String, Object> getSelfProfile() {
        Member member = requireMember();
        return selfView(member);
    }
}
