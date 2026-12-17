package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.member.application.service.MemberMediaService;
import com.mikkytrionze.churchmanagement.member.application.service.MemberProfileService;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MediaAssetRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberProfileRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import java.lang.reflect.Method;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Closeout coverage for the self-profile controller edges: the null-body
 * update and every early return of the photo-link guard.
 */
class MemberProfileControllerCloseoutTest {

    private static Church church(Long id) {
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
            MemberProfileRepository holder) {
        return new MemberProfileController(profiles, mock(MemberMediaService.class),
                mock(MediaAssetRepository.class), holder,
                mock(MemberVerificationStatusRepository.class),
                mock(SecurityUtils.class), mock(JdbcTemplate.class));
    }

    private static void link(MemberProfileController controller, Member target, Long assetId)
            throws Exception {
        Method link = MemberProfileController.class.getDeclaredMethod(
                "linkProfilePhoto", Member.class, Long.class);
        link.setAccessible(true);
        link.invoke(controller, target, assetId);
    }

    @Test
    void updateMyProfileNullBodyUsesEmptyMap() {
        MemberProfileService profiles = mock(MemberProfileService.class);
        Map<String, Object> view = Map.<String, Object>of("phone", "234800000001");
        when(profiles.updateSelfProfile(any())).thenReturn(view);
        var response = controller(profiles, mock(MemberProfileRepository.class))
                .updateMyProfile(null);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(view, response.getBody());
        verify(profiles).updateSelfProfile(Map.<String, Object>of());
    }

    @Test
    void linkGuardsReturnEarly() {
        MemberProfileController controller =
                controller(mock(MemberProfileService.class), mock(MemberProfileRepository.class));
        assertDoesNotThrow(() -> link(controller, null, 5L));
        Member noId = member();
        noId.setId(null);
        assertDoesNotThrow(() -> link(controller, noId, 5L));
        Member noChurch = member();
        noChurch.setChurch(null);
        assertDoesNotThrow(() -> link(controller, noChurch, 5L));
        Member noChurchId = member();
        noChurchId.setChurch(church(null));
        assertDoesNotThrow(() -> link(controller, noChurchId, 5L));
        assertDoesNotThrow(() -> link(controller, member(), null));
    }
}
