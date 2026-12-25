-- V20: Expand phase: order_items will reference product_variants instead of
-- products. Add the new column and backfill it with the default variant.

ALTER TABLE order_items ADD COLUMN product_variant_id bigint;

UPDATE order_items oi
SET product_variant_id = pv.id
FROM product_variants pv
WHERE pv.product_id = oi.product_id
  AND pv.is_default;
