-- V26: Generated (stored) column plus a cross-column check constraint.

ALTER TABLE order_items
    ADD COLUMN line_total numeric(12,2)
    GENERATED ALWAYS AS (quantity * unit_price - discount_amount) STORED;

ALTER TABLE order_items
    ADD CONSTRAINT ck_order_items_discount_le_total
    CHECK (discount_amount <= quantity * unit_price);
