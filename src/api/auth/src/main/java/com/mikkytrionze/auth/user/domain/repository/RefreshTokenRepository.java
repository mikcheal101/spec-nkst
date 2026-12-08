package com.mikkytrionze.auth.user.domain.repository;

import com.mikkytrionze.auth.user.domain.model.RefreshToken;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {
    Optional<RefreshToken> findByToken(String token);

    /**
     * T174 (019; Odin H2) — re-reads the refresh row under a pessimistic write
     * lock so concurrent refreshes of the same token serialize. The lock
     * timeout fails closed fast instead of blocking behind the winner: a
     * lock-timeout is treated exactly like reuse (revoke the family, generic
     * {@code 401 INVALID_CREDENTIALS}), so at most one thread can ever mint a
     * successor from one token.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RefreshToken r WHERE r.token = :token")
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    Optional<RefreshToken> findByTokenForUpdate(@Param("token") String token);

    Optional<RefreshToken> findByUserUsername(String username);

    /** Active tokens for one account, used by session cutoff without a full-table scan. */
    List<RefreshToken> findByUser_IdAndRevokedAtIsNull(Long userId);

    /** Active tokens in one rotation family, used by refresh-reuse detection. */
    List<RefreshToken> findByFamilyIdAndRevokedAtIsNull(String familyId);
}
