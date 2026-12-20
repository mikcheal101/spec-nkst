-- R6-R7-rollback.sql
-- Rollback for V6__immutability_triggers.sql and V7__runtime_least_privilege.sql.
-- REHEARSAL ONLY. This file weakens ledger defense on purpose to restore the
-- pre-V6/V7 state. Never run it against a live ledger without written
-- approval from Hirekaan Micheal Hemen.
--
-- Rehearsal note:
-- 1. Take a backup and record SHOW GRANTS for 'audit_app'@'%', 'audit_writer',
--    and 'audit_reader', plus SHOW TRIGGERS FROM the ledger schema.
-- 2. Run sections 1 and 2 below on a throwaway schema with the same grants.
-- 3. Check that the two triggers exist again and that the table grants match
--    the recorded pre-V7 state.
-- 4. Remove the Liquibase history rows for changesets 6 and 7 by hand:
--    DELETE FROM DATABASECHANGELOG
--      WHERE ID IN ('006-immutability-triggers', '007-runtime-least-privilege');
-- 5. Run Liquibase update again and confirm V6 and V7 re-apply with no error.
-- 6. Discard the rehearsal schema. Keep the production schema unchanged.

-- Section 1: V6 rollback. Restore the V2 trigger definitions.
-- Single-statement trigger bodies keep this file runnable from the mysql
-- client without DELIMITER directives.
DROP TRIGGER IF EXISTS trg_audit_event_no_update;
DROP TRIGGER IF EXISTS trg_audit_event_no_delete;

CREATE TRIGGER trg_audit_event_no_update
BEFORE UPDATE ON audit_event
FOR EACH ROW
SIGNAL SQLSTATE '45000'
    SET MESSAGE_TEXT = 'AUDIT_LEDGER_DENY_UPDATE: Audit Event is immutable; update rejected',
        MYSQL_ERRNO = 1644;

CREATE TRIGGER trg_audit_event_no_delete
BEFORE DELETE ON audit_event
FOR EACH ROW
SIGNAL SQLSTATE '45000'
    SET MESSAGE_TEXT = 'AUDIT_LEDGER_DENY_DELETE: Audit Event is immutable; delete rejected',
        MYSQL_ERRNO = 1645;

-- Section 2: V7 rollback. Restore the table-level grants that V7 removed.
-- Run this only when the rehearsal needs the old runtime power back.
-- Grantee rule (see V2/V5/V7): the runtime identity is USER 'audit_app'@'%'
-- (named explicitly); 'audit_writer'/'audit_reader' are pure roles and stay
-- bare, because roles cannot carry a host part and the migration identity
-- cannot create login users.
GRANT UPDATE, DELETE, DROP ON audit_event TO 'audit_app'@'%';
GRANT UPDATE, DELETE, DROP ON audit_event TO 'audit_writer';
GRANT UPDATE, DELETE, DROP ON audit_event TO 'audit_reader';

-- Section 3: Optional schema-level restore. V7 removed these only when they
-- existed. Re-grant by hand only if the rehearsal recorded them as present.
-- GRANT UPDATE, DELETE, DROP ON `church_audit_ledger_db`.* TO 'audit_app'@'%';
