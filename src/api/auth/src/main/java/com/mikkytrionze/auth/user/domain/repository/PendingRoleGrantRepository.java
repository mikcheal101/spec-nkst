package com.mikkytrionze.auth.user.domain.repository;

import com.mikkytrionze.auth.user.domain.model.PendingRoleGrant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PendingRoleGrantRepository extends JpaRepository<PendingRoleGrant, Long> {
    boolean existsByMemberIdAndRoleName(Long memberId, String roleName);

    List<PendingRoleGrant> findByMemberId(Long memberId);

    void deleteByMemberId(Long memberId);
}
