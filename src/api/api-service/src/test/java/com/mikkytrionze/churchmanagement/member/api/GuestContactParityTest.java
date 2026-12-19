package com.mikkytrionze.churchmanagement.member.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.api.request.GuestCreateRequest;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.application.validation.MemberContactValidator;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.shared.dto.response.ErrorResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * T090: the guest create path renders the same 422 field-error body as the
 * admin create path for the same bad phone. Both routes live on
 * {@link MemberController}, so its {@code ValidationException} handler covers
 * the guest route with no additional advice.
 */
@ExtendWith(MockitoExtension.class)
class GuestContactParityTest {

    @Mock
    private MemberService memberService;

    private MemberController controller() {
        return new MemberController(memberService);
    }

    private static MockHttpServletRequest request(String path) {
        return new MockHttpServletRequest("POST", path);
    }

    @Test
    void sameBadPhoneRendersIdentical422OnBothCreatePaths() {
        String badPhone = "0803ABC0000";

        // Admin path: controller-level contact validation throws first.
        MemberRequest adminRequest = MemberRequest.builder()
                .tel(badPhone)
                .emailAddress("ada@example.com")
                .firstName("Ada")
                .lastName("Obi")
                .gender("MALE")
                .churchId(7L)
                .build();
        MemberContactValidator.ValidationException adminFailure = assertThrows(
                MemberContactValidator.ValidationException.class,
                () -> controller().createMember(adminRequest));

        // Guest path: the service throws the same 422 failure for the same input.
        MemberContactValidator.ValidationException guestFailure =
                new MemberContactValidator.ValidationException(
                        MemberContactValidator.validateForCreate(badPhone, null));
        when(memberService.createGuest(eq(7L), eq(badPhone), eq("Ada"), eq("Obi")))
                .thenThrow(guestFailure);
        GuestCreateRequest guestRequest = GuestCreateRequest.builder()
                .tel(badPhone)
                .firstName("Ada")
                .lastName("Obi")
                .churchId(7L)
                .build();
        MemberContactValidator.ValidationException thrown = assertThrows(
                MemberContactValidator.ValidationException.class,
                () -> controller().createGuest(guestRequest));
        assertSame(guestFailure, thrown);

        assertEquals(Map.of("tel", "MEMBER_PHONE_INVALID"), adminFailure.getFieldErrors());
        assertEquals(adminFailure.getFieldErrors(), guestFailure.getFieldErrors());

        ResponseEntity<ErrorResponse> adminResponse = controller().handleContactValidation(
                adminFailure, request("/api/v1/members"));
        ResponseEntity<ErrorResponse> guestResponse = controller().handleContactValidation(
                guestFailure, request("/api/v1/members/guests"));

        assertEquals(422, adminResponse.getStatusCode().value());
        assertEquals(422, guestResponse.getStatusCode().value());
        assertNotNull(adminResponse.getBody());
        assertNotNull(guestResponse.getBody());
        assertEquals(adminResponse.getBody().getStatus(), guestResponse.getBody().getStatus());
        assertEquals(adminResponse.getBody().getError(), guestResponse.getBody().getError());
        assertEquals(adminResponse.getBody().getCode(), guestResponse.getBody().getCode());
        assertEquals(adminResponse.getBody().getMessage(), guestResponse.getBody().getMessage());
        assertEquals(adminResponse.getBody().getDetails(), guestResponse.getBody().getDetails());
    }
}
