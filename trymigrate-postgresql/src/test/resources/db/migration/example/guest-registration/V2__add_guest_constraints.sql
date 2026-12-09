-- Schritt 2: Umbau der Gästetabelle – der Primärschlüssel aus V1 wird ergänzt.
ALTER TABLE guest ADD CONSTRAINT pk_guest PRIMARY KEY (id);
ALTER TABLE guest ADD CONSTRAINT uq_guest_email UNIQUE (email);
