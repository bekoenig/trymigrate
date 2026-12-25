-- V23: Index the new foreign key column without blocking writes.

-- flyway:executeInTransaction=false
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_order_items_variant
    ON order_items (product_variant_id);
