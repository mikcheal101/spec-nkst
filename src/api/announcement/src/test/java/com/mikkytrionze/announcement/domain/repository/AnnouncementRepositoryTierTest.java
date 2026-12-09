package com.mikkytrionze.announcement.domain.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.mikkytrionze.announcement.TestInfraConfig;
import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.model.Audience;
import com.mikkytrionze.announcement.domain.model.Priority;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;

/**
 * T017 - church-plus-audience paged query for ALL, TARGETED and
 * COMMUNICANT_ONLY with totals that reflect the filtered set.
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
class AnnouncementRepositoryTierTest {

    @Autowired
    private AnnouncementRepository repository;

    private Announcement row(String title, long churchId, Audience audience, boolean eligible) {
        return Announcement.builder()
                .churchId(churchId)
                .churchName("Church-" + churchId + "-" + title)
                .title(title)
                .content("content")
                .priority(Priority.LOW)
                .rolesAllowed(List.of("MEMBER"))
                .expiresAt(LocalDateTime.now().plusDays(1))
                .audience(audience)
                .eligibleStandard(eligible)
                .deleted(false)
                .build();
    }

    @BeforeEach
    void seed() {
        repository.deleteAll();
        repository.save(row("all-1", 1L, Audience.ALL, false));
        repository.save(row("targeted-eligible-1", 1L, Audience.TARGETED, true));
        repository.save(row("targeted-ineligible-1", 1L, Audience.TARGETED, false));
        repository.save(row("communicant-1", 1L, Audience.COMMUNICANT_ONLY, true));
        repository.save(row("all-2", 2L, Audience.ALL, false));
    }

    @Test
    void guestFlagsReturnOnlyAllInAssignedChurch() {
        var page = repository.findVisible(List.of(1L), false, false, PageRequest.of(0, 10));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).getAudience()).isEqualTo(Audience.ALL);
        assertThat(page.getTotalElements()).isEqualTo(1);
    }

    @Test
    void standardFlagsIncludeOnlyEligibleTargeted() {
        var page = repository.findVisible(List.of(1L), true, false, PageRequest.of(0, 10));

        assertThat(page.getContent()).hasSize(2);
        assertThat(page.getContent()).allMatch(a -> a.getChurchId() == 1L);
        assertThat(page.getTotalElements()).isEqualTo(2);
    }

    @Test
    void verifiedFlagsIncludeCommunicantOnly() {
        var page = repository.findVisible(List.of(1L), true, true, PageRequest.of(0, 10));

        assertThat(page.getContent()).hasSize(3);
        assertThat(page.getTotalElements()).isEqualTo(3);
    }

    @Test
    void paginationTotalsReflectFilteredSet() {
        repository.save(row("all-1-b", 1L, Audience.ALL, false));
        repository.save(row("all-1-c", 1L, Audience.ALL, false));

        var first = repository.findVisible(List.of(1L), false, false, PageRequest.of(0, 2));

        assertThat(first.getContent()).hasSize(2);
        assertThat(first.getTotalElements()).isEqualTo(3);
        assertThat(first.getTotalPages()).isEqualTo(2);
    }

    @Test
    void churchPlusAudienceQueryStaysScoped() {
        var page = repository.findByChurchIdInAndAudienceIn(
                List.of(1L), List.of(Audience.ALL), PageRequest.of(0, 10));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getTotalElements()).isEqualTo(1);
    }

    @Test
    void countVisibleMatchesPagedTotals() {
        assertThat(repository.countVisible(List.of(1L), false, false)).isEqualTo(1);
        assertThat(repository.countVisible(List.of(1L), true, false)).isEqualTo(2);
        assertThat(repository.countVisible(List.of(1L), true, true)).isEqualTo(3);
    }
}
