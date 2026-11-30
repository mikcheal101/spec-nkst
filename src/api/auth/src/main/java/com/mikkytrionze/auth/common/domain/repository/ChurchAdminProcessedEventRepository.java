package com.mikkytrionze.auth.common.domain.repository;

import com.mikkytrionze.auth.common.domain.model.ChurchAdminProcessedEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ChurchAdminProcessedEventRepository
        extends JpaRepository<ChurchAdminProcessedEvent, String> {
}
