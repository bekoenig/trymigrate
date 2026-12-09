-- Schritt 9: Zweiter Teil des Umbaus – die alte Spalte entfällt.
-- ALTER TABLE ... DROP COLUMN ändert nur die Spalte und löscht keine Tabelle.
ALTER TABLE guest_device DROP COLUMN device_name;
