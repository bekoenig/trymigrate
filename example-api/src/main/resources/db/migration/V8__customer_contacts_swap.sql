-- V8: Contract phase for the contact-table replacement.
-- Atomically swaps the tables, drops the legacy table and rebuilds the index
-- under the canonical name.

DROP TRIGGER trg_customer_contacts_mirror ON customer_contacts;

ALTER TABLE customer_contacts RENAME TO customer_contacts_legacy;
ALTER TABLE customer_contacts_new RENAME TO customer_contacts;

DROP TABLE customer_contacts_legacy;
DROP FUNCTION mirror_customer_contact_to_new();

ALTER INDEX customer_contacts_new_pkey RENAME TO customer_contacts_pkey;
CREATE INDEX idx_customer_contacts_customer ON customer_contacts (customer_id);
