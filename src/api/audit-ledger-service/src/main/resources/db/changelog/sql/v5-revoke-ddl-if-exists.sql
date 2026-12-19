-- V5 (re-runnable form): Revoke DDL on the ledger tables from application roles (H7).
-- MySQL 8.0.30+ supports REVOKE IF EXISTS and IGNORE UNKNOWN USER, so no
-- temporary GRANT is needed: a missing grant or a dropped role raises a
-- warning, never an error, and the roles never hold DDL even for the duration
-- of one statement.
-- Migration-user privilege note: the migration role must hold CREATE ROLE
-- and GRANT OPTION (WITH GRANT OPTION on the ledger schema) to create the
-- V2 application roles and to manage grants, triggers, and constraints.
-- Trigger management stays with the migration role only (see V2): the
-- application roles below keep SELECT/INSERT from V2 and gain no DDL here.
-- MySQL notes: TRUNCATE has no standalone privilege and requires DROP, so
-- revoking DROP also blocks TRUNCATE. TRIGGER covers CREATE and DROP
-- TRIGGER, so revoking TRIGGER removes both paths for these roles.
-- Grantee rule (see V2): the runtime identity is USER 'audit_app'@'%'
-- (named explicitly); 'audit_writer'/'audit_reader' are pure roles and stay
-- bare, because roles cannot carry a host part and the migration identity
-- cannot create login users.

REVOKE IF EXISTS ALTER, DROP, TRIGGER ON audit_event FROM 'audit_app'@'%' IGNORE UNKNOWN USER;
REVOKE IF EXISTS ALTER, DROP, TRIGGER ON audit_event FROM 'audit_writer' IGNORE UNKNOWN USER;
REVOKE IF EXISTS ALTER, DROP, TRIGGER ON audit_event FROM 'audit_reader' IGNORE UNKNOWN USER;

REVOKE IF EXISTS ALTER, DROP, TRIGGER ON fallback_buffer FROM 'audit_app'@'%' IGNORE UNKNOWN USER;
REVOKE IF EXISTS ALTER, DROP, TRIGGER ON fallback_buffer FROM 'audit_writer' IGNORE UNKNOWN USER;
REVOKE IF EXISTS ALTER, DROP, TRIGGER ON fallback_buffer FROM 'audit_reader' IGNORE UNKNOWN USER;
