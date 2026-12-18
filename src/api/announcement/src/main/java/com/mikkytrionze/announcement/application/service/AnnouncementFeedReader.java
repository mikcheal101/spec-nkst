package com.mikkytrionze.announcement.application.service;

import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.repository.AnnouncementRepository;
import com.mikkytrionze.announcement.security.TierAudienceFilter;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;

/**
 * Reads the scoped announcement feed as one complete, deterministically ordered
 * result before slicing, so a role-restricted row neither shortens a page nor
 * skews the total on later pages.
 *
 * <p>The role predicate cannot ride the paged query today: roles are stored as
 * serialized text and a caller's authorities are open-ended. The full ordered
 * read matches the bounded approach the count endpoint already uses; the
 * long-term fix is a normalized role table with an index-backed join.
 */
final class AnnouncementFeedReader {

    private AnnouncementFeedReader() {
    }

    static Page<Announcement> read(AnnouncementRepository repository, TierAudienceFilter filter,
            Collection<Long> churchIds, boolean includeTargeted, boolean includeCommunicant,
            Authentication authentication, Pageable pageable) {
        var all = repository.findVisible(churchIds, includeTargeted, includeCommunicant, Pageable.unpaged());
        List<Announcement> kept = List.copyOf(filter.filterByRole(all.getContent(), authentication));
        var window = pageable.isUnpaged() ? kept : kept.stream()
                .skip(pageable.getOffset())
                .limit(pageable.getPageSize())
                .toList();
        return new PageImpl<>(window, pageable, kept.size());
    }
}
