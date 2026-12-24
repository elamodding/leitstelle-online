-- Hochgeladene Bilder der Spieler: Fahrzeuge, Symbole von Wachen und Banner. Die zufällige Nummer ist nicht zu erraten.
CREATE TABLE graphic_images (
    id         uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    kind       text        NOT NULL CHECK (kind IN ('VEHICLE', 'ICON', 'BANNER')),
    name       text        NOT NULL,
    media_type text        NOT NULL,
    width      int         NOT NULL,
    height     int         NOT NULL,
    bytes      int         NOT NULL,
    data       bytea       NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX graphic_images_user_ix ON graphic_images (user_id, created_at DESC);
CREATE INDEX graphic_images_created_ix ON graphic_images (created_at DESC);

-- OWN: das Pack, an dem der Spieler arbeitet. Alle anderen Zeilen sind eingefrorene Fassungen davon für die Galerie.
CREATE TABLE graphic_packs (
    id           bigserial PRIMARY KEY,
    user_id      bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    origin_id    bigint      REFERENCES graphic_packs ON DELETE CASCADE,
    state        text        NOT NULL CHECK (state IN ('OWN', 'PENDING', 'REJECTED', 'APPROVED')),
    name         text        NOT NULL,
    description  text        NOT NULL DEFAULT '',
    content_json jsonb       NOT NULL,
    reason       text,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CHECK ((state = 'OWN') = (origin_id IS NULL))
);
CREATE INDEX graphic_packs_user_ix ON graphic_packs (user_id);
CREATE INDEX graphic_packs_state_ix ON graphic_packs (state, updated_at DESC);
-- Je Pack höchstens eine freigegebene Fassung und eine, über die noch entschieden wird oder die abgelehnt ist.
CREATE UNIQUE INDEX graphic_packs_approved_ux ON graphic_packs (origin_id) WHERE state = 'APPROVED';
CREATE UNIQUE INDEX graphic_packs_submitted_ux ON graphic_packs (origin_id) WHERE state IN ('PENDING', 'REJECTED');

-- Aus der Galerie übernommene Packs.
CREATE TABLE graphic_adoptions (
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    pack_id    bigint      NOT NULL REFERENCES graphic_packs ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, pack_id)
);
CREATE INDEX graphic_adoptions_pack_ix ON graphic_adoptions (pack_id);

-- Pack für das ganze Konto und eine mögliche Sperre durch das Team. Die Zeile ordnet auch alle Änderungen eines Spielers.
CREATE TABLE user_graphics (
    user_id bigint  PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    pack_id bigint  REFERENCES graphic_packs ON DELETE SET NULL,
    blocked boolean NOT NULL DEFAULT false
);
CREATE INDEX user_graphics_pack_ix ON user_graphics (pack_id);

-- Gestaltung einer einzelnen Wache.
CREATE TABLE building_graphics (
    building_id bigint PRIMARY KEY REFERENCES buildings ON DELETE CASCADE,
    pack_id     bigint REFERENCES graphic_packs ON DELETE SET NULL,
    icon_id     uuid   REFERENCES graphic_images ON DELETE SET NULL,
    banner_id   uuid   REFERENCES graphic_images ON DELETE SET NULL
);
CREATE INDEX building_graphics_pack_ix ON building_graphics (pack_id);
CREATE INDEX building_graphics_icon_ix ON building_graphics (icon_id);
CREATE INDEX building_graphics_banner_ix ON building_graphics (banner_id);

-- Meldungen über die Gestaltung eines Verbundsmitglieds oder über ein Pack der Galerie.
CREATE TABLE graphic_reports (
    id          bigserial PRIMARY KEY,
    reporter_id bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    user_id     bigint      REFERENCES users ON DELETE CASCADE,
    pack_id     bigint      REFERENCES graphic_packs ON DELETE CASCADE,
    reason      text        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    CHECK ((user_id IS NULL) <> (pack_id IS NULL))
);
CREATE UNIQUE INDEX graphic_reports_user_ux ON graphic_reports (user_id, reporter_id) WHERE user_id IS NOT NULL;
CREATE UNIQUE INDEX graphic_reports_pack_ux ON graphic_reports (pack_id, reporter_id) WHERE pack_id IS NOT NULL;
CREATE INDEX graphic_reports_reporter_ix ON graphic_reports (reporter_id);
