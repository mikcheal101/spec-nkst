-- V1__contributions.sql
-- Baseline for the contributions service (feature 022-contributions-service, T012).
-- Additive only. Deterministic: pure DDL plus fixed guard checks, no NOW(),
-- no UUID(), no RAND(), no environment-dependent values. MySQL 8 syntax.
-- UTC rule: all DATETIME(6) values are UTC. Flyway owns the schema;
-- Hibernate runs with ddl-auto=validate and never mutates it.
-- Engine/charset/collation and DATETIME(6) mirror the audit-ledger-service V1.
--
-- Tables:
--   contribution_category   (entity ContributionCategory)
--   contribution            (entity Contribution)
--   payment_reconciliation  (entity PaymentReconciliation)
--   contribution_audit_event (entity ContributionAuditEvent, append-only: this
--                           file creates the table only; no update/delete path)
--   contribution_outbox     (transactional outbox for contribution events)
--
-- Constitution X notes:
--   * Deterministic: every statement is re-runnable with identical results.
--     CREATE TABLE uses IF NOT EXISTS; every key/index apply is guarded by an
--     existence check, so a re-run is a no-op instead of an error.
--   * Reversible: a manual rollback reference is appended at the end of this
--     file (drops only objects created here, reverse dependency order).
--     Forward fixes ship as V2+, never as edits to this file.
--   * Fail-fast preconditions execute before any unique key, index, or
--     constraint is created: each guard procedure first asserts the parent
--     table exists and asserts the duplicate-data checks below return zero,
--     raising SQLSTATE 45000 with a fixed message on violation instead of
--     surfacing a cryptic engine error mid-migration.
--   * Index-existence checks use COUNT(DISTINCT index_name) over
--     information_schema.statistics (one row per indexed column, so a plain
--     row count would over-count multi-column indexes). Raw
--     information_schema.statistics row counts are never used as signals.

