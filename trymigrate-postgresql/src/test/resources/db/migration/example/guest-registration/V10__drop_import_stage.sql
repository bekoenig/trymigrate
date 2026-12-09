-- Schritt 10: Abschluss und Aufräumen.
-- Die Staging-Tabelle des Meeting-Imports wird nicht mehr benötigt.
CREATE INDEX idx_meeting_guest_period ON meeting (guest_id, starts_at);

DROP TABLE meeting_import_stage;
