package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Behavioral coverage for the draft and submit edges: delegation, identity
 * guards and the idempotent submit replay.
 */
class CovPushMediaProfileRound4ControllerTest {

    private static Church church(long id) {
        Church church = Church.builder().name("C").address("A").status("ACTIVE").build();
        church.setId(id);
        return church;
    }

    private static Member member() {
        Member member = Member.builder().tel("234800000001").firstName("Ada")
                .lastName("Obi").gender(Gender.FEMALE).church(church(7L))
                .emailAddress("a@x.test").userId(90L).build();
        member.setId(42L);
        return member;
    }

    private static MemberProfileController controller(MemberProfileService profiles,
            MemberMediaService media, MemberProfileRepository holder,
            MemberVerificationStatusRepository statuses, SecurityUtils security) {
        return new MemberProfileController(profiles, media, mock(MediaAssetRepository.class),
                holder, statuses, security, mock(JdbcTemplate.class));
    }

    @Test
    void saveDraftDelegatesNullBody() {
        MemberProfileService profiles = mock(MemberProfileService.class);
        Map<String, Object> view = Map.<String, Object>of("completionState", "incomplete");
        when(profiles.saveDraft(any())).thenReturn(view);
        var response = controller(profiles, mock(MemberMediaService.class),
                mock(MemberProfileRepository.class),
                mock(MemberVerificationStatusRepository.class),
                mock(SecurityUtils.class)).saveDraft(null);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(view, response.getBody());
        verify(profiles).saveDraft(Map.<String, Object>of());
    }

    @Test
    void resumeDraftDelegates() {
        MemberProfileService profiles = mock(MemberProfileService.class);
        Map<String, Object> view = Map.<String, Object>of("completionState", "complete");
        when(profiles.resumeDraft()).thenReturn(view);
        var response = controller(profiles, mock(MemberMediaService.class),
                mock(MemberProfileRepository.class),
                mock(MemberVerificationStatusRepository.class),
                mock(SecurityUtils.class)).resumeDraft();
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(view, response.getBody());
    }

