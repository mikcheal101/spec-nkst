package com.mikkytrionze.churchmanagement.member.integration;

import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.api.request.MemberRequest;
import com.mikkytrionze.churchmanagement.member.api.response.MemberCreateResponse;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.churchmanagement.member.domain.service.MemberService;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient;
import com.mikkytrionze.churchmanagement.member.infrastructure.credentials.CredentialProvisioningClient.ProvisionResult;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberEventOutbox;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberOutboxEvent;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberOutboxLease;
import com.mikkytrionze.churchmanagement.member.infrastructure.messaging.outbox.MemberOutboxRepository;
import com.mikkytrionze.churchmanagement.shared.exception.ConflictException;
import com.mikkytrionze.churchmanagement.shared.security.SecurityUtils;
import com.mikkytrionze.member.application.dto.MemberCreatedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * US2/T052. Real MySQL/Liquibase context: proves the member row and the outbox row commit
 * together before any provisioning call, that a rollback leaves nothing behind, that the
 * outbox lease serializes publishers, and that the immutable {@code event_id} survives into
 * the published payload for consumer dedup.
 */
@Testcontainers
@SpringBootTest(properties = {
        "spring.jpa.show-sql=false",
        "spring.liquibase.enabled=true",
        "spring.jpa.hibernate.ddl-auto=update",
        "members.outbox.dispatch-delay-ms=3600000",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@Import(TestCacheConfig.class)
class MemberProvisioningTransactionTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withCommand("--log-bin-trust-function-creators=1")
            .withDatabaseName("church_member_provisioning")
            .withUsername("provisioning")
            .withPassword("provisioning");

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.MySQLDialect");
    }

    private static final String CANONICAL = "08012345678";

    @Autowired
    private MemberService memberService;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private MemberOutboxRepository outboxRepository;
    @Autowired
    private MemberOutboxLease outboxLease;
    @Autowired
    private ChurchRepository churchRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private CredentialProvisioningClient credentialProvisioningClient;
    @MockitoBean
    private MemberEventPublisher memberEventPublisher;
    @MockitoBean
    private SecurityUtils securityUtils;
    @MockitoSpyBean
    private MemberEventOutbox memberEventOutbox;

    private Church church;

    @BeforeEach
    void setUp() {
        outboxRepository.deleteAll();
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        church = churchRepository.save(Church.builder()
                .name("PROVISIONING-CHURCH").address("1 Main St").status("ACTIVE")
                .churchType("PARENT").build());
        when(credentialProvisioningClient.provision(anyLong(), anyString(), anyList()))
                .thenReturn(new ProvisionResult("ISSUED", CANONICAL, "Temp!Passw0rd1",
                        Instant.now().plusSeconds(30L * 24 * 3600), false, null));
        clearInvocations(credentialProvisioningClient, memberEventPublisher);
    }

    private MemberRequest request(String tel) {
        return MemberRequest.builder()
                .firstName("John").lastName("Doe").middleName("M")
                .tel(tel).gender("MALE").emailAddress("john@example.com")
                .churchId(church.getId()).isBaptised(false).build();
    }

    private MemberOutboxEvent onlyOutboxRow() {
        List<MemberOutboxEvent> rows = outboxRepository.findAll();
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    @Test
    void memberAndOutboxCommitBeforeProvisioningAndShareOneEventId() {
        MemberCreateResponse response = memberService.saveMember(request("0801 234 5678"));

        assertThat(response.getId()).isNotNull();
        assertThat(response.getCredentialStatus()).isEqualTo("ISSUED");
        assertThat(response.getCredential()).isNotNull();
        assertThat(response.getCredential().temporaryPassword()).isEqualTo("Temp!Passw0rd1");
        assertThat(response.getTel()).isEqualTo(CANONICAL);

        MemberOutboxEvent row = onlyOutboxRow();
        assertThat(row.getStatus()).isEqualTo(MemberOutboxEvent.Status.SENT);
        assertThat(UUID.fromString(row.getEventId())).isNotNull();
        assertThat(row.getPayload()).contains(row.getEventId());

        ArgumentCaptor<MemberCreatedEvent> published = ArgumentCaptor.forClass(MemberCreatedEvent.class);
        verify(memberEventPublisher).publishMemberCreated(published.capture());
        assertThat(published.getValue().getEventId()).isEqualTo(row.getEventId());
        assertThat(published.getValue().getMemberId()).isEqualTo(response.getId());
        assertThat(published.getValue().getUsername()).isEqualTo(CANONICAL);
    }

    @Test
    void provisioningIsCalledOnlyAfterTheMemberAndOutboxAreCommitted() {
        when(credentialProvisioningClient.provision(anyLong(), anyString(), anyList()))
                .thenAnswer(invocation -> {
                    Long memberId = invocation.getArgument(0);
                    // Separate transactions can see both committed rows here.
                    assertThat(memberRepository.findById(memberId)).isPresent();
                    assertThat(outboxRepository.findAll())
                            .anyMatch(row -> memberId.equals(row.getMemberId()));
                    return new ProvisionResult("ISSUED", CANONICAL, "Temp!Passw0rd2",
                            Instant.now().plusSeconds(3600), false, null);
                });

        MemberCreateResponse response = memberService.saveMember(request("08012345678"));

        assertThat(response.getCredentialStatus()).isEqualTo("ISSUED");
        verify(credentialProvisioningClient).provision(eq(response.getId()), eq(CANONICAL), anyList());
    }

    @Test
    void authAccountExistsBeforeTheMemberCreatedEventIsPublished() {
        MemberCreateResponse response = memberService.saveMember(request("08012345678"));

        InOrder order = inOrder(credentialProvisioningClient, memberEventPublisher);
        order.verify(credentialProvisioningClient)
                .provision(eq(response.getId()), eq(CANONICAL), anyList());
        order.verify(memberEventPublisher).publishMemberCreated(any(MemberCreatedEvent.class));
    }

    @Test
    void brokerFailureLeavesTheOutboxRowPendingButKeepsTheMember() {
        doThrow(new RuntimeException("broker down")).when(memberEventPublisher)
                .publishMemberCreated(any(MemberCreatedEvent.class));

        MemberCreateResponse response = memberService.saveMember(request("08012345678"));

        assertThat(memberRepository.findById(response.getId())).isPresent();
        MemberOutboxEvent row = onlyOutboxRow();
        assertThat(row.getStatus()).isEqualTo(MemberOutboxEvent.Status.PENDING);
        assertThat(row.getAttempts()).isEqualTo(1);
        assertThat(row.getLastError()).contains("broker down");
        verify(credentialProvisioningClient).provision(eq(response.getId()), eq(CANONICAL), anyList());
    }

    @Test
    void memberRollbackLeavesNoMemberNoOutboxAndNoProvisioningCall() {
        doThrow(new RuntimeException("outbox insert failed")).when(memberEventOutbox)
                .enqueueMemberCreated(anyLong(), anyString(), anyList());

        assertThatThrownBy(() -> memberService.saveMember(request("08012345678")))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("outbox insert failed");

        assertThat(memberRepository.findAll()).isEmpty();
        assertThat(outboxRepository.findAll()).isEmpty();
        verify(credentialProvisioningClient, never()).provision(anyLong(), anyString(), anyList());
        verify(memberEventPublisher, never()).publishMemberCreated(any());
    }

    @Test
    void provisioningFailureAfterCommitLeavesMemberSavedWithFailedStatus() {
        when(credentialProvisioningClient.provision(anyLong(), anyString(), anyList()))
                .thenReturn(ProvisionResult.failed("IDENTITY_CONFLICT"));

        MemberCreateResponse response = memberService.saveMember(request("08012345678"));

        assertThat(response.getCredentialStatus()).isEqualTo("FAILED");
        assertThat(response.getCredential()).isNull();
        assertThat(response.getCredentialError()).isNotNull();
        assertThat(response.getCredentialError().code()).isEqualTo("IDENTITY_CONFLICT");
        assertThat(memberRepository.findById(response.getId())).isPresent();
        assertThat(onlyOutboxRow().getStatus()).isEqualTo(MemberOutboxEvent.Status.SENT);
    }

    @Test
    void concurrentDispatchersPublishTheSameRowOnlyOnce() throws Exception {
        MemberCreateResponse response = memberService.saveMember(request("08012345678"));
        clearInvocations(memberEventPublisher);
        // Reset the row to PENDING so the concurrent dispatchers race for the lease.
        MemberOutboxEvent row = onlyOutboxRow();
        row.setStatus(MemberOutboxEvent.Status.PENDING);
        row.setAttempts(0);
        row.setClaimedAt(null);
        row.setClaimedBy(null);
        row.setSentAt(null);
        outboxRepository.saveAndFlush(row);

        int threads = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(10, TimeUnit.SECONDS);
                    return memberEventOutbox.dispatchPending();
                }));
            }
            ready.await(10, TimeUnit.SECONDS);
            start.countDown();
            int totalClaims = 0;
            for (Future<Integer> future : futures) {
                totalClaims += future.get(30, TimeUnit.SECONDS);
            }
            assertThat(totalClaims).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }

        verify(memberEventPublisher, times(1)).publishMemberCreated(any(MemberCreatedEvent.class));
        assertThat(memberRepository.findById(response.getId())).isPresent();
        assertThat(onlyOutboxRow().getStatus()).isEqualTo(MemberOutboxEvent.Status.SENT);
    }

    @Test
    void retryAfterLeaseExpiryPublishesOnce() throws Exception {
        MemberCreateResponse response = memberService.saveMember(request("08012345678"));
        clearInvocations(memberEventPublisher);
        MemberOutboxEvent row = onlyOutboxRow();
        row.setStatus(MemberOutboxEvent.Status.PENDING);
        row.setClaimedAt(null);
        row.setClaimedBy(null);
        outboxRepository.saveAndFlush(row);

        Instant firstClaimAt = Instant.now();
        MemberOutboxEvent claimed = outboxLease.claim(row.getId(), firstClaimAt,
                firstClaimAt.minusSeconds(60), "worker-a");
        assertThat(claimed).isNotNull();
        assertThat(claimed.getClaimedBy()).isEqualTo("worker-a");

        // Simulate the lease expiring while the first dispatch never finalized.
        claimed.setClaimedAt(Instant.now().minusSeconds(120));
        outboxRepository.saveAndFlush(claimed);

        assertThat(memberEventOutbox.dispatchPending()).isEqualTo(1);

        verify(memberEventPublisher, times(1)).publishMemberCreated(any(MemberCreatedEvent.class));
        assertThat(memberRepository.findById(response.getId())).isPresent();
        assertThat(onlyOutboxRow().getStatus()).isEqualTo(MemberOutboxEvent.Status.SENT);
    }

    @Test
    void retryUsesCanonicalUsernameAndNeverReturnsPlaintext() {
        MemberCreateResponse created = memberService.saveMember(request("08012345678"));
        clearInvocations(credentialProvisioningClient, memberEventPublisher);
        when(credentialProvisioningClient.provision(anyLong(), anyString(), anyList()))
                .thenReturn(new ProvisionResult("ISSUED", CANONICAL, null,
                        Instant.now().plusSeconds(3600), true, null));
        when(credentialProvisioningClient.relink(anyLong(), anyString())).thenReturn(true);

        com.mikkytrionze.churchmanagement.member.api.response.CredentialStatusResponse retried =
                memberService.retryCredential(created.getId());

        assertThat(retried.credentialStatus()).isEqualTo("ISSUED");
        assertThat(retried.memberId()).isEqualTo(created.getId());
        verify(credentialProvisioningClient).provision(eq(created.getId()), eq(CANONICAL), anyList());
        verify(credentialProvisioningClient).relink(eq(created.getId()), eq(CANONICAL));
        assertThat(memberRepository.findAll()).hasSize(1);
        verify(memberEventPublisher, never()).publishMemberCreated(any());
    }

    @Test
    void duplicateCanonicalPhoneReturnsConflictWithoutProvisioning() {
        memberRepository.saveAndFlush(Member.builder()
                .tel(CANONICAL).firstName("Existing").lastName("Member")
                .gender(Gender.MALE).isBaptised(false).church(church)
                .emailAddress("existing@example.com").build());

        assertThatThrownBy(() -> memberService.saveMember(request("0801-234-5678")))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("canonical phone");

        assertThat(memberRepository.findAll()).hasSize(1);
        assertThat(outboxRepository.findAll()).isEmpty();
        verify(credentialProvisioningClient, never()).provision(anyLong(), anyString(), anyList());
    }

    @Test
    void enqueueIsRejectedWithoutAMemberIdInsideTheTransaction() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> template.execute(status ->
                memberEventOutbox.enqueueMemberCreated(null, CANONICAL, List.of("MEMBER_UNBAPTISED"))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(outboxRepository.findAll()).isEmpty();
    }
}
