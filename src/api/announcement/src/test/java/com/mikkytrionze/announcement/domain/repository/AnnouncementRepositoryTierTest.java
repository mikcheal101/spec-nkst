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
import org.springframework.data.domain.Pageable;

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
        assertThat(page.hasNext()).isFalse();
    }

    @Test
    void standardFlagsIncludeOnlyEligibleTargeted() {
        var page = repository.findVisible(List.of(1L), true, false, PageRequest.of(0, 10));

        assertThat(page.getContent()).hasSize(2);
        assertThat(page.getContent()).allMatch(a -> a.getChurchId() == 1L);
        assertThat(page.hasNext()).isFalse();
    }

    @Test
    void verifiedFlagsIncludeCommunicantOnly() {
        var page = repository.findVisible(List.of(1L), true, true, PageRequest.of(0, 10));

        assertThat(page.getContent()).hasSize(3);
        assertThat(page.hasNext()).isFalse();
    }

    @Test
    void paginationTotalsReflectFilteredSet() {
        repository.save(row("all-1-b", 1L, Audience.ALL, false));
        repository.save(row("all-1-c", 1L, Audience.ALL, false));

        var first = repository.findVisible(List.of(1L), false, false, PageRequest.of(0, 2));
        var second = repository.findVisible(List.of(1L), false, false, PageRequest.of(1, 2));

        assertThat(first.getContent()).hasSize(2);
        assertThat(first.hasNext()).isTrue();
        assertThat(second.getContent()).hasSize(1);
        assertThat(second.hasNext()).isFalse();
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

    @Test
    void orderedPagesShowNewestFirstWithoutOverlap() {
        repository.deleteAll();
        LocalDateTime base = LocalDateTime.of(2026, 1, 1, 0, 0);
        for (int i = 0; i < 25; i++) {
            Announcement item = row("ordered-" + i, 1L, Audience.ALL, false);
            item.setCreatedAt(base.plusMinutes(i));
            repository.save(item);
        }

        var first = repository.findVisible(List.of(1L), false, false, PageRequest.of(0, 20));
        var second = repository.findVisible(List.of(1L), false, false, PageRequest.of(1, 20));

        assertThat(first.getContent()).hasSize(20);
        assertThat(second.getContent()).hasSize(5);
        assertThat(first.hasNext()).isTrue();
        assertThat(second.hasNext()).isFalse();
        assertThat(first.getContent().get(0).getTitle()).isEqualTo("ordered-24");
        assertThat(second.getContent().get(4).getTitle()).isEqualTo("ordered-0");
        assertThat(first.getContent()).extracting(Announcement::getId)
                .doesNotContainAnyElementsOf(second.getContent().stream().map(Announcement::getId).toList());
    }

    @Test
    void equalCreatedAtFallsBackToIdDescending() {
        repository.deleteAll();
        LocalDateTime same = LocalDateTime.of(2026, 1, 1, 0, 0);
        Announcement older = row("tie-1", 1L, Audience.ALL, false);
        older.setCreatedAt(same);
        repository.save(older);
        Announcement newer = row("tie-2", 1L, Audience.ALL, false);
        newer.setCreatedAt(same);
        repository.save(newer);

        var page = repository.findVisible(List.of(1L), false, false, PageRequest.of(0, 10));

        assertThat(page.getContent()).extracting(Announcement::getTitle).containsExactly("tie-2", "tie-1");
    }

    @Test
    void unpagedReadReturnsEveryVisibleRowNewestFirst() {
        var all = repository.findVisible(List.of(1L), true, true, Pageable.unpaged());

        assertThat(all.getContent()).extracting(Announcement::getTitle)
                .containsExactly("communicant-1", "targeted-eligible-1", "all-1");
        assertThat(all.hasNext()).isFalse();
    }
}
