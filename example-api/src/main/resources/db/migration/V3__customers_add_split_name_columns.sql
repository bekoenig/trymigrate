-- V3: Expand phase for splitting customers.full_name into first_name/last_name.
-- Old application code can keep writing full_name; the trigger mirrors it into
-- the new columns during the transition.

ALTER TABLE customers ADD COLUMN first_name text;
ALTER TABLE customers ADD COLUMN last_name text;

CREATE OR REPLACE FUNCTION split_customer_full_name()
RETURNS trigger
LANGUAGE plpgsql
AS $$
DECLARE
    trimmed text := btrim(NEW.full_name);
    first_part text;
BEGIN
    first_part := split_part(trimmed, ' ', 1);
    NEW.first_name := NULLIF(first_part, '');
    NEW.last_name := NULLIF(btrim(substr(trimmed, length(first_part) + 1)), '');
    RETURN NEW;
END;
$$;

CREATE TRIGGER trg_customers_split_name
BEFORE INSERT OR UPDATE OF full_name ON customers
FOR EACH ROW EXECUTE FUNCTION split_customer_full_name();
