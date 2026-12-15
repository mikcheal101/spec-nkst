package com.mikkytrionze.churchmanagement.member.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * ASD-STE100 M5 (red-first): a queue LIST read receipt must name the viewing
 * actor as its subject, not {@code MIN(id)} in the church.
 *
 * <p>When the caller resolves to a member row, that row is the truthful
 * subject. When the caller is not a member (global operator with no member
 * row), the legacy church-minimum subject is kept so the append-only ledger
 * row (whose {@code subject_member_id} is {@code NOT NULL}) is never lost;
 * that fallback path is asserted separately below.
 */
class MemberVerificationQueueAuditSubjectTest {

    private static final long CHURCH_ID = 1L;
    private static final long ACTOR_MEMBER_ID = 3501L;
    private static final long ACTOR_UID = 380001L;
    private static final long CHURCH_MIN_ID = 1001L;

    @Test
    void queueListAttributesAuditRowToActorMember() {
        Member actor = new Member();
        actor.setId(ACTOR_MEMBER_ID);
        RecordingJdbc jdbc = new RecordingJdbc(CHURCH_MIN_ID);
        MemberVerificationQueueAuditSupport support =
                support(actor, ACTOR_UID, jdbc);

        support.emitQueueAudit(CHURCH_ID, "pending_verification", null, null,
                1, 20, 3L, new MockHttpServletRequest());

        assertThat(jdbc.updates)
                .as("one queue open must append exactly one ledger row")
                .hasSize(1);
        Object[] args = jdbc.updates.get(0);
        assertThat(args[1])
                .as("actor_id must be the viewing actor uid")
                .isEqualTo(ACTOR_UID);
        assertThat(args[2])
                .as("subject must be the actor member, not MIN(id) in the church")
                .isEqualTo(ACTOR_MEMBER_ID);
    }

    @Test
    void nonMemberOperatorKeepsDocumentedChurchMinimumFallback() {
        RecordingJdbc jdbc = new RecordingJdbc(CHURCH_MIN_ID);
        MemberVerificationQueueAuditSupport support =
                support(null, ACTOR_UID, jdbc);

        support.emitQueueAudit(CHURCH_ID, "pending_verification", null, null,
                1, 20, 3L, new MockHttpServletRequest());

        assertThat(jdbc.updates)
                .as("fallback must still append exactly one ledger row")
                .hasSize(1);
        assertThat(jdbc.updates.get(0)[2])
                .as("a caller with no member row keeps the church-minimum subject"
                        + " so the NOT NULL ledger column is never violated")
                .isEqualTo(CHURCH_MIN_ID);
    }

    @Test
    void emptyChurchSkipsWriteAsBefore() {
        RecordingJdbc jdbc = new RecordingJdbc(null);
        MemberVerificationQueueAuditSupport support =
                support(null, ACTOR_UID, jdbc);

        support.emitQueueAudit(CHURCH_ID, "pending_verification", null, null,
                1, 20, 0L, new MockHttpServletRequest());

        assertThat(jdbc.updates)
                .as("no member in church means no subject, so no row (unchanged behaviour)")
                .isEmpty();
    }

    private static MemberVerificationQueueAuditSupport support(
            Member actorMember, Long actorUid, JdbcTemplate jdbc) {
        SecurityUtils securityUtils =
                new SecurityUtils(null, null, null, null) {
                    @Override
                    public Member getCurrentMemberOrNull() {
                        return actorMember;
                    }

                    @Override
                    public Long getCurrentUserIdOrNull() {
                        return actorUid;
                    }
                };
        MemberVerificationQueueAuditSupport support =
                new MemberVerificationQueueAuditSupport(securityUtils);
        ReflectionTestUtils.setField(support, "jdbcTemplate", jdbc);
        return support;
    }

    /** Minimal in-memory stand-in: records inserts, answers the MIN(id) read. */
    private static final class RecordingJdbc extends JdbcTemplate {
        private final Long minId;
        private final List<Object[]> updates = new ArrayList<>();

        private RecordingJdbc(Long minId) {
            this.minId = minId;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            return (T) minId;
        }

        @Override
        public int update(String sql, Object... args) {
            updates.add(args);
            return 1;
        }
    }
}
