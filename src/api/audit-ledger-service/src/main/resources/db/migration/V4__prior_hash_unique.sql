-- V4: Single-chain guard for audit_event (C2 follow-up).
-- V1-V3 are frozen: never edit shipped migrations, add new files only.
-- Adds a UNIQUE constraint on prior_hash so exactly one row chains after
-- each head hash. A concurrent second genesis (or any fork) fails as a
-- unique conflict, which the service maps to an idempotent retry that
-- re-reads the head. Deterministic: no data change, constraint only.
ALTER TABLE audit_event ADD CONSTRAINT uq_audit_event_prior_hash UNIQUE (prior_hash);
