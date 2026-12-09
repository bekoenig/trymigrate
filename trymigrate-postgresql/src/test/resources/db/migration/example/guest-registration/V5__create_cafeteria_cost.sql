-- Schritt 5: Kantinenkosten der Gäste.
-- Wieder absichtlich ohne Primärschlüssel; der Lint wird für V5 toleriert
-- und in V6 behoben.
CREATE TABLE cafeteria_cost (
    id          BIGINT        NOT NULL,
    guest_id    BIGINT        NOT NULL,
    cost_date   DATE          NOT NULL,
    amount      NUMERIC(10,2) NOT NULL,
    description VARCHAR(255),
    CONSTRAINT fk_cafeteria_cost_guest FOREIGN KEY (guest_id) REFERENCES guest (id)
);
