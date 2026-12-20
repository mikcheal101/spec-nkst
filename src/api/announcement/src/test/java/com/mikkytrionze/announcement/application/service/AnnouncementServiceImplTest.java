package com.mikkytrionze.announcement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.api.request.CreateAnnouncementRequest;
import com.mikkytrionze.announcement.api.request.UpdateAnnouncementRequest;
import com.mikkytrionze.announcement.api.response.AnnouncementResponse;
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
import com.mikkytrionze.proto.church.GetChurchResponse;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.apache.kafka.common.errors.ResourceNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** T103 - service branches for scope filtering, token extraction, and lifecycle operations. */
class AnnouncementServiceImplTest {

    private AnnouncementRepository repository;
    private ScopeService scopeService;
    private ChurchGrpcClient churchGrpcClient;
    private AnnouncementServiceImpl service;
    private Authentication authentication;

    @BeforeEach
    void setUp() {
        repository = mock(AnnouncementRepository.class);
        scopeService = mock(ScopeService.class);
        churchGrpcClient = mock(ChurchGrpcClient.class);
        MemberTierResolver resolver = new MemberTierResolver();
        TierAudienceFilter filter = new TierAudienceFilter();
        CommunicantAudienceGuard guard = new CommunicantAudienceGuard(resolver, filter);
        service = new AnnouncementServiceImpl(repository, scopeService, churchGrpcClient,
                resolver, filter, guard, new AnnouncementIdempotencyGuard(repository),
                mock(AnnouncementAuditWriter.class));
        authentication = new UsernamePasswordAuthenticationToken("user", "n/a",
                List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_MEMBER"),
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN")));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    private Announcement announcement(long id, Long churchId) {
        return Announcement.builder()
                .id(id)
                .churchId(churchId)
                .churchName("C")
                .title("title-" + id)
                .content("content")
                .priority(Priority.HIGH)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.of(2026, 12, 31, 10, 0))
                .build();
    }

    private void bearerHeader(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (value != null) {
            request.addHeader("Authorization", value);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @Test
    void superAdminSeesTheUnfilteredPage() {
        when(scopeService.isSuperAdmin(authentication)).thenReturn(true);
        when(repository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(announcement(1L, 1L), announcement(2L, 2L))));

        var page = service.fetchAnnouncements(PageRequest.of(0, 20), authentication);

        assertThat(page.getTotalElements()).isEqualTo(2);
    }

    @Test
    void scopedUserOnlySeesAllowedChurchesAndDropsNullChurchIds() {
        when(scopeService.isSuperAdmin(authentication)).thenReturn(false);
        when(scopeService.scopedChurchIds(authentication)).thenReturn(List.of(1L));
        when(repository.findVisible(any(), any(Boolean.class), any(Boolean.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(announcement(1L, 1L))));

        var page = service.fetchAnnouncements(PageRequest.of(0, 20), authentication);

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).getId()).isEqualTo(1L);
    }

    @Test
    void scannedPagesAreClearedFromThePersistenceContext() {
        jakarta.persistence.EntityManager entityManager = mock(jakarta.persistence.EntityManager.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "entityManager", entityManager);
        when(scopeService.isSuperAdmin(authentication)).thenReturn(false);
        when(scopeService.scopedChurchIds(authentication)).thenReturn(List.of(1L));
        when(repository.findVisible(any(), any(Boolean.class), any(Boolean.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(announcement(1L, 1L))));

        service.fetchAnnouncements(PageRequest.of(0, 20), authentication);

        verify(entityManager).clear();
    }

    @Test
    void findByIdReturnsTheMappedResponse() {
        when(repository.findById(1L)).thenReturn(Optional.of(announcement(1L, 1L)));
        when(scopeService.canAccessChurch(authentication, 1L)).thenReturn(true);

        AnnouncementResponse response = service.findById(1L, authentication);

        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getPriority()).isEqualTo("HIGH");
    }

    @Test
    void findByIdThrowsWhenMissingOrOutOfScope() {
        when(repository.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.findById(9L, authentication))
                .isInstanceOf(ResourceNotFoundException.class);

        when(repository.findById(1L)).thenReturn(Optional.of(announcement(1L, 1L)));
        when(scopeService.canAccessChurch(authentication, 1L)).thenReturn(false);
        assertThatThrownBy(() -> service.findById(1L, authentication))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void createUsesTheBearerTokenChurchAndPersists() {
        bearerHeader("Bearer token-123");
        when(churchGrpcClient.getChurchByToken("token-123"))
                .thenReturn(GetChurchResponse.newBuilder().setChurchId(4L).setChurchName("Grace").build());
        when(scopeService.canAccessChurch(authentication, 4L)).thenReturn(true);
        when(repository.save(any(Announcement.class))).thenAnswer(invocation -> {
            Announcement saved = invocation.getArgument(0);
            return saved.toBuilder().id(11L).build();
        });
        CreateAnnouncementRequest request = CreateAnnouncementRequest.builder()
                .title("t").content("c").priority(Priority.LOW)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.of(2026, 12, 31, 10, 0))
                .build();

        AnnouncementResponse response = service.createAnnouncement(request, authentication);

        assertThat(response.getId()).isEqualTo(11L);
        verify(repository).save(any(Announcement.class));
    }

