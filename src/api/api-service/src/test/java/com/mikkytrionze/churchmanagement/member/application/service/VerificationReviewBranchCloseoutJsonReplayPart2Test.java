package com.mikkytrionze.churchmanagement.member.application.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberVerificationStatusRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * ASD-STE100 part 2: closes the exact residual JaCoCo branches in
 * {@link MemberVerificationJson} (resubmit payload present; null/blank
 * authorities) and {@link MemberVerificationReplay} (recorded-key with no
 * SUCCESS row). Complements VerificationReviewBranchCloseoutReplayTest.
 */
@ExtendWith(MockitoExtension.class)
class VerificationReviewBranchCloseoutJsonReplayPart2Test {

    @Mock private MemberVerificationStatusRepository statusRepository;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private MemberVerificationReviewIdempotencySupport reviewKeys;

    @AfterEach
    void clearPrincipal() {
        SecurityContextHolder.clearContext();
    }

    private MemberVerificationReplay replay() {
        return new MemberVerificationReplay(jdbcTemplate, reviewKeys, statusRepository);
    }

    private void stubReplayRows(List<Map<String, Object>> rows) {
        when(jdbcTemplate.queryForList(anyString(), anyLong(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(rows);
    }

    @Test
    void resubmitEnvelopeCoversBothPayloadBranches() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("photoUrl", "https://cdn/x.jpg");
        String withPayload = MemberVerificationJson.resubmitEnvelope(payload, 3L);
        assertTrue(withPayload.contains("photoUrl"));
        String withoutPayload = MemberVerificationJson.resubmitEnvelope(null, null);
        assertTrue(withoutPayload.contains("\"payload\":{}"));
        assertTrue(withoutPayload.contains("\"roles\":[]"));
    }

    @Test
    void auditContextFiltersNullAndBlankAuthorities() {
        GrantedAuthority nullAuthority = mock(GrantedAuthority.class);
        when(nullAuthority.getAuthority()).thenReturn(null);
        GrantedAuthority blankAuthority = mock(GrantedAuthority.class);
        when(blankAuthority.getAuthority()).thenReturn("   ");
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(null);
        authorities.add(nullAuthority);
        authorities.add(blankAuthority);
        authorities.add(new SimpleGrantedAuthority("ROLE_USER"));
        var authentication = mock(
                org.springframework.security.core.Authentication.class);
        when(authentication.getAuthorities()).thenAnswer(invocation -> authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
        Map<String, Object> detail = new LinkedHashMap<>();
        MemberVerificationJson.putAuditContext(detail, 9L);
        assertEquals(List.of("ROLE_USER"), detail.get("roles"));
        assertEquals("church:9", detail.get("scope"));
    }

    @Test
    void replayIfCurrentRecordedKeyWithoutSuccessRowReturnsNull() {
        when(reviewKeys.isOutcome("k", MemberVerificationStatus.VERIFIED)).thenReturn(true);
        stubReplayRows(List.of());
        assertNull(replay().replayIfCurrent(7L, MemberVerificationStatus.VERIFIED, "k",
                MemberVerificationStatus.VERIFIED));
    }

    @Test
    void resubmitReplayRecordedKeyWithoutSuccessRowReturnsNull() {
        when(reviewKeys.isOutcome("k", MemberVerificationStatus.PENDING_VERIFICATION))
                .thenReturn(true);
        stubReplayRows(List.of());
        assertNull(replay().findReviewResubmitReplay(7L, "k",
                MemberVerificationStatus.PENDING_VERIFICATION));
    }
}
