package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.lang.reflect.Method;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Round-4 coverage push for {@link MemberVerificationService}: null-church
 * scoping, blank-key handling, replay-envelope rebuilds and audit-link
 * failures. Every test pins observable behavior with exact assertions.
 */
@ExtendWith(MockitoExtension.class)
class CovPushVerifyRound4Test {

    @Mock private MemberRepository memberRepository;
    @Mock private MemberVerificationStatusRepository verificationStatusRepository;
    @Mock private MemberProfileService memberProfileService;
    @Mock private SecurityUtils securityUtils;
    @Mock private JdbcTemplate jdbcTemplate;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private MemberVerificationService service() {
        return new MemberVerificationService(memberRepository, verificationStatusRepository,
                memberProfileService, securityUtils, jdbcTemplate);
    }

    private static Church church(Long id) {
        Church church = Church.builder().name("C").address("A").status("ACTIVE").build();
        church.setId(id);
        return church;
    }

    private static Member churchMember(Long id, Long churchId) {
        Member member = new Member();
        member.setId(id);
        member.setChurch(churchId == null ? null : church(churchId));
        return member;
    }

    private static MemberVerificationStatus row(Long memberId, String status) {
        return MemberVerificationStatus.builder().memberId(memberId).status(status)
                .effectiveAt(LocalDateTime.now().withSecond(0).withNano(0)).build();
    }

