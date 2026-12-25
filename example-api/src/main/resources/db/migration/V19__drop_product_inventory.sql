-- V19: Contract phase: inventory now lives in stock_items. Drop the legacy
-- table after its data has been transformed into the new model.

DROP TRIGGER trg_product_inventory_mirror ON product_inventory;
DROP TABLE product_inventory;
DROP FUNCTION mirror_product_inventory_to_stock();
