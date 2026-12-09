-- Schritt 7: Geplante Meetings samt Staging-Tabelle für den Meeting-Import.
CREATE TABLE meeting (
    id        BIGINT       NOT NULL PRIMARY KEY,
    guest_id  BIGINT       NOT NULL,
    title     VARCHAR(200) NOT NULL,
    room      VARCHAR(40)  NOT NULL,
    starts_at TIMESTAMP    NOT NULL,
    ends_at   TIMESTAMP    NOT NULL,
    CONSTRAINT fk_meeting_guest FOREIGN KEY (guest_id) REFERENCES guest (id),
    CONSTRAINT chk_meeting_period CHECK (ends_at > starts_at)
);

CREATE INDEX idx_meeting_guest ON meeting (guest_id);
CREATE INDEX idx_meeting_starts ON meeting (starts_at);

CREATE TABLE meeting_import_stage (
    id        BIGINT       NOT NULL PRIMARY KEY,
    guest_id  BIGINT       NOT NULL,
    title     VARCHAR(200) NOT NULL,
    starts_at TIMESTAMP    NOT NULL
);
