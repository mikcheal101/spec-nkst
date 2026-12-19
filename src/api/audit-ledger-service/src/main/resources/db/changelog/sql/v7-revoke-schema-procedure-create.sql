-- V7 schema-level revokes for the runtime identity and the roles it can assume.
--
-- The migration identity is normally schema-scoped (ALL + GRANT OPTION on the
-- ledger schema only), so information_schema privilege views hide grants held
-- by other accounts. This procedure therefore never depends on reading a
-- grant: for every fixed grantee and every denied privilege it performs a
-- blind GRANT followed by REVOKE. The migrator can revoke what it grants, and
-- a schema-level REVOKE by the grant option holder removes the privilege even
-- when another account (for example root) originally granted it.
--
-- Levels covered: schema, each ledger table, each column, and global/role
-- grants when that metadata is readable by the current identity. A revoke
-- that does not settle stops the migration with SQLSTATE 45000 instead of
-- passing silently. Fixed grantees: USER 'audit_app'@'%' and the pure roles
-- 'audit_writer'@'%' / 'audit_reader'@'%' (V2 rule).
--
-- SQL SECURITY INVOKER keeps the procedure at the caller's privilege, so it
-- can never be used as a definer-privilege gadget.
--
-- Deterministic: fixed identifiers, no random values, no timestamps.

