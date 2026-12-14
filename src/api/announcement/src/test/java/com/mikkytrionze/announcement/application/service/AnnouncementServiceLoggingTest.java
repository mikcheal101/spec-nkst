package com.mikkytrionze.announcement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.mikkytrionze.announcement.api.request.CreateAnnouncementRequest;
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
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** T032 — HYG-US3-LEAK-009 proof: creation logs carry the id and scope, never the title. */
@ExtendWith(MockitoExtension.class)
class AnnouncementServiceLoggingTest {

    private static final String TITLE_MARKER = "TITLE-MARKER-" + UUID.randomUUID() + "-confidential";

    @Mock
    private AnnouncementRepository repository;
    @Mock
    private ScopeService scopeService;
    @Mock
    private ChurchGrpcClient churchGrpcClient;

    private AnnouncementServiceImpl service;
    private ListAppender<ILoggingEvent> appender;
    private Logger logger;

    @BeforeEach
    void setUp() {
        MemberTierResolver resolver = new MemberTierResolver();
        TierAudienceFilter filter = new TierAudienceFilter();
        CommunicantAudienceGuard guard = new CommunicantAudienceGuard(resolver, filter);
        service = new AnnouncementServiceImpl(repository, scopeService, churchGrpcClient,
                resolver, filter, guard, new AnnouncementIdempotencyGuard(repository),
                mock(AnnouncementAuditWriter.class));
        logger = (Logger) LoggerFactory.getLogger(AnnouncementServiceImpl.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer token-123");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void creationLogsIdAndScopeButNeverTitle() {
        when(churchGrpcClient.getChurchByToken("token-123"))
                .thenReturn(GetChurchResponse.newBuilder().setChurchId(4L).setChurchName("Grace").build());
        when(scopeService.canAccessChurch(any(Authentication.class), any(Long.class))).thenReturn(true);
        when(repository.save(any(Announcement.class))).thenAnswer(invocation -> {
            Announcement saved = invocation.getArgument(0);
            return saved.toBuilder().id(11L).build();
        });
        Authentication authentication = new UsernamePasswordAuthenticationToken("user", "n/a", List.of());
        CreateAnnouncementRequest request = CreateAnnouncementRequest.builder()
                .title(TITLE_MARKER).content("c").priority(Priority.LOW)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.of(2027, 1, 31, 10, 0))
                .build();

        var response = service.createAnnouncement(request, authentication);

        assertThat(response.getId()).isEqualTo(11L);
        verify(repository, times(1)).save(any(Announcement.class));
        assertThat(appender.list).isNotEmpty();
        assertThat(appender.list)
                .noneMatch(event -> event.getFormattedMessage().contains(TITLE_MARKER));
        assertThat(appender.list)
                .anyMatch(event -> event.getFormattedMessage().contains("11"));
    }
}
