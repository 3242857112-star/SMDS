-- Read-only. Run with an approved provisioning account at 127.0.0.1:3306 over TLS,
-- with no default database. Stop if version/cipher/role or either count is unexpected.
SELECT VERSION(), @@mandatory_roles;
SHOW SESSION STATUS LIKE 'Ssl_cipher';
SELECT COUNT(*) AS auth_schema_exists
FROM information_schema.SCHEMATA WHERE SCHEMA_NAME = 'smds_test_member5_auth_it';
SELECT COUNT(*) AS auth_accounts_exist
FROM mysql.user WHERE User IN ('smds_it_member5_auth', 'smds_it_member5_auth_fixture');
