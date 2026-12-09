package com.mikkytrionze.churchmanagement.shared.security;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogEntity;
import com.mikkytrionze.churchmanagement.shared.audit.AuditLogRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Best-effort audit writer for unauthenticated tier calls. Records one
 * ESCALATION_BLOCKED row per tier-path 401 in a fresh transaction. A write
 * failure never propagates: the 401 outcome always stands.
 */
@Component
public class TierBlockedAttemptAuditWriter {

    private static final Pattern MEMBER_TARGET = Pattern.compile("/members/(\\d+)");

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ObjectProvider<AuditLogRepository> auditLogs;
    private final ObjectProvider<PlatformTransactionManager> transactionManagers;
    private final ObjectProvider<MemberRepository> members;

    public TierBlockedAttemptAuditWriter(ObjectProvider<AuditLogRepository> auditLogs,
                                        ObjectProvider<PlatformTransactionManager> transactionManagers,
                                        ObjectProvider<MemberRepository> members) {
        this.auditLogs = auditLogs;
        this.transactionManagers = transactionManagers;
        this.members = members;
    }

    /** Records the blocked attempt when the URI is a tier path; otherwise a no-op. */
    public void recordBlockedAttempt(HttpServletRequest request, String correlationId) {
        if (!isTierPath(request.getRequestURI())) {
            return;
        }
        AuditLogRepository repository = auditLogs.getIfAvailable();
        PlatformTransactionManager manager = transactionManagers.getIfAvailable();
        if (repository == null || manager == null) {
            return;
        }
        BlockedFacts facts = resolveFacts(request);
        String finalCorrelationId = correlationId;
        TransactionTemplate template = new TransactionTemplate(manager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        try {
            template.executeWithoutResult(status -> repository.save(AuditLogEntity.builder()
                    .id(UUID.randomUUID().toString())
                    .occurredAt(Instant.now())
                    .actorUsername("unknown")
                    .action("ESCALATION_BLOCKED")
                    .resourceType("MEMBER_TIER")
                    .resourceId(facts.targetMemberId())
                    .outcome("DENIED")
                    .reasonCode("UNAUTHENTICATED")
                    .correlationId(finalCorrelationId)
                    .ipAddress(request.getRemoteAddr())
                    .userAgent(request.getHeader("User-Agent"))
                    .beforeJson(facts.snapshot())
                    .afterJson(facts.snapshot())
                    .build()));
        } catch (RuntimeException ignored) {
            // Best effort: the 401 outcome stands regardless.
        }
    }

    private boolean isTierPath(String path) {
        if (path == null) {
            return false;
        }
        return path.contains("/members/guests")
                || path.contains("/tier-upgrade")
                || path.contains("/tier-downgrade")
                || path.contains("/tier-suspend")
                || path.contains("/tier-revoke")
                || path.contains("/tier-reinstate")
                || path.contains("/tier-reinvite")
                || path.contains("/tier-transitions")
                || path.contains("/communicant-approval")
                || path.contains("/communicant-submission");
    }

    /**
     * Best-effort facts for the blocked row. The target member id comes from
     * the path and the church id from the query string or the stored member
     * row. The request body is not read here: the input stream is still
     * unread at entry-point time and consuming it would break dispatch. No
     * authenticated principal exists, so the actor id, role, and scope are
     * recorded as unknown rather than guessed.
     */
    private BlockedFacts resolveFacts(HttpServletRequest request) {
        String target = extractTarget(request.getRequestURI());
        String church = extractChurch(request);
        String tier = "UNKNOWN";
        try {
            MemberRepository repository = members.getIfAvailable();
            if (repository != null && target != null) {
                Member member = repository.findById(Long.valueOf(target)).orElse(null);
                if (member != null) {
                    tier = member.getTier() == null ? "GUEST" : member.getTier().name();
                    if (member.getChurch() != null && member.getChurch().getId() != null) {
                        church = String.valueOf(member.getChurch().getId());
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Best effort: partial facts still record the blocked attempt.
        }
        return new BlockedFacts(target, snapshot(tier, church));
    }

    private String extractTarget(String path) {
        if (path == null) {
            return null;
        }
        Matcher matcher = MEMBER_TARGET.matcher(path);
        return matcher.find() ? matcher.group(1) : null;
    }

    private String extractChurch(HttpServletRequest request) {
        try {
            String churchId = request.getParameter("churchId");
            if (churchId != null && !churchId.isBlank()) {
                Long.valueOf(churchId.trim());
                return churchId.trim();
            }
        } catch (RuntimeException ignored) {
            // Best effort: the row records without a church id.
        }
        return null;
    }

    private String snapshot(String tier, String church) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("tier", tier);
        snapshot.put("churchId", church);
        snapshot.put("actorRole", "UNAUTHENTICATED");
        snapshot.put("actorScope", church);
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (RuntimeException serialization) {
            return null;
        }
    }

    private record BlockedFacts(String targetMemberId, String snapshot) {
    }
}
