package com.mikkytrionze.announcement.domain.repository;

import com.mikkytrionze.announcement.domain.model.Announcement;
import com.mikkytrionze.announcement.domain.model.Audience;
import java.util.Collection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AnnouncementRepository extends JpaRepository<Announcement, Long> {

    @Query("SELECT COUNT(a) FROM Announcement a WHERE a.deleted = false")
    long countActive();

    @Query("SELECT COUNT(a) FROM Announcement a WHERE a.deleted = false AND a.churchId IN :churchIds")
    long countByChurchIdIn(@Param("churchIds") Collection<Long> churchIds);

    Page<Announcement> findByChurchIdInAndAudienceIn(
            Collection<Long> churchIds, Collection<Audience> audiences, Pageable pageable);

    @Query("SELECT a FROM Announcement a WHERE a.churchId IN :churchIds AND ("
            + "a.audience = com.mikkytrionze.announcement.domain.model.Audience.ALL "
            + "OR (a.audience = com.mikkytrionze.announcement.domain.model.Audience.TARGETED "
            + "AND :includeTargeted = TRUE AND a.eligibleStandard = TRUE) "
            + "OR (a.audience = com.mikkytrionze.announcement.domain.model.Audience.COMMUNICANT_ONLY "
            + "AND :includeCommunicant = TRUE)) ORDER BY a.createdAt DESC, a.id DESC")
    Slice<Announcement> findVisible(@Param("churchIds") Collection<Long> churchIds,
            @Param("includeTargeted") boolean includeTargeted,
            @Param("includeCommunicant") boolean includeCommunicant, Pageable pageable);

    @Query("SELECT COUNT(a) FROM Announcement a WHERE a.churchId IN :churchIds AND ("
            + "a.audience = com.mikkytrionze.announcement.domain.model.Audience.ALL "
            + "OR (a.audience = com.mikkytrionze.announcement.domain.model.Audience.TARGETED "
            + "AND :includeTargeted = TRUE AND a.eligibleStandard = TRUE) "
            + "OR (a.audience = com.mikkytrionze.announcement.domain.model.Audience.COMMUNICANT_ONLY "
            + "AND :includeCommunicant = TRUE))")
    long countVisible(@Param("churchIds") Collection<Long> churchIds,
            @Param("includeTargeted") boolean includeTargeted,
            @Param("includeCommunicant") boolean includeCommunicant);
}
