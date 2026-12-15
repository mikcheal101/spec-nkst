package com.mikkytrionze.churchmanagement.member.api;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Audit logging for verification queue and revoke reads.
 *
 * <p>Queue views append one best-effort ledger row carrying the actor roles,
 * church scope, filter context, and correlation identifier as first-class
 * columns (plus the legacy reason_text JSON envelope during transition);
 * a denied or degraded write only logs and never fails the read.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberVerificationQueueAuditSupport {

    /**
     * ASD-STE100 F4: storage width of {@code member_audit_events.actor_roles}
     * (VARCHAR(2048) after v2/024; VARCHAR(512) before). The joined roles
     * string is hard-capped to this width before insert so an oversized
     * authority set can never fail (or silently drop) the audit row; the cap
     * is deterministic (prefix kept) and documented here and in 024.
     */
    static final int ACTOR_ROLES_MAX = 2048;

    private final SecurityUtils securityUtils;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    public void emitSingleAudit(Long churchId, Long submissionId,
            HttpServletRequest request) {
        Long actor = securityUtils.getCurrentUserIdOrNull();
        List<String> roles = currentRoles();
        String correlation = correlationOf(request);
        log.info("verification.queue_view actor={} roles={} church={} submission={}"
                + " correlationId={}",
                actor, roles, churchId, submissionId, correlation);
    }

    public void emitRevokeAudit(Long churchId, Long memberId, Long actor,
            Integer version, HttpServletRequest request) {
        List<String> roles = currentRoles();
        String correlation = correlationOf(request);
        log.info("verification.revoke actor={} roles={} church={} submission={}"
                + " version={} correlationId={}",
                actor, roles, churchId, memberId, version, correlation);
    }

    public void emitQueueAudit(Long churchId, String state, String from, String to,
            int page, int size, long total, HttpServletRequest request) {
        Long actor = securityUtils.getCurrentUserIdOrNull();
        List<String> roles = currentRoles();
        String correlation = correlationOf(request);
        log.info("verification.queue_view actor={} roles={} church={} state={} from={}"
                + " to={} page={} size={} total={} correlationId={}",
                actor, roles, churchId, state, from, to, page, size, total, correlation);
        persistQueueAudit(churchId, state, from, to, page, size, total, actor,
                roles, correlation);
    }

    private void persistQueueAudit(Long churchId, String state, String from,
            String to, int page, int size, long total, Long actor,
            List<String> roles, String correlation) {
        if (jdbcTemplate == null) {
            return;
        }
        try {
            Long subject = actorMemberSubject();
            if (subject == null) {
                subject = queueAuditSubject(churchId);
            }
            if (subject == null) {
                return;
            }
            String detail = queueAuditDetail(roles, churchId, state, from, to,
                    page, size, correlation);
            insertQueueAudit(actor, subject, churchId, roles,
                    queueFilterContext(state, from, to, page, size, total),
                    correlation, detail);
        } catch (RuntimeException persistFailed) {
            log.warn("verification.queue_view audit persist failed church={}"
                    + " correlationId={}", churchId, correlation, persistFailed);
        }
    }

    private void insertQueueAudit(Long actor, Long subject, Long churchId,
            List<String> roles, String filterContext, String correlation,
            String detail) {
        jdbcTemplate.update("INSERT INTO member_audit_events (event_type,"
                + " actor_id, subject_member_id, church_id, prior_status,"
                + " new_status, outcome, reason_text, idempotency_key,"
                + " event_at, actor_roles, scope, filter_context,"
                + " correlation_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?,"
                + " ?, ?, ?, ?)",
                "queue_view", actor, subject, churchId, null, null,
                "SUCCESS", detail, null,
                Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC)),
                capActorRoles(roles), "church:" + churchId,
                filterContext, correlation);
    }

    private static String capActorRoles(List<String> roles) {
        String joined = String.join(",", roles);
        if (joined.length() <= ACTOR_ROLES_MAX) {
            return joined;
        }
        return joined.substring(0, ACTOR_ROLES_MAX);
    }

    private static String queueFilterContext(String state, String from,
            String to, int page, int size, long total) {
        return "state=" + state + ";from=" + from + ";to=" + to
                + ";page=" + page + ";size=" + size + ";total=" + total;
    }

    /**
     * ASD-STE100 M5: the truthful subject of a queue-view read receipt is the
     * viewing actor's own member row, resolved best-effort from the verified
     * principal. Returns null when the caller has no member row (for example a
     * global operator); the caller then falls back to {@link #queueAuditSubject}
     * below, which is documented there.
     */
    private Long actorMemberSubject() {
        try {
            Member actor = securityUtils.getCurrentMemberOrNull();
            return actor == null ? null : actor.getId();
        } catch (RuntimeException unresolved) {
            return null;
        }
    }

    /**
     * Legacy fallback subject: {@code MIN(id)} in the church.
     *
     * <p>Kept deliberately, not silently: {@code subject_member_id} is
     * {@code NOT NULL} with a foreign key to {@code members}
     * (003-member-onboarding), so a caller with no member row (a global
     * operator / super-admin read) would otherwise fail the insert and lose
     * the append-only read receipt entirely. The fallback preserves exactly
     * one ledger row per list call; whenever the actor resolves to a member,
     * {@link #actorMemberSubject} above is used instead.
     */
    private Long queueAuditSubject(Long churchId) {
        try {
            return jdbcTemplate.queryForObject("SELECT MIN(id) FROM members"
                    + " WHERE church_id = ?", Long.class, churchId);
        } catch (RuntimeException noSubject) {
            return null;
        }
    }

    private String queueAuditDetail(List<String> roles, Long churchId, String state,
            String from, String to, int page, int size, String correlation) {
        StringBuilder flat = new StringBuilder(192);
        flat.append("{\"roles\":[");
        for (int i = 0; i < roles.size(); i++) {
            if (i > 0) {
                flat.append(',');
            }
            flat.append('"').append(jsonEscape(roles.get(i))).append('"');
        }
        flat.append("],\"scope\":\"church:").append(churchId).append('"');
        flat.append(",\"state\":").append(jsonText(state));
        flat.append(",\"from\":").append(jsonText(from));
        flat.append(",\"to\":").append(jsonText(to));
        flat.append(",\"page\":").append(page).append(",\"size\":").append(size);
        flat.append(",\"correlationId\":\"").append(jsonEscape(correlation))
                .append("\"}");
        return flat.toString();
    }

    private static List<String> currentRoles() {
        return SecurityContextHolder.getContext().getAuthentication() == null
                ? List.of()
                : SecurityContextHolder.getContext().getAuthentication().getAuthorities()
                        .stream().map(Object::toString).sorted().toList();
    }

    private static String correlationOf(HttpServletRequest request) {
        String correlation = request.getHeader("X-Correlation-ID");
        if (correlation == null || correlation.isBlank()) {
            correlation = UUID.randomUUID().toString();
        }
        return correlation;
    }

    private static String jsonText(String raw) {
        if (raw == null) {
            return "null";
        }
        return "\"" + jsonEscape(raw) + "\"";
    }

    private static String jsonEscape(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
