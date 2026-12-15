package com.mikkytrionze.churchmanagement.church.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T026 - proves the church-list search SQL on a real MySQL 8 server: case-insensitive partial
 * matches across name/address/parent-name/email, the search applied before pagination, stable
 * ordering, and the scoped {@code id IN (...)} path never returning another church.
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
class ChurchListSearchIntegrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0")
            .withCommand("--log-bin-trust-function-creators=1")
            .withDatabaseName("church_list_search_test")
            .withUsername("search")
            .withPassword("search");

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
    private ChurchRepository churchRepository;

    private Church graceChapel;
    private Church hopeCenter;
    private Church graceYouth;
    private Church other;

    @BeforeEach
    void seed() {
        churchRepository.deleteAll();
        graceChapel = churchRepository.save(Church.builder()
                .name("GRACE CHAPEL").address("1 Main Street").emailAddress("grace@example.test")
                .status("ACTIVE").churchType("PARENT").build());
        hopeCenter = churchRepository.save(Church.builder()
                .name("HOPE CENTER").address("2 Grace Avenue")
                .status("ACTIVE").churchType("PARENT").build());
        graceYouth = churchRepository.save(Church.builder()
                .name("GRACE YOUTH").address("3 Side Road").parentChurch(hopeCenter)
                .status("ACTIVE").churchType("SUB_CHURCH").build());
        other = churchRepository.save(Church.builder()
                .name("OTHER").address("9 Elsewhere")
                .status("ACTIVE").churchType("PARENT").build());
    }

    @Test
    void matchesNameAddressParentNameAndEmailCaseInsensitively() {
        List<Church> byNameOrAddress = churchRepository
                .searchAll("grace", PageRequest.of(0, 20)).getContent();
        assertThat(byNameOrAddress).extracting(Church::getId)
                .containsExactlyInAnyOrder(graceChapel.getId(), hopeCenter.getId(), graceYouth.getId());

        List<Church> byParentName = churchRepository
                .searchAll("hope", PageRequest.of(0, 20)).getContent();
        assertThat(byParentName).extracting(Church::getId)
                .containsExactlyInAnyOrder(hopeCenter.getId(), graceYouth.getId());

        List<Church> byEmail = churchRepository
                .searchAll("GRACE@EXAMPLE", PageRequest.of(0, 20)).getContent();
        assertThat(byEmail).extracting(Church::getId).containsExactly(graceChapel.getId());

        assertThat(churchRepository.searchAll("nothing-matches", PageRequest.of(0, 20)).getContent())
                .isEmpty();
    }

    @Test
    void appliesSearchBeforePaginationAndKeepsStableOrdering() {
        PageRequest firstPage = PageRequest.of(0, 2, Sort.by(Sort.Order.asc("name"), Sort.Order.asc("id")));
        Page<Church> page = churchRepository.searchAll("grace", firstPage);

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getTotalPages()).isEqualTo(2);
        assertThat(page.getContent()).extracting(Church::getName)
                .containsExactly("GRACE CHAPEL", "GRACE YOUTH");
    }

    @Test
    void scopedQueryNeverReturnsAnotherChurch() {
        List<Church> scoped = churchRepository
                .searchByIdIn(Set.of(hopeCenter.getId()), "grace", PageRequest.of(0, 20))
                .getContent();

        assertThat(scoped).extracting(Church::getId).containsExactly(hopeCenter.getId());
        assertThat(scoped).extracting(Church::getId).doesNotContain(graceChapel.getId(), other.getId());
    }
}
