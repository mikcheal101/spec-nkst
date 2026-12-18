CREATE TRIGGER trg_audit_event_no_update
BEFORE UPDATE ON audit_event
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'AUDIT_LEDGER_DENY_UPDATE: Audit Event is immutable; update rejected',
            MYSQL_ERRNO = 1644;
END;
