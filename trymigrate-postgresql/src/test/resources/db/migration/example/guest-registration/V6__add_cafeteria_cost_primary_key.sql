-- Schritt 6: Umbau der Kantinenkosten – Primärschlüssel und Index nachziehen.
ALTER TABLE cafeteria_cost ADD CONSTRAINT pk_cafeteria_cost PRIMARY KEY (id);

CREATE INDEX idx_cafeteria_cost_guest ON cafeteria_cost (guest_id);
