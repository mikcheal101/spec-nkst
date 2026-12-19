CREATE TRIGGER trg_audit_event_no_delete
BEFORE DELETE ON audit_event
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'AUDIT_LEDGER_DENY_DELETE: Audit Event is immutable; delete rejected',
            MYSQL_ERRNO = 1645;
END;