    @Test
    void requireMemberFailsClosed() {
        SecurityUtils missing = mock(SecurityUtils.class);
        when(missing.getLoggedInUser()).thenThrow(new RuntimeException("gone"));
        MemberProfileController denied = controller(mock(MemberProfileService.class),
                mock(MemberMediaService.class), mock(MemberProfileRepository.class),
                mock(MemberVerificationStatusRepository.class), missing);
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> denied.uploadPhoto(null, true, null));
        SecurityUtils nullMember = mock(SecurityUtils.class);
        when(nullMember.getLoggedInUser()).thenReturn(null);
        MemberProfileController nullCtl = controller(mock(MemberProfileService.class),
                mock(MemberMediaService.class), mock(MemberProfileRepository.class),
                mock(MemberVerificationStatusRepository.class), nullMember);
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> nullCtl.uploadPhoto(null, true, null));
        Member churchless = member();
        churchless.setChurch(null);
        SecurityUtils noChurch = mock(SecurityUtils.class);
        when(noChurch.getLoggedInUser()).thenReturn(churchless);
        MemberProfileController noChurchCtl = controller(mock(MemberProfileService.class),
                mock(MemberMediaService.class), mock(MemberProfileRepository.class),
                mock(MemberVerificationStatusRepository.class), noChurch);
        assertThrows(MemberProfileService.UnauthenticatedException.class,
                () -> noChurchCtl.uploadPhoto(null, true, null));
    }

    @Test
    void submitNullBodyDelegates() {
        MemberProfileService profiles = mock(MemberProfileService.class);
        Map<String, Object> result = Map.<String, Object>of("ok", true);
        when(profiles.submitProfile(any())).thenReturn(result);
        var response = controller(profiles, mock(MemberMediaService.class),
                mock(MemberProfileRepository.class),
                mock(MemberVerificationStatusRepository.class),
                mock(SecurityUtils.class)).submitProfile(null);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(result, response.getBody());
        verify(profiles).submitProfile(Map.<String, Object>of());
    }

    private static MemberProfile holder(boolean complete, LocalDateTime updatedAt) {
        MemberProfile profile = new MemberProfile();
        profile.setId(5L);
        profile.setMemberId(42L);
        profile.setIdempotencyKey("k-1");
        profile.setCompletionFlag(complete);
        profile.setUpdatedAt(updatedAt);
        return profile;
    }

    private static void pending(MemberVerificationStatusRepository statuses, String status) {
        MemberVerificationStatus row = MemberVerificationStatus.builder()
                .memberId(42L).status(status).build();
        when(statuses.findById(42L)).thenReturn(Optional.of(row));
    }

    @Test
    void submitReplayHit() {
        MemberProfileRepository holderRepo = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses =
                mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        LocalDateTime updatedAt = LocalDateTime.of(2026, 3, 4, 5, 6, 7);
        when(holderRepo.findByIdempotencyKey("k-1"))
                .thenReturn(Optional.of(holder(true, updatedAt)));
        pending(statuses, MemberVerificationStatus.PENDING_VERIFICATION);
        var response = controller(mock(MemberProfileService.class),
                mock(MemberMediaService.class), holderRepo, statuses, security)
                .submitProfile(Map.<String, Object>of("idempotencyKey", "k-1"));
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(5L, response.getBody().get("profileId"));
        assertEquals("pending_verification", response.getBody().get("verificationStatus"));
        assertEquals("2026-03-04T05:06:07", response.getBody().get("submittedAt"));
        assertEquals(42L, response.getBody().get("memberId"));
        assertEquals(7L, response.getBody().get("churchId"));
    }

    @Test
    void submitReplayNullTimes() {
        MemberProfileRepository holderRepo = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses =
                mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        when(holderRepo.findByIdempotencyKey("k-1"))
                .thenReturn(Optional.of(holder(true, null)));
        pending(statuses, MemberVerificationStatus.PENDING_VERIFICATION);
        var response = controller(mock(MemberProfileService.class),
                mock(MemberMediaService.class), holderRepo, statuses, security)
                .submitProfile(Map.<String, Object>of("idempotencyKey", "k-1"));
        assertNull(response.getBody().get("submittedAt"));
        assertEquals(5L, response.getBody().get("profileId"));
    }

    @Test
    void submitReplayMissesFallThrough() {
        MemberProfileService profiles = mock(MemberProfileService.class);
        Map<String, Object> sentinel = Map.<String, Object>of("ok", true);
        when(profiles.submitProfile(any())).thenReturn(sentinel);
        MemberProfileRepository holderRepo = mock(MemberProfileRepository.class);
        MemberVerificationStatusRepository statuses =
                mock(MemberVerificationStatusRepository.class);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenReturn(member());
        MemberProfileController ctl =
                controller(profiles, mock(MemberMediaService.class), holderRepo, statuses, security);
        assertSame(sentinel, ctl.submitProfile(Map.<String, Object>of("idempotencyKey", "  ")).getBody());
        assertSame(sentinel, ctl.submitProfile(Map.<String, Object>of("idempotencyKey", 123)).getBody());
        when(holderRepo.findByIdempotencyKey("k-1")).thenReturn(Optional.empty());
        assertSame(sentinel, ctl.submitProfile(Map.<String, Object>of("idempotencyKey", "k-1")).getBody());
        MemberProfile foreign = holder(true, LocalDateTime.now());
        foreign.setMemberId(43L);
        when(holderRepo.findByIdempotencyKey("k-1")).thenReturn(Optional.of(foreign));
        assertSame(sentinel, ctl.submitProfile(Map.<String, Object>of("idempotencyKey", "k-1")).getBody());
        when(holderRepo.findByIdempotencyKey("k-1"))
                .thenReturn(Optional.of(holder(true, LocalDateTime.now())));
        pending(statuses, MemberVerificationStatus.VERIFIED);
        assertSame(sentinel, ctl.submitProfile(Map.<String, Object>of("idempotencyKey", "k-1")).getBody());
        pending(statuses, MemberVerificationStatus.PENDING_VERIFICATION);
        when(holderRepo.findByIdempotencyKey("k-1"))
                .thenReturn(Optional.of(holder(false, LocalDateTime.now())));
        assertSame(sentinel, ctl.submitProfile(Map.<String, Object>of("idempotencyKey", "k-1")).getBody());
    }

    @Test
    void submitReplaySecurityFailureFallsThrough() {
        MemberProfileService profiles = mock(MemberProfileService.class);
        Map<String, Object> sentinel = Map.<String, Object>of("ok", true);
        when(profiles.submitProfile(any())).thenReturn(sentinel);
        SecurityUtils security = mock(SecurityUtils.class);
        when(security.getLoggedInUser()).thenThrow(new RuntimeException("gone"));
        MemberProfileController ctl = controller(profiles, mock(MemberMediaService.class),
                mock(MemberProfileRepository.class),
                mock(MemberVerificationStatusRepository.class), security);
        assertSame(sentinel,
                ctl.submitProfile(Map.<String, Object>of("idempotencyKey", "k-1")).getBody());
    }
}
