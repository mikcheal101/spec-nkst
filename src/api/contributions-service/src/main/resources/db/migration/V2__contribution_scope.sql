-- V2__contribution_scope.sql
-- Per-church webhook dedupe, church-first composites, money CHECKs,
-- RESTRICT-only foreign keys, and optimistic-lock version columns.
-- Additive only. V1 is immutable and this file never edits it. Pure DDL
-- plus fixed guard checks, no NOW(), no UUID(), no RAND(), no
-- environment-dependent values. MySQL 8 syntax. UTC rule: all
-- DATETIME(6) values are UTC. Flyway owns the schema; Hibernate runs
-- with ddl-auto=validate and never mutates it.
--
-- What changes and why:
--   * payment_reconciliation dedupe re-scopes per church. The V1 global
--     unique uk_recon_webhook_dedupe on (gateway_event_id,
--     gateway_reference) wrongly collided across churches. V2 drops it
--     (after a fail-fast duplicate guard) and adds the per-church
--     uk_recon_church_webhook_dedupe on
--     (church_id, gateway_event_id, gateway_reference), which the
--     webhook worker reads through findByChurchIdAndGatewayEventId.
--   * contribution gains church-first composites for every hot lookup:
--     (church_id, status), (church_id, category_id),
--     (church_id, member_id), (church_id, gateway_reference). The new
--     findByChurchIdAndGatewayReference finder uses the last one.
--     payment_reconciliation gains (church_id, gateway_event_id).
--   * CHECKs pin the money vocabularies at the storage layer:
--     amount_minor > 0, currency in NGN/USD, status/type/match_result
--     vocabularies, and category min/max sanity. Application validation
--     stays first; these fail closed on any bypass.
--   * Foreign keys use RESTRICT and never cascade-delete money. A delete
--     of a category or contribution carrying money fails instead of
--     spilling into child rows. contribution.category_id references
--     contribution_category, and payment_reconciliation.contribution_id
--     references contribution.
--   * member_id stays loose on purpose: members live in another bounded
--     context (another service owns identity), so no cross-service
--     foreign key is declared here. The application layer validates
--     membership before insert; orphans are rejected above the schema.
--   * version columns back the @Version optimistic locks on
--     Contribution and PaymentReconciliation. Concurrent settles collide
--     on the lock; callers catch the exception and re-read before retry.
--
-- Constitution X notes (mirrors V1):
--   * Deterministic: every statement is re-runnable with identical
--     results. Columns, checks, keys, and indexes are each applied only
--     after an existence check, so a re-run is a no-op instead of an
--     error.
--   * Reversible: a manual rollback reference is appended at the end of
--     this file (drops only objects created here, reverse dependency
--     order). Forward fixes ship as V3+, never as edits to this file.
--   * Fail-fast preconditions execute before any check, key, index, or
--     constraint is created: each guard procedure first asserts the
--     parent tables exist and asserts the data-validity checks below
--     return zero, raising SQLSTATE 45000 with a fixed message on
--     violation instead of surfacing a cryptic engine error mid-run.
--   * Index-existence checks use COUNT(DISTINCT index_name) over
--     information_schema.statistics (one row per indexed column, so a
--     plain row count would over-count multi-column indexes). Raw
--     information_schema.statistics row counts are never used as signals.

-- ---------------------------------------------------------------------------
-- Guard: optimistic-lock version columns on money tables.
-- Fail-fast precondition (tables exist) runs before any column is added.
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v2_version_columns;
CREATE PROCEDURE sp_v2_version_columns()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_col INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'contribution';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: contribution missing, version apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'payment_reconciliation';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: payment_reconciliation missing, version apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_col FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'contribution'
    AND column_name = 'version';
  IF v_col = 0 THEN
    ALTER TABLE `contribution` ADD COLUMN `version` BIGINT NOT NULL DEFAULT 0;
  END IF;

  SELECT COUNT(*) INTO v_col FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'payment_reconciliation'
    AND column_name = 'version';
  IF v_col = 0 THEN
    ALTER TABLE `payment_reconciliation` ADD COLUMN `version` BIGINT NOT NULL DEFAULT 0;
  END IF;
END;
CALL sp_v2_version_columns();
DROP PROCEDURE IF EXISTS sp_v2_version_columns;

