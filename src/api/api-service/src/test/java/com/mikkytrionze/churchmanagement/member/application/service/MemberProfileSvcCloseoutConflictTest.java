package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService.ContactConflictException;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.churchmanagement.shared.util.PhoneNumberNormalizer;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Closeout coverage for write-conflict attribution: canonical fallbacks, the
 * lookup-failure fallback, every tel-literal hint and the null-cause guard.
 */
class MemberProfileSvcCloseoutConflictTest {

    static final class ScriptedJdbc extends JdbcTemplate {
        private final Queue<Object> answers = new ArrayDeque<>();

        ScriptedJdbc(Object... answers) {
            this.answers.addAll(java.util.List.of(answers));
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T queryForObject(String sql, Class<T> type, Object... args) {
            Object next = answers.poll();
            if (next instanceof RuntimeException failure) {
                throw failure;
            }
            return (T) Integer.valueOf((Integer) next);
        }
    }

    private static Church church(long id) {
        Church church = Church.builder().name("C").address("A").status("ACTIVE").build();
        church.setId(id);
        return church;
    }

    private static Member member() {
        Member member = Member.builder().tel("234800000001").firstName("Ada")
                .lastName("Obi").gender(Gender.FEMALE).church(church(7L))
                .emailAddress("ada@x.test").userId(90L).build();
        member.setId(42L);
        return member;
    }

    private static MemberProfileService service(MemberProfileRepository profiles,
            SecurityUtils security, JdbcTemplate jdbc) {
        MemberVerificationStatusRepository statuses =
                mock(MemberVerificationStatusRepository.class);
        when(statuses.findById(42L)).thenReturn(Optional.empty());
        return new MemberProfileService(profiles, statuses, mock(MemberRepository.class),
                mock(MediaAssetRepository.class), mock(MemberMediaService.class),
                security, new PhoneNumberNormalizer(), jdbc);
    }

    private static SecurityUtils security() {
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        return security;
    }

    private static MemberProfileRepository saving(DataIntegrityViolationException failure) {
        MemberProfileRepository profiles = mock(MemberProfileRepository.class);
        when(profiles.findByMemberId(42L)).thenReturn(Optional.empty());
        when(profiles.saveAndFlush(any())).thenThrow(failure);
        return profiles;
    }

    private static DataIntegrityViolationException violation(String message) {
        return new DataIntegrityViolationException(message);
    }

    @Test
    void conflictFallsBackToCanonicalPhone() {
        MemberProfileRepository profiles =
                saving(violation("duplicate key value violates unique constraint"));
        ContactConflictException conflict = assertThrows(ContactConflictException.class,
                () -> service(profiles, security(), new ScriptedJdbc(0, 1))
                        .saveDraft(Map.of("phone", "+234800000002")));
        assertEquals("PHONE_CONFLICT", conflict.getCode());
        assertEquals("phone", conflict.getConflictingField());
    }

    @Test
    void conflictFallsBackToCanonicalEmail() {
        MemberProfileRepository profiles =
                saving(violation("duplicate key value violates unique constraint"));
        ContactConflictException conflict = assertThrows(ContactConflictException.class,
                () -> service(profiles, security(), new ScriptedJdbc(0, 1))
                        .saveDraft(Map.of("email", "b@x.test")));
        assertEquals("EMAIL_CONFLICT", conflict.getCode());
        assertEquals("email", conflict.getConflictingField());
    }

    @Test
    void conflictLookupFailureFallsBackToIdempotency() {
        MemberProfileRepository profiles =
                saving(violation("duplicate key value violates unique constraint"));
        ContactConflictException conflict = assertThrows(ContactConflictException.class,
                () -> service(profiles, security(),
                        new ScriptedJdbc(0, new RuntimeException("db down")))
                        .saveDraft(Map.of("phone", "+234800000002")));
        assertEquals("IDEMPOTENCY_CONFLICT", conflict.getCode());
    }

    @Test
    void conflictTranslatesMembersTelLiteral() {
        MemberProfileRepository profiles = saving(violation(
                "Unique index or primary key violation: \"PUBLIC.MEMBERS(TEL\""));
        ContactConflictException conflict = assertThrows(ContactConflictException.class,
                () -> service(profiles, security(), new ScriptedJdbc())
                        .saveDraft(Map.of()));
        assertEquals("PHONE_CONFLICT", conflict.getCode());
    }

    @Test
    void conflictTranslatesSpacedMembersTelLiteral() {
        MemberProfileRepository profiles = saving(violation(
                "Unique index or primary key violation: \"PUBLIC.MEMBERS (TEL\""));
        ContactConflictException conflict = assertThrows(ContactConflictException.class,
                () -> service(profiles, security(), new ScriptedJdbc())
                        .saveDraft(Map.of()));
        assertEquals("PHONE_CONFLICT", conflict.getCode());
    }

    @Test
    void conflictTranslatesBacktickTelLiteral() {
        MemberProfileRepository profiles = saving(
                violation("Duplicate entry '234' for key 'members.`tel`'"));
        ContactConflictException conflict = assertThrows(ContactConflictException.class,
                () -> service(profiles, security(), new ScriptedJdbc())
                        .saveDraft(Map.of()));
        assertEquals("PHONE_CONFLICT", conflict.getCode());
    }

    @Test
    void conflictTranslatesQuotedTelLiteral() {
        MemberProfileRepository profiles =
                saving(violation("Duplicate entry '234' for key 'tel'"));
        ContactConflictException conflict = assertThrows(ContactConflictException.class,
                () -> service(profiles, security(), new ScriptedJdbc())
                        .saveDraft(Map.of()));
        assertEquals("PHONE_CONFLICT", conflict.getCode());
    }

    @Test
    void conflictNullCauseUsesMessage() {
        DataIntegrityViolationException failure =
                mock(DataIntegrityViolationException.class);
        when(failure.getMessage()).thenReturn("connection reset by peer");
        MemberProfileRepository profiles = saving(failure);
        ContactConflictException conflict = assertThrows(ContactConflictException.class,
                () -> service(profiles, security(), new ScriptedJdbc())
                        .saveDraft(Map.of()));
        assertEquals("IDEMPOTENCY_CONFLICT", conflict.getCode());
    }
}
