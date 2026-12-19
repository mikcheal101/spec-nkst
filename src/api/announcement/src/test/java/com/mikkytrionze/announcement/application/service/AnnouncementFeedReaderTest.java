package com.mikkytrionze.announcement.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.model.Audience;
import com.mikkytrionze.announcement.domain.model.Priority;
import com.mikkytrionze.announcement.domain.repository.AnnouncementRepository;
import com.mikkytrionze.announcement.security.TierAudienceFilter;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Role filtering happens on the complete ordered result before slicing, so a
 * restricted row neither shortens a page nor skews the total on later pages.
 */
class AnnouncementFeedReaderTest {

    private AnnouncementRepository repository;
    private TierAudienceFilter filter;

    @BeforeEach
    void setUp() {
        repository = mock(AnnouncementRepository.class);
        filter = new TierAudienceFilter();
    }

    private Authentication member() {
        return new UsernamePasswordAuthenticationToken("member", "n",
                List.of(new SimpleGrantedAuthority("ROLE_MEMBER")));
    }

    private Announcement item(long id, String... roles) {
        return Announcement.builder()
                .id(id).churchId(1L).churchName("C").title("title-" + id).content("c")
                .priority(Priority.LOW)
                .rolesAllowed(roles.length == 0 ? null : List.of(roles))
                .expiresAt(LocalDateTime.of(2026, 12, 31, 10, 0))
                .audience(Audience.ALL).eligibleStandard(false).deleted(false)
                .build();
    }

    /** Newest first, exactly as the ordered query returns rows. */
    private List<Announcement> feed(long size, long... restrictedIds) {
        List<Long> restricted = java.util.Arrays.stream(restrictedIds).boxed().toList();
        List<Announcement> all = new ArrayList<>();
        for (long id = size; id >= 1; id--) {
            all.add(restricted.contains(id) ? item(id, "ADMIN") : item(id));
        }
        return all;
    }

    /** Consecutive descending ids, inclusive. */
    private static List<Long> ids(long from, long to) {
        return java.util.stream.LongStream.iterate(from, id -> id - 1)
                .limit(from - to + 1).boxed().toList();
    }

    private void stubFeed(List<Announcement> content) {
        when(repository.findVisible(eq(List.of(1L)), eq(false), eq(false), any(Pageable.class)))
                .thenAnswer(invocation -> {
                    Pageable requested = invocation.getArgument(3);
                    if (!requested.isPaged()) {
                        return new PageImpl<>(content);
                    }
                    int from = (int) Math.min(requested.getOffset(), content.size());
                    int to = Math.min(from + requested.getPageSize(), content.size());
                    return new PageImpl<>(content.subList(from, to), requested, content.size());
                });
    }

    @Test
    void scansInBoundedPagesAndClearsEachPage() {
        stubFeed(feed(120, -1));
        List<Integer> cleared = new ArrayList<>();

        var page = AnnouncementFeedReader.read(repository, filter, List.of(1L), false, false,
                member(), PageRequest.of(0, 20), () -> cleared.add(cleared.size()));

        // 120 rows scanned in pages of 50: three database reads, three clears.
        assertThat(cleared).hasSize(3);
        assertThat(page.getContent()).hasSize(20);
        assertThat(page.getContent()).extracting(Announcement::getId)
                .containsExactlyElementsOf(java.util.stream.LongStream
                        .iterate(120L, id -> id - 1).limit(20).boxed().toList());
        assertThat(page.getTotalElements()).isEqualTo(120);
    }

    @Test
    void restrictedRowOnFirstPageKeepsPagesFullAndTotalExact() {
        stubFeed(feed(25, 25));

        var first = AnnouncementFeedReader.read(repository, filter, List.of(1L), false, false,
                member(), PageRequest.of(0, 20), () -> { });
        var second = AnnouncementFeedReader.read(repository, filter, List.of(1L), false, false,
                member(), PageRequest.of(1, 20), () -> { });

        assertThat(first.getContent()).hasSize(20);
        assertThat(first.getTotalElements()).isEqualTo(24);
        assertThat(second.getContent()).hasSize(4);
        assertThat(second.getTotalElements()).isEqualTo(24);
        assertThat(first.getContent()).extracting(Announcement::getId)
                .doesNotContainAnyElementsOf(second.getContent().stream().map(Announcement::getId).toList());
    }

    @Test
    void restrictedRowsOnTheScanPageBoundaryKeepWindowsAndTotalExact() {
        // Rows 50 and 51 of the descending feed sit on either side of
        // MIN_SCAN_PAGE, so the skips land exactly where one database page
        // ends and the next begins.
        stubFeed(feed(120, 71, 70));

        var first = AnnouncementFeedReader.read(repository, filter, List.of(1L), false, false,
                member(), PageRequest.of(1, 20), () -> { });
        var second = AnnouncementFeedReader.read(repository, filter, List.of(1L), false, false,
                member(), PageRequest.of(2, 20), () -> { });
        var third = AnnouncementFeedReader.read(repository, filter, List.of(1L), false, false,
                member(), PageRequest.of(3, 20), () -> { });

        // Page 1 ends before the skips; pages 2 and 3 must account for both.
        assertThat(first.getContent()).extracting(Announcement::getId)
                .containsExactlyElementsOf(ids(100, 81));
        List<Long> expectedSecond = new ArrayList<>(ids(80, 72));
        expectedSecond.addAll(ids(69, 59));
        assertThat(second.getContent()).extracting(Announcement::getId)
                .containsExactlyElementsOf(expectedSecond);
        assertThat(third.getContent()).extracting(Announcement::getId)
                .containsExactlyElementsOf(ids(58, 39));
        assertThat(third.getTotalElements()).isEqualTo(118);
    }

    @Test
    void unrestrictedFeedKeepsEveryRowAndTotal() {
        stubFeed(feed(25, -1));

        var first = AnnouncementFeedReader.read(repository, filter, List.of(1L), false, false,
                member(), PageRequest.of(0, 20), () -> { });

        assertThat(first.getContent()).hasSize(20);
        assertThat(first.getTotalElements()).isEqualTo(25);
    }

    @Test
    void unpagedReadReturnsEveryVisibleRow() {
        stubFeed(feed(25, 25));

        var all = AnnouncementFeedReader.read(repository, filter, List.of(1L), false, false,
                member(), Pageable.unpaged(), () -> { });

        assertThat(all.getContent()).hasSize(24);
        assertThat(all.getTotalElements()).isEqualTo(24);
    }

    @Test
    void pageBeyondTheEndIsEmptyWithTheSameTotal() {
        stubFeed(feed(5, -1));

        var page = AnnouncementFeedReader.read(repository, filter, List.of(1L), false, false,
                member(), PageRequest.of(3, 20), () -> { });

        assertThat(page.getContent()).isEmpty();
        assertThat(page.getTotalElements()).isEqualTo(5);
    }
}
