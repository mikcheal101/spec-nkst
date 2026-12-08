package com.mikkytrionze.churchmanagement.member.domain.repository;

import com.mikkytrionze.churchmanagement.member.domain.model.MemberProfile;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface MemberProfileRepository
        extends org.springframework.data.jpa.repository.JpaRepository<MemberProfile, Long> {

    Optional<MemberProfile> findByMemberId(Long memberId);

    Optional<MemberProfile> findByIdempotencyKey(String idempotencyKey);
}
