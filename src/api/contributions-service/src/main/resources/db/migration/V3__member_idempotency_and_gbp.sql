-- V3__member_idempotency_and_gbp.sql
-- Idempotency keys become unique per member (research.md D8) and the money
-- vocabularies admit GBP (FR-021, contributions-api.openapi.yaml).
-- Additive only. V1 and V2 are immutable and this file never edits them.
-- Pure DDL plus fixed guard checks, no NOW(), no UUID(), no RAND(), no
-- environment-dependent values. MySQL 8 syntax. UTC rule unchanged.
--
-- What changes and why:
--   * contribution idempotency re-scopes from (church_id, idempotency_key)
--     to (church_id, member_id, idempotency_key). D8 makes a key unique per
--     member: two members of one church may use the same client key and each
--     gets its own payment intent. The old unique is dropped only after the
--     fail-fast duplicate guard passes, and the new unique lands after it.
--   * chk_contrib_currency and chk_category_currency admit GBP next to NGN
--     and USD. The enums carry GBP, so the storage checks must agree or a
--     valid GBP row would fail at insert.
--
-- Constitution X notes (mirrors V1 and V2):
--   * Deterministic: every statement is re-runnable with identical results.
--     Each change applies only after an existence check, so a re-run is a
--     no-op instead of an error.
--   * Reversible: a manual rollback reference is appended at the end of this
--     file (drops only objects created here, reverse dependency order).
--     Forward fixes ship as V4+, never as edits to this file.
--   * Fail-fast preconditions run before any unique or check is applied:
--     each guard asserts its parent tables exist and its data-validity
--     checks return zero, raising SQLSTATE 45000 with a fixed message.

-- ---------------------------------------------------------------------------
-- Guard: member-scoped idempotency unique.
-- Fail-fast preconditions (table exists; zero duplicate per-member keys)
-- run before the old per-church unique drops and the new one lands.
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v3_member_idempotency;
CREATE PROCEDURE sp_v3_member_idempotency()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_dup INT DEFAULT 0;
  DECLARE v_idx INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'contribution';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V3_CONTRIB_FAIL_FAST: contribution missing, member idempotency apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_dup FROM (
    SELECT 1 FROM `contribution`
    GROUP BY church_id, member_id, idempotency_key HAVING COUNT(*) > 1
  ) AS dup_keys;
  IF v_dup > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V3_CONTRIB_FAIL_FAST: duplicate (church_id, member_id, idempotency_key) rows block uk_contrib_member_key',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution'
    AND index_name = 'uk_contrib_church_key';
  IF v_idx > 0 THEN
    ALTER TABLE `contribution` DROP INDEX `uk_contrib_church_key`;
  END IF;

  SELECT COUNT(DISTINCT index_name) INTO v_idx FROM information_schema.statistics
  WHERE table_schema = DATABASE()
    AND table_name = 'contribution'
    AND index_name = 'uk_contrib_member_key';
  IF v_idx = 0 THEN
    ALTER TABLE `contribution`
      ADD CONSTRAINT uk_contrib_member_key
      UNIQUE (church_id, member_id, idempotency_key);
  END IF;
END;
CALL sp_v3_member_idempotency();
DROP PROCEDURE IF EXISTS sp_v3_member_idempotency;