-- ---------------------------------------------------------------------------
-- Guard: contribution CHECKs for money vocabularies.
-- Fail-fast preconditions (table exists; zero violating rows) run before
-- any CHECK is added. Application validation stays first; these fail
-- closed on any bypass.
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v2_contribution_checks;
CREATE PROCEDURE sp_v2_contribution_checks()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_bad INT DEFAULT 0;
  DECLARE v_chk INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'contribution';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: contribution missing, check apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_bad FROM `contribution` WHERE NOT (amount_minor > 0);
  IF v_bad > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: non-positive amount_minor blocks chk_contrib_amount_positive',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_bad FROM `contribution` WHERE currency NOT IN ('NGN', 'USD');
  IF v_bad > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: unknown currency blocks chk_contrib_currency',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_bad FROM `contribution`
  WHERE status NOT IN ('PENDING', 'SETTLED', 'REVERSED', 'FAILED');
  IF v_bad > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: unknown status blocks chk_contrib_status',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_chk FROM information_schema.table_constraints
  WHERE table_schema = DATABASE() AND table_name = 'contribution'
    AND constraint_name = 'chk_contrib_amount_positive' AND constraint_type = 'CHECK';
  IF v_chk = 0 THEN
    ALTER TABLE `contribution`
      ADD CONSTRAINT chk_contrib_amount_positive CHECK (amount_minor > 0);
  END IF;

  SELECT COUNT(*) INTO v_chk FROM information_schema.table_constraints
  WHERE table_schema = DATABASE() AND table_name = 'contribution'
    AND constraint_name = 'chk_contrib_currency' AND constraint_type = 'CHECK';
  IF v_chk = 0 THEN
    ALTER TABLE `contribution`
      ADD CONSTRAINT chk_contrib_currency CHECK (currency IN ('NGN', 'USD'));
  END IF;

  SELECT COUNT(*) INTO v_chk FROM information_schema.table_constraints
  WHERE table_schema = DATABASE() AND table_name = 'contribution'
    AND constraint_name = 'chk_contrib_status' AND constraint_type = 'CHECK';
  IF v_chk = 0 THEN
    ALTER TABLE `contribution`
      ADD CONSTRAINT chk_contrib_status
      CHECK (status IN ('PENDING', 'SETTLED', 'REVERSED', 'FAILED'));
  END IF;
END;
CALL sp_v2_contribution_checks();
DROP PROCEDURE IF EXISTS sp_v2_contribution_checks;

-- ---------------------------------------------------------------------------
-- Guard: contribution_category CHECKs for type, currency, and bounds.
-- Fail-fast preconditions (table exists; zero violating rows) run before
-- any CHECK is added.
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v2_category_checks;
CREATE PROCEDURE sp_v2_category_checks()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_bad INT DEFAULT 0;
  DECLARE v_chk INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'contribution_category';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: contribution_category missing, check apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_bad FROM `contribution_category`
  WHERE type NOT IN ('TITHE', 'OFFERING', 'CUSTOM_OTHER');
  IF v_bad > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: unknown type blocks chk_category_type',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_bad FROM `contribution_category`
  WHERE currency NOT IN ('NGN', 'USD');
  IF v_bad > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: unknown currency blocks chk_category_currency',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_bad FROM `contribution_category`
  WHERE (min_amount_minor IS NOT NULL AND min_amount_minor < 0)
     OR (max_amount_minor IS NOT NULL AND max_amount_minor < 0)
     OR (min_amount_minor IS NOT NULL AND max_amount_minor IS NOT NULL
         AND min_amount_minor > max_amount_minor);
  IF v_bad > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: insane bounds block chk_category_bounds',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_chk FROM information_schema.table_constraints
  WHERE table_schema = DATABASE() AND table_name = 'contribution_category'
    AND constraint_name = 'chk_category_type' AND constraint_type = 'CHECK';
  IF v_chk = 0 THEN
    ALTER TABLE `contribution_category`
      ADD CONSTRAINT chk_category_type CHECK (type IN ('TITHE', 'OFFERING', 'CUSTOM_OTHER'));
  END IF;

  SELECT COUNT(*) INTO v_chk FROM information_schema.table_constraints
  WHERE table_schema = DATABASE() AND table_name = 'contribution_category'
    AND constraint_name = 'chk_category_currency' AND constraint_type = 'CHECK';
  IF v_chk = 0 THEN
    ALTER TABLE `contribution_category`
      ADD CONSTRAINT chk_category_currency CHECK (currency IN ('NGN', 'USD'));
  END IF;

  SELECT COUNT(*) INTO v_chk FROM information_schema.table_constraints
  WHERE table_schema = DATABASE() AND table_name = 'contribution_category'
    AND constraint_name = 'chk_category_bounds' AND constraint_type = 'CHECK';
  IF v_chk = 0 THEN
    ALTER TABLE `contribution_category`
      ADD CONSTRAINT chk_category_bounds CHECK (
        (min_amount_minor IS NULL OR min_amount_minor >= 0)
        AND (max_amount_minor IS NULL OR max_amount_minor >= 0)
        AND (min_amount_minor IS NULL OR max_amount_minor IS NULL
             OR min_amount_minor <= max_amount_minor));
  END IF;
