-- Tabellen des Bots. Läuft bei jedem Start und legt nur an, was noch fehlt.

-- aufsummierte aktive Sprachzeit je Mitglied
CREATE TABLE IF NOT EXISTS stammkunden (
    member_id   TEXT PRIMARY KEY,
    member_name TEXT   NOT NULL,
    active_time BIGINT NOT NULL DEFAULT 0 -- Millisekunden
);

-- Verlauf der Mitgliederzahl
CREATE TABLE IF NOT EXISTS mitgliederzahl (
    zeitpunkt TIMESTAMPTZ NOT NULL DEFAULT now(),
    anzahl    INTEGER     NOT NULL
);

CREATE TABLE IF NOT EXISTS logs (
    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    zeitpunkt TIMESTAMPTZ NOT NULL DEFAULT now(),
    typ       TEXT        NOT NULL,
    inhalt    TEXT        NOT NULL,
    info      TEXT        NOT NULL
);

-- Fragebögen
CREATE TABLE IF NOT EXISTS umfragen (
    id             TEXT PRIMARY KEY,
    channel_id     TEXT        NOT NULL,
    message_id     TEXT,                  -- leer, solange die Karte noch nicht gesendet ist
    ersteller_id   TEXT        NOT NULL,
    ersteller_name TEXT        NOT NULL,
    titel          TEXT        NOT NULL,
    einleitung     TEXT        NOT NULL,
    fragen         JSONB       NOT NULL,  -- [{"frage": "...", "max": 5, "auswahl": []}, ...]
    anonym         BOOLEAN     NOT NULL,
    salt           TEXT,                  -- nur bei anonymen Umfragen, wird beim Beenden gelöscht
    endet          TIMESTAMPTZ NOT NULL,
    beendet        TIMESTAMPTZ            -- leer, solange die Umfrage läuft
);

-- Antworten. Bewusst ohne Zeitpunkt: Er würde bei anonymen Umfragen verraten, wer wann geantwortet hat.
CREATE TABLE IF NOT EXISTS umfrage_antworten (
    umfrage_id TEXT  NOT NULL REFERENCES umfragen (id) ON DELETE CASCADE,
    teilnehmer TEXT  NOT NULL,            -- Mitglieds-ID, bei anonymen Umfragen nur ein Hash
    name       TEXT,                      -- nur bei Umfragen mit Namen
    antworten  JSONB NOT NULL,            -- je Frage eine Liste: [["Leute", "Events"], [], ["Sa"]]
    PRIMARY KEY (umfrage_id, teilnehmer)
);