    private static void adminAuth() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("cov-admin", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    private void stubAuditInsert(long generatedId) {
        doAnswer(inv -> {
            KeyHolder keys = inv.getArgument(1);
            keys.getKeyList().add(Map.of("GENERATED_KEY", generatedId));
            return 1;
        }).when(jdbcTemplate).update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        lenient().when(verificationStatusRepository.saveAndFlush(any()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    private void stubReplayLookup(List<Map<String, Object>> rows) {
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(rows);
    }

    @Test
    void nullChurchMemberIsCrossChurchDenied() {
        adminAuth();
        when(memberRepository.findById(301L))
                .thenReturn(Optional.of(churchMember(301L, null)));

        var thrown = assertThrows(
                MemberVerificationService.VerificationCrossChurchException.class,
                () -> service().approve(301L, 2L, null, "k"));

        assertFalse(thrown.getMessage().contains("2"));
    }

    @Test
    void blankIdempotencyKeySkipsReplayLookup() {
        adminAuth();
        when(memberRepository.findById(301L))
                .thenReturn(Optional.of(churchMember(301L, 1L)));
        when(verificationStatusRepository.findById(301L)).thenReturn(
                Optional.of(row(301L, MemberVerificationStatus.PENDING_VERIFICATION)));
        stubAuditInsert(61L);

        Map<String, Object> result = service().approve(301L, 1L, null, "   ");

        assertEquals(MemberVerificationStatus.VERIFIED, result.get("newStatus"));
        assertEquals(0L, result.get("actor"));
        verify(jdbcTemplate, never()).queryForList(anyString(), anyLong(), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void approveReplayWithBlankNoteOmitsNote() {
        adminAuth();
        when(memberRepository.findById(301L))
                .thenReturn(Optional.of(churchMember(301L, 1L)));
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.VERIFIED)));
        Map<String, Object> stored = new java.util.LinkedHashMap<>();
        stored.put("actor_id", 901L);
        stored.put("subject_member_id", 301L);
        stored.put("church_id", 1L);
        stored.put("prior_status", MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("new_status", MemberVerificationStatus.VERIFIED);
        stored.put("reason_text",
                "{\"reasons\":[],\"correctionSteps\":[],\"note\":\"   \"}");
        stored.put("event_at", Timestamp.valueOf(LocalDateTime.now().withSecond(0).withNano(0)));
        stubReplayLookup(List.of(stored));

        Map<String, Object> replay = service().approve(301L, 1L, null, "k");

        assertEquals(MemberVerificationStatus.VERIFIED, replay.get("newStatus"));
        assertEquals(901L, replay.get("actor"));
        assertFalse(replay.containsKey("note"));
    }

    @Test
    void approveReplayWithBlankEnvelopeRebuildsEmpty() {
        adminAuth();
        when(memberRepository.findById(301L))
                .thenReturn(Optional.of(churchMember(301L, 1L)));
        when(verificationStatusRepository.findById(301L))
                .thenReturn(Optional.of(row(301L, MemberVerificationStatus.VERIFIED)));
        Map<String, Object> stored = new java.util.LinkedHashMap<>();
        stored.put("actor_id", 901L);
        stored.put("subject_member_id", 301L);
        stored.put("church_id", 1L);
        stored.put("prior_status", MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("new_status", MemberVerificationStatus.VERIFIED);
        stored.put("reason_text", "   ");
        stored.put("event_at", Timestamp.valueOf(LocalDateTime.now().withSecond(0).withNano(0)));
        stubReplayLookup(List.of(stored));

        Map<String, Object> replay = service().approve(301L, 1L, null, "k");

        assertEquals(MemberVerificationStatus.VERIFIED, replay.get("newStatus"));
        assertFalse(replay.containsKey("note"));
    }

    @Test
    void resubmitReplayWithBlankProfileIdCarriesNull() {
        when(verificationStatusRepository.findById(301L)).thenReturn(
                Optional.of(row(301L, MemberVerificationStatus.PENDING_VERIFICATION)));
        Map<String, Object> stored = new java.util.LinkedHashMap<>();
        stored.put("actor_id", 901L);
        stored.put("subject_member_id", 301L);
        stored.put("church_id", 1L);
        stored.put("prior_status", MemberVerificationStatus.REJECTED);
        stored.put("new_status", MemberVerificationStatus.PENDING_VERIFICATION);
        stored.put("reason_text",
                "{\"reasons\":[],\"correctionSteps\":[],\"profileId\":\"   \"}");
        stored.put("event_at", Timestamp.valueOf(LocalDateTime.now().withSecond(0).withNano(0)));
        stubReplayLookup(List.of(stored));

        Map<String, Object> replay = service().resubmit(301L, Map.of(), null, "k");

        assertEquals(MemberVerificationStatus.PENDING_VERIFICATION, replay.get("newStatus"));
        assertNotNull(replay.get("submitTime"));
        assertNull(replay.get("profileId"));
        verifyNoInteractions(memberProfileService);
    }

    @Test
    void storedOnboardingRowIsKnown() {
        when(verificationStatusRepository.findById(301L)).thenReturn(
                Optional.of(row(301L, MemberVerificationStatus.ONBOARDING_INCOMPLETE)));

        assertEquals(MemberVerificationStatus.ONBOARDING_INCOMPLETE,
                service().currentStatusOf(301L));
    }

    @Test
    void missingStatusRowAtLinkTimeThrows() {
        when(memberRepository.findById(301L))
                .thenReturn(Optional.of(churchMember(301L, 1L)));
        when(verificationStatusRepository.findById(301L)).thenReturn(
                Optional.of(row(301L, MemberVerificationStatus.REJECTED)),
                Optional.of(row(301L, MemberVerificationStatus.REJECTED)),
                Optional.empty());
        when(memberProfileService.submitProfile(any())).thenReturn(Map.of("profileId", 9L));
        stubAuditInsert(62L);

        assertThrows(IllegalStateException.class,
                () -> service().resubmit(301L, Map.of(), null, "k-9"));
    }

    @Test
    void envelopeNullListsNormalizeToEmpty() throws Exception {
        Method envelope = MemberVerificationService.class.getDeclaredMethod("envelope",
                List.class, List.class, String.class, Object.class);
        envelope.setAccessible(true);

        String json = (String) envelope.invoke(null, new Object[] {null, null, null, null});

        assertEquals("{\"reasons\":[],\"correctionSteps\":[]}", json);
    }

    @Test
    void envelopeRejectsUnserializableProfileId() throws Exception {
        Method envelope = MemberVerificationService.class.getDeclaredMethod("envelope",
                List.class, List.class, String.class, Object.class);
        envelope.setAccessible(true);
        Map<String, Object> cyclic = new java.util.LinkedHashMap<>();
        cyclic.put("self", cyclic);

        try {
            envelope.invoke(null, List.of(), List.of(), null, cyclic);
            fail("expected envelope to reject an unserializable profile id");
        } catch (java.lang.reflect.InvocationTargetException failed) {
            assertInstanceOf(IllegalStateException.class, failed.getCause());
        }
    }

    @Test
    void toJsonArrayNullNormalizesToEmpty() throws Exception {
        Method toJsonArray = MemberVerificationService.class.getDeclaredMethod("toJsonArray",
                List.class);
        toJsonArray.setAccessible(true);

        assertEquals("[]", toJsonArray.invoke(null, new Object[] {null}));
    }
}
