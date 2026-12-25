-- V27: Derived total is stored as a generated column to keep it consistent.

ALTER TABLE orders
    ADD COLUMN total_amount numeric(12,2)
    GENERATED ALWAYS AS (subtotal + tax) STORED;
