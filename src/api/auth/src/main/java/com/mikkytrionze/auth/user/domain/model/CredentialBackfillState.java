package com.mikkytrionze.auth.user.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Resumable cursor/counters for the predictable-credential rollout backfill. One row per job;
 * the cursor is the highest user id processed in the last committed page.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "credential_backfill_state")
public class CredentialBackfillState {

    @Id
    @Column(name = "job_name", length = 64, nullable = false)
    private String jobName;

    @Column(name = "last_processed_user_id")
    private Long lastProcessedUserId;

    @Builder.Default
    @Column(name = "scanned_count", nullable = false)
    private Long scannedCount = 0L;

    @Builder.Default
    @Column(name = "matched_count", nullable = false)
    private Long matchedCount = 0L;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
