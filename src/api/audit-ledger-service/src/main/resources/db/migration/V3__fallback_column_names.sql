-- V3: Align fallback_buffer column names with the entity model.
-- V1 used ledger_intent_seq and next_retry_at. The entity and data-model
-- use ledger_intent_sequence and next_retry_time. Rename keeps one term.
-- Deterministic: renames only, no data change.

ALTER TABLE fallback_buffer
  CHANGE COLUMN ledger_intent_seq ledger_intent_sequence BIGINT NOT NULL
  COMMENT 'Ledger-intent order for replay';

ALTER TABLE fallback_buffer
  CHANGE COLUMN next_retry_at next_retry_time DATETIME(6) NULL
  COMMENT 'UTC next retry time';
