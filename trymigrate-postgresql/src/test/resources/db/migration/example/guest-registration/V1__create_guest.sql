-- Schritt 1: Rohstruktur der Gäste (Personendaten).
-- Absichtlich noch ohne Primärschlüssel: trymigrate meldet hier den Lint
-- "LinterTableWithNoPrimaryKey". Er wird für V1 per @TrymigrateSuppressLint
-- toleriert und in V2 behoben.
CREATE TABLE guest (
    id         BIGINT      NOT NULL,
    first_name VARCHAR(80) NOT NULL,
    last_name  VARCHAR(80) NOT NULL,
    company    VARCHAR(120),
    email      VARCHAR(160) NOT NULL,
    created_at TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
);
