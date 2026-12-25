-- V25: Give order lines stable, per-order line numbers and a composite
-- uniqueness rule using a window function backfill.

ALTER TABLE order_items ADD COLUMN line_number integer;

WITH numbered AS (
    SELECT id, row_number() OVER (PARTITION BY order_id ORDER BY id) AS rn
    FROM order_items
)
UPDATE order_items oi
SET line_number = n.rn
FROM numbered n
WHERE oi.id = n.id;

ALTER TABLE order_items ALTER COLUMN line_number SET NOT NULL;
ALTER TABLE order_items
    ADD CONSTRAINT ck_order_items_line_number CHECK (line_number > 0);
ALTER TABLE order_items
    ADD CONSTRAINT uq_order_items_order_line UNIQUE (order_id, line_number);