CREATE PROCEDURE v7_revoke_runtime_schema_privileges()
SQL SECURITY INVOKER
main: BEGIN
    DECLARE v_db VARCHAR(64) DEFAULT DATABASE();
    DECLARE v_esc VARCHAR(128);
    DECLARE v_esc_like VARCHAR(160);
    DECLARE v_grantee VARCHAR(144);
    DECLARE v_priv VARCHAR(64);
    DECLARE v_object VARCHAR(255);
    DECLARE v_column VARCHAR(64);
    DECLARE v_table VARCHAR(64);
    DECLARE v_errno INT DEFAULT 0;
    DECLARE v_skip INT DEFAULT 0;
    DECLARE v_pi INT DEFAULT 0;
    DECLARE v_max INT DEFAULT 0;
    DECLARE v_li INT DEFAULT 0;
    DECLARE v_gdone INT DEFAULT 0;
    DECLARE v_cdone INT DEFAULT 0;
    DECLARE v_added INT DEFAULT 0;
    DECLARE v_remaining INT DEFAULT 0;
    DECLARE cur_grantees CURSOR FOR
        SELECT grantee FROM v7_reachable ORDER BY grantee;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_gdone = 1;

    IF v_db IS NULL THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_SCHEMA: no current schema',
                MYSQL_ERRNO = 1644;
    END IF;
    SET v_esc = REPLACE(v_db, '`', '``');
    -- The image entrypoint grants on the LIKE-escaped database spelling, so
    -- the schema pass also targets that spelling. Backslash, '_' and '%'
    -- are escaped, then backticks.
    SET v_esc_like = REPLACE(REPLACE(REPLACE(REPLACE(v_db, '\\', '\\\\'),
        '_', '\\_'), '%', '\\%'), '`', '``');

    DROP TEMPORARY TABLE IF EXISTS v7_reachable;
    CREATE TEMPORARY TABLE v7_reachable (
        grantee VARCHAR(144) NOT NULL PRIMARY KEY
    );
    INSERT INTO v7_reachable (grantee) VALUES
        ('''audit_app''@''%'''),
        ('''audit_writer''@''%'''),
        ('''audit_reader''@''%''');

    -- Expand roles granted to the fixed grantees. mysql.role_edges is only
    -- readable with global metadata access; a schema-scoped migration
    -- identity skips this block, so role-held grants stay outside what it can
    -- certify (the deployment identity check owns that visibility).
    BEGIN
        DECLARE EXIT HANDLER FOR SQLEXCEPTION SET v_added = 0;
        DROP TEMPORARY TABLE IF EXISTS v7_new_grantees;
        CREATE TEMPORARY TABLE v7_new_grantees (
            grantee VARCHAR(144) NOT NULL PRIMARY KEY
        );
        SET v_added = 1;
        WHILE v_added > 0 DO
            DELETE FROM v7_new_grantees;
            INSERT INTO v7_new_grantees (grantee)
                SELECT CONCAT(QUOTE(r.FROM_USER), '@', QUOTE(r.FROM_HOST))
                FROM mysql.role_edges r
                JOIN v7_reachable v
                  ON v.grantee = CONCAT(QUOTE(r.TO_USER), '@', QUOTE(r.TO_HOST));
            INSERT IGNORE INTO v7_reachable (grantee)
                SELECT grantee FROM v7_new_grantees;
            SET v_added = ROW_COUNT();
        END WHILE;
        DROP TEMPORARY TABLE IF EXISTS v7_new_grantees;
    END;

    OPEN cur_grantees;
    grantee_loop: LOOP
        FETCH cur_grantees INTO v_grantee;
        IF v_gdone = 1 THEN
            LEAVE grantee_loop;
        END IF;

        -- Schema scope, each ledger table, then the LIKE-escaped schema
        -- spelling. The target loop keeps the blind pair identical at each
        -- object level.
        SET v_li = 0;
        WHILE v_li < 4 DO
            IF v_li = 0 THEN
                SET v_object = CONCAT('`', v_esc, '`.*');
                SET v_max = 16;
            ELSEIF v_li = 1 THEN
                SET v_object = CONCAT('`', v_esc, '`.`audit_event`');
                SET v_max = 10;
            ELSEIF v_li = 2 THEN
                SET v_object = CONCAT('`', v_esc, '`.`fallback_buffer`');
                SET v_max = 10;
            ELSE
                SET v_object = CONCAT('`', v_esc_like, '`.*');
                SET v_max = 16;
                IF v_esc_like = v_esc THEN
                    SET v_max = 0;
                END IF;
            END IF;
            SET v_pi = 0;
            WHILE v_pi < v_max DO
                IF v_li IN (0, 3) THEN
                    -- Complete deny list: every schema privilege except
                    -- SELECT and INSERT (the append-and-read ledger set).
                    SET v_priv = CASE v_pi
                        WHEN 0 THEN 'ALTER' WHEN 1 THEN 'ALTER ROUTINE'
                        WHEN 2 THEN 'CREATE' WHEN 3 THEN 'CREATE ROUTINE'
                        WHEN 4 THEN 'CREATE TEMPORARY TABLES' WHEN 5 THEN 'CREATE VIEW'
                        WHEN 6 THEN 'DELETE' WHEN 7 THEN 'DROP'
                        WHEN 8 THEN 'EVENT' WHEN 9 THEN 'EXECUTE'
                        WHEN 10 THEN 'INDEX' WHEN 11 THEN 'LOCK TABLES'
                        WHEN 12 THEN 'REFERENCES' WHEN 13 THEN 'SHOW VIEW'
                        WHEN 14 THEN 'TRIGGER' ELSE 'UPDATE' END;
                ELSE
                    SET v_priv = CASE v_pi
                        WHEN 0 THEN 'ALTER' WHEN 1 THEN 'CREATE'
                        WHEN 2 THEN 'CREATE VIEW' WHEN 3 THEN 'DELETE'
                        WHEN 4 THEN 'DROP' WHEN 5 THEN 'INDEX'
                        WHEN 6 THEN 'REFERENCES' WHEN 7 THEN 'SHOW VIEW'
                        WHEN 8 THEN 'TRIGGER' ELSE 'UPDATE' END;
                END IF;

                -- Blind pair. 1410 means the account does not exist, so
                -- there is nothing to revoke; every other failure is loud.
                SET v_skip = 0;
                BEGIN
                    DECLARE EXIT HANDLER FOR SQLEXCEPTION
                    BEGIN
                        GET DIAGNOSTICS CONDITION 1 v_errno = MYSQL_ERRNO;
                        IF v_errno = 1410 THEN
                            SET v_skip = 1;
                        ELSE
                            SIGNAL SQLSTATE '45000'
                                SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_SCHEMA: cannot remove privilege',
                                    MYSQL_ERRNO = 1644;
                        END IF;
                    END;
                    SET @v7_sql = CONCAT('GRANT ', v_priv, ' ON ', v_object, ' TO ', v_grantee);
                    PREPARE v7_stmt FROM @v7_sql;
                    EXECUTE v7_stmt;
                    DEALLOCATE PREPARE v7_stmt;
                    SET @v7_sql = CONCAT('REVOKE ', v_priv, ' ON ', v_object, ' FROM ', v_grantee);
                    PREPARE v7_stmt FROM @v7_sql;
                    EXECUTE v7_stmt;
                    DEALLOCATE PREPARE v7_stmt;
                END;

                -- Loud settle check: a second revoke must find no grant.
                -- 1141/1147 mean "no such grant" at schema/table scope;
                -- anything else (1142, 1045, ...) proves the revoke did not
                -- settle and the migration stops here.
                IF v_skip = 0 THEN
                    BEGIN
                        DECLARE EXIT HANDLER FOR SQLEXCEPTION
                        BEGIN
                            GET DIAGNOSTICS CONDITION 1 v_errno = MYSQL_ERRNO;
                            IF v_errno NOT IN (1141, 1147) THEN
                                SIGNAL SQLSTATE '45000'
                                    SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_VERIFY: revoke did not settle',
                                        MYSQL_ERRNO = 1644;
                            END IF;
                        END;
                        SET @v7_sql = CONCAT('REVOKE ', v_priv, ' ON ', v_object, ' FROM ', v_grantee);
                        PREPARE v7_stmt FROM @v7_sql;
                        EXECUTE v7_stmt;
                        DEALLOCATE PREPARE v7_stmt;
                    END;
                END IF;
                SET v_pi = v_pi + 1;
            END WHILE;
            SET v_li = v_li + 1;
        END WHILE;

        -- Column scope: a table revoke does not remove column grants.
        BEGIN
            DECLARE v_col_priv VARCHAR(64);
            DECLARE v_cpi INT DEFAULT 0;
            DECLARE cur_cols CURSOR FOR
                SELECT TABLE_NAME, COLUMN_NAME
                FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('audit_event', 'fallback_buffer')
                ORDER BY TABLE_NAME, ORDINAL_POSITION;
            DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_cdone = 1;
            SET v_cdone = 0;
            OPEN cur_cols;
            column_loop: LOOP
                FETCH cur_cols INTO v_table, v_column;
                IF v_cdone = 1 THEN
                    LEAVE column_loop;
                END IF;
                SET v_cpi = 0;
                WHILE v_cpi < 2 DO
                    SET v_col_priv = CONCAT(CASE v_cpi WHEN 0 THEN 'UPDATE' ELSE 'REFERENCES' END,
                        ' (`', REPLACE(v_column, '`', '``'), '`)');
                    SET v_object = CONCAT('`', v_esc, '`.`', REPLACE(v_table, '`', '``'), '`');
                    SET v_skip = 0;
                    BEGIN
                        DECLARE EXIT HANDLER FOR SQLEXCEPTION
                        BEGIN
                            GET DIAGNOSTICS CONDITION 1 v_errno = MYSQL_ERRNO;
                            IF v_errno = 1410 THEN
                                SET v_skip = 1;
                            ELSE
                                SIGNAL SQLSTATE '45000'
                                    SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_COLUMN: cannot remove privilege',
                                        MYSQL_ERRNO = 1644;
                            END IF;
                        END;
                        SET @v7_sql = CONCAT('GRANT ', v_col_priv, ' ON ', v_object, ' TO ', v_grantee);
                        PREPARE v7_stmt FROM @v7_sql;
                        EXECUTE v7_stmt;
                        DEALLOCATE PREPARE v7_stmt;
                        SET @v7_sql = CONCAT('REVOKE ', v_col_priv, ' ON ', v_object, ' FROM ', v_grantee);
                        PREPARE v7_stmt FROM @v7_sql;
                        EXECUTE v7_stmt;
                        DEALLOCATE PREPARE v7_stmt;
                    END;
                    IF v_skip = 0 THEN
                        BEGIN
                            DECLARE EXIT HANDLER FOR SQLEXCEPTION
                            BEGIN
                                GET DIAGNOSTICS CONDITION 1 v_errno = MYSQL_ERRNO;
                                IF v_errno NOT IN (1141, 1147) THEN
                                    SIGNAL SQLSTATE '45000'
                                        SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_VERIFY: column revoke did not settle',
                                            MYSQL_ERRNO = 1644;
                                END IF;
                            END;
                            SET @v7_sql = CONCAT('REVOKE ', v_col_priv, ' ON ', v_object, ' FROM ', v_grantee);
                            PREPARE v7_stmt FROM @v7_sql;
                            EXECUTE v7_stmt;
                            DEALLOCATE PREPARE v7_stmt;
                        END;
                    END IF;
                    SET v_cpi = v_cpi + 1;
                END WHILE;
            END LOOP;
            CLOSE cur_cols;
        END;
    END LOOP;
    CLOSE cur_grantees;
    SET v_gdone = 0;

    -- Global scope. USER_PRIVILEGES hides other accounts from a
    -- schema-scoped migrator, so this block only acts on what is visible:
    -- when a denied global privilege is visible it is revoked, and a revoke
    -- that fails stops the migration instead of leaving the grant in place.
    SELECT COUNT(*) INTO v_remaining
    FROM information_schema.USER_PRIVILEGES u
    WHERE u.GRANTEE IN (SELECT grantee FROM v7_reachable)
      AND u.PRIVILEGE_TYPE NOT IN ('USAGE', 'SELECT', 'INSERT');
    IF v_remaining > 0 THEN
        SET v_gdone = 0;
        OPEN cur_grantees;
        global_loop: LOOP
            FETCH cur_grantees INTO v_grantee;
            IF v_gdone = 1 THEN
                LEAVE global_loop;
            END IF;
            SET v_pi = 0;
            WHILE v_pi < 27 DO
                SET v_priv = CASE v_pi
                    WHEN 0 THEN 'ALTER' WHEN 1 THEN 'ALTER ROUTINE'
                    WHEN 2 THEN 'CREATE' WHEN 3 THEN 'CREATE ROUTINE'
                    WHEN 4 THEN 'CREATE TABLESPACE' WHEN 5 THEN 'CREATE TEMPORARY TABLES'
                    WHEN 6 THEN 'CREATE USER' WHEN 7 THEN 'CREATE VIEW'
                    WHEN 8 THEN 'DELETE' WHEN 9 THEN 'DROP'
                    WHEN 10 THEN 'EVENT' WHEN 11 THEN 'EXECUTE'
                    WHEN 12 THEN 'FILE' WHEN 13 THEN 'INDEX'
                    WHEN 14 THEN 'LOCK TABLES' WHEN 15 THEN 'PROCESS'
                    WHEN 16 THEN 'REFERENCES' WHEN 17 THEN 'RELOAD'
                    WHEN 18 THEN 'REPLICATION CLIENT' WHEN 19 THEN 'REPLICATION SLAVE'
                    WHEN 20 THEN 'SHOW DATABASES' WHEN 21 THEN 'SHOW VIEW'
                    WHEN 22 THEN 'SHUTDOWN' WHEN 23 THEN 'SUPER'
                    WHEN 24 THEN 'TRIGGER' WHEN 25 THEN 'UPDATE'
                    ELSE 'CREATE ROLE' END;
                BEGIN
                    DECLARE EXIT HANDLER FOR SQLEXCEPTION
                    BEGIN
                        GET DIAGNOSTICS CONDITION 1 v_errno = MYSQL_ERRNO;
                        IF v_errno NOT IN (1141, 1147) THEN
                            SIGNAL SQLSTATE '45000'
                                SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_GLOBAL: cannot remove privilege',
                                    MYSQL_ERRNO = 1644;
                        END IF;
                    END;
                    SET @v7_sql = CONCAT('REVOKE ', v_priv, ' ON *.* FROM ', v_grantee);
                    PREPARE v7_stmt FROM @v7_sql;
                    EXECUTE v7_stmt;
                    DEALLOCATE PREPARE v7_stmt;
                END;
                SET v_pi = v_pi + 1;
            END WHILE;
        END LOOP;
        CLOSE cur_grantees;
        SET v_gdone = 0;
        SELECT COUNT(*) INTO v_remaining
        FROM information_schema.USER_PRIVILEGES u
        WHERE u.GRANTEE IN (SELECT grantee FROM v7_reachable)
          AND u.PRIVILEGE_TYPE NOT IN ('USAGE', 'SELECT', 'INSERT');
        IF v_remaining > 0 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_GLOBAL: global privilege remains',
                    MYSQL_ERRNO = 1644;
        END IF;
    END IF;

    -- Final visible-level verification. Host variants of the fixed accounts
    -- are matched by the exact user part, so a stray 'audit_app'@'host' is
    -- reported loudly instead of passing.
    SELECT COUNT(*) INTO v_remaining
    FROM information_schema.SCHEMA_PRIVILEGES
    WHERE TABLE_SCHEMA = v_db
      AND PRIVILEGE_TYPE NOT IN ('SELECT', 'INSERT')
      AND (GRANTEE IN (SELECT grantee FROM v7_reachable)
           OR SUBSTRING_INDEX(GRANTEE, '@', 1) IN
              ('''audit_app''', '''audit_writer''', '''audit_reader'''));
    IF v_remaining > 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_SCHEMA: schema privilege remains',
                MYSQL_ERRNO = 1644;
    END IF;

    SELECT COUNT(*) INTO v_remaining
    FROM information_schema.TABLE_PRIVILEGES
    WHERE TABLE_SCHEMA = v_db
      AND PRIVILEGE_TYPE NOT IN ('SELECT', 'INSERT')
      AND (GRANTEE IN (SELECT grantee FROM v7_reachable)
           OR SUBSTRING_INDEX(GRANTEE, '@', 1) IN
              ('''audit_app''', '''audit_writer''', '''audit_reader'''));
    IF v_remaining > 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_TABLE: table privilege remains',
                MYSQL_ERRNO = 1644;
    END IF;

    SELECT COUNT(*) INTO v_remaining
    FROM information_schema.COLUMN_PRIVILEGES
    WHERE TABLE_SCHEMA = v_db
      AND PRIVILEGE_TYPE NOT IN ('SELECT', 'INSERT')
      AND (GRANTEE IN (SELECT grantee FROM v7_reachable)
           OR SUBSTRING_INDEX(GRANTEE, '@', 1) IN
              ('''audit_app''', '''audit_writer''', '''audit_reader'''));
    IF v_remaining > 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_COLUMN: column privilege remains',
                MYSQL_ERRNO = 1644;
    END IF;

    DROP TEMPORARY TABLE IF EXISTS v7_reachable;
END;
