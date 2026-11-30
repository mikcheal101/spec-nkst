package com.mikkytrionze.churchmanagement.churchAdmin.domain.repository;

import com.mikkytrionze.churchmanagement.churchAdmin.domain.model.ChurchAdminOutboxEvent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ChurchAdminOutboxRepository extends JpaRepository<ChurchAdminOutboxEvent, Long> {

    List<ChurchAdminOutboxEvent> findByStatusAndAttemptsLessThan(
            ChurchAdminOutboxEvent.Status status, int attempts);
}
