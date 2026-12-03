-- T141: deterministic 25-church scale fixture for the authorized church selector.
-- Shape: 1 root parent -> 4 regional parents -> 20 leaf sub-churches (5 per region).
-- IDs are fixed (1001-1025) so the SQL and the web seeder can stay idempotent.
-- All names contain SCALE so the broad selector query matches the whole fixture;
-- addresses/parent names/emails add narrower terms that exercise every search field.

INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1001, 'SCALE CENTRAL CHAPEL', '1 Scale Way', '0241000001', 'central@scale.test', 'ACTIVE', 'PARENT', NULL, FALSE);

INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1002, 'SCALE REGION ONE', '2 Scale North Road', '0241000002', 'region1@scale.test', 'ACTIVE', 'SUB_CHURCH', 1001, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1003, 'SCALE REGION TWO', '3 Scale South Road', '0241000003', 'region2@scale.test', 'ACTIVE', 'SUB_CHURCH', 1001, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1004, 'SCALE REGION THREE', '4 Scale East Road', '0241000004', 'region3@scale.test', 'ACTIVE', 'SUB_CHURCH', 1001, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1005, 'SCALE REGION FOUR', '5 Scale West Road', '0241000005', 'region4@scale.test', 'ACTIVE', 'SUB_CHURCH', 1001, FALSE);

INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1006, 'SCALE GRACE CHAPEL 06', '6 Scale Close', '0241000006', 'grace06@scale.test', 'ACTIVE', 'SUB_CHURCH', 1002, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1007, 'SCALE GRACE CHAPEL 07', '7 Harbour View', '0241000007', 'grace07@scale.test', 'ACTIVE', 'SUB_CHURCH', 1002, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1008, 'SCALE GRACE CHAPEL 08', '8 Scale Close', '0241000008', 'grace08@scale.test', 'ACTIVE', 'SUB_CHURCH', 1002, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1009, 'SCALE GRACE CHAPEL 09', '9 Scale Close', '0241000009', 'grace09@scale.test', 'ACTIVE', 'SUB_CHURCH', 1002, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1010, 'SCALE GRACE CHAPEL 10', '10 Scale Close', '0241000010', 'grace10@scale.test', 'ACTIVE', 'SUB_CHURCH', 1002, FALSE);

INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1011, 'SCALE HOPE CHAPEL 11', '11 Scale Close', '0241000011', 'hope11@scale.test', 'ACTIVE', 'SUB_CHURCH', 1003, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1012, 'SCALE HOPE CHAPEL 12', '12 Scale Close', '0241000012', 'hope12@scale.test', 'ACTIVE', 'SUB_CHURCH', 1003, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1013, 'SCALE HOPE CHAPEL 13', '13 Scale Close', '0241000013', 'hope13@scale.test', 'ACTIVE', 'SUB_CHURCH', 1003, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1014, 'SCALE HOPE CHAPEL 14', '14 Scale Close', '0241000014', 'hope14@scale.test', 'ACTIVE', 'SUB_CHURCH', 1003, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1015, 'SCALE HOPE CHAPEL 15', '15 Scale Close', '0241000015', 'hope15@scale.test', 'ACTIVE', 'SUB_CHURCH', 1003, FALSE);

INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1016, 'SCALE PEACE CHAPEL 16', '16 Scale Close', '0241000016', 'peace16@scale.test', 'ACTIVE', 'SUB_CHURCH', 1004, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1017, 'SCALE PEACE CHAPEL 17', '17 Scale Close', '0241000017', 'peace17@scale.test', 'ACTIVE', 'SUB_CHURCH', 1004, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1018, 'SCALE PEACE CHAPEL 18', '18 Scale Close', '0241000018', 'peace18@scale.test', 'ACTIVE', 'SUB_CHURCH', 1004, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1019, 'SCALE PEACE CHAPEL 19', '19 Scale Close', '0241000019', 'peace19@scale.test', 'ACTIVE', 'SUB_CHURCH', 1004, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1020, 'SCALE PEACE CHAPEL 20', '20 Scale Close', '0241000020', 'peace20@scale.test', 'ACTIVE', 'SUB_CHURCH', 1004, FALSE);

INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1021, 'SCALE JOY CHAPEL 21', '21 Scale Close', '0241000021', 'joy21@scale.test', 'ACTIVE', 'SUB_CHURCH', 1005, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1022, 'SCALE JOY CHAPEL 22', '22 Scale Close', '0241000022', 'joy22@scale.test', 'ACTIVE', 'SUB_CHURCH', 1005, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1023, 'SCALE JOY CHAPEL 23', '23 Scale Close', '0241000023', 'joy23@scale.test', 'ACTIVE', 'SUB_CHURCH', 1005, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1024, 'SCALE JOY CHAPEL 24', '24 Scale Close', '0241000024', 'joy24@scale.test', 'ACTIVE', 'SUB_CHURCH', 1005, FALSE);
INSERT INTO churches (id, name, address, tel_number, email_address, status, church_type, church_id, deleted)
VALUES (1025, 'SCALE JOY CHAPEL 25', '25 Scale Close', '0241000025', 'joy25@scale.test', 'ACTIVE', 'SUB_CHURCH', 1005, FALSE);
