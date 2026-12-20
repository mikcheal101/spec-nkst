-- V4 guard: remove a same-named index that does not enforce the chain.
-- The canonical uq_audit_event_prior_hash is UNIQUE on exactly one column,
-- prior_hash. A non-unique index, a multi-column index, or an index on any
-- other column under that name silently defeats the single-chain guard, so
-- it is dropped before the create changeset rebuilds the canonical shape.
-- Deterministic: fixed index name, no data change.
DROP INDEX uq_audit_event_prior_hash ON audit_event;
