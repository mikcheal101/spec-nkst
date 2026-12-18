-- Schema-level revokes for the runtime identity. A schema grant outranks a
-- table revoke, so each privilege is removed at schema level too. A missing
-- grant makes REVOKE fail, so a CONTINUE handler skips it and continues.
-- This block never grants a privilege.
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
