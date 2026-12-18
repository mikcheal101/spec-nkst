package com.mikkytrionze.announcement.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.application.service.AnnouncementIdempotencyGuard;
import com.mikkytrionze.announcement.application.service.AnnouncementServiceImpl;
import com.mikkytrionze.announcement.api.request.CreateAnnouncementRequest;
import com.mikkytrionze.announcement.domain.grpc.ChurchGrpcClient;
import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.model.Audience;
import com.mikkytrionze.announcement.domain.model.Priority;
import com.mikkytrionze.announcement.domain.repository.AnnouncementRepository;
import com.mikkytrionze.announcement.infrastructure.audit.AnnouncementAuditWriter;
import com.mikkytrionze.announcement.security.CommunicantAudienceGuard;
import com.mikkytrionze.announcement.security.MemberTier;
import com.mikkytrionze.announcement.security.MemberTierResolver;
import com.mikkytrionze.announcement.security.ScopeService;
import com.mikkytrionze.announcement.security.TierAudienceFilter;
import com.mikkytrionze.announcement.security.TierContext;
import com.mikkytrionze.proto.church.GetChurchResponse;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * T031 - eligibleStandard is required, defaults false, and only eligible
 * targeted items open for Standard Members.
 */
@ExtendWith(MockitoExtension.class)
class TierEligibilityContractTest {

    @Mock
    private AnnouncementRepository repository;

    @Mock
    private ScopeService scopeService;

    @Mock
    private ChurchGrpcClient churchGrpcClient;

    private TierAudienceFilter filter;
    private AnnouncementServiceImpl service;
    private Authentication authentication;

    @BeforeEach
    void setUp() {
        MemberTierResolver resolver = new MemberTierResolver();
        filter = new TierAudienceFilter();
        CommunicantAudienceGuard guard = new CommunicantAudienceGuard(resolver, filter);
        service = new AnnouncementServiceImpl(repository, scopeService, churchGrpcClient, resolver,
                filter, guard, new AnnouncementIdempotencyGuard(repository), mock(AnnouncementAuditWriter.class));
        authentication = new UsernamePasswordAuthenticationToken("staff", "n", List.of(
                new SimpleGrantedAuthority("TIER_STANDARD_MEMBER"), new SimpleGrantedAuthority("ROLE_MEMBER")));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer tok");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private Announcement targeted(boolean eligible) {
        return Announcement.builder()
                .id(2L)
                .churchId(1L)
                .churchName("C1-2")
                .title("T2")
                .content("c")
                .priority(Priority.LOW)
                .rolesAllowed(List.of("ROLE_MEMBER"))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .audience(Audience.TARGETED)
                .eligibleStandard(eligible)
                .deleted(false)
                .build();
    }

    @Test
    void announcementDefaultsToAllAndIneligible() {
        Announcement announcement = Announcement.builder()
                .churchId(1L)
                .churchName("C1")
                .title("T")
                .content("c")
                .priority(Priority.LOW)
                .rolesAllowed(List.of("ROLE_MEMBER"))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .build();

        assertThat(announcement.getAudience()).isEqualTo(Audience.ALL);
        assertThat(announcement.isEligibleStandard()).isFalse();
    }

    @Test
    void standardSeesOnlyEligibleTargeted() {
        TierContext standard = new TierContext(MemberTier.STANDARD_MEMBER, false, false);

        assertThat(filter.isVisible(targeted(true), standard)).isTrue();
        assertThat(filter.isVisible(targeted(false), standard)).isFalse();
    }

    @Test
    void guestNeverSeesTargetedEvenWhenEligible() {
        TierContext guest = new TierContext(MemberTier.GUEST, false, false);

        assertThat(filter.isVisible(targeted(true), guest)).isFalse();
    }

    @Test
    void suspendedStandardLosesTargetedAccess() {
        TierContext suspended = new TierContext(MemberTier.STANDARD_MEMBER, true, false);

        assertThat(filter.isVisible(targeted(true), suspended)).isFalse();
    }

