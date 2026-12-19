package com.mikkytrionze.announcement.application.service;

import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.repository.AnnouncementRepository;
import com.mikkytrionze.announcement.security.TierAudienceFilter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.security.core.Authentication;

/**
 * Reads the scoped announcement feed one bounded page at a time, filters the
 * role predicate over each page, and counts the kept rows as it goes, so a
 * role-restricted row neither shortens a page nor skews the total on later
 * pages.
 *
 * <p>The role predicate cannot ride the paged query today: roles are stored as
 * serialized text and a caller's authorities are open-ended. The scan is
 * therefore O(visible rows), but memory stays bounded: each database page is
 * cleared from the persistence context before the next one loads. The
 * long-term fix is a normalized role table with an index-backed join.
 */
final class AnnouncementFeedReader {

    /** Smallest scan page; larger requested windows scan in larger pages. */
    private static final int MIN_SCAN_PAGE = 50;

    private AnnouncementFeedReader() {
    }

    /**
     * Scans the scoped feed in pages and returns the requested window.
     *
     * @param clearContext detaches the scanned page from the persistence
     *     context so heap use does not grow with the whole table
     */
    static Page<Announcement> read(AnnouncementRepository repository, TierAudienceFilter filter,
            Collection<Long> churchIds, boolean includeTargeted, boolean includeCommunicant,
            Authentication authentication, Pageable pageable, Runnable clearContext) {
        int scanSize = pageable.isPaged()
                ? Math.max(pageable.getPageSize(), MIN_SCAN_PAGE)
                : MIN_SCAN_PAGE;
        long offset = pageable.isPaged() ? pageable.getOffset() : 0;
        long limit = pageable.isPaged() ? pageable.getPageSize() : Long.MAX_VALUE;
        List<Announcement> window = new ArrayList<>();
        long kept = 0;
        for (int index = 0; ; index++) {
            Slice<Announcement> slice = repository.findVisible(churchIds, includeTargeted,
                    includeCommunicant, PageRequest.of(index, scanSize));
            for (Announcement item : filter.filterByRole(slice.getContent(), authentication)) {
                if (kept >= offset && window.size() < limit) {
                    window.add(item);
                }
                kept++;
            }
            clearContext.run();
            if (!slice.hasNext()) {
                break;
            }
        }
        return new PageImpl<>(window, pageable, kept);
    }
}
