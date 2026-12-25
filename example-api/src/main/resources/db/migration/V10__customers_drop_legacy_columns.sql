-- V10: Contract phase after extracting addresses and contacts.
-- Old application instances must no longer read these columns.

ALTER TABLE customers
    DROP COLUMN phone,
    DROP COLUMN address_line,
    DROP COLUMN city,
    DROP COLUMN postal_code,
    DROP COLUMN country;
