-- Schritt 8: Erster Teil des Umbaus von device_name zu device_label.
-- DDL und DML liegen bewusst im selben Skript, damit Daten und Schema in
-- einem Migrationsschritt konsistent bleiben.
ALTER TABLE guest_device ADD COLUMN device_label VARCHAR(120);

UPDATE guest_device
SET device_label = device_name
WHERE device_label IS NULL;

ALTER TABLE guest_device ALTER COLUMN device_label SET NOT NULL;
