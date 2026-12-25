-- V22: Validate the NOT VALID foreign key in a short, separate step.
-- Later migrations/transactions only need a lighter lock for this constraint.

ALTER TABLE order_items VALIDATE CONSTRAINT fk_order_items_variant;
