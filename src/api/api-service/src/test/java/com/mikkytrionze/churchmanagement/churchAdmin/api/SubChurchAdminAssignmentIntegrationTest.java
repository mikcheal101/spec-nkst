package com.mikkytrionze.churchmanagement.churchAdmin.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mikkytrionze.churchmanagement.TestCacheConfig;
import com.mikkytrionze.churchmanagement.church.api.request.ChurchRequest;
import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.model.UserChurchScope;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.church.domain.repository.UserChurchScopeRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.api.request.SubChurchAdminAssignmentRequest;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignment;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.SubChurchAdminAssignmentAudit;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentAuditRepository;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.repository.SubChurchAdminAssignmentRepository;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import com.mikkytrionze.infrastructure.jwt.JwtUtil;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.*;
import org.assertj.core.api.ListAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import com.mikkytrionze.churchmanagement.member.domain.gateway.MemberEventPublisher;
import com.mikkytrionze.churchmanagement.churchAdmin.domain.gateway.ChurchAdminEventPublisher;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
@AutoConfigureMockMvc
@Import(TestCacheConfig.class)
class SubChurchAdminAssignmentIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired JwtUtil jwtUtil;
    @Autowired ChurchRepository churchRepository;
    @Autowired MemberRepository memberRepository;
    @Autowired UserChurchScopeRepository scopeRepository;
    @Autowired SubChurchAdminAssignmentRepository assignmentRepository;
    @Autowired SubChurchAdminAssignmentAuditRepository assignmentAuditRepository;
    @Autowired JdbcTemplate jdbcTemplate;
    @MockitoBean MemberEventPublisher memberEventPublisher;
    @MockitoBean ChurchAdminEventPublisher churchAdminEventPublisher;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    Church parent; Church sub; Church outside;
    Member actor; Member assignee;

    @BeforeEach
    void setUp() {
        // H2 create-drop does not apply Liquibase 012's generated-column unique key. Add
        // an equivalent test-only key so the concurrent duplicate test asserts the real
        // production invariant instead of relying on timing.
        try {
            jdbcTemplate.execute("alter table subchurch_admin_assignments "
                    + "add column active_church_assignee_key varchar(255) generated always as "
                    + "(case when status = 'ACTIVE' then concat(church_id, ':', assignee_user_id) end)");
        } catch (org.springframework.jdbc.BadSqlGrammarException ignored) {
            // Column already exists from a previous test in the same H2 context.
        }
        jdbcTemplate.execute("create unique index if not exists uk_scaa_active_church_assignee_h2 "
                + "on subchurch_admin_assignments(active_church_assignee_key)");

        // Child churches and soft-deleted rows are not visible to repository deleteAll(),
        // so clean the tables bottom-up to keep each test deterministic.
        jdbcTemplate.update("delete from church_admin_outbox_events");
        jdbcTemplate.update("delete from subchurch_admin_assignment_audit");
        jdbcTemplate.update("delete from subchurch_admin_assignments");
        jdbcTemplate.update("delete from user_church_scopes");
        jdbcTemplate.update("delete from members");
        jdbcTemplate.update("update churches set church_id = null");
        jdbcTemplate.update("delete from churches");
        parent = churchRepository.save(Church.builder().name("PARENT").address("A").status("ACTIVE").churchType("PARENT").build());
        sub = churchRepository.save(Church.builder().name("SUB").address("B").status("ACTIVE").churchType("SUB_CHURCH").parentChurch(parent).build());
        outside = churchRepository.save(Church.builder().name("OUT").address("C").status("ACTIVE").churchType("PARENT").build());
        actor = memberRepository.save(Member.builder().tel("actor").firstName("A").lastName("Ctor").gender(Gender.MALE).emailAddress("a@x.test").church(parent).userId(10L).isBaptised(false).build());
        assignee = memberRepository.save(Member.builder().tel("assignee").firstName("As").lastName("Signee").gender(Gender.MALE).emailAddress("s@x.test").church(sub).userId(20L).isBaptised(false).build());
        scopeRepository.save(UserChurchScope.builder().userId(10L).church(parent).build());
    }

    String token(long uid, long churchId, String... auths) {
        return jwtUtil.generateToken("user" + uid, 3600_000L, "access", Map.of(
                "uid", uid, "churchId", churchId, "perm_epoch", 0L, "jti", "jti-" + UUID.randomUUID(), "authorities", List.of(auths)));
    }

    @Test
    void createListChangeRemove_fullLifecycle_contractPaths() throws Exception {
        String tok = token(10L, parent.getId(), "CAN_UPDATE_CHURCH", "CAN_READ_CHURCH");

        String createBody = objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(20L, "assign"));
        String created = mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON).content(createBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.churchId").value(sub.getId()))
                .andExpect(jsonPath("$.assigneeUserId").value(20))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.scopeType").value("SUB_CHURCH_HIERARCHY"))
                .andReturn().getResponse().getContentAsString();
        long assignmentId = objectMapper.readTree(created).get("assignmentId").asLong();

        mockMvc.perform(get("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                        .header("Authorization", "Bearer " + tok))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].assignmentId").value(assignmentId))
                .andExpect(jsonPath("$[0].assigneeUserId").value(20));

        Member next = memberRepository.save(Member.builder().tel("next").firstName("N").lastName("Ext").gender(Gender.MALE).emailAddress("n@x.test").church(sub).userId(21L).isBaptised(false).build());
        String changed = mockMvc.perform(put("/api/v1/churches/{churchId}/admin-assignments/{id}", sub.getId(), assignmentId)
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(21L, "reassign"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeUserId").value(21))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();
        long activeAssignmentId = objectMapper.readTree(changed).get("assignmentId").asLong();

        mockMvc.perform(delete("/api/v1/churches/{churchId}/admin-assignments/{id}", sub.getId(), activeAssignmentId)
                        .header("Authorization", "Bearer " + tok))
                .andExpect(status().isNoContent());

        assertThat(assignmentRepository.findByChurchIdAndAssigneeUserIdAndStatus(sub.getId(), 21L, SubChurchAdminAssignment.Status.ACTIVE)).isEmpty();
    }

    @Test
    void staleScope_removedAfterPageLoad_returns403_andNoPartialWrite() throws Exception {
        String tok = token(10L, parent.getId(), "CAN_UPDATE_CHURCH", "CAN_READ_CHURCH");

        // Simulate page load: list works before scope removal
        mockMvc.perform(get("/api/v1/churches/{churchId}/admin-assignments", sub.getId()).header("Authorization", "Bearer " + tok))
                .andExpect(status().isOk());

        // Scope removed after page load / stale token context
        scopeRepository.deleteAll();

        mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(20L, "stale"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());

        assertThat(assignmentRepository.findByChurchIdOrderByCreatedAtDesc(sub.getId())).isEmpty();
    }

    @Test
    void duplicateAssignment_concurrentRequests_conflictAndNoPartialWrite() throws Exception {
        String tok = token(10L, parent.getId(), "CAN_UPDATE_CHURCH");
        String body = objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(20L, "dup"));

        int threads = 2;
        ExecutorService es = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> call = () -> {
            ready.countDown();
            start.await(5, TimeUnit.SECONDS);
            return mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                            .header("Authorization", "Bearer " + tok)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andReturn().getResponse().getStatus();
        };
        Future<Integer> f1 = es.submit(call);
        Future<Integer> f2 = es.submit(call);
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        int s1 = f1.get(20, TimeUnit.SECONDS);
        int s2 = f2.get(20, TimeUnit.SECONDS);
        es.shutdownNow();

        assertThat(List.of(s1, s2)).containsExactlyInAnyOrder(201, 409);
        long active = assignmentRepository.findByChurchIdOrderByCreatedAtDesc(sub.getId()).stream()
                .filter(a -> a.getStatus() == SubChurchAdminAssignment.Status.ACTIVE && a.getAssigneeUserId().equals(20L)).count();
        assertThat(active).isEqualTo(1);
    }

    @Test
    void outOfHierarchy_andManagedParent_denied_noPartialWrite() throws Exception {
        String tok = token(10L, parent.getId(), "CAN_UPDATE_CHURCH");
        String body = objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(20L, "deny"));

        mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", outside.getId())
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", parent.getId())
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());

        assertThat(assignmentRepository.findAll()).isEmpty();
    }

    @Test
    void assigneeOutsideTargetChurchSubtree_isRejectedWithNoAssignment() throws Exception {
        String tok = token(10L, parent.getId(), "CAN_UPDATE_CHURCH");
        Member outsideMember = memberRepository.save(Member.builder()
                .tel("outside-member").firstName("Out").lastName("Side").gender(Gender.MALE)
                .emailAddress("outside@x.test").church(outside).userId(30L).isBaptised(false).build());

        clearInvocations(churchAdminEventPublisher);
        mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new SubChurchAdminAssignmentRequest(outsideMember.getUserId(), "outside subtree"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.message").value("Assignee must belong to the target church hierarchy/subtree"));

        assertThat(assignmentRepository.findAll()).isEmpty();
        assertThat(assignmentAuditRepository.findAll()).hasSize(1);
        auditsMatching(sub.getId(), "ASSIGN", "FAILURE", "ASSIGNEE_INELIGIBLE").hasSize(1);
        assertThat(outboxRowCount()).isZero();
        verifyNoInteractions(churchAdminEventPublisher);
    }

    @Test
    void activeAssignment_grantsAssigneeDelegatedScopeOverSubChurchAndDescendants() throws Exception {
        String actorToken = token(10L, parent.getId(), "CAN_UPDATE_CHURCH", "CAN_READ_CHURCH");
        mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                        .header("Authorization", "Bearer " + actorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(20L, "delegate"))))
                .andExpect(status().isCreated());

        // Delegation is authoritative from the assignment row: no user_church_scope was granted to the assignee.
        assertThat(scopeRepository.findByUserId(20L)).isEmpty();

        String assigneeToken = token(20L, sub.getId(), "CAN_CREATE_CHURCH", "CAN_READ_CHURCH", "CAN_UPDATE_CHURCH");
        String createdChild = mockMvc.perform(post("/api/v1/churches")
                        .header("Authorization", "Bearer " + assigneeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ChurchRequest.builder()
                                .name("DELEGATED CHILD").address("D").parentChurchId(sub.getId()).build())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long delegatedChildId = objectMapper.readTree(createdChild).get("id").asLong();
        Church delegatedChild = churchRepository.findById(delegatedChildId).orElseThrow();

        Member secondAssignee = memberRepository.save(Member.builder().tel("second").firstName("Se").lastName("Cond")
                .gender(Gender.MALE).emailAddress("second@x.test").church(delegatedChild).userId(21L).isBaptised(false).build());
        mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", delegatedChildId)
                        .header("Authorization", "Bearer " + assigneeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(secondAssignee.getUserId(), "delegate descendant"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.assigneeUserId").value(21));

        mockMvc.perform(get("/api/v1/churches/church-admins/{churchId}", sub.getId())
                        .header("Authorization", "Bearer " + assigneeToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/churches")
                        .header("Authorization", "Bearer " + assigneeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ChurchRequest.builder()
                                .name("OUTSIDE CHILD").address("O").parentChurchId(outside.getId()).build())))
                .andExpect(status().isForbidden());
    }

    @Test
    void removedAssignment_revokesDelegatedScope() throws Exception {
        String actorToken = token(10L, parent.getId(), "CAN_UPDATE_CHURCH", "CAN_READ_CHURCH");
        String created = mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                        .header("Authorization", "Bearer " + actorToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(20L, "delegate"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long assignmentId = objectMapper.readTree(created).get("assignmentId").asLong();

        mockMvc.perform(delete("/api/v1/churches/{churchId}/admin-assignments/{id}", sub.getId(), assignmentId)
                        .header("Authorization", "Bearer " + actorToken))
                .andExpect(status().isNoContent());

        String assigneeToken = token(20L, sub.getId(), "CAN_CREATE_CHURCH", "CAN_READ_CHURCH");
        mockMvc.perform(post("/api/v1/churches")
                        .header("Authorization", "Bearer " + assigneeToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ChurchRequest.builder()
                                .name("REVOKED CHILD").address("R").parentChurchId(sub.getId()).build())))
                .andExpect(status().isForbidden());
    }

    @Test
    void fetchProspectiveAdmins_outOfHierarchy_returns403() throws Exception {
        String tok = token(10L, parent.getId(), "CAN_UPDATE_CHURCH");

        mockMvc.perform(get("/api/v1/churches/church-admins/{churchId}", outside.getId())
                        .header("Authorization", "Bearer " + tok))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));
    }

    @Test
    void assignmentTarget_deletedBetweenSelectionAndSubmission_returns404AndAudits() throws Exception {
        sub.setDeleted(true);
        churchRepository.saveAndFlush(sub);
        String tok = token(10L, parent.getId(), "CAN_UPDATE_CHURCH");

        mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(20L, "deleted target"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        assertThat(assignmentRepository.findAll()).isEmpty();
        assertThat(assignmentAuditRepository.findAll()).hasSize(1);
        auditsMatching(sub.getId(), "ASSIGN", "FAILURE", "TARGET_NOT_FOUND").hasSize(1);
        assertThat(outboxRowCount()).isZero();
    }

    @Test
    void assignmentTarget_archivedBetweenSelectionAndSubmission_returns400AndAudits() throws Exception {
        sub.setStatus("ARCHIVED");
        churchRepository.saveAndFlush(sub);
        String tok = token(10L, parent.getId(), "CAN_UPDATE_CHURCH");

        mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(20L, "archived target"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"));

        assertThat(assignmentRepository.findAll()).isEmpty();
        assertThat(assignmentAuditRepository.findAll()).hasSize(1);
        auditsMatching(sub.getId(), "ASSIGN", "FAILURE", "TARGET_INACTIVE").hasSize(1);
        assertThat(outboxRowCount()).isZero();
    }

    @Test
    void assignmentTarget_inactiveBetweenSelectionAndSubmission_returns400AndAudits() throws Exception {
        sub.setStatus("INACTIVE");
        churchRepository.saveAndFlush(sub);
        String tok = token(10L, parent.getId(), "CAN_UPDATE_CHURCH");

        mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(20L, "inactive target"))))
                .andExpect(status().isBadRequest());

        assertThat(assignmentRepository.findAll()).isEmpty();
        assertThat(assignmentAuditRepository.findAll()).hasSize(1);
        auditsMatching(sub.getId(), "ASSIGN", "FAILURE", "TARGET_INACTIVE").hasSize(1);
        assertThat(outboxRowCount()).isZero();
    }

    @Test
    void assignmentTarget_movedOutsideHierarchyBetweenSelectionAndSubmission_returns403AndAudits() throws Exception {
        sub.setParentChurch(outside);
        churchRepository.saveAndFlush(sub);
        String tok = token(10L, parent.getId(), "CAN_UPDATE_CHURCH");

        mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(20L, "moved target"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("AUTHZ_FORBIDDEN"));

        assertThat(assignmentRepository.findAll()).isEmpty();
        assertThat(assignmentAuditRepository.findAll()).hasSize(1);
        auditsMatching(sub.getId(), "ASSIGN", "FAILURE", "AUTHZ_FORBIDDEN").hasSize(1);
        assertThat(outboxRowCount()).isZero();
    }

    @Test
    void missingAssigneeAndNonActiveAssignment_auditedWithReasonCodes() throws Exception {
        String tok = token(10L, parent.getId(), "CAN_UPDATE_CHURCH");
        assignee.setDeleted(true);
        memberRepository.saveAndFlush(assignee);

        mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(20L, "deleted assignee"))))
                .andExpect(status().isNotFound());
        assertThat(assignmentRepository.findAll()).isEmpty();
        assertThat(assignmentAuditRepository.findAll()).hasSize(1);
        auditsMatching(sub.getId(), "ASSIGN", "FAILURE", "ASSIGNEE_NOT_FOUND").hasSize(1);
        assertThat(outboxRowCount()).isZero();

        Member replacement = memberRepository.save(Member.builder().tel("replacement").firstName("Re").lastName("Placement")
                .gender(Gender.MALE).emailAddress("replacement@x.test").church(sub).userId(22L).isBaptised(false).build());
        String created = mockMvc.perform(post("/api/v1/churches/{churchId}/admin-assignments", sub.getId())
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(replacement.getUserId(), "assign"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long assignmentId = objectMapper.readTree(created).get("assignmentId").asLong();

        mockMvc.perform(delete("/api/v1/churches/{churchId}/admin-assignments/{id}", sub.getId(), assignmentId)
                        .header("Authorization", "Bearer " + tok))
                .andExpect(status().isNoContent());

        mockMvc.perform(put("/api/v1/churches/{churchId}/admin-assignments/{id}", sub.getId(), assignmentId)
                        .header("Authorization", "Bearer " + tok)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SubChurchAdminAssignmentRequest(replacement.getUserId(), "stale"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ASSIGNMENT_NOT_ACTIVE"));

        assertThat(assignmentAuditRepository.findAll()).hasSize(4);
        auditsMatching(sub.getId(), "ASSIGN", "FAILURE", "ASSIGNEE_NOT_FOUND").hasSize(1);
        auditsMatching(sub.getId(), "ASSIGN", "SUCCESS", null).hasSize(1);
        auditsMatching(sub.getId(), "REMOVE", "SUCCESS", null).hasSize(1);
        auditsMatching(sub.getId(), "REASSIGN", "FAILURE", "ASSIGNMENT_NOT_ACTIVE").hasSize(1);
    }

    private ListAssert<SubChurchAdminAssignmentAudit> auditsMatching(
            Long churchId, String actionType, String outcome, String reasonCode) {
        return assertThat(assignmentAuditRepository.findAll())
                .filteredOn(a -> churchId.equals(a.getChurchId())
                        && actionType.equals(a.getActionType())
                        && outcome.equals(a.getOutcome())
                        && Objects.equals(reasonCode, a.getReasonCode()));
    }

    private long outboxRowCount() {
        return jdbcTemplate.queryForObject("select count(*) from church_admin_outbox_events", Long.class);
    }
}
