-- Removes only the T141 fixture rows (and their test-owned scope/member rows) so the
-- scale test is repeatable without touching unrelated data in the shared H2 database.
-- Self-referencing churches FK requires leaves -> regions -> root deletion order.
DELETE FROM user_church_scopes WHERE church_id BETWEEN 1001 AND 1025;
DELETE FROM members WHERE church_id BETWEEN 1001 AND 1025;
DELETE FROM churches WHERE id > 1005 AND id <= 1025;
DELETE FROM churches WHERE id BETWEEN 1002 AND 1005;
DELETE FROM churches WHERE id = 1001;
