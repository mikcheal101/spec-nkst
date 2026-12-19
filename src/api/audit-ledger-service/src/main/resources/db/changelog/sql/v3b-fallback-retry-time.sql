-- V3 second half: align the retry-time column with the entity model.
-- V1 used next_retry_at; the entity and data model use next_retry_time.
-- Each V3 column lives in its own changeset so a half-applied rename never
-- blocks the other one.
-- Deterministic: rename only, no data change.
ALTER TABLE fallback_buffer
  CHANGE COLUMN next_retry_at next_retry_time DATETIME(6) NULL
  COMMENT 'UTC next retry time';
