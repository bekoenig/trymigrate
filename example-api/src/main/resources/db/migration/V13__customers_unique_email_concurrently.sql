-- V13: Zero-downtime unique index creation. Case-insensitive and partial:
-- soft-deleted customers may be archived with the same address.
-- CREATE INDEX CONCURRENTLY cannot run inside a transaction, so this migration
-- explicitly opts out of Flyway's transaction wrapper.

-- flyway:executeInTransaction=false
CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS ux_customers_email_lower
    ON customers (lower(email))
    WHERE deleted_at IS NULL;
