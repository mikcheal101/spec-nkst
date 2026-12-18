-- V2: Append-only hardening guards for audit_event (FR-005 / FR-006).
-- FR-005: deny UPDATE and DELETE permission to standard roles, grant write for append only.
-- FR-006: storage layer blocks each UPDATE and each DELETE for all roles, no exception in v1.
-- MySQL syntax. Deterministic: no random values, no timestamps, fixed denial codes.
-- Defense in depth: FR-001 removes the operation at the API, FR-005 removes the
-- permission at the role, FR-006 blocks the write at the store (trigger files).

-- Create generic app roles when missing so REVOKE never fails on a fresh schema.
-- 'audit_app' is the runtime USER created by the audit-db init (audit_app@'%'):
-- the CREATE ROLE below stays a no-op warning when that user exists, and every
-- grant below names the '@'%'' user explicitly. A bare 'audit_app' would resolve
-- to a role and the migration identity (which holds no role-admin right, only
-- GRANT OPTION on the ledger schema) could not delegate to it.
CREATE ROLE IF NOT EXISTS 'audit_app';
CREATE ROLE IF NOT EXISTS 'audit_reader';
CREATE ROLE IF NOT EXISTS 'audit_writer';

-- Append-only grants: create and read only. No update path. No delete path.
-- The runtime connects as USER 'audit_app'@'%', so the append grant lands on
-- the user. 'audit_writer'/'audit_reader' are pure roles (no login users exist
-- for them and the migration identity cannot create users), so they stay bare.
GRANT SELECT, INSERT ON audit_event TO 'audit_app'@'%';
GRANT SELECT, INSERT ON audit_event TO 'audit_writer';
GRANT SELECT ON audit_event TO 'audit_reader';

-- Explicit denial at the permission layer (FR-005).
REVOKE UPDATE, DELETE ON audit_event FROM 'audit_app'@'%';
REVOKE UPDATE, DELETE ON audit_event FROM 'audit_writer';
REVOKE UPDATE, DELETE, INSERT ON audit_event FROM 'audit_reader';
