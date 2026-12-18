-- Schema-level revokes for the runtime identity and the roles it can assume.
-- A schema grant outranks a table revoke, so every excess privilege is
-- removed at schema level too. The cursor only yields privileges that are
-- actually granted, so the block is re-runnable; it never grants a privilege,
-- and it fails the migration if any excess privilege survives.
CREATE PROCEDURE v7_revoke_runtime_schema_privileges()
BEGIN
    DECLARE done INT DEFAULT 0;
    DECLARE v_grantee VARCHAR(128);
    DECLARE v_privilege VARCHAR(64);
    DECLARE v_remaining INT DEFAULT 0;
    DECLARE cur CURSOR FOR
        SELECT GRANTEE, PRIVILEGE_TYPE
        FROM information_schema.SCHEMA_PRIVILEGES
        WHERE TABLE_SCHEMA = DATABASE()
          AND GRANTEE IN ('''audit_app''@''%''',
                          '''audit_writer''', '''audit_writer''@''%''',
                          '''audit_reader''', '''audit_reader''@''%''')
          AND PRIVILEGE_TYPE IN ('UPDATE', 'DELETE', 'DROP', 'ALTER',
                                 'CREATE', 'TRIGGER', 'INDEX', 'REFERENCES');
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET done = 1;
    OPEN cur;
    read_loop: LOOP
        FETCH cur INTO v_grantee, v_privilege;
        IF done = 1 THEN
            LEAVE read_loop;
        END IF;
        SET @v7_sql = CONCAT('REVOKE ', v_privilege, ' ON `', DATABASE(), '`.* FROM ', v_grantee);
        PREPARE v7_stmt FROM @v7_sql;
        EXECUTE v7_stmt;
        DEALLOCATE PREPARE v7_stmt;
    END LOOP;
    CLOSE cur;
    SELECT COUNT(*) INTO v_remaining
    FROM information_schema.SCHEMA_PRIVILEGES
    WHERE TABLE_SCHEMA = DATABASE()
      AND GRANTEE IN ('''audit_app''@''%''',
                      '''audit_writer''', '''audit_writer''@''%''',
                      '''audit_reader''', '''audit_reader''@''%''')
      AND PRIVILEGE_TYPE IN ('UPDATE', 'DELETE', 'DROP', 'ALTER',
                             'CREATE', 'TRIGGER', 'INDEX', 'REFERENCES');
    IF v_remaining > 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'AUDIT_LEDGER_DENY_SCHEMA_PRIVILEGE: runtime schema DDL privilege remains',
                MYSQL_ERRNO = 1644;
    END IF;
END;
