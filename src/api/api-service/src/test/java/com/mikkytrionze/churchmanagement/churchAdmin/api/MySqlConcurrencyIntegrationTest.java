package com.mikkytrionze.churchmanagement.churchAdmin.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.gateway.ChurchAdminEventPublisher;
import org.springframework.security.core.authority.AuthorityUtils;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.ChurchAdminOutboxRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentAuditRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T089 - proves the generated-column unique keys from Liquibase 011/012 are
 * enforced by a real MySQL server under concurrent requests. The H2 create-drop
 * test context cannot enforce those generated keys, so this test uses a
 * Testcontainers MySQL instance with the full Liquibase master changelog.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.show-sql=false",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class MySqlConcurrencyIntegrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("church_race_test")
            .withUsername("race")
            .withPassword("race");

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.MySQLDialect");
        // Liquibase declares identity_seq as a sequence (a no-op on MySQL), while
        // the running stack relies on Hibernate ddl-auto to materialize it.
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "update");
        registry.add("spring.liquibase.enabled", () -> "true");
    }

    @Autowired MockMvc mockMvc;
    @Autowired ChurchRepository churchRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired SubChurchAdminAssignmentRepository assignmentRepository;
    @Autowired SubChurchAdminAssignmentAuditRepository assignmentAuditRepository;
    @Autowired ChurchAdminOutboxRepository outboxRepository;

    @MockitoBean
    private ChurchAdminEventPublisher churchAdminEventPublisher;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    Church parent;
    Church sub;

    @BeforeEach
    void setUp() {
        outboxRepository.deleteAll();
        assignmentAuditRepository.deleteAll();
        assignmentRepository.deleteAll();
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        parent = churchRepository.save(Church.builder()
                .name("RACE-PARENT").address("A").status("ACTIVE").churchType("PARENT").build());
        sub = churchRepository.save(Church.builder()
                .name("RACE-SUB").address("B").status("ACTIVE").churchType("SUB_CHURCH").parentChurch(parent).build());
    }

    private List<Integer> runConcurrently(Callable<Integer> call) throws Exception {
        int threads = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            CountDownLatch ready = new CountDownLatch(threads);
            CountDownLatch start = new CountDownLatch(1);
            Callable<Integer> synchronizedCall = () -> {
                ready.countDown();
                start.await(10, TimeUnit.SECONDS);
                return call.call();
            };
            Future<Integer> first = executor.submit(synchronizedCall);
            Future<Integer> second = executor.submit(synchronizedCall);
            ready.await(10, TimeUnit.SECONDS);
            start.countDown();
            return List.of(first.get(60, TimeUnit.SECONDS), second.get(60, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentDuplicateSubChurchCreation_oneConflictNoPartialWrite() throws Exception {
        String body = objectMapper.writeValueAsString(Map.of(
                "name", "RACE-CHILD",
                "address", "Race Address",
                "parentChurchId", parent.getId()));

        List<Integer> statuses = runConcurrently(() -> mockMvc.perform(post("/api/v1/churches")
                        .with(user("race-admin").authorities(AuthorityUtils.createAuthorityList("ROLE_SUPER_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getStatus());

        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(churchRepository.findAll().stream()
                .filter(church -> "RACE-CHILD".equals(church.getName())).count()).isEqualTo(1);
    }

    @Test
    void concurrentDuplicateAssignment_oneConflictNoPartialWrite() throws Exception {
        memberRepository.save(Member.builder().tel("race").firstName("Race").lastName("Assignee")
                .gender(Gender.MALE).emailAddress("race@x.test").church(sub).userId(909L)
                .isBaptised(false).build());
        String body = objectMapper.writeValueAsString(Map.of("assigneeUserId", 909L, "reason", "race"));

        List<Integer> statuses = runConcurrently(() -> mockMvc.perform(
                        post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                                .with(user("race-admin").authorities(AuthorityUtils.createAuthorityList("ROLE_SUPER_ADMIN", "CAN_UPDATE_CHURCH")))
                                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn().getResponse().getStatus());

        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
        assertThat(assignmentRepository.findByChurchIdAndAssigneeUserIdAndStatus(
                sub.getId(), 909L, SubChurchAdminAssignment.Status.ACTIVE)).isPresent();
        assertThat(assignmentRepository.findByChurchIdOrderByCreatedAtDesc(sub.getId()).stream()
                .filter(assignment -> assignment.getStatus() == SubChurchAdminAssignment.Status.ACTIVE
                        && assignment.getAssigneeUserId().equals(909L)).count()).isEqualTo(1);
        assertThat(assignmentAuditRepository.findAll()).hasSize(2);
        assertThat(assignmentAuditRepository.findAll())
                .filteredOn(audit -> "ASSIGN".equals(audit.getActionType())
                        && "FAILURE".equals(audit.getOutcome())
                        && "ASSIGNMENT_DUPLICATE".equals(audit.getReasonCode()))
                .hasSize(1);
        assertThat(assignmentAuditRepository.findAll())
                .filteredOn(audit -> "ASSIGN".equals(audit.getActionType())
                        && "SUCCESS".equals(audit.getOutcome())
                        && audit.getReasonCode() == null)
                .hasSize(1);
    }
}
