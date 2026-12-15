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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T042/T086 - nullable self-exclusion is applied inside SQL for scoped list, baptised list,
 * search, and baptised search, with truthful totals.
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
class MemberRepositorySelfExclusionTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withCommand("--log-bin-trust-function-creators=1")
            .withDatabaseName("member_self_exclusion_test")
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

    private Church church;
    private Member self;
    private Member other;

    @BeforeEach
    void seed() {
        memberRepository.deleteAll();
        churchRepository.deleteAll();
        church = churchRepository.save(Church.builder().name("A").address("1 Main")
                .status("ACTIVE").churchType("PARENT").build());
        self = memberRepository.save(member("Grace", "Self", "0800000001", true, church));
        other = memberRepository.save(member("Grace", "Other", "0800000002", false, church));
    }

    private Member member(String first, String last, String tel, boolean baptised, Church church) {
        return Member.builder().firstName(first).lastName(last).tel(tel)
                .gender(Gender.FEMALE).isBaptised(baptised).deleted(false).church(church).build();
    }

    private final PageRequest page = PageRequest.of(0, 20);

    @Test
    void scopedListExcludesExactlyTheExcludedRow() {
        Page<Member> pageResult = memberRepository.findAllByChurchIdInExcluding(
                Set.of(church.getId()), self.getId(), page);

        assertThat(pageResult.getTotalElements()).isEqualTo(1);
        assertThat(pageResult.getContent()).extracting(Member::getId).containsExactly(other.getId());
    }

    @Test
    void baptisedScopedListExcludesExactlyTheExcludedRow() {
        Page<Member> pageResult = memberRepository.findAllByChurchIdInAndIsBaptisedExcluding(
                Set.of(church.getId()), false, self.getId(), page);

        assertThat(pageResult.getTotalElements()).isEqualTo(1);
        assertThat(pageResult.getContent()).extracting(Member::getId).containsExactly(other.getId());
    }

    @Test
    void searchExcludesExactlyTheExcludedRowAndKeepsTheTruthfulTotal() {
        Page<Member> pageResult = memberRepository.searchByChurchIdInExcluding(
                Set.of(church.getId()), "Grace", self.getId(), page);
        assertThat(pageResult.getTotalElements()).isEqualTo(1);
        assertThat(pageResult.getContent()).extracting(Member::getId).containsExactly(other.getId());

        Page<Member> unfiltered = memberRepository.searchByChurchIdInExcluding(
                Set.of(church.getId()), "Grace", null, page);
        assertThat(unfiltered.getTotalElements()).isEqualTo(2);
    }

    @Test
    void baptisedSearchExcludesExactlyTheExcludedRow() {
        Page<Member> pageResult = memberRepository.searchByChurchIdInAndIsBaptisedExcluding(
                Set.of(church.getId()), "Grace", true, self.getId(), page);

        assertThat(pageResult.getTotalElements()).isZero();
        assertThat(pageResult.getContent()).isEmpty();
    }

    @Test
    void churchFilteredListExcludesTheExcludedRow() {
        Page<Member> pageResult = memberRepository.findAllByChurchIdExcluding(
                church.getId(), self.getId(), page);

        assertThat(pageResult.getTotalElements()).isEqualTo(1);
        assertThat(pageResult.getContent()).extracting(Member::getId).containsExactly(other.getId());
    }

    @Test
    void nullExclusionBehavesIdenticallyToAnUnfilteredList() {
        Page<Member> withNull = memberRepository.findAllByChurchIdInExcluding(
                Set.of(church.getId()), null, page);
        Page<Member> withChurch = memberRepository.findAllByChurchId(church.getId(), page);

        assertThat(withNull.getTotalElements()).isEqualTo(withChurch.getTotalElements());
        assertThat(withNull.getContent()).extracting(Member::getId)
                .containsExactlyInAnyOrderElementsOf(
                        withChurch.getContent().stream().map(Member::getId).toList());
    }

    @Test
    void exclusionDoesNotReachAnotherChurchsRows() {
        Church second = churchRepository.save(Church.builder().name("B").address("2 Main")
                .status("ACTIVE").churchType("PARENT").build());
        Member b = memberRepository.save(member("Grace", "B", "0800000003", true, second));

        Page<Member> pageResult = memberRepository.searchByChurchIdInExcluding(
                Set.of(church.getId()), "Grace", self.getId(), page);

        assertThat(pageResult.getContent()).extracting(Member::getId)
                .containsExactly(other.getId())
                .doesNotContain(b.getId());
    }
}
