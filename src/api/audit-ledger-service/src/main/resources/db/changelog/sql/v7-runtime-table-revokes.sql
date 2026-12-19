-- V7__runtime_least_privilege.sql
-- T086 [US3]: the runtime identity keeps read and append only on the ledger.
-- The runtime identity needs SELECT and INSERT. It never needs UPDATE,
-- DELETE, or DDL. MySQL has no TRUNCATE privilege: TRUNCATE TABLE requires
-- DROP, so removing DROP removes the TRUNCATE path as well.
-- MySQL 8.0.30+ supports REVOKE IF EXISTS, so no temporary GRANT is needed
-- (the runtime never holds the privilege, not even for one statement).
-- Grantee rule (see V2): USER 'audit_app'@'%' is named explicitly;
-- 'audit_writer'/'audit_reader' are pure roles and stay bare.
-- Deterministic: fixed account names, no random values, no timestamps.

REVOKE IF EXISTS UPDATE, DELETE, DROP ON audit_event FROM 'audit_app'@'%';
REVOKE IF EXISTS UPDATE, DELETE, DROP ON audit_event FROM 'audit_writer';
REVOKE IF EXISTS UPDATE, DELETE, DROP ON audit_event FROM 'audit_reader';
