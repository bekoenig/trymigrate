-- V40: Stable per-order line numbers for purchase_order_lines, including a
-- window-function backfill and a composite unique constraint.

ALTER TABLE purchase_order_lines ADD COLUMN line_number integer;

WITH numbered AS (
    SELECT id, row_number() OVER (PARTITION BY purchase_order_id ORDER BY id) AS rn
    FROM purchase_order_lines
)
UPDATE purchase_order_lines pol
SET line_number = n.rn
FROM numbered n
WHERE pol.id = n.id;

ALTER TABLE purchase_order_lines ALTER COLUMN line_number SET NOT NULL;
ALTER TABLE purchase_order_lines
    ADD CONSTRAINT ck_purchase_order_lines_line_number CHECK (line_number > 0);
ALTER TABLE purchase_order_lines
    ADD CONSTRAINT uq_purchase_order_lines_po_line UNIQUE (purchase_order_id, line_number);
