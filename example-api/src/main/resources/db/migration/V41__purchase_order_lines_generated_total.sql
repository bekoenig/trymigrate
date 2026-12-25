-- V41: Derived purchase order line total stored as a generated column.

ALTER TABLE purchase_order_lines
    ADD COLUMN line_total numeric(14,2)
    GENERATED ALWAYS AS (quantity * unit_cost) STORED;
