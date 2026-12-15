package com.mikkytrionze.churchmanagement.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.OngoingStubbing;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Phase 15 Odin unit pins for the audit violation-to-replay mapping (T176)
 * and the anonymous-first admin check (T182).
 *
 * <p>These paths are unreachable sequentially (the pre-insert replay check
 * always wins first), so they are pinned with mocked persistence: a lost
 * {@code uq_member_audit_idem_replay} race re-reads the stored replay and
 * returns the identical body instead of leaking a 409/500.
 */
@ExtendWith(MockitoExtension.class)
class OdinPhase15AuditReplayUnitTest {

    @Mock MemberRepository memberRepository;
    @Mock MemberVerificationStatusRepository verificationStatusRepository;
    @Mock MemberProfileService memberProfileService;
    @Mock SecurityUtils securityUtils;
    @Mock JdbcTemplate jdbcTemplate;

    private MemberVerificationService service;
    private Member member;
    private MemberVerificationStatus pendingRow;

    @BeforeEach
    void setUp() {
        service = new MemberVerificationService(memberRepository, verificationStatusRepository,
                memberProfileService, securityUtils, jdbcTemplate);
        Church church = Church.builder().name("Odin UT").address("1 UT Way")
                .status("ACTIVE").churchType("PARENT").build();
        church.setId(1L);
        member = Member.builder().tel("+234800009001").firstName("Odin").lastName("Unit")
                .middleName("T").emailAddress("odin.unit@example.test").gender(Gender.MALE)
                .church(church).userId(901L).build();
        member.setId(301L);
        pendingRow = MemberVerificationStatus.builder().memberId(301L)
                .status(MemberVerificationStatus.PENDING_VERIFICATION)
                .effectiveAt(LocalDateTime.now()).build();
        setAdminAuthentication();
        lenient().when(securityUtils.getCurrentMemberOrNull()).thenReturn(null);
        lenient().when(securityUtils.getCurrentUserIdOrNull()).thenReturn(901L);
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void approveDuplicateAuditInsert_returnsStoredReplay() {
        when(memberRepository.findById(301L)).thenReturn(Optional.of(member));
        when(verificationStatusRepository.findById(301L)).thenReturn(Optional.of(pendingRow));
        stubQueryForList(List.of(), List.of(approveWinnerRow()));
        stubUpdateToThrowDuplicate();
        Map<String, Object> result = service.approve(301L, 1L, null, "odin-ut-approve");
        assertThat(result.get("newStatus")).isEqualTo(MemberVerificationStatus.VERIFIED);
        assertThat(result.get("priorStatus")).isEqualTo(MemberVerificationStatus.PENDING_VERIFICATION);
    }

    @Test
    void rejectDuplicateAuditInsert_returnsStoredReplay() {
        when(memberRepository.findById(301L)).thenReturn(Optional.of(member));
        when(verificationStatusRepository.findById(301L)).thenReturn(Optional.of(pendingRow));
        stubQueryForList(List.of(), List.of(rejectWinnerRow()));
        stubUpdateToThrowDuplicate();
        Map<String, Object> result = service.reject(301L, 1L, List.of("blurry"),
                List.of(), "odin-ut-reject");
        assertThat(result.get("newStatus")).isEqualTo(MemberVerificationStatus.REJECTED);
        assertThat(result.get("reasons")).isEqualTo(List.of("National ID unreadable"));
    }

    @Test
    void resubmitDuplicateAuditInsert_returnsStoredReplay() {
        when(memberRepository.findById(301L)).thenReturn(Optional.of(member));
        MemberVerificationStatus rejectedRow = MemberVerificationStatus.builder()
                .memberId(301L).status(MemberVerificationStatus.REJECTED)
                .effectiveAt(LocalDateTime.now()).build();
        when(verificationStatusRepository.findById(301L)).thenReturn(Optional.of(rejectedRow));
        when(memberProfileService.submitProfile(any())).thenReturn(Map.of("profileId", 77L));
        stubQueryForList(List.of(), List.of(resubmitWinnerRow()));
        stubUpdateToThrowDuplicate();
        Map<String, Object> result = service.resubmit(301L, Map.of(), null, "odin-ut-resubmit");
        assertThat(result.get("newStatus")).isEqualTo(MemberVerificationStatus.PENDING_VERIFICATION);
        assertThat(result.get("profileId")).isEqualTo(77L);
    }

    @Test
    void duplicateAuditInsertWithoutStoredReplay_rethrows() {
        when(memberRepository.findById(301L)).thenReturn(Optional.of(member));
        when(verificationStatusRepository.findById(301L)).thenReturn(Optional.of(pendingRow));
        stubQueryForList(List.of(), List.of());
        stubUpdateToThrowDuplicate();
        assertThatThrownBy(() -> service.approve(301L, 1L, null, "odin-ut-approve-miss"))
                .isInstanceOf(MemberVerificationService.VerificationAuditWriteFailedException.class)
                .hasCauseInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void nullAuthentication_throwsUnauthenticatedBeforeAdminCheck() {
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> service.approve(301L, 1L, null, "odin-ut-anon"))
                .isInstanceOf(MemberProfileService.UnauthenticatedException.class);
    }

    private void setAdminAuthentication() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("odin-admin",
                        null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    private void stubQueryForList(List<Map<String, Object>> first, List<Map<String, Object>> second) {
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                        anyString(), anyString()))
                .thenReturn(first, second);
    }

    private void stubUpdateToThrowDuplicate() {
        doThrow(new DataIntegrityViolationException("uq_member_audit_idem_replay"))
                .when(jdbcTemplate).update(any(PreparedStatementCreator.class), any(KeyHolder.class));
    }

    private Map<String, Object> approveWinnerRow() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("actor_id", 901L);
        row.put("subject_member_id", 301L);
        row.put("church_id", 1L);
        row.put("prior_status", MemberVerificationStatus.PENDING_VERIFICATION);
        row.put("new_status", MemberVerificationStatus.VERIFIED);
        row.put("reason_text", "{\"reasons\":[],\"correctionSteps\":[]}");
        row.put("event_at", Timestamp.valueOf(LocalDateTime.now()));
        return row;
    }

    private Map<String, Object> rejectWinnerRow() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("actor_id", 901L);
        row.put("subject_member_id", 301L);
        row.put("church_id", 1L);
        row.put("prior_status", MemberVerificationStatus.PENDING_VERIFICATION);
        row.put("new_status", MemberVerificationStatus.REJECTED);
        row.put("reason_text",
                "{\"reasons\":[\"National ID unreadable\"],\"correctionSteps\":[]}");
        row.put("event_at", Timestamp.valueOf(LocalDateTime.now()));
        return row;
    }

    private Map<String, Object> resubmitWinnerRow() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("actor_id", 901L);
        row.put("subject_member_id", 301L);
        row.put("church_id", 1L);
        row.put("prior_status", MemberVerificationStatus.REJECTED);
        row.put("new_status", MemberVerificationStatus.PENDING_VERIFICATION);
        row.put("reason_text", "{\"reasons\":[],\"correctionSteps\":[],\"profileId\":77}");
        row.put("event_at", Timestamp.valueOf(LocalDateTime.now()));
        return row;
    }
}
