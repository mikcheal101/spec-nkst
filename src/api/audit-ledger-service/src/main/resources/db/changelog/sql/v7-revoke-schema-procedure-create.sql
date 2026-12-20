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
-- Levels covered: schema, each ledger table, each column, and global grants
-- when that metadata is readable by the current identity. Schema scope is
-- denied every privilege, including SELECT and INSERT: those belong to the
-- audit tables only, never to the whole schema. GRANT OPTION is separate
-- state: revoking the last named privilege leaves mysql.db.Grant_priv set
-- and SCHEMA_PRIVILEGES then reports it only as USAGE, so each target's
-- GRANT OPTION is revoked blind before its grant-then-revoke pair. The
-- global pass revokes every visible global privilege by name (static and
-- dynamic, SELECT/INSERT included) and only then the global GRANT OPTION:
-- revoking the grant option first leaves a stale USER_PRIVILEGES row for a
-- dynamic privilege (IS_GRANTABLE = YES) that would trip the global
-- post-check until FLUSH PRIVILEGES. The global pass includes an account
-- that holds nothing but grant option (USAGE with IS_GRANTABLE = YES),
-- because the runtime needs nothing global; nothing is re-granted globally.
-- It never uses REVOKE ALL ON *.*, which also drops the table-level grants
-- the runtime must keep. Table GRANT OPTION is revoked on every schema
-- table, not only the two ledger tables.
-- A revoke that does not settle stops the migration with SQLSTATE 45000
-- instead of passing silently. Fixed grantees: USER 'audit_app'@'%' and the
-- pure roles 'audit_writer'@'%' / 'audit_reader'@'%' (V2 rule).
--
-- Interruption window: the blind pair is grant-then-revoke, so a crash
-- between the two statements can leave the granted privilege in place until
-- the next V7 run (007 is runAlways). The settle check detects that state on
-- the next run; the pair itself cannot be made atomic.
--
-- If the global post-check still reports a privilege, remove it manually
-- (SHOW GRANTS FOR the grantee) and rerun the migration. Dynamic privileges
-- such as SYSTEM_USER are enumerated from USER_PRIVILEGES and revoked by
-- name when the migration identity is allowed to revoke them.
--
-- Proxy grants (mysql.proxies_priv) and routine-level grants
-- (mysql.procs_priv) are invisible to every information_schema privilege
-- view: a GRANT PROXY lets the runtime act as another account (for example
-- root), and EXECUTE on a single DEFINER routine can read mysql.user even
-- after schema-level EXECUTE is revoked. Both stores are revoked per row for
-- the reachable grantees and post-checked when that metadata is readable.
-- Under the production migration identity (schema-scoped) both blocks SKIP,
-- exactly like role_edges: V7 does not certify these two stores there. That
-- is a recorded RESIDUAL, not covered by a runtime-grant check inside the
-- migration. Compensating controls: RuntimeGrantGuard fails runtime startup
-- when the connected identity holds a PROXY, routine-level or global grant,
-- and a DBA with global metadata access reviews role-held grants. A globally
-- privileged migration identity certifies the stores here.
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
    DECLARE v_tdone INT DEFAULT 0;
    DECLARE v_added INT DEFAULT 0;
    DECLARE v_remaining INT DEFAULT 0;
    DECLARE v_priv_count INT DEFAULT 0;
    DECLARE v_pskip INT DEFAULT 0;
    DECLARE v_proxy_count INT DEFAULT 0;
    DECLARE v_rskip INT DEFAULT 0;
    DECLARE v_routine_count INT DEFAULT 0;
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
    -- certify. RESIDUAL: RuntimeGrantGuard covers the runtime's direct grants
    -- only; role-held grants need a DBA review with global metadata access.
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
                SET v_max = 18;
            ELSEIF v_li = 1 THEN
                SET v_object = CONCAT('`', v_esc, '`.`audit_event`');
                SET v_max = 10;
            ELSEIF v_li = 2 THEN
                SET v_object = CONCAT('`', v_esc, '`.`fallback_buffer`');
                SET v_max = 10;
            ELSE
                SET v_object = CONCAT('`', v_esc_like, '`.*');
                SET v_max = 18;
                IF v_esc_like = v_esc THEN
                    SET v_max = 0;
                END IF;
            END IF;

            -- GRANT OPTION first: mysql.db.Grant_priv (and the table-level
            -- Grant flag) survives revoking the last named privilege, and a
            -- grantee that keeps it could persist the next blind GRANT
            -- elsewhere. A missing grant is 1141, a missing object 1147;
            -- both are settled. Anything else is loud.
            BEGIN
                DECLARE EXIT HANDLER FOR SQLEXCEPTION
                BEGIN
                    GET DIAGNOSTICS CONDITION 1 v_errno = MYSQL_ERRNO;
                    IF v_errno NOT IN (1141, 1147) THEN
                        SIGNAL SQLSTATE '45000'
                            SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_SCHEMA: cannot remove grant option',
                                MYSQL_ERRNO = 1644;
                    END IF;
                END;
                SET @v7_sql = CONCAT('REVOKE GRANT OPTION ON ', v_object,
                    ' FROM ', v_grantee);
                PREPARE v7_stmt FROM @v7_sql;
                EXECUTE v7_stmt;
                DEALLOCATE PREPARE v7_stmt;
            END;

            SET v_pi = 0;
            WHILE v_pi < v_max DO
                IF v_li IN (0, 3) THEN
                    -- Complete deny list at schema scope: every privilege,
                    -- including SELECT and INSERT (the audit tables keep
                    -- their own table-level read/append grants).
                    SET v_priv = CASE v_pi
                        WHEN 0 THEN 'ALTER' WHEN 1 THEN 'ALTER ROUTINE'
                        WHEN 2 THEN 'CREATE' WHEN 3 THEN 'CREATE ROUTINE'
                        WHEN 4 THEN 'CREATE TEMPORARY TABLES' WHEN 5 THEN 'CREATE VIEW'
                        WHEN 6 THEN 'DELETE' WHEN 7 THEN 'DROP'
                        WHEN 8 THEN 'EVENT' WHEN 9 THEN 'EXECUTE'
                        WHEN 10 THEN 'INDEX' WHEN 11 THEN 'INSERT'
                        WHEN 12 THEN 'LOCK TABLES' WHEN 13 THEN 'REFERENCES'
                        WHEN 14 THEN 'SELECT' WHEN 15 THEN 'SHOW VIEW'
                        WHEN 16 THEN 'TRIGGER' ELSE 'UPDATE' END;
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

        -- Table GRANT OPTION outside the two fixed targets: the loop above
        -- only covers audit_event and fallback_buffer, so a grant option
        -- held on any other schema table (a column grant with WITH GRANT
        -- OPTION stores it there too) would survive. A blind revoke is
        -- idempotent: 1141 means no grant, 1147 no object, both settled.
        SET v_tdone = 0;
        BEGIN
            DECLARE v_go_table VARCHAR(64);
            DECLARE cur_go_tables CURSOR FOR
                SELECT TABLE_NAME FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                ORDER BY TABLE_NAME;
            DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_tdone = 1;
            OPEN cur_go_tables;
            table_go_loop: LOOP
                FETCH cur_go_tables INTO v_go_table;
                IF v_tdone = 1 THEN
                    LEAVE table_go_loop;
                END IF;
                BEGIN
                    DECLARE EXIT HANDLER FOR SQLEXCEPTION
                    BEGIN
                        GET DIAGNOSTICS CONDITION 1 v_errno = MYSQL_ERRNO;
                        IF v_errno NOT IN (1141, 1147) THEN
                            SIGNAL SQLSTATE '45000'
                                SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_TABLE: cannot remove table grant option',
                                    MYSQL_ERRNO = 1644;
                        END IF;
                    END;
                    SET @v7_sql = CONCAT('REVOKE GRANT OPTION ON `', v_esc, '`.`',
                        REPLACE(v_go_table, '`', '``'), '` FROM ', v_grantee);
                    PREPARE v7_stmt FROM @v7_sql;
                    EXECUTE v7_stmt;
                    DEALLOCATE PREPARE v7_stmt;
                END;
            END LOOP;
            CLOSE cur_go_tables;
        END;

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
    -- every visible global privilege is revoked by name, plus the global
    -- GRANT OPTION. The name list comes from USER_PRIVILEGES itself, so
    -- dynamic privileges (for example SYSTEM_USER) are covered. A named
    -- REVOKE keeps the table-level SELECT/INSERT grants; REVOKE ALL ON *.*
    -- would drop them too. A revoke that fails stops the migration instead
    -- of leaving the grant in place.
    --
    -- An account that holds only grant option appears as USAGE with
    -- IS_GRANTABLE = YES; excluding USAGE here would make it invisible and
    -- leave the GRANT OPTION revoke below unexecuted.
    SELECT COUNT(*) INTO v_remaining
    FROM information_schema.USER_PRIVILEGES u
    WHERE (u.GRANTEE IN (SELECT grantee FROM v7_reachable)
           OR SUBSTRING_INDEX(u.GRANTEE, '@', 1) IN
              ('''audit_app''', '''audit_writer''', '''audit_reader'''))
      AND (u.PRIVILEGE_TYPE <> 'USAGE' OR u.IS_GRANTABLE = 'YES');
    IF v_remaining > 0 THEN
        DROP TEMPORARY TABLE IF EXISTS v7_global_privs;
        CREATE TEMPORARY TABLE v7_global_privs (
            privilege_type VARCHAR(64) NOT NULL PRIMARY KEY
        );
        INSERT INTO v7_global_privs (privilege_type)
            SELECT DISTINCT u.PRIVILEGE_TYPE
            FROM information_schema.USER_PRIVILEGES u
            WHERE (u.GRANTEE IN (SELECT grantee FROM v7_reachable)
                   OR SUBSTRING_INDEX(u.GRANTEE, '@', 1) IN
                      ('''audit_app''', '''audit_writer''', '''audit_reader'''))
              AND u.PRIVILEGE_TYPE <> 'USAGE';
        SELECT COUNT(*) INTO v_priv_count FROM v7_global_privs;
        SET v_gdone = 0;
        OPEN cur_grantees;
        global_loop: LOOP
            FETCH cur_grantees INTO v_grantee;
            IF v_gdone = 1 THEN
                LEAVE global_loop;
            END IF;
            -- Named revokes first. Revoking GRANT OPTION before a dynamic
            -- privilege leaves a stale USER_PRIVILEGES row (IS_GRANTABLE =
            -- YES) even though mysql.global_grants is empty, which would
            -- trip the post-check below until FLUSH PRIVILEGES.
            SET v_pi = 0;
            WHILE v_pi < v_priv_count DO
                SELECT privilege_type INTO v_priv
                FROM v7_global_privs ORDER BY privilege_type LIMIT v_pi, 1;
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
                    SET @v7_sql = CONCAT('REVOKE ', v_priv, ' ON *.* FROM ',
                        v_grantee, ' IGNORE UNKNOWN USER');
                    PREPARE v7_stmt FROM @v7_sql;
                    EXECUTE v7_stmt;
                    DEALLOCATE PREPARE v7_stmt;
                END;
                SET v_pi = v_pi + 1;
            END WHILE;
            -- GRANT OPTION once per grantee, after the named revokes and
            -- outside their loop: a grant-option-only account has no named
            -- privilege but still needs this revoke.
            BEGIN
                DECLARE EXIT HANDLER FOR SQLEXCEPTION
                BEGIN
                    GET DIAGNOSTICS CONDITION 1 v_errno = MYSQL_ERRNO;
                    IF v_errno NOT IN (1141, 1147) THEN
                        SIGNAL SQLSTATE '45000'
                            SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_GLOBAL: cannot remove grant option',
                                MYSQL_ERRNO = 1644;
                    END IF;
                END;
                SET @v7_sql = CONCAT('REVOKE GRANT OPTION ON *.* FROM ',
                    v_grantee, ' IGNORE UNKNOWN USER');
                PREPARE v7_stmt FROM @v7_sql;
                EXECUTE v7_stmt;
                DEALLOCATE PREPARE v7_stmt;
            END;
        END LOOP;
        CLOSE cur_grantees;
        SET v_gdone = 0;
        DROP TEMPORARY TABLE IF EXISTS v7_global_privs;
        SELECT COUNT(*) INTO v_remaining
        FROM information_schema.USER_PRIVILEGES u
        WHERE (u.GRANTEE IN (SELECT grantee FROM v7_reachable)
               OR SUBSTRING_INDEX(u.GRANTEE, '@', 1) IN
                  ('''audit_app''', '''audit_writer''', '''audit_reader'''))
          AND (u.PRIVILEGE_TYPE <> 'USAGE' OR u.IS_GRANTABLE = 'YES');
        IF v_remaining > 0 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_GLOBAL: global privilege remains',
                    MYSQL_ERRNO = 1644;
        END IF;
    END IF;

    -- Proxy grants live outside every privilege view: a GRANT PROXY ON
    -- 'root'@'localhost' TO the runtime is stored in mysql.proxies_priv and
    -- USER_PRIVILEGES never shows it. The table is only readable with global
    -- metadata access; a schema-scoped migrator gets 1142 here and skips the
    -- block (v_pskip = 1), like role_edges above. RESIDUAL: under the
    -- production identity V7 cannot certify proxy grants; RuntimeGrantGuard
    -- checks the runtime's own direct grants at startup instead.
    SET v_pskip = 0;
    BEGIN
        DECLARE EXIT HANDLER FOR SQLEXCEPTION SET v_pskip = 1;
        SELECT COUNT(*) INTO v_proxy_count FROM mysql.proxies_priv;
    END;
    IF v_pskip = 0 THEN
        BEGIN
            DECLARE v_pdone INT DEFAULT 0;
            -- Worst case is 579 chars: QUOTE() of a 255-char host is 512,
            -- QUOTE() of a 32-char user is 66, plus '@'. 255 would truncate
            -- the target and the REVOKE would miss the real grant.
            DECLARE v_proxied VARCHAR(1024);
            DECLARE v_proxy_grantee VARCHAR(144);
            DECLARE cur_proxies CURSOR FOR
                SELECT CONCAT(QUOTE(p.User), '@', QUOTE(p.Host)),
                       CONCAT(QUOTE(p.Proxied_user), '@', QUOTE(p.Proxied_host))
                FROM mysql.proxies_priv p
                WHERE CONCAT(QUOTE(p.User), '@', QUOTE(p.Host)) IN
                      (SELECT grantee FROM v7_reachable)
                ORDER BY p.User, p.Host, p.Proxied_user, p.Proxied_host;
            DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_pdone = 1;
            OPEN cur_proxies;
            proxy_loop: LOOP
                FETCH cur_proxies INTO v_proxy_grantee, v_proxied;
                IF v_pdone = 1 THEN
                    LEAVE proxy_loop;
                END IF;
                -- 1141 means the proxy grant is already gone: settled.
                BEGIN
                    DECLARE EXIT HANDLER FOR SQLEXCEPTION
                    BEGIN
                        GET DIAGNOSTICS CONDITION 1 v_errno = MYSQL_ERRNO;
                        IF v_errno <> 1141 THEN
                            SIGNAL SQLSTATE '45000'
                                SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_GLOBAL: cannot remove proxy',
                                    MYSQL_ERRNO = 1644;
                        END IF;
                    END;
                    SET @v7_sql = CONCAT('REVOKE PROXY ON ', v_proxied,
                        ' FROM ', v_proxy_grantee);
                    PREPARE v7_stmt FROM @v7_sql;
                    EXECUTE v7_stmt;
                    DEALLOCATE PREPARE v7_stmt;
                END;
            END LOOP;
            CLOSE cur_proxies;
        END;
        SELECT COUNT(*) INTO v_proxy_count
        FROM mysql.proxies_priv p
        WHERE CONCAT(QUOTE(p.User), '@', QUOTE(p.Host)) IN
              (SELECT grantee FROM v7_reachable)
           OR SUBSTRING_INDEX(CONCAT(QUOTE(p.User), '@', QUOTE(p.Host)), '@', 1) IN
              ('''audit_app''', '''audit_writer''', '''audit_reader''');
        IF v_proxy_count > 0 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_GLOBAL: proxy grant remains',
                    MYSQL_ERRNO = 1644;
        END IF;
    END IF;

    -- Routine-level grants are the same blind spot: EXECUTE on a single
    -- DEFINER procedure is stored in mysql.procs_priv, so revoking
    -- schema-level EXECUTE leaves it callable through its definer. A
    -- schema-scoped migrator gets 1142 here too and skips the block
    -- (v_rskip = 1). RESIDUAL: V7 cannot certify routine grants under the
    -- production identity; RuntimeGrantGuard covers the runtime's own.
    SET v_rskip = 0;
    BEGIN
        DECLARE EXIT HANDLER FOR SQLEXCEPTION SET v_rskip = 1;
        SELECT COUNT(*) INTO v_routine_count FROM mysql.procs_priv;
    END;
    IF v_rskip = 0 THEN
        BEGIN
            DECLARE v_rdone INT DEFAULT 0;
            DECLARE v_routine_db VARCHAR(64);
            DECLARE v_routine_name VARCHAR(64);
            DECLARE v_routine_type VARCHAR(64);
            DECLARE v_routine_grantee VARCHAR(144);
            DECLARE cur_routines CURSOR FOR
                SELECT CONCAT(QUOTE(p.User), '@', QUOTE(p.Host)),
                       p.Db, p.Routine_name, p.Routine_type
                FROM mysql.procs_priv p
                WHERE CONCAT(QUOTE(p.User), '@', QUOTE(p.Host)) IN
                      (SELECT grantee FROM v7_reachable)
                ORDER BY p.User, p.Host, p.Db, p.Routine_name, p.Routine_type;
            DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_rdone = 1;
            OPEN cur_routines;
            routine_loop: LOOP
                FETCH cur_routines INTO v_routine_grantee, v_routine_db,
                    v_routine_name, v_routine_type;
                IF v_rdone = 1 THEN
                    LEAVE routine_loop;
                END IF;
                -- GRANT OPTION is separate state: REVOKE ALL PRIVILEGES
                -- leaves a Grant-only procs_priv row behind, so it is
                -- revoked first in its own guarded block. 1403/1141 mean
                -- the grant is already gone: settled.
                BEGIN
                    DECLARE EXIT HANDLER FOR SQLEXCEPTION
                    BEGIN
                        GET DIAGNOSTICS CONDITION 1 v_errno = MYSQL_ERRNO;
                        IF v_errno NOT IN (1141, 1403) THEN
                            SIGNAL SQLSTATE '45000'
                                SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_ROUTINE: cannot remove routine grant option',
                                    MYSQL_ERRNO = 1644;
                        END IF;
                    END;
                    SET @v7_sql = CONCAT('REVOKE GRANT OPTION ON ', v_routine_type,
                        ' `', REPLACE(v_routine_db, '`', '``'), '`.`',
                        REPLACE(v_routine_name, '`', '``'), '` FROM ', v_routine_grantee);
                    PREPARE v7_stmt FROM @v7_sql;
                    EXECUTE v7_stmt;
                    DEALLOCATE PREPARE v7_stmt;
                END;
                BEGIN
                    DECLARE EXIT HANDLER FOR SQLEXCEPTION
                    BEGIN
                        GET DIAGNOSTICS CONDITION 1 v_errno = MYSQL_ERRNO;
                        IF v_errno NOT IN (1141, 1403) THEN
                            SIGNAL SQLSTATE '45000'
                                SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_ROUTINE: cannot remove routine privilege',
                                    MYSQL_ERRNO = 1644;
                        END IF;
                    END;
                    SET @v7_sql = CONCAT('REVOKE ALL PRIVILEGES ON ', v_routine_type,
                        ' `', REPLACE(v_routine_db, '`', '``'), '`.`',
                        REPLACE(v_routine_name, '`', '``'), '` FROM ', v_routine_grantee);
                    PREPARE v7_stmt FROM @v7_sql;
                    EXECUTE v7_stmt;
                    DEALLOCATE PREPARE v7_stmt;
                END;
            END LOOP;
            CLOSE cur_routines;
        END;
        SELECT COUNT(*) INTO v_routine_count
        FROM mysql.procs_priv p
        WHERE CONCAT(QUOTE(p.User), '@', QUOTE(p.Host)) IN
              (SELECT grantee FROM v7_reachable)
           OR SUBSTRING_INDEX(CONCAT(QUOTE(p.User), '@', QUOTE(p.Host)), '@', 1) IN
              ('''audit_app''', '''audit_writer''', '''audit_reader''');
        IF v_routine_count > 0 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'AUDIT_LEDGER_V7_DENY_ROUTINE: routine privilege remains',
                    MYSQL_ERRNO = 1644;
        END IF;
    END IF;

    -- Final visible-level verification. Host variants of the fixed accounts
    -- are matched by the exact user part, so a stray 'audit_app'@'host' is
    -- reported loudly instead of passing.
    SELECT COUNT(*) INTO v_remaining
    FROM information_schema.SCHEMA_PRIVILEGES
    WHERE TABLE_SCHEMA = v_db
      AND (PRIVILEGE_TYPE <> 'USAGE' OR IS_GRANTABLE = 'YES')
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
      AND (PRIVILEGE_TYPE NOT IN ('SELECT', 'INSERT') OR IS_GRANTABLE = 'YES')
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
      AND (PRIVILEGE_TYPE NOT IN ('SELECT', 'INSERT') OR IS_GRANTABLE = 'YES')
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