END;
CALL sp_v2_category_checks();
DROP PROCEDURE IF EXISTS sp_v2_category_checks;

-- ---------------------------------------------------------------------------
-- Guard: payment_reconciliation CHECK for the match vocabulary.
-- Fail-fast preconditions (table exists; zero violating rows) run before
-- the CHECK is added.
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v2_recon_checks;
CREATE PROCEDURE sp_v2_recon_checks()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_bad INT DEFAULT 0;
  DECLARE v_chk INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'payment_reconciliation';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: payment_reconciliation missing, check apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_bad FROM `payment_reconciliation`
  WHERE match_result NOT IN ('MATCHED', 'MISMATCHED', 'UNMATCHED');
  IF v_bad > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: unknown match_result blocks chk_recon_match_result',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_chk FROM information_schema.table_constraints
  WHERE table_schema = DATABASE() AND table_name = 'payment_reconciliation'
    AND constraint_name = 'chk_recon_match_result' AND constraint_type = 'CHECK';
  IF v_chk = 0 THEN
    ALTER TABLE `payment_reconciliation`
      ADD CONSTRAINT chk_recon_match_result
      CHECK (match_result IN ('MATCHED', 'MISMATCHED', 'UNMATCHED'));
  END IF;
END;
CALL sp_v2_recon_checks();
DROP PROCEDURE IF EXISTS sp_v2_recon_checks;

-- ---------------------------------------------------------------------------
-- Guard: money foreign keys with RESTRICT, never cascade-delete money.
-- Fail-fast preconditions (tables exist; zero orphan rows) run before any
-- foreign key is added. member_id stays loose on purpose (see file head).
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v2_money_fks;
CREATE PROCEDURE sp_v2_money_fks()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_bad INT DEFAULT 0;
  DECLARE v_fk INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name IN
    ('contribution', 'contribution_category', 'payment_reconciliation');
  IF v_tbl <> 3 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: money tables missing, fk apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_bad FROM `contribution` c
  LEFT JOIN `contribution_category` g ON g.id = c.category_id
  WHERE g.id IS NULL;
  IF v_bad > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: orphan category_id rows block fk_contrib_category',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_bad FROM `payment_reconciliation` r
  LEFT JOIN `contribution` c ON c.id = r.contribution_id
  WHERE r.contribution_id IS NOT NULL AND c.id IS NULL;
  IF v_bad > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: orphan contribution_id rows block fk_recon_contribution',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_fk FROM information_schema.table_constraints
  WHERE table_schema = DATABASE() AND table_name = 'contribution'
    AND constraint_name = 'fk_contrib_category' AND constraint_type = 'FOREIGN KEY';
  IF v_fk = 0 THEN
    ALTER TABLE `contribution`
      ADD CONSTRAINT fk_contrib_category FOREIGN KEY (category_id)
      REFERENCES `contribution_category` (id) ON DELETE RESTRICT ON UPDATE RESTRICT;
  END IF;

  SELECT COUNT(*) INTO v_fk FROM information_schema.table_constraints
  WHERE table_schema = DATABASE() AND table_name = 'payment_reconciliation'
    AND constraint_name = 'fk_recon_contribution' AND constraint_type = 'FOREIGN KEY';
  IF v_fk = 0 THEN
    ALTER TABLE `payment_reconciliation`
      ADD CONSTRAINT fk_recon_contribution FOREIGN KEY (contribution_id)
      REFERENCES `contribution` (id) ON DELETE RESTRICT ON UPDATE RESTRICT;
  END IF;
END;
CALL sp_v2_money_fks();
DROP PROCEDURE IF EXISTS sp_v2_money_fks;

-- ---------------------------------------------------------------------------
-- Guard: webhook dedupe re-scopes from global to per church.
-- Fail-fast preconditions (table exists; zero per-church duplicate pairs)
-- run before the old global unique drops and the per-church unique lands.
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v2_recon_scope;
CREATE PROCEDURE sp_v2_recon_scope()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_dup INT DEFAULT 0;
  DECLARE v_idx INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'payment_reconciliation';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: payment_reconciliation missing, scope apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_dup FROM (
    SELECT 1 FROM `payment_reconciliation`
    GROUP BY church_id, gateway_event_id, gateway_reference HAVING COUNT(*) > 1
  ) AS dup_keys;
  IF v_dup > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: duplicate (church_id, gateway_event_id, gateway_reference) rows block uk_recon_church_webhook_dedupe',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'payment_reconciliation'
    AND index_name = 'uk_recon_webhook_dedupe';
  IF v_idx > 0 THEN
    ALTER TABLE `payment_reconciliation` DROP INDEX `uk_recon_webhook_dedupe`;
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'payment_reconciliation'
    AND index_name = 'uk_recon_church_webhook_dedupe';
  IF v_idx = 0 THEN
    ALTER TABLE `payment_reconciliation`
      ADD CONSTRAINT uk_recon_church_webhook_dedupe
      UNIQUE (church_id, gateway_event_id, gateway_reference);
  END IF;
