-- V29: Migrate phase: populate the enum column from the legacy text column.

UPDATE orders
SET status_enum = status::order_status
WHERE status_enum IS NULL;
