package com.mikkytrionze.announcement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.TestInfraConfig;
import com.mikkytrionze.announcement.api.request.CreateAnnouncementRequest;
import com.mikkytrionze.announcement.api.response.AnnouncementResponse;
import com.mikkytrionze.announcement.domain.grpc.ChurchGrpcClient;
import com.mikkytrionze.announcement.domain.model.Announcement;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Create path persistence: roles and expiry survive a real repository round trip. */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration"
})
@Import(TestInfraConfig.class)
@Transactional
class AnnouncementCreatePersistenceTest {

    @Autowired
    private AnnouncementRepository repository;

    @MockitoBean
    private ScopeService scopeService;

    @MockitoBean
    private ChurchGrpcClient churchGrpcClient;

    private AnnouncementServiceImpl service;
    private Authentication authentication;

    @BeforeEach
    void setUp() {
        MemberTierResolver resolver = new MemberTierResolver();
        TierAudienceFilter filter = new TierAudienceFilter();
        service = new AnnouncementServiceImpl(repository, scopeService, churchGrpcClient,
                resolver, filter, new CommunicantAudienceGuard(resolver, filter),
                new AnnouncementIdempotencyGuard(repository), mock(AnnouncementAuditWriter.class));
        authentication = new UsernamePasswordAuthenticationToken("user", "n/a", List.of());
        bearerHeader("Bearer token-123");
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    private void bearerHeader(String value) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", value);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private void stubChurchAccess() {
        when(churchGrpcClient.getChurchByToken("token-123"))
                .thenReturn(GetChurchResponse.newBuilder().setChurchId(4L).setChurchName("Grace").build());
        when(scopeService.canAccessChurch(authentication, 4L)).thenReturn(true);
    }

    private CreateAnnouncementRequest validRequest(String title) {
        return CreateAnnouncementRequest.builder()
                .title(title)
                .content("Doors open at nine")
                .priority(Priority.HIGH)
                .rolesAllowed(List.of("MEMBER", "ADMIN"))
                .expiresAt(LocalDateTime.of(2027, 1, 31, 10, 0))
                .build();
    }

    @Test
    void validPayloadPersistsRolesAndExpiry() {
        stubChurchAccess();
        AnnouncementResponse response = service.createAnnouncement(validRequest("Persisted launch"), authentication);

        assertThat(response.getId()).isNotNull();
        Announcement stored = repository.findById(response.getId()).orElseThrow();
        assertThat(stored.getRolesAllowed()).containsExactly("MEMBER", "ADMIN");
        assertThat(stored.getExpiresAt()).isEqualTo(LocalDateTime.of(2027, 1, 31, 10, 0));
    }

    @Test
    void blankOnlyRolesAreRejectedBeforeSave() {
        stubChurchAccess();
        long before = repository.count();
        CreateAnnouncementRequest request = validRequest("Blank roles rejected");
        request.setRolesAllowed(List.of("  ", ""));

        assertThatThrownBy(() -> service.createAnnouncement(request, authentication))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(repository.count()).isEqualTo(before);
    }

    @Test
    void missingBearerTokenStillFailsClosed() {
        RequestContextHolder.resetRequestAttributes();

        assertThatThrownBy(() -> service.createAnnouncement(validRequest("No token launch"), authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void storedRolesSurviveReload() {
        stubChurchAccess();
        AnnouncementResponse response = service.createAnnouncement(validRequest("Reloaded launch"), authentication);

        Optional<Announcement> reloaded = repository.findById(response.getId());

        assertThat(reloaded).isPresent();
        assertThat(reloaded.get().getRolesAllowed()).containsExactly("MEMBER", "ADMIN");
    }
}