    @Test
    void createRejectsOutOfScopeChurchAndMissingOrMalformedToken() {
        bearerHeader("Bearer token-123");
        when(churchGrpcClient.getChurchByToken("token-123"))
                .thenReturn(GetChurchResponse.newBuilder().setChurchId(4L).setChurchName("Grace").build());
        when(scopeService.canAccessChurch(authentication, 4L)).thenReturn(false);
        CreateAnnouncementRequest request = CreateAnnouncementRequest.builder()
                .title("t").content("c").priority(Priority.LOW)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.of(2026, 12, 31, 10, 0))
                .build();

        assertThatThrownBy(() -> service.createAnnouncement(request, authentication))
                .isInstanceOf(AccessDeniedException.class);
        verify(repository, never()).save(any(Announcement.class));

        bearerHeader(null);
        assertThatThrownBy(() -> service.createAnnouncement(request, authentication))
                .isInstanceOf(IllegalStateException.class);

        bearerHeader("Basic abc");
        assertThatThrownBy(() -> service.createAnnouncement(request, authentication))
                .isInstanceOf(IllegalStateException.class);

        RequestContextHolder.resetRequestAttributes();
        assertThatThrownBy(() -> service.createAnnouncement(request, authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void updateAppliesFieldsAndRejectsMissingOrOutOfScopeRecords() {
        when(repository.findById(1L)).thenReturn(Optional.of(announcement(1L, 1L)));
        when(scopeService.canAccessChurch(authentication, 1L)).thenReturn(true);
        when(repository.save(any(Announcement.class))).thenAnswer(invocation -> invocation.getArgument(0));
        UpdateAnnouncementRequest request = UpdateAnnouncementRequest.builder()
                .title("new").content("new-content").priority(Priority.URGENT)
                .rolesAllowed(List.of("ADMIN"))
                .expiresAt(LocalDateTime.of(2027, 1, 1, 10, 0))
                .build();

        AnnouncementResponse response = service.updateAnnouncement(1L, request, authentication);

        assertThat(response.getTitle()).isEqualTo("new");
        assertThat(response.getPriority()).isEqualTo("URGENT");

        when(repository.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.updateAnnouncement(9L, request, authentication))
                .isInstanceOf(ResourceNotFoundException.class);

        when(repository.findById(2L)).thenReturn(Optional.of(announcement(2L, 2L)));
        when(scopeService.canAccessChurch(authentication, 2L)).thenReturn(false);
        assertThatThrownBy(() -> service.updateAnnouncement(2L, request, authentication))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void updateKeepsStoredOptionalsWhenRequestOmitsThem() {
        Announcement existing = announcement(1L, 1L);
        existing.setAudience(Audience.TARGETED);
        existing.setEligibleStandard(true);
        when(repository.findById(1L)).thenReturn(Optional.of(existing));
        when(scopeService.canAccessChurch(authentication, 1L)).thenReturn(true);
        when(repository.save(any(Announcement.class))).thenAnswer(invocation -> invocation.getArgument(0));
        UpdateAnnouncementRequest request = UpdateAnnouncementRequest.builder()
                .title("kept-title").content("kept-content").priority(Priority.LOW)
                .expiresAt(LocalDateTime.of(2027, 1, 1, 10, 0))
                .build();

        var response = service.updateAnnouncement(1L, request, authentication);

        assertThat(existing.getRolesAllowed()).containsExactly("MEMBER");
        assertThat(existing.getAudience()).isEqualTo(Audience.TARGETED);
        assertThat(existing.isEligibleStandard()).isTrue();
        assertThat(response.getTitle()).isEqualTo("kept-title");
    }

    @Test
    void deleteSoftDeletesAndRejectsMissingOrOutOfScopeRecords() {
        Announcement existing = announcement(1L, 1L);
        when(repository.findById(1L)).thenReturn(Optional.of(existing));
        when(scopeService.canAccessChurch(authentication, 1L)).thenReturn(true);

        service.deleteAnnouncement(1L, authentication);

        assertThat(existing.isDeleted()).isTrue();
        verify(repository).save(existing);

        when(repository.findById(9L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.deleteAnnouncement(9L, authentication))
                .isInstanceOf(ResourceNotFoundException.class);

        when(repository.findById(2L)).thenReturn(Optional.of(announcement(2L, 2L)));
        when(scopeService.canAccessChurch(authentication, 2L)).thenReturn(false);
        assertThatThrownBy(() -> service.deleteAnnouncement(2L, authentication))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void countVisibleCoversSuperAdminEmptyScopeAndScopedUsers() {
        when(scopeService.isSuperAdmin(authentication)).thenReturn(true);
        when(repository.countActive()).thenReturn(5L);
        assertThat(service.countVisible(authentication)).isEqualTo(5L);

        when(scopeService.isSuperAdmin(authentication)).thenReturn(false);
        when(scopeService.scopedChurchIds(authentication)).thenReturn(List.of());
        assertThat(service.countVisible(authentication)).isZero();

        when(scopeService.scopedChurchIds(authentication)).thenReturn(List.of(1L, 2L));
        when(repository.findVisible(any(), any(Boolean.class), any(Boolean.class), any()))
                .thenReturn(new PageImpl<>(List.of(announcement(1L, 1L), announcement(2L, 2L))));
        assertThat(service.countVisible(authentication)).isEqualTo(2L);
    }
}
