-- V7__runtime_least_privilege.sql
-- T086 [US3]: the runtime identity keeps read and append only on the ledger.
-- V1-V6 are frozen: never edit shipped migrations, add new files only.
-- The runtime identity needs SELECT and INSERT. It never needs UPDATE,
-- DELETE, or DDL. MySQL has no TRUNCATE privilege: TRUNCATE TABLE requires
-- DROP, so removing DROP removes the TRUNCATE path as well.
-- Deterministic: fixed account names, no random values, no timestamps.

-- Table-level revokes. The GRANT first makes each REVOKE valid on a schema
-- where the account never held the privilege (the V5 pattern). The net
-- privilege after each pair is none.
-- Grantee rule (see V2): USER 'audit_app'@'%' is named explicitly;
-- 'audit_writer'/'audit_reader' are pure roles and stay bare.
GRANT UPDATE, DELETE, DROP ON audit_event TO 'audit_app'@'%';
REVOKE UPDATE, DELETE, DROP ON audit_event FROM 'audit_app'@'%';
GRANT UPDATE, DELETE, DROP ON audit_event TO 'audit_writer';
REVOKE UPDATE, DELETE, DROP ON audit_event FROM 'audit_writer';
GRANT UPDATE, DELETE, DROP ON audit_event TO 'audit_reader';
REVOKE UPDATE, DELETE, DROP ON audit_event FROM 'audit_reader';
