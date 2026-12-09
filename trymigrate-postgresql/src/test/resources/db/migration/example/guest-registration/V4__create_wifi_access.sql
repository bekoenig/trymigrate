-- Schritt 4: Ausgehändigte WLAN-Zugänge.
CREATE TABLE wifi_access (
    id            BIGINT      NOT NULL PRIMARY KEY,
    guest_id      BIGINT      NOT NULL,
    ssid          VARCHAR(64) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    issued_at     TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at    TIMESTAMP,
    CONSTRAINT fk_wifi_access_guest FOREIGN KEY (guest_id) REFERENCES guest (id)
);

CREATE INDEX idx_wifi_access_guest ON wifi_access (guest_id);
