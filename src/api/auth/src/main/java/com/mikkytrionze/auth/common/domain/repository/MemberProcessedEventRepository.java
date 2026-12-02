package com.mikkytrionze.auth.common.domain.repository;

import com.mikkytrionze.auth.common.domain.model.MemberProcessedEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface MemberProcessedEventRepository extends JpaRepository<MemberProcessedEvent, String> {
}
