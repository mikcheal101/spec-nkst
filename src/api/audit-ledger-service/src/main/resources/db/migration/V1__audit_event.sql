-- V1__audit_event.sql
-- Baseline for append-only audit log ledger (feature 021-audit-log-ledger, T006).
-- Additive only. Deterministic. MySQL 8 syntax. Stores no secrets.
-- UTC rule: all DATETIME(6) values are UTC. The server assigns server_ts.

CREATE TABLE IF NOT EXISTS audit_event (
  ledger_sequence BIGINT NOT NULL AUTO_INCREMENT,
  event_id CHAR(36) NOT NULL,
  server_ts DATETIME(6) NOT NULL COMMENT 'UTC assigned by server, data only, no order',
  occurred_at DATETIME(6) NOT NULL COMMENT 'UTC sent by producer, data only, no order',
  church_id BIGINT NOT NULL,
  producer_name VARCHAR(128) NOT NULL,
  event_type VARCHAR(128) NOT NULL,
  actor_id VARCHAR(255) NOT NULL,
  actor_role VARCHAR(32) NOT NULL,
  actor_scope VARCHAR(255) NULL,
  target_type VARCHAR(32) NOT NULL,
  target_id VARCHAR(255) NOT NULL,
  category VARCHAR(32) NOT NULL,
  action VARCHAR(128) NOT NULL,
  source_service VARCHAR(128) NOT NULL,
  correlation_id CHAR(36) NULL,
  outcome VARCHAR(16) NOT NULL,
  schema_version INT NOT NULL,
  idempotency_key VARCHAR(128) NOT NULL,
  before_ctx JSON NULL,
  after_ctx JSON NULL,
  prior_hash CHAR(64) NOT NULL,
  event_hash CHAR(64) NOT NULL,
  CONSTRAINT pk_audit_event PRIMARY KEY (ledger_sequence),
  CONSTRAINT uq_audit_event_event_id UNIQUE (event_id),
  CONSTRAINT uq_audit_event_idempotency_key UNIQUE (idempotency_key),
  CONSTRAINT chk_audit_event_target_type
    CHECK (target_type IN ('CHURCH', 'MEMBER', 'CREDENTIAL', 'ROLE', 'PROFILE')),
  CONSTRAINT chk_audit_event_category
    CHECK (category IN ('SECURITY', 'AUTH', 'CREDENTIAL', 'PROFILE', 'ROLE', 'DOMAIN')),
  CONSTRAINT chk_audit_event_outcome
    CHECK (outcome IN ('SUCCESS', 'DENIED', 'FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Index A: church plus ledger sequence plus event identifier (primary read order).
CREATE INDEX idx_audit_event_a_church_seq_event
  ON audit_event (church_id, ledger_sequence, event_id);

-- Index B: church plus actor plus server timestamp.
CREATE INDEX idx_audit_event_b_church_actor_ts
  ON audit_event (church_id, actor_id, server_ts);

-- Index C: church plus target type plus target identifier.
CREATE INDEX idx_audit_event_c_church_target
  ON audit_event (church_id, target_type, target_id);

-- Index D: church plus category plus action plus outcome.
CREATE INDEX idx_audit_event_d_church_cat_act_out
  ON audit_event (church_id, category, action, outcome);

-- Index E: church plus correlation identifier.
CREATE INDEX idx_audit_event_e_church_corr
  ON audit_event (church_id, correlation_id);

-- Index F: church plus source service.
CREATE INDEX idx_audit_event_f_church_source
  ON audit_event (church_id, source_service);

CREATE TABLE IF NOT EXISTS fallback_buffer (
  buffer_id CHAR(36) NOT NULL,
  idempotency_key VARCHAR(128) NOT NULL,
  ledger_intent JSON NOT NULL COMMENT 'Redacted audit intent only, no secrets',
  attempt_count INT NOT NULL DEFAULT 0,
  next_retry_at DATETIME(6) NULL COMMENT 'UTC next retry time',
  ledger_intent_seq BIGINT NOT NULL COMMENT 'Ledger-intent order for replay',
  correlation_id CHAR(36) NULL,
  CONSTRAINT pk_fallback_buffer PRIMARY KEY (buffer_id),
  CONSTRAINT uq_fallback_buffer_idempotency_key UNIQUE (idempotency_key),
  CONSTRAINT chk_fallback_buffer_attempts CHECK (attempt_count >= 0 AND attempt_count <= 3)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Replay reads in ledger-intent order.
CREATE INDEX idx_fallback_buffer_intent_seq
  ON fallback_buffer (ledger_intent_seq);

-- Scheduler lookup for due retries.
CREATE INDEX idx_fallback_buffer_next_retry
  ON fallback_buffer (next_retry_at);

-- Idempotent replay lookup by correlation.
CREATE INDEX idx_fallback_buffer_corr
  ON fallback_buffer (correlation_id);
