-- Keep earlier migrations immutable for existing installations.
ALTER TABLE app_user DROP COLUMN password_hash;
ALTER TABLE app_user RENAME COLUMN login TO account_code;
