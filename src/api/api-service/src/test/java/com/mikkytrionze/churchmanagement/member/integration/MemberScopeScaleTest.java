package com.mikkytrionze.churchmanagement.member.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.repository.MemberRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T076 - scale/first-page shape on a real MySQL server. Timing is recorded as evidence, not
 * asserted as a unit-test threshold.
 */
@Testcontainers
@SpringBootTest(properties = {
        "spring.jpa.show-sql=false",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
class MemberScopeScaleTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withCommand("--log-bin-trust-function-creators=1")
            .withDatabaseName("member_scope_scale_test")
            .withUsername("scope")
            .withPassword("scope");

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.MySQLDialect");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "update");
        registry.add("spring.liquibase.enabled", () -> "true");
    }

    @Autowired private ChurchRepository churchRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private final Set<Long> scope = new java.util.HashSet<>();
    private Long peerChurchId;

    @BeforeEach
    void seed() {
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        List<Church> churches = new ArrayList<>();
        for (int i = 1; i <= 100; i++) {
            churches.add(Church.builder().name("Scale " + i).address(i + " Way")
                    .status("ACTIVE").churchType(i <= 99 ? "SUB_CHURCH" : "PARENT").build());
        }
        List<Church> saved = churchRepository.saveAll(churches);
        Long rootId = saved.get(0).getId();
        for (int i = 0; i < 99; i++) scope.add(saved.get(i).getId());
        peerChurchId = saved.get(99).getId();
        // Root A's own row plus 9,999 descendants: 10,000 in-scope rows.
        scope.add(rootId);

        List<Object[]> rows = new ArrayList<>(10_100);
        int index = 0;
        for (Long churchId : scope) {
            int perChurch = churchId.equals(rootId) ? 101 : 99;
            for (int i = 0; i < perChurch && index < 10_000; i++) {
                rows.add(new Object[]{"Scale First " + index, "Member", "080" + index, churchId});
                index++;
            }
        }
        while (index < 10_000) {
            rows.add(new Object[]{"Scale First " + index, "Member", "080" + index,
                    scope.iterator().next()});
            index++;
        }
        for (int i = 0; i < 100; i++) {
            rows.add(new Object[]{"Peer Only " + i, "Member", "09" + i, peerChurchId});
        }
        jdbcTemplate.batchUpdate("""
                INSERT INTO members (first_name, last_name, tel, gender, is_baptised, is_admin, deleted, church_id,
                        tier, tier_version, suspended, revoked)
                VALUES (?, ?, ?, 'FEMALE', true, false, false, ?, 'GUEST', 0, false, false)
                """, rows);
    }

    @Test
    void firstAndSecondPagesAreScopedWithTruthfulTotals() {
        long startedFirst = System.nanoTime();
        var first = memberRepository.findAllByChurchIdIn(scope, PageRequest.of(0, 20));
        long firstMs = (System.nanoTime() - startedFirst) / 1_000_000;

        long startedSecond = System.nanoTime();
        var second = memberRepository.findAllByChurchIdIn(scope, PageRequest.of(1, 20));
        long secondMs = (System.nanoTime() - startedSecond) / 1_000_000;

        assertThat(first.getTotalElements()).isEqualTo(10_000);
        assertThat(first.getContent()).hasSize(20);
        assertThat(second.getContent()).hasSize(20);
        assertThat(first.getContent()).noneMatch(m -> m.getChurch().getId().equals(peerChurchId));
        assertThat(second.getContent()).noneMatch(m -> m.getChurch().getId().equals(peerChurchId));
        assertThat(first.getContent()).extracting(m -> m.getFirstName())
                .doesNotContainAnyElementsOf(second.getContent().stream().map(m -> m.getFirstName()).toList());

        long startedSearch = System.nanoTime();
        var search = memberRepository.searchByChurchIdIn(scope, "Scale First", PageRequest.of(0, 20));
        long searchMs = (System.nanoTime() - startedSearch) / 1_000_000;

        long startedScope = System.nanoTime();
        java.util.Set<Long> resolved = new java.util.HashSet<>(scope);
        java.util.Set<Long> frontier = new java.util.HashSet<>(scope);
        while (!frontier.isEmpty()) {
            var next = new java.util.HashSet<>(churchRepository.findIdsByParentChurchIdIn(frontier));
            next.removeAll(resolved);
            resolved.addAll(next);
            frontier = next;
        }
        long scopeResolutionMs = (System.nanoTime() - startedScope) / 1_000_000;

        assertThat(search.getTotalElements()).isEqualTo(10_000);
        assertThat(search.getContent()).hasSize(20);
        assertThat(search.getContent()).noneMatch(m -> m.getChurch().getId().equals(peerChurchId));
        assertThat(resolved).containsAll(scope);
        // SC-009: both the scoped search and the 100-church scope resolution stay well inside 2s.
        assertThat(searchMs).isLessThan(2_000L);
        assertThat(scopeResolutionMs).isLessThan(2_000L);

        System.out.println("SCALE_EVIDENCE firstPageMs=" + firstMs + " secondPageMs=" + secondMs
                + " searchMs=" + searchMs + " scopeResolutionMs=" + scopeResolutionMs
                + " total=10000 firstPage=20");
    }
}
