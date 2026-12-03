package com.mikkytrionze.auth.user.domain.repository;

import com.mikkytrionze.auth.user.domain.model.RefreshToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
    Optional<RefreshToken> findByToken(String token);
    Optional<RefreshToken> findByUserUsername(String username);

    /** Active tokens for one account, used by session cutoff without a full-table scan. */
    List<RefreshToken> findByUser_IdAndRevokedAtIsNull(Long userId);

    /** Active tokens in one rotation family, used by refresh-reuse detection. */
    List<RefreshToken> findByFamilyIdAndRevokedAtIsNull(String familyId);
}
