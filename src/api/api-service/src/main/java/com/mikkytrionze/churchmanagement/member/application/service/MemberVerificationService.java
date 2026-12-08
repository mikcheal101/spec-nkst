package com.mikkytrionze.churchmanagement.member.application.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * T052 (019-member-mobile-onboarding): the four-value member verification state machine.
 *
 * <p>Owns the admin-only transition table from {@code data-model.md} (FR-311 through FR-317):
 *
 * <ul>
 *   <li>Approve: {@code pending_verification} to {@code verified} (admin only, FR-312).</li>
 *   <li>Reject: {@code pending_verification} to {@code rejected} with at least one reason
 *       (admin only, FR-313, FR-314).</li>
 *   <li>Resubmit: {@code rejected} to {@code pending_verification} by the member with a complete
 *       and valid corrected profile (FR-311).</li>
 *   <li>Every other move is rejected with the current status unchanged and zero side effects
 *       (FR-316, FR-317).</li>
 *   <li>Each successful change writes exactly one audit row; failed or gated attempts write none
 *       (FR-315 plus the GateIT zero-side-effect pins).</li>
 * </ul>
 *
 * <p>Assumption (recorded per the T052 task): a status change and its audit event commit in the
 * same local transaction. A crash between the commit and the response can therefore lose the
 * knowledge that the audit row was written (the client retries; idempotency keys make the retry
 * safe), and a crash inside the commit window can lose both rows together. Crash-window audit
 * survival is accepted for 019: there is no outbox. Revisit with an outbox task if audit rows
 * must survive a process crash.
 *
 * <p>Idempotency: {@code approve}/{@code reject} accept an optional key and {@code resubmit}
 * requires one. A repeat carrying a key that already recorded a {@code STATUS_CHANGE} success for
 * the same subject member and the same target status returns the stored result instead of
 * performing a second transition, so the controller serialises a byte-identical body and exactly
 * one audit event exists per change. Repeats without a key on an already-moved member return
 * {@code INVALID_TRANSITION}, never a second approval.
 *
 * <p>Controller mapping (for the T053/T054 workers; this service throws, controllers translate):
 *
 * <ul>
 *   <li>{@link VerificationAdminOnlyException} to {@code 403 ADMIN_ONLY}.</li>
 *   <li>{@link VerificationCrossChurchException} to {@code 403 CROSS_CHURCH_DENIED}.</li>
 *   <li>{@link VerificationValidationException} to {@code 422 VALIDATION_FAILED} with
 *       {@code fields}.</li>
 *   <li>{@link VerificationTransitionException} to {@code 422 INVALID_TRANSITION} with
 *       {@code currentStatus}/{@code requestedStatus}; the stored status is unchanged.</li>
 *   <li>{@link VerificationGatedException} to {@code 403 STATUS_GATED} with
 *       {@code currentStatus}/{@code requestedStatus}; the stored status is unchanged.</li>
 *   <li>{@link VerificationSubjectNotFoundException} to {@code 422 VALIDATION_FAILED}: the
 *       verification contract defines no {@code 404}, so an unknown member identifier is treated
 *       as a malformed identifier.</li>
 *   <li>{@link MemberProfileService.ProfileValidationException},
 *       {@link MemberProfileService.ContactConflictException},
 *       {@link MemberProfileService.CrossChurchException} and
 *       {@link MemberProfileService.UnauthenticatedException} from resubmit profile validation
 *       propagate untouched for the profile-contract envelope mapping.</li>
 * </ul>
 *
 * <p>Scope rule enforced here: the requested {@code churchId} must equal the target member's own
 * church; anything else is {@code CROSS_CHURCH_DENIED} without disclosing other-church data.
 * Finer admin-hierarchy scoping (sub-church administration) belongs to the controller layer.
 *
 * <p>Replay fidelity rule for controllers: serialise the returned {@link Map} as-is with Jackson
 * (insertion order is fixed). Do not reformat timestamps; replay results are rebuilt from the
 * stored audit row so the body is byte-identical to the first application.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class MemberVerificationService {

    private static final String STATUS_CHANGE = "STATUS_CHANGE";
    private static final String OUTCOME_SUCCESS = "SUCCESS";

    private static final String REPLAY_APPROVE_TARGET = MemberVerificationStatus.VERIFIED;
    private static final String REPLAY_REJECT_TARGET = MemberVerificationStatus.REJECTED;
    private static final String REPLAY_RESUBMIT_TARGET = MemberVerificationStatus.PENDING_VERIFICATION;

    private static final Set<String> ADMIN_AUTHORITIES = Set.of(
            "ROLE_ADMIN", "ROLE_SUPER_ADMIN", "SUPER_ADMIN", "ROLE_CHURCH_ADMIN", "CHURCH_ADMIN");

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final MemberRepository memberRepository;
    private final MemberVerificationStatusRepository verificationStatusRepository;
    private final MemberProfileService memberProfileService;
    private final SecurityUtils securityUtils;
    private final JdbcTemplate jdbcTemplate;

    // ---------------------------------------------------------------------------------
    // V3 — Admin approve: pending_verification to verified
    // ---------------------------------------------------------------------------------

    /**
     * Approves a pending member. The caller must hold an admin authority and the requested church
     * must equal the member church.
     *
     * @param memberId target member identifier (required)
     * @param churchId target church identifier; must equal the member church (required)
     * @param note optional approval note, stored on the audit row only
     * @param idempotencyKey optional client key; repeats return the stored result
     * @return deterministic result with {@code memberId}, {@code churchId},
     *     {@code priorStatus} ({@code pending_verification}), {@code newStatus}
     *     ({@code verified}), {@code actor}, {@code effectiveTime}, and {@code note} when present
     */
    public Map<String, Object> approve(
            Long memberId, Long churchId, String note, String idempotencyKey) {
        requireIdentifiers(memberId, churchId);
        requireAdmin();
        Member member = requireMember(memberId);
        requireSameChurch(member, churchId);
        requireCallerScope(churchId);

        // T175 (019-member-mobile-onboarding, Phase 15 Odin H3): the status
        // gate runs before the replay lookup. A stored replay is returned only
        // when the current status still matches its target; a stale replay
        // (same key, status since moved) falls through to the transition check
        // below. The 201-plus-first-result shape is unchanged (T072 hold).
        String current = currentStatusOf(memberId);
        Map<String, Object> replay =
                findReplay(memberId, REPLAY_APPROVE_TARGET, idempotencyKey);
        if (replay != null && REPLAY_APPROVE_TARGET.equals(current)) {
            return replay;
        }
        if (!MemberVerificationStatus.PENDING_VERIFICATION.equals(current)) {
            throw new VerificationTransitionException(current, REPLAY_APPROVE_TARGET);
        }

        LocalDateTime now = effectiveNow();
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        final long auditId;
        try {
            auditId = insertAuditGuarded(actorId, memberId, churchId, current,
                    REPLAY_APPROVE_TARGET, envelope(List.of(), List.of(), note, null),
                    idempotencyKey, now);
        } catch (AuditDuplicateReplayException raced) {
            return raced.getReplay();
        }
        upsertStatus(memberId, REPLAY_APPROVE_TARGET, actorId, List.of(), List.of(), auditId, now);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", memberId);
        result.put("churchId", churchId);
        result.put("priorStatus", current);
        result.put("newStatus", REPLAY_APPROVE_TARGET);
        result.put("actor", actorId);
        result.put("effectiveTime", now.toString());
        if (note != null && !note.isBlank()) {
            result.put("note", note);
        }
        return result;
    }

    // ---------------------------------------------------------------------------------
    // V4 — Admin reject: pending_verification to rejected with at least one reason
    // ---------------------------------------------------------------------------------

    /**
     * Rejects a pending member. At least one reason is required; a reasonless rejection fails
     * validation with the status kept at {@code pending_verification}.
     *
     * <p>T121 (019-member-mobile-onboarding, SC-005) reading: rejection {@code reasons} are
     * mandatory and non-empty (validated above), while {@code correctionSteps} are optional
     * and may be empty. This follows the verification contract section 6.2, where
     * {@code correctionSteps} is marked not-required ("Recommended with every rejection"),
     * over the data-model table note suggesting requiredness: refusing an otherwise valid
     * admin rejection for want of guidance text would trade a real state-machine denial for
     * prose. An empty (or null) input is normalised to an empty list, stored as {@code []},
     * and echoed as {@code []}; the rejected status view therefore always carries at least
     * one reason plus the resubmit affordance, with steps rendered whenever the admin
     * provided them.
     *
     * @param memberId target member identifier (required)
     * @param churchId target church identifier; must equal the member church (required)
     * @param reasons rejection reasons, at least one non-blank item (required)
     * @param correctionSteps guidance for the member; empty when the admin provides none
     * @param idempotencyKey optional client key; repeats return the stored result
     * @return deterministic result with {@code memberId}, {@code churchId},
     *     {@code priorStatus} ({@code pending_verification}), {@code newStatus}
     *     ({@code rejected}), {@code reasons}, {@code correctionSteps}, {@code actor}, and
     *     {@code effectiveTime}
     */
    public Map<String, Object> reject(Long memberId, Long churchId, List<String> reasons,
            List<String> correctionSteps, String idempotencyKey) {
        requireIdentifiers(memberId, churchId);
        requireAdmin();
        Member member = requireMember(memberId);
        requireSameChurch(member, churchId);
        requireCallerScope(churchId);

        // T175 (Phase 15 Odin H3): status gate before replay; stale replays
        // fall through to the transition check (201 shape unchanged, T072 hold).
        String current = currentStatusOf(memberId);
        Map<String, Object> replay =
                findReplay(memberId, REPLAY_REJECT_TARGET, idempotencyKey);
        if (replay != null && REPLAY_REJECT_TARGET.equals(current)) {
            return replay;
        }
        if (!MemberVerificationStatus.PENDING_VERIFICATION.equals(current)) {
            throw new VerificationTransitionException(current, REPLAY_REJECT_TARGET);
        }
        List<String> cleanReasons = cleanTextList(reasons);
        if (cleanReasons.isEmpty()) {
            throw new VerificationValidationException(
                    Map.of("reasons", "at least one rejection reason is required"));
        }
        List<String> cleanSteps = cleanTextList(correctionSteps);

        LocalDateTime now = effectiveNow();
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        final long auditId;
        try {
            auditId = insertAuditGuarded(actorId, memberId, churchId, current,
                    REPLAY_REJECT_TARGET, envelope(cleanReasons, cleanSteps, null, null),
                    idempotencyKey, now);
        } catch (AuditDuplicateReplayException raced) {
            return raced.getReplay();
        }
        upsertStatus(memberId, REPLAY_REJECT_TARGET, actorId, cleanReasons, cleanSteps, auditId, now);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", memberId);
        result.put("churchId", churchId);
        result.put("priorStatus", current);
        result.put("newStatus", REPLAY_REJECT_TARGET);
        result.put("reasons", cleanReasons);
        result.put("correctionSteps", cleanSteps);
        result.put("actor", actorId);
        result.put("effectiveTime", now.toString());
        return result;
    }

    // ---------------------------------------------------------------------------------
    // V5 — Member resubmit: rejected to pending_verification
    // ---------------------------------------------------------------------------------

    /**
     * Resubmits a rejected member with a complete and valid corrected profile.
     * Profile rules are exactly the P4 submit rules (T122: one status write —
     * the submit owns it): the flattened profile is validated and persisted by
     * {@link MemberProfileService#submitProfile(Map)}, whose validation and conflict exceptions
     * propagate unchanged. Only a member whose current status is {@code rejected} may resubmit;
     * any other status is gated with no state change.
     *
     * @param subjectMemberId resubmitting member identifier (required; the controller resolves
     *     this from the verified principal, never from client input)
     * @param profileData full corrected profile fields (same rules as profile submit)
     * @param photoId passport-photo reference; overrides any {@code photoId} inside
     *     {@code profileData} when non-null
     * @param idempotencyKey required client key; a double-tap creates one pending request
     * @return deterministic result with {@code memberId}, {@code churchId},
     *     {@code priorStatus} ({@code rejected}), {@code newStatus}
     *     ({@code pending_verification}), {@code submitTime}, and {@code profileId}
     */
    public Map<String, Object> resubmit(Long subjectMemberId, Map<String, Object> profileData,
            Object photoId, String idempotencyKey) {
        if (subjectMemberId == null) {
            throw new VerificationValidationException(Map.of("memberId", "memberId is required"));
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new VerificationValidationException(
                    Map.of("idempotencyKey", "idempotencyKey is required"));
        }

        Map<String, Object> replay =
                findReplay(subjectMemberId, REPLAY_RESUBMIT_TARGET, idempotencyKey);
        // T175 (Phase 15 Odin H3): status gate before replay (T122 single-write
        // path included). A same-key V5 retry is a replay only while the
        // member is still pending from that resubmit.
        String current = currentStatusOf(subjectMemberId);
        if (replay != null && REPLAY_RESUBMIT_TARGET.equals(current)) {
            return replay;
        }
        if (!MemberVerificationStatus.REJECTED.equals(current)) {
            throw new VerificationGatedException(current, REPLAY_RESUBMIT_TARGET);
        }

        Map<String, Object> flat = new LinkedHashMap<>();
        if (profileData != null) {
            flat.putAll(profileData);
        }
        if (photoId != null) {
            flat.put("photoId", photoId);
        }
        flat.put("idempotencyKey", idempotencyKey);

        // Authoritative profile validation and persistence (FR-112, FR-115, FR-117, FR-118).
        // Throws the MemberProfileService exceptions on invalid or conflicting input, with no
        // verification state change and no audit row.
        Map<String, Object> submitResult = memberProfileService.submitProfile(flat);

        // T122 (FR-311): submitProfile already moved the status row to
        // pending_verification above — that is the single status write for this
        // resubmit. This path must not write the status row a second time (the
        // old code called upsertStatus again with a newer timestamp, so the
        // row and the audit row could disagree and two writers raced the same
        // row). The audit row reuses the status row's effective time so a
        // replay rebuilt from the audit stays byte-identical, and only the
        // audit_reference link is written back.
        Member member = requireMember(subjectMemberId);
        Long churchId = member.getChurch().getId();
        LocalDateTime effectiveAt = currentRowOf(subjectMemberId)
                .map(MemberVerificationStatus::getEffectiveAt)
                .orElseGet(MemberVerificationService::effectiveNow);
        Long actorId = securityUtils.getCurrentUserIdOrNull();
        Object profileId = submitResult.get("profileId");
        // T176 (Phase 15 Odin H4): a concurrent resubmit may win the audit
        // unique key between the replay check above and this insert; the loser
        // returns the stored replay instead of leaking a 409/500.
        final long auditId;
        try {
            auditId = insertAuditGuarded(actorId, subjectMemberId, churchId, current,
                    REPLAY_RESUBMIT_TARGET, envelope(List.of(), List.of(), null, profileId),
                    idempotencyKey, effectiveAt);
        } catch (AuditDuplicateReplayException raced) {
            return raced.getReplay();
        }
        linkStatusAudit(subjectMemberId, auditId);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", subjectMemberId);
        result.put("churchId", churchId);
        result.put("priorStatus", current);
        result.put("newStatus", REPLAY_RESUBMIT_TARGET);
        result.put("submitTime", effectiveAt.toString());
        result.put("profileId", profileId);
        return result;
    }

    // ---------------------------------------------------------------------------------
    // Reads (for the T053/T054 controllers)
    // ---------------------------------------------------------------------------------

    /**
     * Returns the current verification status. A member with no status row is
     * {@code onboarding_incomplete} (bootstrap state before any submit).
     *
     * @param memberId owner member identifier
     * @return one of the four status values; never null
     */
    @Transactional(readOnly = true)
    public String currentStatusOf(Long memberId) {
        if (memberId == null) {
            return MemberVerificationStatus.ONBOARDING_INCOMPLETE;
        }
        return verificationStatusRepository.findById(memberId)
                .map(MemberVerificationStatus::getStatus)
                .filter(MemberVerificationService::isKnownStatus)
                .orElse(MemberVerificationStatus.ONBOARDING_INCOMPLETE);
    }

    /**
     * Returns the raw status row when present (empty for the bootstrap
     * {@code onboarding_incomplete} state, which has no row yet).
     *
     * @param memberId owner member identifier
     * @return the stored row, or empty when the member has no row
     */
    @Transactional(readOnly = true)
    public Optional<MemberVerificationStatus> currentRowOf(Long memberId) {
        if (memberId == null) {
            return Optional.empty();
        }
        return verificationStatusRepository.findById(memberId);
    }

    /**
     * Builds the V1 status view: {@code memberId}, {@code churchId}, {@code status},
     * {@code effectiveTime} (null before the first change), {@code reasons}, and
     * {@code correctionSteps}. Action flags ({@code resubmitAction}/{@code startAction}) are
     * controller concerns.
     *
     * @param memberId owner member identifier (required)
     * @return deterministic status view map
     */
    @Transactional(readOnly = true)
    public Map<String, Object> statusViewOf(Long memberId) {
        Member member = requireMember(memberId);
        Optional<MemberVerificationStatus> row = verificationStatusRepository.findById(memberId);
        String status = row.map(MemberVerificationStatus::getStatus)
                .filter(MemberVerificationService::isKnownStatus)
                .orElse(MemberVerificationStatus.ONBOARDING_INCOMPLETE);

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("memberId", memberId);
        view.put("churchId", member.getChurch().getId());
        view.put("status", status);
        view.put("effectiveTime",
                row.map(MemberVerificationStatus::getEffectiveAt)
                        .map(LocalDateTime::toString)
                        .orElse(null));
        view.put("reasons", row.map(r -> parseJsonStringList(r.getRejectionReasons()))
                .orElseGet(List::of));
        view.put("correctionSteps", row.map(r -> parseJsonStringList(r.getCorrectionSteps()))
                .orElseGet(List::of));
        return view;
    }

    // ---------------------------------------------------------------------------------
    // Guards and identity
    // ---------------------------------------------------------------------------------

    private void requireIdentifiers(Long memberId, Long churchId) {
        if (memberId == null || churchId == null) {
            Map<String, String> fields = new LinkedHashMap<>();
            if (memberId == null) {
                fields.put("memberId", "memberId is required");
            }
            if (churchId == null) {
                fields.put("churchId", "churchId is required");
            }
            throw new VerificationValidationException(fields);
        }
    }

    /**
     * T182 (019-member-mobile-onboarding, Phase 15 Odin M5): authentication is
     * checked before the admin check. Anonymous callers (no authentication, or
     * an anonymous token admitted by the permitAll verification surface) fail
     * with {@code 401 UNAUTHENTICATED}; authenticated non-admins keep
     * {@code 403 ADMIN_ONLY}. No state change in either case.
     */
    private void requireAdmin() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean admin = authentication != null && authentication.getAuthorities().stream()
                .map(granted -> granted.getAuthority())
                .filter(authority -> authority != null)
                .map(authority -> authority.toUpperCase(java.util.Locale.ROOT))
                .anyMatch(ADMIN_AUTHORITIES::contains);
        if (admin) {
            return;
        }
        if (authentication == null
                || authentication.getAuthorities().stream()
                        .map(granted -> granted.getAuthority())
                        .filter(authority -> authority != null)
                        .map(authority -> authority.toUpperCase(java.util.Locale.ROOT))
                        .anyMatch(authority -> authority.contains("ANONYMOUS"))) {
            throw new MemberProfileService.UnauthenticatedException();
        }
        throw new VerificationAdminOnlyException();
    }

    private Member requireMember(Long memberId) {
        return memberRepository.findById(memberId)
                .orElseThrow(() -> new VerificationSubjectNotFoundException(memberId));
    }

    private void requireSameChurch(Member member, Long churchId) {
        Long memberChurchId = member.getChurch() == null ? null : member.getChurch().getId();
        if (!churchId.equals(memberChurchId)) {
            throw new VerificationCrossChurchException();
        }
    }

    /**
     * T172 (019-member-mobile-onboarding, Phase 15 Odin C1): the caller must be
     * scoped to the target church in addition to the target belonging to it.
     * A global service admin without a member row (the existing contract
     * fixtures authenticate this way) stays allowed; a church-scoped admin
     * acting on another church is denied with {@code CROSS_CHURCH_DENIED} and
     * no status or audit change.
     */
    private void requireCallerScope(Long churchId) {
        Member caller = securityUtils.getCurrentMemberOrNull();
        if (caller != null && !securityUtils.hasChurchScope(churchId, true)) {
            throw new VerificationCrossChurchException();
        }
    }

    private static boolean isKnownStatus(String status) {
        return MemberVerificationStatus.ONBOARDING_INCOMPLETE.equals(status)
                || MemberVerificationStatus.PENDING_VERIFICATION.equals(status)
                || MemberVerificationStatus.VERIFIED.equals(status)
                || MemberVerificationStatus.REJECTED.equals(status);
    }

    // ---------------------------------------------------------------------------------
    // Persistence: status row plus exactly one audit row per successful change
    // ---------------------------------------------------------------------------------

    private void upsertStatus(Long memberId, String status, Long actorId, List<String> reasons,
            List<String> steps, long auditId, LocalDateTime effectiveAt) {
        MemberVerificationStatus row = verificationStatusRepository.findById(memberId)
                .orElseGet(() -> MemberVerificationStatus.builder()
                        .memberId(memberId)
                        .build());
        row.setStatus(status);
        row.setEffectiveAt(effectiveAt);
        row.setActorId(actorId);
        row.setRejectionReasons(toJsonArray(reasons));
        row.setCorrectionSteps(toJsonArray(steps));
        row.setAuditReference(auditId);
        verificationStatusRepository.saveAndFlush(row);
    }

    /**
     * T122 (FR-311): links the resubmit audit row to the already-moved status row
     * without rewriting the status itself. Only the {@code audit_reference}
     * column changes; status, effective time, actor, reasons and steps stay
     * exactly as the single status write left them.
     */
    private void linkStatusAudit(Long memberId, long auditId) {
        MemberVerificationStatus row = verificationStatusRepository.findById(memberId)
                .orElseThrow(() -> new IllegalStateException(
                        "Verification status row missing for member " + memberId));
        row.setAuditReference(auditId);
        verificationStatusRepository.saveAndFlush(row);
    }

    /**
     * T176 (019-member-mobile-onboarding, Phase 15 Odin H4): audit insert with
     * violation-to-replay mapping. The {@code uq_member_audit_idem_replay}
     * unique key arbitrates concurrent first-writes for one idempotency key;
     * when this transaction loses, the stored replay is re-read and carried in
     * {@link AuditDuplicateReplayException} so the caller returns the identical
     * body instead of leaking a 409/500. A duplicate with no stored replay is
     * rethrown unchanged.
     */
    private long insertAuditGuarded(Long actorId, Long subjectMemberId, Long churchId,
            String priorStatus, String newStatus, String reasonText, String idempotencyKey,
            LocalDateTime eventAt) {
        try {
            return insertAudit(actorId, subjectMemberId, churchId, priorStatus, newStatus,
                    reasonText, idempotencyKey, eventAt);
        } catch (DataIntegrityViolationException duplicate) {
            Map<String, Object> raced = findReplay(subjectMemberId, newStatus, idempotencyKey);
            if (raced != null) {
                throw new AuditDuplicateReplayException(raced);
            }
            throw duplicate;
        }
    }

    private long insertAudit(Long actorId, Long subjectMemberId, Long churchId, String priorStatus,
            String newStatus, String reasonText, String idempotencyKey, LocalDateTime eventAt) {
        KeyHolder keys = new GeneratedKeyHolder();
        String key = (idempotencyKey == null || idempotencyKey.isBlank()) ? null : idempotencyKey;
        jdbcTemplate.update(connection -> auditStatement(connection, actorId, subjectMemberId,
                churchId, priorStatus, newStatus, reasonText, key, eventAt), keys);
        Number generated = keys.getKey();
        if (generated == null) {
            throw new IllegalStateException("Audit insert did not generate an event id");
        }
        return generated.longValue();
    }

    private PreparedStatement auditStatement(Connection connection, Long actorId,
            Long subjectMemberId, Long churchId, String priorStatus, String newStatus,
            String reasonText, String idempotencyKey, LocalDateTime eventAt)
            throws java.sql.SQLException {
        PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO member_audit_events (event_type, actor_id, subject_member_id,"
                        + " church_id, prior_status, new_status, outcome, reason_text,"
                        + " idempotency_key, event_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS);
        statement.setString(1, STATUS_CHANGE);
        setNullableLong(statement, 2, actorId);
        statement.setLong(3, subjectMemberId);
        setNullableLong(statement, 4, churchId);
        statement.setString(5, priorStatus);
        statement.setString(6, newStatus);
        statement.setString(7, OUTCOME_SUCCESS);
        statement.setString(8, reasonText);
        statement.setString(9, idempotencyKey);
        statement.setTimestamp(10, Timestamp.valueOf(eventAt));
        return statement;
    }

    private static void setNullableLong(PreparedStatement statement, int index, Long value)
            throws java.sql.SQLException {
        if (value == null) {
            statement.setNull(index, java.sql.Types.BIGINT);
        } else {
            statement.setLong(index, value);
        }
    }

    /**
     * Finds the stored result of an earlier successful change for the same subject, target status,
     * and idempotency key. Returns null when there is no replay (blank key or no stored row).
     */
    private Map<String, Object> findReplay(Long subjectMemberId, String targetStatus,
            String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return null;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT actor_id, subject_member_id, church_id, prior_status, new_status,"
                        + " reason_text, event_at FROM member_audit_events"
                        + " WHERE subject_member_id = ? AND event_type = ? AND outcome = ?"
                        + " AND new_status = ? AND idempotency_key = ? ORDER BY id DESC LIMIT 1",
                subjectMemberId, STATUS_CHANGE, OUTCOME_SUCCESS, targetStatus, idempotencyKey);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> stored = rows.get(0);
        Long subject = toLong(stored.get("subject_member_id"));
        Long churchId = toLong(stored.get("church_id"));
        Long actorId = toLong(stored.get("actor_id"));
        String prior = (String) stored.get("prior_status");
        String next = (String) stored.get("new_status");
        String at = toTimestampString(stored.get("event_at"));
        Map<String, String> detail = parseEnvelope((String) stored.get("reason_text"));
        List<String> reasons = parseJsonStringList(detail.get("reasons"));
        List<String> steps = parseJsonStringList(detail.get("correctionSteps"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("memberId", subject);
        result.put("churchId", churchId);
        result.put("priorStatus", prior);
        result.put("newStatus", next);
        if (REPLAY_REJECT_TARGET.equals(next)) {
            result.put("reasons", reasons);
            result.put("correctionSteps", steps);
            result.put("actor", actorId);
            result.put("effectiveTime", at);
        } else if (REPLAY_RESUBMIT_TARGET.equals(next)) {
            result.put("submitTime", at);
            result.put("profileId", parseProfileId(detail.get("profileId")));
        } else {
            result.put("actor", actorId);
            result.put("effectiveTime", at);
            String note = detail.get("note");
            if (note != null && !note.isBlank()) {
                result.put("note", note);
            }
        }
        return result;
    }

    // ---------------------------------------------------------------------------------
    // JSON and time helpers
    // ---------------------------------------------------------------------------------

    /**
     * Truncates to whole seconds before persisting so a database round-trip (MySQL
     * {@code DATETIME}, H2 {@code TIMESTAMP}) formats back to the identical string and idempotent
     * replays stay byte-identical.
     */
    private static LocalDateTime effectiveNow() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }

    private static String toJsonArray(List<String> items) {
        try {
            return OBJECT_MAPPER.writeValueAsString(items == null ? List.of() : items);
        } catch (JsonProcessingException failed) {
            throw new IllegalStateException("Unable to serialise verification text list", failed);
        }
    }

    private static List<String> parseJsonStringList(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> parsed = OBJECT_MAPPER.readValue(json, new TypeReference<List<String>>() {
            });
            List<String> cleaned = new ArrayList<>();
            if (parsed != null) {
                for (String item : parsed) {
                    if (item != null && !item.isBlank()) {
                        cleaned.add(item);
                    }
                }
            }
            return List.copyOf(cleaned);
        } catch (JsonProcessingException | IllegalArgumentException notJson) {
            // Legacy plain-text cell: treat the whole value as one entry rather than failing.
            return List.of(json);
        }
    }

    private static String envelope(List<String> reasons, List<String> steps, String note,
            Object profileId) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("reasons", reasons == null ? List.of() : reasons);
        detail.put("correctionSteps", steps == null ? List.of() : steps);
        if (note != null && !note.isBlank()) {
            detail.put("note", note);
        }
        if (profileId != null) {
            detail.put("profileId", profileId);
        }
        try {
            return OBJECT_MAPPER.writeValueAsString(detail);
        } catch (JsonProcessingException failed) {
            throw new IllegalStateException("Unable to serialise verification audit detail",
                    failed);
        }
    }

    private static Map<String, String> parseEnvelope(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed =
                    OBJECT_MAPPER.readValue(json, new TypeReference<Map<String, Object>>() {
                    });
            Map<String, String> flattened = new LinkedHashMap<>();
            if (parsed != null) {
                for (Map.Entry<String, Object> entry : parsed.entrySet()) {
                    Object value = entry.getValue();
                    if (value instanceof List<?> list) {
                        flattened.put(entry.getKey(), toJsonArray(
                                list.stream().map(String::valueOf).toList()));
                    } else if (value != null) {
                        flattened.put(entry.getKey(), String.valueOf(value));
                    }
                }
            }
            return flattened;
        } catch (JsonProcessingException | IllegalArgumentException notJson) {
            return Map.of("note", json);
        }
    }

    private static List<String> cleanTextList(List<String> items) {
        if (items == null) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>();
        for (String item : items) {
            if (item != null && !item.isBlank()) {
                cleaned.add(item.trim());
            }
        }
        return List.copyOf(cleaned);
    }

    private static Long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    private static Object parseProfileId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException notNumeric) {
            return value;
        }
    }

    private static String toTimestampString(Object value) {
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime().toString();
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime.toString();
        }
        return value == null ? null : String.valueOf(value);
    }

    // ---------------------------------------------------------------------------------
    // Contract exceptions (mapped to the verification-contract error envelope by T054)
    // ---------------------------------------------------------------------------------

    /** Caller lacks admin authority: map to {@code 403 ADMIN_ONLY} with no state change. */
    public static final class VerificationAdminOnlyException extends RuntimeException {
        public VerificationAdminOnlyException() {
            super("Admin authority is required for this verification transition");
        }
    }

    /**
     * T176 (019-member-mobile-onboarding, Phase 15 Odin H4): a concurrent
     * first-write won the audit idempotency unique key. Carries the re-read
     * stored replay so the loser returns the identical body instead of
     * leaking a 409/500. Never escapes the service (caught at each call site).
     */
    public static final class AuditDuplicateReplayException extends RuntimeException {
        private final Map<String, Object> replay;

        public AuditDuplicateReplayException(Map<String, Object> replay) {
            super("Audit idempotency race resolved to stored replay");
            this.replay = replay;
        }

        public Map<String, Object> getReplay() {
            return replay;
        }
    }

    /** Target church differs from the member church: map to {@code 403 CROSS_CHURCH_DENIED}. */
    public static final class VerificationCrossChurchException extends RuntimeException {
        public VerificationCrossChurchException() {
            super("Request targets a church outside the member scope");
        }
    }

    /**
     * Missing or invalid input (identifiers, empty rejection reasons, missing resubmit key):
     * map to {@code 422 VALIDATION_FAILED} with {@code fields}. The stored status is unchanged.
     */
    public static final class VerificationValidationException extends RuntimeException {
        private final Map<String, String> fields;

        public VerificationValidationException(Map<String, String> fields) {
            super("Verification input validation failed");
            this.fields = Map.copyOf(fields);
        }

        public Map<String, String> getFields() {
            return fields;
        }
    }

    /**
     * Requested move is not in the transition table: map to {@code 422 INVALID_TRANSITION} with
     * {@code currentStatus} and {@code requestedStatus}. The stored status is unchanged and no
     * audit row is written.
     */
    public static final class VerificationTransitionException extends RuntimeException {
        private final String currentStatus;
        private final String requestedStatus;

        public VerificationTransitionException(String currentStatus, String requestedStatus) {
            super("Invalid verification transition from " + currentStatus + " to "
                    + requestedStatus);
            this.currentStatus = currentStatus;
            this.requestedStatus = requestedStatus;
        }

        public String getCurrentStatus() {
            return currentStatus;
        }

        public String getRequestedStatus() {
            return requestedStatus;
        }
    }

    /**
     * Current status does not permit the member action (resubmit while not {@code rejected}):
     * map to {@code 403 STATUS_GATED} with {@code currentStatus} and {@code requestedStatus}.
     * The stored status is unchanged and no audit row is written.
     */
    public static final class VerificationGatedException extends RuntimeException {
        private final String currentStatus;
        private final String requestedStatus;

        public VerificationGatedException(String currentStatus, String requestedStatus) {
            super("Current verification status " + currentStatus
                    + " does not permit this action");
            this.currentStatus = currentStatus;
            this.requestedStatus = requestedStatus;
        }

        public String getCurrentStatus() {
            return currentStatus;
        }

        public String getRequestedStatus() {
            return requestedStatus;
        }
    }

    /**
     * Target member row does not exist: map to {@code 422 VALIDATION_FAILED} (the verification
     * contract defines no {@code 404}; an unknown member identifier is treated as a malformed
     * identifier). No state change occurs.
     */
    public static final class VerificationSubjectNotFoundException extends RuntimeException {
        private final Long memberId;

        public VerificationSubjectNotFoundException(Long memberId) {
            super("Member " + memberId + " does not exist");
            this.memberId = memberId;
        }

        public Long getMemberId() {
            return memberId;
        }
    }
}
