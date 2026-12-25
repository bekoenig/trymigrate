-- V24: Contract phase: enforce the variant reference and remove the legacy
-- product_id column (its index and FK are dropped together with the column).

ALTER TABLE order_items ALTER COLUMN product_variant_id SET NOT NULL;
ALTER TABLE order_items DROP CONSTRAINT fk_order_items_product;
ALTER TABLE order_items DROP COLUMN product_id;