-- ---------------------------------------------------------------------------
-- Table 1: contribution_category (entity ContributionCategory).
-- type/currency stored as STRING enums -> VARCHAR(32). Bounds are minor-unit
-- amounts -> BIGINT NULL (entity Long maps to BIGINT per service rule).
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS contribution_category (
  id BIGINT NOT NULL AUTO_INCREMENT,
  church_id BIGINT NOT NULL,
  name VARCHAR(100) NOT NULL,
  type VARCHAR(32) NOT NULL COMMENT 'CategoryType as STRING: TITHE, OFFERING, CUSTOM_OTHER',
  currency VARCHAR(32) NOT NULL COMMENT 'Currency as STRING: NGN, USD',
  active TINYINT(1) NOT NULL,
  min_amount_minor BIGINT NULL COMMENT 'Minor units, non-negative',
  max_amount_minor BIGINT NULL COMMENT 'Minor units, non-negative',
  created_at DATETIME(6) NOT NULL COMMENT 'UTC instant the row was created',
  updated_at DATETIME(6) NOT NULL COMMENT 'UTC instant the row was last changed',
  CONSTRAINT pk_contribution_category PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------
-- Table 2: contribution (entity Contribution).
-- currency/status stored as STRING enums -> VARCHAR(32). amount_minor is
-- minor units -> BIGINT NOT NULL. Unique key uk_contrib_church_key carries
-- the per-church idempotency guarantee; it is applied by the guard procedure
-- below, after the fail-fast duplicate check.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS contribution (
  id BIGINT NOT NULL AUTO_INCREMENT,
  church_id BIGINT NOT NULL,
  category_id BIGINT NOT NULL,
  member_id BIGINT NOT NULL,
  amount_minor BIGINT NOT NULL COMMENT 'Minor units, positive',
  currency VARCHAR(32) NOT NULL COMMENT 'Currency as STRING: NGN, USD',
  idempotency_key VARCHAR(128) NOT NULL,
  status VARCHAR(32) NOT NULL COMMENT 'Status as STRING: PENDING, SETTLED, REVERSED, FAILED',
  gateway_reference VARCHAR(255) NULL,
  created_at DATETIME(6) NOT NULL COMMENT 'UTC instant the row was created',
  updated_at DATETIME(6) NOT NULL COMMENT 'UTC instant the row was last changed',
  CONSTRAINT pk_contribution PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------
-- Table 3: payment_reconciliation (entity PaymentReconciliation).
-- match_result stored as STRING enum -> VARCHAR(32). Gateway pair
-- (gateway_event_id, gateway_reference) carries webhook dedupe via
-- uk_recon_webhook_dedupe, applied by the guard procedure below after the
-- fail-fast duplicate check.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS payment_reconciliation (
  id BIGINT NOT NULL AUTO_INCREMENT,
  church_id BIGINT NOT NULL,
  contribution_id BIGINT NULL,
  gateway_reference VARCHAR(128) NOT NULL,
  gateway_event_id VARCHAR(255) NOT NULL,
  match_result VARCHAR(32) NOT NULL COMMENT 'MatchResult as STRING: MATCHED, MISMATCHED, UNMATCHED',
  account_expires_at DATETIME(6) NULL COMMENT 'UTC account expiry, when known',
  received_at DATETIME(6) NOT NULL COMMENT 'UTC instant the webhook was received',
  processed_at DATETIME(6) NULL COMMENT 'UTC instant the webhook was processed',
  CONSTRAINT pk_payment_reconciliation PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------
-- Table 4: contribution_audit_event (entity ContributionAuditEvent).
-- Append-only audit facts: create and read only. This file creates the table
-- only; no update/delete grants or paths are defined here. entity_type stored
-- as STRING enum -> VARCHAR(32).
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS contribution_audit_event (
  id BIGINT NOT NULL AUTO_INCREMENT,
  church_id BIGINT NOT NULL,
  actor_id VARCHAR(255) NOT NULL,
  action VARCHAR(128) NOT NULL,
  entity_type VARCHAR(32) NOT NULL COMMENT 'EntityType as STRING: CATEGORY, CONTRIBUTION',
  entity_id BIGINT NOT NULL,
  reason_code VARCHAR(128) NOT NULL,
  occurred_at DATETIME(6) NOT NULL COMMENT 'UTC instant the audited fact occurred',
  CONSTRAINT pk_contribution_audit_event PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------
-- Table 5: contribution_outbox (transactional outbox for contribution events).
-- Written inside the domain transaction; a separate dispatcher publishes rows
-- and flips published. published is 0 = pending, 1 = published.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS contribution_outbox (
  id BIGINT NOT NULL AUTO_INCREMENT,
  church_id BIGINT NOT NULL,
  aggregate_type VARCHAR(128) NOT NULL COMMENT 'Aggregate kind, e.g. CONTRIBUTION',
  aggregate_id BIGINT NOT NULL,
  event_type VARCHAR(128) NOT NULL,
  payload JSON NOT NULL,
  headers JSON NULL,
  published TINYINT(1) NOT NULL DEFAULT 0 COMMENT '0 pending, 1 published',
  created_at DATETIME(6) NOT NULL COMMENT 'UTC instant the outbox row was created',
  CONSTRAINT pk_contribution_outbox PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ---------------------------------------------------------------------------
-- Guard: contribution_category secondary indexes.
-- Fail-fast precondition (table exists) runs before any index is created;
-- each index-existence check uses COUNT(DISTINCT index_name).
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v1_category_indexes;
CREATE PROCEDURE sp_v1_category_indexes()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_idx INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'contribution_category';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V1_CONTRIB_FAIL_FAST: contribution_category missing, index apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution_category'
    AND index_name = 'idx_category_church';
  IF v_idx = 0 THEN
    CREATE INDEX idx_category_church ON contribution_category (church_id);
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution_category'
    AND index_name = 'idx_category_church_active';
  IF v_idx = 0 THEN
    CREATE INDEX idx_category_church_active ON contribution_category (church_id, active);
  END IF;
END;
CALL sp_v1_category_indexes();
DROP PROCEDURE IF EXISTS sp_v1_category_indexes;

-- ---------------------------------------------------------------------------
-- Guard: contribution unique key plus secondary indexes.
-- Fail-fast preconditions (table exists; zero duplicate per-church
-- idempotency keys) run before the unique key or any index is created.
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v1_contribution_keys;
CREATE PROCEDURE sp_v1_contribution_keys()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_dup INT DEFAULT 0;
  DECLARE v_idx INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'contribution';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V1_CONTRIB_FAIL_FAST: contribution missing, key apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_dup FROM (
    SELECT 1 FROM contribution
    GROUP BY church_id, idempotency_key HAVING COUNT(*) > 1
  ) AS dup_keys;
  IF v_dup > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V1_CONTRIB_FAIL_FAST: duplicate (church_id, idempotency_key) rows block uk_contrib_church_key',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution'
    AND index_name = 'uk_contrib_church_key';
  IF v_idx = 0 THEN
    ALTER TABLE contribution
      ADD CONSTRAINT uk_contrib_church_key UNIQUE (church_id, idempotency_key);
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution'
    AND index_name = 'idx_contrib_church';
  IF v_idx = 0 THEN
    CREATE INDEX idx_contrib_church ON contribution (church_id);
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution'
    AND index_name = 'idx_contrib_category';
  IF v_idx = 0 THEN
    CREATE INDEX idx_contrib_category ON contribution (category_id);
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution'
    AND index_name = 'idx_contrib_status';
  IF v_idx = 0 THEN
    CREATE INDEX idx_contrib_status ON contribution (status);
  END IF;
END;
CALL sp_v1_contribution_keys();
DROP PROCEDURE IF EXISTS sp_v1_contribution_keys;

-- ---------------------------------------------------------------------------
-- Guard: payment_reconciliation unique key plus secondary indexes.
-- Fail-fast preconditions (table exists; zero duplicate webhook pairs) run
-- before the unique key or any index is created.
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v1_recon_keys;
CREATE PROCEDURE sp_v1_recon_keys()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_dup INT DEFAULT 0;
  DECLARE v_idx INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'payment_reconciliation';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V1_CONTRIB_FAIL_FAST: payment_reconciliation missing, key apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_dup FROM (
    SELECT 1 FROM payment_reconciliation
    GROUP BY gateway_event_id, gateway_reference HAVING COUNT(*) > 1
  ) AS dup_keys;
  IF v_dup > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V1_CONTRIB_FAIL_FAST: duplicate (gateway_event_id, gateway_reference) rows block uk_recon_webhook_dedupe',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'payment_reconciliation'
    AND index_name = 'uk_recon_webhook_dedupe';
  IF v_idx = 0 THEN
    ALTER TABLE payment_reconciliation
      ADD CONSTRAINT uk_recon_webhook_dedupe UNIQUE (gateway_event_id, gateway_reference);
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'payment_reconciliation'
    AND index_name = 'idx_recon_church';
  IF v_idx = 0 THEN
    CREATE INDEX idx_recon_church ON payment_reconciliation (church_id);
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'payment_reconciliation'
    AND index_name = 'idx_recon_contribution';
  IF v_idx = 0 THEN
    CREATE INDEX idx_recon_contribution ON payment_reconciliation (contribution_id);
  END IF;
END;
CALL sp_v1_recon_keys();
DROP PROCEDURE IF EXISTS sp_v1_recon_keys;

-- ---------------------------------------------------------------------------
-- Guard: contribution_audit_event secondary indexes.
-- Fail-fast precondition (table exists) runs before any index is created;
-- each index-existence check uses COUNT(DISTINCT index_name).
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v1_audit_indexes;
CREATE PROCEDURE sp_v1_audit_indexes()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_idx INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'contribution_audit_event';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V1_CONTRIB_FAIL_FAST: contribution_audit_event missing, index apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution_audit_event'
    AND index_name = 'idx_audit_church';
  IF v_idx = 0 THEN
    CREATE INDEX idx_audit_church ON contribution_audit_event (church_id);
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution_audit_event'
    AND index_name = 'idx_audit_entity';
  IF v_idx = 0 THEN
    CREATE INDEX idx_audit_entity ON contribution_audit_event (church_id, entity_type, entity_id);
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution_audit_event'
    AND index_name = 'idx_audit_action';
  IF v_idx = 0 THEN
    CREATE INDEX idx_audit_action ON contribution_audit_event (church_id, action, occurred_at);
  END IF;
END;
CALL sp_v1_audit_indexes();
DROP PROCEDURE IF EXISTS sp_v1_audit_indexes;

-- ---------------------------------------------------------------------------
-- Guard: contribution_outbox church-first poll index.
-- Fail-fast precondition (table exists) runs before the index is created;
-- the index-existence check uses COUNT(DISTINCT index_name).
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v1_outbox_indexes;
CREATE PROCEDURE sp_v1_outbox_indexes()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_idx INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'contribution_outbox';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V1_CONTRIB_FAIL_FAST: contribution_outbox missing, index apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution_outbox'
    AND index_name = 'idx_outbox_church_pub';
  IF v_idx = 0 THEN
    CREATE INDEX idx_outbox_church_pub ON contribution_outbox (church_id, published, created_at);
  END IF;
END;
CALL sp_v1_outbox_indexes();
DROP PROCEDURE IF EXISTS sp_v1_outbox_indexes;

-- ---------------------------------------------------------------------------
-- Rollback reference (manual U1; NOT executed by Flyway Community).
-- Reverses this file only, reverse dependency order. Forward fixes ship as
-- V2+; this file itself is never edited after ship.
--
-- ALTER TABLE contribution DROP INDEX uk_contrib_church_key;
-- ALTER TABLE payment_reconciliation DROP INDEX uk_recon_webhook_dedupe;
-- DROP INDEX idx_outbox_church_pub ON contribution_outbox;
-- DROP INDEX idx_audit_action ON contribution_audit_event;
-- DROP INDEX idx_audit_entity ON contribution_audit_event;
-- DROP INDEX idx_audit_church ON contribution_audit_event;
-- DROP INDEX idx_recon_contribution ON payment_reconciliation;
-- DROP INDEX idx_recon_church ON payment_reconciliation;
-- DROP INDEX idx_contrib_status ON contribution;
-- DROP INDEX idx_contrib_category ON contribution;
-- DROP INDEX idx_contrib_church ON contribution;
-- DROP INDEX idx_category_church_active ON contribution_category;
-- DROP INDEX idx_category_church ON contribution_category;
-- DROP TABLE IF EXISTS contribution_outbox;
-- DROP TABLE IF EXISTS contribution_audit_event;
-- DROP TABLE IF EXISTS payment_reconciliation;
-- DROP TABLE IF EXISTS contribution;
-- DROP TABLE IF EXISTS contribution_category;
-- ---------------------------------------------------------------------------
