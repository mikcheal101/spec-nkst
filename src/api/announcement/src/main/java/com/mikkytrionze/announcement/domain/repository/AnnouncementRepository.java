package com.mikkytrionze.announcement.domain.repository;

import com.mikkytrionze.announcement.domain.model.Announcement;
import java.util.Collection;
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
}
