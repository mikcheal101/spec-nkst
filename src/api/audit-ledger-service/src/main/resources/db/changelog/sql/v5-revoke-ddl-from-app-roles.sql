-- V5: Revoke DDL on the ledger tables from application roles (H7).
-- V1-V3 are frozen: never edit shipped migrations, add new files only.
-- Migration-user privilege note: the migration role must hold CREATE ROLE
-- and GRANT OPTION (WITH GRANT OPTION on the ledger schema) to create the
-- V2 application roles and to manage grants, triggers, and constraints.
-- Trigger management stays with the migration role only (see V2): the
-- application roles below keep SELECT/INSERT from V2 and gain no DDL here.
-- MySQL notes: TRUNCATE has no standalone privilege and requires DROP, so
-- revoking DROP also blocks TRUNCATE. TRIGGER covers CREATE and DROP
-- TRIGGER, so revoking TRIGGER removes both paths for these roles.
-- Each REVOKE is preceded by its GRANT so the statement never fails on a
-- schema where the DDL privilege was never granted; the net effect keeps
-- zero DDL privilege for the application roles. Deterministic.
-- Grantee rule (see V2): the runtime identity is USER 'audit_app'@'%'
-- (named explicitly); 'audit_writer'/'audit_reader' are pure roles and stay
-- bare, because roles cannot carry a host part and the migration identity
-- cannot create login users.

GRANT ALTER, DROP, TRIGGER ON audit_event TO 'audit_app'@'%';
REVOKE ALTER, DROP, TRIGGER ON audit_event FROM 'audit_app'@'%';
GRANT ALTER, DROP, TRIGGER ON audit_event TO 'audit_writer';
REVOKE ALTER, DROP, TRIGGER ON audit_event FROM 'audit_writer';
GRANT ALTER, DROP, TRIGGER ON audit_event TO 'audit_reader';
REVOKE ALTER, DROP, TRIGGER ON audit_event FROM 'audit_reader';

GRANT ALTER, DROP, TRIGGER ON fallback_buffer TO 'audit_app'@'%';
REVOKE ALTER, DROP, TRIGGER ON fallback_buffer FROM 'audit_app'@'%';
GRANT ALTER, DROP, TRIGGER ON fallback_buffer TO 'audit_writer';
REVOKE ALTER, DROP, TRIGGER ON fallback_buffer FROM 'audit_writer';
GRANT ALTER, DROP, TRIGGER ON fallback_buffer TO 'audit_reader';
REVOKE ALTER, DROP, TRIGGER ON fallback_buffer FROM 'audit_reader';
