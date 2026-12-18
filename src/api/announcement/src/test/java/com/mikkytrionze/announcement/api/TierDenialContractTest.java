package com.mikkytrionze.announcement.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.application.service.AnnouncementIdempotencyGuard;
import com.mikkytrionze.announcement.application.service.AnnouncementServiceImpl;
import com.mikkytrionze.announcement.domain.grpc.ChurchGrpcClient;
import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.model.Audience;
import com.mikkytrionze.announcement.domain.model.Priority;
import com.mikkytrionze.announcement.domain.repository.AnnouncementRepository;
import com.mikkytrionze.announcement.infrastructure.audit.AnnouncementAuditWriter;
import com.mikkytrionze.announcement.security.CommunicantAudienceGuard;
import com.mikkytrionze.announcement.security.MemberTierResolver;
import com.mikkytrionze.announcement.security.ScopeService;
import com.mikkytrionze.announcement.security.TierAudienceFilter;
import com.mikkytrionze.announcement.shared.exception.ErrorResponse;
import com.mikkytrionze.announcement.shared.exception.GlobalExceptionHandler;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.kafka.common.errors.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * T032 denial - a Standard Member never sees communicant-only items and
 * receives 403 without data; denied and missing IDs share one body.
 */
@ExtendWith(MockitoExtension.class)
class TierDenialContractTest {

    @Mock
    private AnnouncementRepository repository;

    @Mock
    private ScopeService scopeService;

    @Mock
    private ChurchGrpcClient churchGrpcClient;

    private AnnouncementServiceImpl service;
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @BeforeEach
    void setUp() {
        MemberTierResolver resolver = new MemberTierResolver();
        TierAudienceFilter filter = new TierAudienceFilter();
        CommunicantAudienceGuard guard = new CommunicantAudienceGuard(resolver, filter);
        service = new AnnouncementServiceImpl(repository, scopeService, churchGrpcClient,
                resolver, filter, guard, new AnnouncementIdempotencyGuard(repository),
                mock(AnnouncementAuditWriter.class));
    }

    private Authentication standard() {
        return new UsernamePasswordAuthenticationToken("member", "n",
                List.of(new SimpleGrantedAuthority("TIER_STANDARD_MEMBER")));
    }

    private Announcement communicantOnly(long id, long churchId) {
        return Announcement.builder()
                .id(id)
                .churchId(churchId)
                .churchName("C" + churchId + "-" + id)
                .title("T" + id)
                .content("restricted")
                .priority(Priority.HIGH)
                .rolesAllowed(List.of("ROLE_MEMBER"))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .audience(Audience.COMMUNICANT_ONLY)
                .eligibleStandard(true)
                .deleted(false)
                .build();
    }

    @Test
    void standardReadOfCommunicantOnlyThrowsWithoutData() {
        Authentication auth = standard();
        when(repository.findById(5L))
                .thenReturn(Optional.of(communicantOnly(5, 1)));
        when(scopeService.canAccessChurch(auth, 1L)).thenReturn(true);

        assertThatThrownBy(() -> service.findById(5L, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");
    }

    @Test
    void standardListExcludesCommunicantOnly() {
        Authentication auth = standard();
        var pageable = org.springframework.data.domain.PageRequest.of(0, 10);
        when(scopeService.isSuperAdmin(auth)).thenReturn(false);
        when(scopeService.scopedChurchIds(auth)).thenReturn(List.of(1L));
        var page = new org.springframework.data.domain.PageImpl<Announcement>(List.of());
        when(repository.findVisible(
                org.mockito.ArgumentMatchers.eq(List.of(1L)),
                org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.eq(false),
                org.mockito.ArgumentMatchers.eq(org.springframework.data.domain.Pageable.unpaged()))).thenReturn(page);

        var result = service.fetchAnnouncements(pageable, auth);

        assertThat(result.getContent()).isEmpty();
    }

    @Test
    void deniedAndMissingShareIdenticalForbiddenBody() {
        MockHttpServletRequest deniedRequest = new MockHttpServletRequest();
        deniedRequest.setRequestURI("/api/v1/announcements/5");
        deniedRequest.addHeader("X-Correlation-ID", "cid-denied");
        MockHttpServletRequest missingRequest = new MockHttpServletRequest();
        missingRequest.setRequestURI("/api/v1/announcements/404");
        missingRequest.addHeader("X-Correlation-ID", "cid-denied");

        ResponseEntity<ErrorResponse> denied =
                handler.handleDenied(new AccessDeniedException("denied"), deniedRequest);
        ResponseEntity<ErrorResponse> missing =
                handler.handleNotFound(new ResourceNotFoundException("missing"), missingRequest);

        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(missing.getStatusCode().value()).isEqualTo(403);
        assertThat(missing.getBody().code()).isEqualTo(denied.getBody().code());
        assertThat(missing.getBody().message()).isEqualTo("Access denied");
        assertThat(missing.getBody().error()).isEqualTo(denied.getBody().error());
        assertThat(missing.getBody().details()).isNull();
        assertThat(missing.getBody().status()).isEqualTo(403);
    }
}