END;
CALL sp_v2_recon_scope();
DROP PROCEDURE IF EXISTS sp_v2_recon_scope;

-- ---------------------------------------------------------------------------
-- Guard: contribution church-first composite indexes.
-- Fail-fast precondition (table exists) runs before any index is created;
-- each index-existence check uses COUNT(DISTINCT index_name).
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v2_contrib_indexes;
CREATE PROCEDURE sp_v2_contrib_indexes()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_idx INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'contribution';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: contribution missing, index apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution'
    AND index_name = 'idx_contrib_church_status';
  IF v_idx = 0 THEN
    CREATE INDEX idx_contrib_church_status ON `contribution` (church_id, status);
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution'
    AND index_name = 'idx_contrib_church_category';
  IF v_idx = 0 THEN
    CREATE INDEX idx_contrib_church_category ON `contribution` (church_id, category_id);
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution'
    AND index_name = 'idx_contrib_church_member';
  IF v_idx = 0 THEN
    CREATE INDEX idx_contrib_church_member ON `contribution` (church_id, member_id);
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution'
    AND index_name = 'idx_contrib_church_gwref';
  IF v_idx = 0 THEN
    CREATE INDEX idx_contrib_church_gwref ON `contribution` (church_id, gateway_reference);
  END IF;
END;
CALL sp_v2_contrib_indexes();
DROP PROCEDURE IF EXISTS sp_v2_contrib_indexes;

-- ---------------------------------------------------------------------------
-- Guard: payment_reconciliation church-first gateway event index.
-- Fail-fast precondition (table exists) runs before the index is created;
-- the index-existence check uses COUNT(DISTINCT index_name).
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v2_recon_indexes;
CREATE PROCEDURE sp_v2_recon_indexes()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_idx INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'payment_reconciliation';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V2_CONTRIB_FAIL_FAST: payment_reconciliation missing, index apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'payment_reconciliation'
    AND index_name = 'idx_recon_church_event';
  IF v_idx = 0 THEN
    CREATE INDEX idx_recon_church_event ON `payment_reconciliation` (church_id, gateway_event_id);
  END IF;
END;
CALL sp_v2_recon_indexes();
DROP PROCEDURE IF EXISTS sp_v2_recon_indexes;

-- ---------------------------------------------------------------------------
-- Rollback reference (manual U2; NOT executed by Flyway Community).
-- Reverses this file only, reverse dependency order. Forward fixes ship as
-- V3+; this file itself is never edited after ship.
--
-- ALTER TABLE `payment_reconciliation` DROP INDEX idx_recon_church_event;
-- ALTER TABLE `contribution` DROP INDEX idx_contrib_church_gwref;
-- ALTER TABLE `contribution` DROP INDEX idx_contrib_church_member;
-- ALTER TABLE `contribution` DROP INDEX idx_contrib_church_category;
-- ALTER TABLE `contribution` DROP INDEX idx_contrib_church_status;
-- ALTER TABLE `payment_reconciliation` DROP INDEX uk_recon_church_webhook_dedupe;
-- ALTER TABLE `payment_reconciliation` ADD CONSTRAINT uk_recon_webhook_dedupe UNIQUE (gateway_event_id, gateway_reference);
-- ALTER TABLE `payment_reconciliation` DROP FOREIGN KEY fk_recon_contribution;
-- ALTER TABLE `contribution` DROP FOREIGN KEY fk_contrib_category;
-- ALTER TABLE `payment_reconciliation` DROP CHECK chk_recon_match_result;
-- ALTER TABLE `contribution_category` DROP CHECK chk_category_bounds;
-- ALTER TABLE `contribution_category` DROP CHECK chk_category_currency;
-- ALTER TABLE `contribution_category` DROP CHECK chk_category_type;
-- ALTER TABLE `contribution` DROP CHECK chk_contrib_status;
-- ALTER TABLE `contribution` DROP CHECK chk_contrib_currency;
-- ALTER TABLE `contribution` DROP CHECK chk_contrib_amount_positive;
-- ALTER TABLE `payment_reconciliation` DROP COLUMN `version`;
-- ALTER TABLE `contribution` DROP COLUMN `version`;
-- ---------------------------------------------------------------------------