-- ---------------------------------------------------------------------------
-- Guard: GBP joins the money vocabularies.
-- Fail-fast preconditions (tables exist; zero unknown-currency rows) run
-- before either currency CHECK is dropped and re-added.
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v3_currency_vocabulary;
CREATE PROCEDURE sp_v3_currency_vocabulary()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_bad INT DEFAULT 0;
  DECLARE v_chk INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name IN ('contribution', 'contribution_category');
  IF v_tbl <> 2 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V3_CONTRIB_FAIL_FAST: money tables missing, currency apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_bad FROM `contribution` WHERE currency NOT IN ('NGN', 'USD', 'GBP');
  IF v_bad > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V3_CONTRIB_FAIL_FAST: unknown currency blocks chk_contrib_currency',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_bad FROM `contribution_category`
  WHERE currency NOT IN ('NGN', 'USD', 'GBP');
  IF v_bad > 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V3_CONTRIB_FAIL_FAST: unknown currency blocks chk_category_currency',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_chk FROM information_schema.table_constraints
  WHERE table_schema = DATABASE() AND table_name = 'contribution'
    AND constraint_name = 'chk_contrib_currency' AND constraint_type = 'CHECK';
  IF v_chk > 0 THEN
    ALTER TABLE `contribution` DROP CHECK chk_contrib_currency;
  END IF;
  ALTER TABLE `contribution`
    ADD CONSTRAINT chk_contrib_currency CHECK (currency IN ('NGN', 'USD', 'GBP'));

  SELECT COUNT(*) INTO v_chk FROM information_schema.table_constraints
  WHERE table_schema = DATABASE() AND table_name = 'contribution_category'
    AND constraint_name = 'chk_category_currency' AND constraint_type = 'CHECK';
  IF v_chk > 0 THEN
    ALTER TABLE `contribution_category` DROP CHECK chk_category_currency;
  END IF;
  ALTER TABLE `contribution_category`
    ADD CONSTRAINT chk_category_currency CHECK (currency IN ('NGN', 'USD', 'GBP'));
END;
CALL sp_v3_currency_vocabulary();
DROP PROCEDURE IF EXISTS sp_v3_currency_vocabulary;

-- ---------------------------------------------------------------------------
-- Guard: payment channel column on contribution.
-- Fail-fast precondition (table exists) runs before the column is added.
-- ---------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_v3_channel_column;
CREATE PROCEDURE sp_v3_channel_column()
BEGIN
  DECLARE v_tbl INT DEFAULT 0;
  DECLARE v_col INT DEFAULT 0;

  SELECT COUNT(*) INTO v_tbl FROM information_schema.tables
  WHERE table_schema = DATABASE() AND table_name = 'contribution';
  IF v_tbl = 0 THEN
    SIGNAL SQLSTATE '45000'
      SET MESSAGE_TEXT = 'V3_CONTRIB_FAIL_FAST: contribution missing, channel apply refused',
          MYSQL_ERRNO = 1644;
  END IF;

  SELECT COUNT(*) INTO v_col FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'contribution'
    AND column_name = 'channel';
  IF v_col = 0 THEN
    ALTER TABLE `contribution` ADD COLUMN `channel` VARCHAR(32) NOT NULL
      DEFAULT 'PAYSTACK_CHECKOUT'
      COMMENT 'Channel as STRING: PAYSTACK_CHECKOUT, DEDICATED_VIRTUAL_ACCOUNT';
  END IF;
END;
CALL sp_v3_channel_column();
DROP PROCEDURE IF EXISTS sp_v3_channel_column;

-- ---------------------------------------------------------------------------
-- Rollback reference (manual U3; NOT executed by Flyway Community).
-- Reverses this file only, reverse dependency order. Forward fixes ship as
-- V4+; this file itself is never edited after ship.
--
-- ALTER TABLE `contribution_category` DROP CHECK chk_category_currency;
-- ALTER TABLE `contribution_category` ADD CONSTRAINT chk_category_currency CHECK (currency IN ('NGN', 'USD'));
-- ALTER TABLE `contribution` DROP CHECK chk_contrib_currency;
-- ALTER TABLE `contribution` ADD CONSTRAINT chk_contrib_currency CHECK (currency IN ('NGN', 'USD'));
-- ALTER TABLE `contribution` DROP INDEX uk_contrib_member_key;
-- ALTER TABLE `contribution` ADD CONSTRAINT uk_contrib_church_key UNIQUE (church_id, idempotency_key);
-- ---------------------------------------------------------------------------
