package com.mikkytrionze.announcement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.TestInfraConfig;
import com.mikkytrionze.announcement.api.request.CreateAnnouncementRequest;
import com.mikkytrionze.announcement.api.response.AnnouncementResponse;
import com.mikkytrionze.announcement.domain.grpc.ChurchGrpcClient;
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
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

/**
 * Idempotent create: a retry with the same idempotency key returns the same
 * record id without a second row, while simultaneous submissions without a
 * shared key keep one row and reject the loser with 409 Conflict.
 *
 * <p>Service-level idempotency: the guard now lives inside
 * {@code AnnouncementServiceImpl} and reads the {@code Idempotency-Key}
 * header, so both tests drive the service directly with distinct or
 * repeated header keys.
 */
@SpringBootTest(properties = {
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration"
})
@Import(TestInfraConfig.class)
class AnnouncementIdempotencyTest {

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

    @Test
    @Transactional
    void retryWithSameKeyReturnsSameRecord() {
        stubChurchAccess();
        String key = "idem-" + UUID.randomUUID();
        String title = "Retry carol " + UUID.randomUUID();
        long before = repository.count();
        bearerHeader("Bearer token-123", key);
        AnnouncementResponse first = service.createAnnouncement(validRequest(title), authentication);
        AnnouncementResponse second = service.createAnnouncement(validRequest(title), authentication);
        assertThat(first.getId()).isNotNull();
        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(repository.count()).isEqualTo(before + 1);
        assertThat(countWithTitle(title)).isEqualTo(1L);
    }

    @Test
    void simultaneousSubmissionsWithoutSharedKeyKeepOneRow() throws Exception {
        stubChurchAccess();
        String title = "Race carol " + UUID.randomUUID();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<AnnouncementResponse> first = pool.submit(racer(title, ready, go));
            Future<AnnouncementResponse> second = pool.submit(racer(title, ready, go));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            int created = 0;
            int conflicts = 0;
            for (Future<AnnouncementResponse> future : List.of(first, second)) {
                try {
                    assertThat(future.get(30, TimeUnit.SECONDS).getId()).isNotNull();
                    created++;
                } catch (ExecutionException rejected) {
                    assertThat(isConflict(rejected.getCause())).isTrue();
                    conflicts++;
                }
            }
            assertThat(created).isEqualTo(1);
            assertThat(conflicts).isEqualTo(1);
            assertThat(countWithTitle(title)).isEqualTo(1L);
        } finally {
            pool.shutdownNow();
        }
    }

    private Callable<AnnouncementResponse> racer(String title, CountDownLatch ready, CountDownLatch go) {
        String key = UUID.randomUUID().toString();
        return () -> {
            bearerHeader("Bearer token-123", key);
            try {
                ready.countDown();
                if (!go.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Start gate timed out");
                }
                return service.createAnnouncement(validRequest(title), authentication);
            } finally {
                RequestContextHolder.resetRequestAttributes();
            }
        };
    }

    private boolean isConflict(Throwable cause) {
        while (cause != null) {
            if (cause instanceof ResponseStatusException status) {
                return status.getStatusCode() == HttpStatus.CONFLICT;
            }
            cause = cause.getCause();
        }
        return false;
    }

    private long countWithTitle(String title) {
        return repository.findAll().stream()
                .filter(row -> title.equals(row.getTitle())).count();
    }

    private void bearerHeader(String value) {
        bearerHeader(value, null);
    }

    private void bearerHeader(String value, String idempotencyKey) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", value);
        if (idempotencyKey != null) {
            request.addHeader("Idempotency-Key", idempotencyKey);
        }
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
}
