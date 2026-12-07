package com.mikkytrionze.churchmanagement.member.domain.repository;

import com.mikkytrionze.churchmanagement.member.domain.model.MemberVerificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface MemberVerificationStatusRepository
        extends JpaRepository<MemberVerificationStatus, Long> {
}
