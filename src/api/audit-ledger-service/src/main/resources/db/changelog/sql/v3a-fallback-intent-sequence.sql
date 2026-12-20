-- V3 first half: align the intent-order column with the entity model.
-- V1 used ledger_intent_seq; the entity and data model use
-- ledger_intent_sequence. Each V3 column lives in its own changeset so a
-- half-applied rename never blocks the other one.
-- Deterministic: rename only, no data change.
ALTER TABLE fallback_buffer
  CHANGE COLUMN ledger_intent_seq ledger_intent_sequence BIGINT NOT NULL
  COMMENT 'Ledger-intent order for replay';
