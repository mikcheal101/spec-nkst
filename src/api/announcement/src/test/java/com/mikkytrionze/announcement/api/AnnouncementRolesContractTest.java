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
import com.mikkytrionze.announcement.shared.exception.GlobalExceptionHandler;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Role gate: ADMIN-only items stay hidden from members without the role. */
@ExtendWith(MockitoExtension.class)
class AnnouncementRolesContractTest {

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

    private Authentication member() {
        return new UsernamePasswordAuthenticationToken("member", "n",
                List.of(new SimpleGrantedAuthority("TIER_STANDARD_MEMBER"),
                        new SimpleGrantedAuthority("ROLE_MEMBER"),
                        new SimpleGrantedAuthority("ANNOUNCEMENTS:READ"),
                        new SimpleGrantedAuthority("ANNOUNCEMENTS:VIEW")));
    }

    private Authentication admin() {
        return new UsernamePasswordAuthenticationToken("admin", "n",
                List.of(new SimpleGrantedAuthority("TIER_STANDARD_MEMBER"),
                        new SimpleGrantedAuthority("ROLE_ADMIN"),
                        new SimpleGrantedAuthority("ANNOUNCEMENTS:READ"),
                        new SimpleGrantedAuthority("ANNOUNCEMENTS:VIEW")));
    }

    private Announcement adminOnly(long id) {
        return Announcement.builder()
                .id(id)
                .churchId(1L)
                .churchName("C1")
                .title("Admin notice")
                .content("restricted")
                .priority(Priority.HIGH)
                .rolesAllowed(List.of("ADMIN"))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .audience(Audience.ALL)
                .eligibleStandard(false)
                .deleted(false)
                .build();
    }

    @Test
    void nonAdminReadOfAdminOnlyIsForbiddenWithoutData() {
        Authentication auth = member();
        when(repository.findById(7L)).thenReturn(Optional.of(adminOnly(7L)));
        when(scopeService.canAccessChurch(auth, 1L)).thenReturn(true);

        assertThatThrownBy(() -> service.findById(7L, auth))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/v1/announcements/7");
        var denied = handler.handleDenied(new AccessDeniedException("denied"), request);
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody().code()).isEqualTo("AUTHZ_FORBIDDEN");
        assertThat(denied.getBody().details()).isNull();
    }

    @Test
    void adminReadOfAdminOnlySucceeds() {
        Authentication auth = admin();
        when(repository.findById(7L)).thenReturn(Optional.of(adminOnly(7L)));
        when(scopeService.canAccessChurch(auth, 1L)).thenReturn(true);

        var response = service.findById(7L, auth);

        assertThat(response.getId()).isEqualTo(7L);
        assertThat(response.getRolesAllowed()).containsExactly("ADMIN");
    }

    @Test
    void nullRolesStayVisibleToInScopeReaders() {
        Authentication auth = member();
        Announcement open = adminOnly(8L);
        open.setRolesAllowed(null);
        when(repository.findById(8L)).thenReturn(Optional.of(open));
        when(scopeService.canAccessChurch(auth, 1L)).thenReturn(true);

        var response = service.findById(8L, auth);

        assertThat(response.getId()).isEqualTo(8L);
    }

    @Test
    void listAndCountHideAdminOnlyFromNonAdmin() {
        Authentication auth = member();
        var pageable = PageRequest.of(0, 10);
        when(scopeService.isSuperAdmin(auth)).thenReturn(false);
        when(scopeService.scopedChurchIds(auth)).thenReturn(List.of(1L));
        when(repository.findVisible(
                org.mockito.ArgumentMatchers.eq(List.of(1L)),
                org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(adminOnly(7L))));

        assertThat(service.fetchAnnouncements(pageable, auth).getContent()).isEmpty();
        assertThat(service.countVisible(auth)).isZero();
    }
}
