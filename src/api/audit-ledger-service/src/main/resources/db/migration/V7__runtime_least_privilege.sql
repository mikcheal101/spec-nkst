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

-- Schema-level revokes for the runtime identity. A schema grant outranks a
-- table revoke, so each privilege is removed at schema level too. A missing
-- grant makes REVOKE fail, so a CONTINUE handler skips it and continues.
-- This block never grants a privilege.
DROP PROCEDURE IF EXISTS v7_revoke_runtime_schema_privileges;
CREATE PROCEDURE v7_revoke_runtime_schema_privileges()
BEGIN
    DECLARE CONTINUE HANDLER FOR SQLEXCEPTION BEGIN END;
    SET @v7_schema = DATABASE();
    SET @v7_sql = CONCAT('REVOKE UPDATE ON `', @v7_schema, '`.* FROM ''audit_app''@''%''');
    PREPARE v7_stmt FROM @v7_sql;
    EXECUTE v7_stmt;
    DEALLOCATE PREPARE v7_stmt;
    SET @v7_sql = CONCAT('REVOKE DELETE ON `', @v7_schema, '`.* FROM ''audit_app''@''%''');
    PREPARE v7_stmt FROM @v7_sql;
    EXECUTE v7_stmt;
    DEALLOCATE PREPARE v7_stmt;
    SET @v7_sql = CONCAT('REVOKE DROP ON `', @v7_schema, '`.* FROM ''audit_app''@''%''');
    PREPARE v7_stmt FROM @v7_sql;
    EXECUTE v7_stmt;
    DEALLOCATE PREPARE v7_stmt;
END;
CALL v7_revoke_runtime_schema_privileges();
DROP PROCEDURE v7_revoke_runtime_schema_privileges;
