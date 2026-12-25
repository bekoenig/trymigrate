-- V36: Enforce uniqueness of idempotency keys without blocking writes.
-- Partial, because future providers may not always supply a key.

-- flyway:executeInTransaction=false
CREATE UNIQUE INDEX CONCURRENTLY IF NOT EXISTS ux_payments_idempotency_key
    ON payments (idempotency_key)
    WHERE idempotency_key IS NOT NULL;
