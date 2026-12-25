-- V12: Additive concepts: soft delete marker and optimistic-locking version.

ALTER TABLE customers ADD COLUMN deleted_at timestamptz;
ALTER TABLE customers ADD COLUMN version integer NOT NULL DEFAULT 0;
ALTER TABLE customers ADD CONSTRAINT ck_customers_version CHECK (version >= 0);

COMMENT ON COLUMN customers.deleted_at IS 'NULL means active; set for soft-deleted customers.';
COMMENT ON COLUMN customers.version IS 'Optimistic locking version, incremented by the application.';
