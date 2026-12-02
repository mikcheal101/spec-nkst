package com.mikkytrionze.churchmanagement.search.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.churchmanagement.church.domain.model.Church;
import com.mikkytrionze.churchmanagement.church.domain.repository.ChurchRepository;
import com.mikkytrionze.churchmanagement.search.application.service.SearchReindexService;
import com.mikkytrionze.churchmanagement.search.domain.model.SearchEntityType;
import com.mikkytrionze.churchmanagement.search.support.SearchIntegrationTestSupport;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** T043 - rebuilds a versioned index from MySQL and honors dryRun. */
@SpringBootTest(properties = {
        "spring.jpa.show-sql=false",
        "spring.autoconfigure.exclude=net.ttddyy.observation.boot.autoconfigure.DataSourceObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.ObservationAutoConfiguration,"
                + "org.springframework.boot.actuate.autoconfigure.observation.web.servlet.WebMvcObservationAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration,"
                + "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration"
})
class SearchReindexServiceIntegrationTest {

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        SearchIntegrationTestSupport.registerProperties(registry);
    }

    @Autowired private SearchReindexService reindexService;
    @Autowired private ChurchRepository churchRepository;

    @BeforeEach
    void seed() {
        churchRepository.deleteAll();
        churchRepository.save(Church.builder()
                .name("REINDEX CHURCH").address("1 Reindex Way")
                .status("ACTIVE").churchType("PARENT").build());
    }

    @Test
    void dryRunBuildsTheIndexAndReportsAccepted() {
        var response = reindexService.reindex(List.of(SearchEntityType.CHURCH), true);

        assertThat(response.completed()).isTrue();
        assertThat(response.dryRun()).isTrue();
        assertThat(response.types()).containsExactly("CHURCH");
        assertThat(response.completedAt()).isNotNull();
        assertThat(response.indexedCounts()).containsEntry("CHURCH", 1L);
    }
}
