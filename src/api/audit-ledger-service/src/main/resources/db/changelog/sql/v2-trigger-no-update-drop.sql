-- V2 storage-layer block for all roles with no exception in v1 (FR-006).
-- Triggers fire for every role, including privileged writers, because version 1
-- forbids all removal and all mutation. A later governance decision defines any hold path.
DROP TRIGGER IF EXISTS trg_audit_event_no_update;
