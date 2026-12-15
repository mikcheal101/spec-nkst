package com.mikkytrionze.churchmanagement.member.domain.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.member.domain.enums.Gender;
import com.mikkytrionze.churchmanagement.member.domain.model.Member;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * T014 - scoped repository reads never return or count a peer hierarchy row, and multi-page
 * totals stay truthful because the predicate runs before pagination.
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
class MemberRepositoryScopeTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withCommand("--log-bin-trust-function-creators=1")
            .withDatabaseName("member_scope_repository_test")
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

    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ChurchRepository churchRepository;

    private Church a;
    private Church a1;
    private Church a1a;
    private Church b;
    private Set<Long> scope;
    private List<Long> scopedMemberIds;

    @BeforeEach
    void seed() {
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        a = churchRepository.save(church("A", null));
        a1 = churchRepository.save(church("A1", a));
        a1a = churchRepository.save(church("A1a", a1));
        b = churchRepository.save(church("B", null));
        scope = Set.of(a.getId(), a1.getId(), a1a.getId());

        scopedMemberIds = List.of(
                save("A", "One", "0800000101", a, true),
                save("A1", "Two", "0800000102", a1, true),
                save("A1a", "Three", "0800000103", a1a, false),
                save("A1", "Four", "0800000104", a1, false)).stream().map(Member::getId).toList();
        save("B", "Five", "0800000105", b, true);
        save("B", "Six", "0800000106", b, true);
    }

    private Church church(String name, Church parent) {
        return Church.builder().name(name).address(name + " address").status("ACTIVE")
                .churchType(parent == null ? "PARENT" : "SUB_CHURCH").parentChurch(parent).build();
    }

    private Member save(String first, String last, String tel, Church church, boolean baptised) {
        return memberRepository.save(Member.builder().firstName(first).lastName(last).tel(tel)
                .gender(Gender.FEMALE).isBaptised(baptised).deleted(false).church(church).build());
    }

    @Test
    void scopedListNeverReturnsAPeerHierarchyRow() {
        Page<Member> page = memberRepository.findAllByChurchIdIn(scope, PageRequest.of(0, 2));

        assertThat(page.getTotalElements()).isEqualTo(4);
        assertThat(page.getContent()).extracting(Member::getFirstName)
                .doesNotContain("Five", "Six");
        assertThat(page.getContent()).allMatch(m -> scope.contains(m.getChurch().getId()));
    }

    @Test
    void pageTwoKeepsTheSameScopedTotalWithoutAPeerRow() {
        Page<Member> second = memberRepository.findAllByChurchIdIn(scope, PageRequest.of(1, 2));

        assertThat(second.getTotalElements()).isEqualTo(4);
        assertThat(second.getContent()).hasSize(2);
        assertThat(second.getContent()).extracting(Member::getFirstName)
                .doesNotContain("Five", "Six");
    }

    @Test
    void scopedSearchNeverReturnsAPeerHierarchyHit() {
        Page<Member> page = memberRepository.searchByChurchIdIn(scope, "Five", PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isZero();
        assertThat(page.getContent()).isEmpty();
    }

    @Test
    void scopedBaptisedSearchAlsoExcludesThePeer() {
        Page<Member> page = memberRepository.searchByChurchIdInAndIsBaptised(
                scope, "Six", true, PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isZero();
    }

    @Test
    void countByScopedChurchIdsNeverCountsAPeer() {
        assertThat(memberRepository.countByChurchIdIn(scope)).isEqualTo(4);
    }
}
