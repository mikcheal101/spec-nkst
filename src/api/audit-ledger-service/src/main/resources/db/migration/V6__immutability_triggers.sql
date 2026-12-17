-- V6__immutability_triggers.sql
-- T085 [US3]: storage-layer immutability triggers for audit_event.
-- V1-V5 are frozen: never edit shipped migrations, add new files only.
-- V2 created the first denial triggers. V6 re-asserts them after the V5 DDL
-- revokes and keeps one canonical definition per trigger. The denial codes
-- stay identical to V2 so callers and tests see one fixed message.
-- Defense in depth: the API returns 405 (FR-001), V7 removes the runtime
-- privilege (FR-005 style), and this file blocks the write at the store.
-- Triggers fire for every account, including root and a migration identity.
-- MySQL syntax. Deterministic: no random values, no timestamps.

DROP TRIGGER IF EXISTS trg_audit_event_no_update;
DROP TRIGGER IF EXISTS trg_audit_event_no_delete;

CREATE TRIGGER trg_audit_event_no_update
BEFORE UPDATE ON audit_event
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'AUDIT_LEDGER_DENY_UPDATE: Audit Event is immutable; update rejected',
            MYSQL_ERRNO = 1644;
END;

CREATE TRIGGER trg_audit_event_no_delete
BEFORE DELETE ON audit_event
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'AUDIT_LEDGER_DENY_DELETE: Audit Event is immutable; delete rejected',
            MYSQL_ERRNO = 1645;
END;
