package com.mikkytrionze.churchmanagement.member.api;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse;
import com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient.ProvisionResult;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * US4/T103. Concurrent creates for the same canonical phone must resolve to exactly one member
 * and one truthful {@code 409 MEMBER_PHONE_CONFLICT}; the rejected attempt must never provision
 * a second identity or credential.
 */
@SpringBootTest(properties = {
        "spring.jpa.show-sql=false",
        "members.outbox.dispatch-delay-ms=3600000",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@Import(TestCacheConfig.class)
class MemberConflictTest {

    private static final String CANONICAL = "08012345678";

    @Autowired
    private MemberService memberService;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ChurchRepository churchRepository;

    @MockitoBean
    private CredentialProvisioningClient credentialProvisioningClient;
    @MockitoBean
    private MemberEventPublisher memberEventPublisher;
    @MockitoBean
    private SecurityUtils securityUtils;

    private Church church;
    private ExecutorService pool;

    @BeforeEach
    void setUp() {
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        church = churchRepository.save(Church.builder()
                .name("CONFLICT-CHURCH").address("1 Main St").status("ACTIVE")
                .churchType("PARENT").build());
        when(credentialProvisioningClient.provision(anyLong(), anyString(), anyList()))
                .thenReturn(new ProvisionResult("ISSUED", CANONICAL, "Temp!Passw0rd1",
                        Instant.now().plusSeconds(30L * 24 * 3600), false, null));
        clearInvocations(credentialProvisioningClient);
        pool = Executors.newFixedThreadPool(2);
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private MemberRequest request(String tel, String email) {
        return MemberRequest.builder()
                .firstName("John").lastName("Doe").middleName("M")
                .tel(tel).gender("MALE").emailAddress(email)
                .churchId(church.getId()).isBaptised(false).build();
    }

    private Object attempt(MemberRequest request, CountDownLatch start) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        try {
            return memberService.saveMember(request);
        } catch (RuntimeException conflict) {
            return conflict;
        }
    }

    @Test
    void concurrentCreatesWithSameCanonicalPhoneYieldOneMemberAndOneConflict() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Object>> futures = new ArrayList<>();
        futures.add(pool.submit(() -> attempt(request("0801-234-5678", "john1@example.com"), start)));
        futures.add(pool.submit(() -> attempt(request("080 1234 5678", "john2@example.com"), start)));

        start.countDown();

        List<Object> results = new ArrayList<>();
        for (Future<Object> future : futures) {
            results.add(future.get(15, TimeUnit.SECONDS));
        }

        List<MemberCreateResponse> created = results.stream()
                .filter(MemberCreateResponse.class::isInstance)
                .map(MemberCreateResponse.class::cast)
                .toList();
        List<ConflictException> conflicts = results.stream()
                .filter(ConflictException.class::isInstance)
                .map(ConflictException.class::cast)
                .toList();

        assertThat(created).hasSize(1);
        assertThat(conflicts).hasSize(1);
        assertThat(conflicts.get(0).getCode()).isEqualTo("MEMBER_PHONE_CONFLICT");
        assertThat(memberRepository.count()).isEqualTo(1);
        // The rejected attempt must not create a second identity/credential.
        verify(credentialProvisioningClient, times(1))
                .provision(anyLong(), eq(CANONICAL), anyList());
    }
}