    @Test
    void createDefaultsAudienceAndEligibilityWhenRequestOmitsThem() {
        when(churchGrpcClient.getChurchByToken("tok"))
                .thenReturn(GetChurchResponse.newBuilder()
                        .setChurchId(1L).setChurchName("C1").build());
        when(scopeService.canAccessChurch(authentication, 1L)).thenReturn(true);
        when(repository.save(any(Announcement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        CreateAnnouncementRequest request = CreateAnnouncementRequest.builder()
                .title("t").content("c").priority(Priority.LOW)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .build();

        service.createAnnouncement(request, authentication);

        ArgumentCaptor<Announcement> saved = ArgumentCaptor.forClass(Announcement.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getAudience()).isEqualTo(Audience.ALL);
        assertThat(saved.getValue().isEligibleStandard()).isFalse();
    }

    @Test
    void createKeepsExplicitAudienceAndEligibility() {
        when(churchGrpcClient.getChurchByToken("tok"))
                .thenReturn(GetChurchResponse.newBuilder()
                        .setChurchId(1L).setChurchName("C1").build());
        when(scopeService.canAccessChurch(authentication, 1L)).thenReturn(true);
        when(repository.save(any(Announcement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        CreateAnnouncementRequest request = CreateAnnouncementRequest.builder()
                .title("t").content("c").priority(Priority.LOW)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .audience(Audience.TARGETED)
                .eligibleStandard(Boolean.TRUE)
                .build();

        var response = service.createAnnouncement(request, authentication);

        ArgumentCaptor<Announcement> saved = ArgumentCaptor.forClass(Announcement.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getAudience()).isEqualTo(Audience.TARGETED);
        assertThat(saved.getValue().isEligibleStandard()).isTrue();
        assertThat(response.getAudience()).isEqualTo("TARGETED");
    }

    @Test
    void standardListForChurch386IncludesEligibleTargetedWithoutServerError() {
        Authentication standard = new UsernamePasswordAuthenticationToken("member", "n",
                List.of(new SimpleGrantedAuthority("TIER_STANDARD_MEMBER"),
                        new SimpleGrantedAuthority("ROLE_MEMBER")));
        var pageable = PageRequest.of(0, 10);
        when(scopeService.isSuperAdmin(standard)).thenReturn(false);
        when(scopeService.scopedChurchIds(standard)).thenReturn(List.of(386L));
        Announcement legacyTargeted = targeted(true);
        legacyTargeted.setId(21L);
        legacyTargeted.setChurchId(386L);
        legacyTargeted.setChurchName("C386-21");
        legacyTargeted.setPriority(null);
        Announcement general = Announcement.builder()
                .id(22L)
                .churchId(386L)
                .churchName("C386-22")
                .title("T22")
                .content("c")
                .priority(Priority.LOW)
                .rolesAllowed(List.of("ROLE_MEMBER"))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .audience(Audience.ALL)
                .eligibleStandard(false)
                .deleted(false)
                .build();
        when(repository.findVisible(
                org.mockito.ArgumentMatchers.eq(List.of(386L)),
                org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.eq(false),
                org.mockito.ArgumentMatchers.eq(org.springframework.data.domain.Pageable.unpaged())))
                .thenReturn(new PageImpl<>(List.of(general, legacyTargeted)));

        var result = service.fetchAnnouncements(pageable, standard);

        assertThat(result.getContent()).hasSize(2);
        assertThat(result.getContent()).allMatch(response -> response.getPriority() != null);
        assertThat(result.getContent().stream().map(r -> r.getAudience()).toList())
                .containsExactlyInAnyOrder("ALL", "TARGETED");
        verify(repository).findVisible(
                org.mockito.ArgumentMatchers.eq(List.of(386L)),
                org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.eq(false),
                org.mockito.ArgumentMatchers.eq(org.springframework.data.domain.Pageable.unpaged()));
    }

    @Test
    void communicantListForChurch386IncludesAllAudiencesWithoutServerError() {
        Authentication communicant = new UsernamePasswordAuthenticationToken("saint", "n",
                List.of(new SimpleGrantedAuthority("TIER_VERIFIED_COMMUNICANT"),
                        new SimpleGrantedAuthority("ROLE_MEMBER")));
        var pageable = PageRequest.of(0, 10);
        when(scopeService.isSuperAdmin(communicant)).thenReturn(false);
        when(scopeService.scopedChurchIds(communicant)).thenReturn(List.of(386L));
        Announcement restricted = Announcement.builder()
                .id(31L)
                .churchId(386L)
                .churchName("C386-31")
                .title("T31")
                .content("c")
                .priority(null)
                .rolesAllowed(List.of("ROLE_MEMBER"))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .audience(Audience.COMMUNICANT_ONLY)
                .eligibleStandard(true)
                .deleted(false)
                .build();
        when(repository.findVisible(
                org.mockito.ArgumentMatchers.eq(List.of(386L)),
                org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.eq(org.springframework.data.domain.Pageable.unpaged())))
                .thenReturn(new PageImpl<>(List.of(restricted)));

        var result = service.fetchAnnouncements(pageable, communicant);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).getAudience()).isEqualTo("COMMUNICANT_ONLY");
        assertThat(result.getContent().get(0).getPriority()).isEqualTo("LOW");
        verify(repository).findVisible(
                org.mockito.ArgumentMatchers.eq(List.of(386L)),
                org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.eq(true),
                org.mockito.ArgumentMatchers.eq(org.springframework.data.domain.Pageable.unpaged()));
    }

    @Test
    void updateAppliesExplicitAudienceAndEligibility() {
        Announcement existing = Announcement.builder()
                .id(3L)
                .churchId(1L)
                .churchName("C1-3")
                .title("T3")
                .content("c")
                .priority(Priority.LOW)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .build();
        when(repository.findById(3L)).thenReturn(java.util.Optional.of(existing));
        when(scopeService.canAccessChurch(authentication, 1L)).thenReturn(true);
        when(repository.save(any(Announcement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        com.mikkytrionze.announcement.api.request.UpdateAnnouncementRequest request =
                com.mikkytrionze.announcement.api.request.UpdateAnnouncementRequest.builder()
                        .title("t3").content("c3").priority(Priority.LOW)
                        .rolesAllowed(List.of("MEMBER"))
                        .expiresAt(LocalDateTime.now().plusDays(1))
                        .audience(Audience.COMMUNICANT_ONLY)
                        .eligibleStandard(Boolean.TRUE)
                        .build();

        var response = service.updateAnnouncement(3L, request, authentication);

        assertThat(existing.getAudience()).isEqualTo(Audience.COMMUNICANT_ONLY);
        assertThat(existing.isEligibleStandard()).isTrue();
        assertThat(response.getAudience()).isEqualTo("COMMUNICANT_ONLY");
    }
}
