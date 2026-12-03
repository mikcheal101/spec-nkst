package com.mikkytrionze.auth.user.domain.repository;

import com.mikkytrionze.auth.user.domain.model.CredentialBackfillState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface CredentialBackfillStateRepository
        extends JpaRepository<CredentialBackfillState, String> {
}
