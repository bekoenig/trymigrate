-- V30: Contract phase: swap to the enum column and drop the old text column.

ALTER TABLE orders ALTER COLUMN status_enum SET NOT NULL;
ALTER TABLE orders ALTER COLUMN status_enum SET DEFAULT 'NEW'::order_status;
ALTER TABLE orders DROP CONSTRAINT ck_orders_status;
ALTER TABLE orders DROP COLUMN status;
ALTER TABLE orders RENAME COLUMN status_enum TO status;

CREATE INDEX idx_orders_status ON orders (status);
