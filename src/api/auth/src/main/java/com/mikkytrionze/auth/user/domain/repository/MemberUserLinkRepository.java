package com.mikkytrionze.auth.user.domain.repository;

import com.mikkytrionze.auth.user.domain.model.MemberUserLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface MemberUserLinkRepository extends JpaRepository<MemberUserLink, Long> {
    boolean existsByMemberIdAndUserId(Long memberId, Long userId);
}
