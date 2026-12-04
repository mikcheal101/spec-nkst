package com.mikkytrionze.auth.user.domain.repository;

import com.mikkytrionze.auth.user.domain.model.MemberUserLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface MemberUserLinkRepository extends JpaRepository<MemberUserLink, Long> {
    boolean existsByMemberIdAndUserId(Long memberId, Long userId);

    /** True when {@code memberId} is already linked to a user other than {@code userId}. */
    boolean existsByMemberIdAndUserIdNot(Long memberId, Long userId);

    /** True when the identity is already linked to a member other than {@code memberId}. */
    boolean existsByUserIdAndMemberIdNot(Long userId, Long memberId);

    /** True when this exact one-to-one link already exists. */
    boolean existsByUserIdAndMemberId(Long userId, Long memberId);

    Optional<MemberUserLink> findByMemberId(Long memberId);

    void deleteByMemberId(Long memberId);
}
