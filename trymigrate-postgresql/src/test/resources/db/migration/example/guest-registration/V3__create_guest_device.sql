-- Schritt 3: Angemeldete Geräte der Gäste.
CREATE TABLE guest_device (
    id            BIGINT       NOT NULL PRIMARY KEY,
    guest_id      BIGINT       NOT NULL,
    device_name   VARCHAR(120) NOT NULL,
    mac_address   VARCHAR(17)  NOT NULL,
    registered_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_guest_device_guest FOREIGN KEY (guest_id) REFERENCES guest (id)
);

CREATE INDEX idx_guest_device_guest ON guest_device (guest_id);
