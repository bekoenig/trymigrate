-- V5: Contract phase: enforce the new columns and drop the legacy full_name.

ALTER TABLE customers ALTER COLUMN first_name SET NOT NULL;

DROP TRIGGER trg_customers_split_name ON customers;
DROP FUNCTION split_customer_full_name();

ALTER TABLE customers DROP COLUMN full_name;

COMMENT ON COLUMN customers.first_name IS 'Given name; last_name may be NULL for mononyms.';
