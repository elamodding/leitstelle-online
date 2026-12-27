-- Vorgemerkte Bauplätze: stehen nur auf der Karte ihres Spielers und kosten nichts.
CREATE TABLE planned_sites (
    id         bigserial PRIMARY KEY,
    user_id    bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    type_id    bigint NOT NULL REFERENCES building_types ON DELETE CASCADE,
    name       text   NOT NULL,
    geom       geography(Point, 4326) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX planned_sites_user_ix ON planned_sites (user_id);

-- Angebote unter Mitgliedern eines Verbunds. Ohne buyer_id darf jeder im Verbund zugreifen.
CREATE TABLE vehicle_offers (
    id          bigserial PRIMARY KEY,
    vehicle_id  bigint NOT NULL UNIQUE REFERENCES vehicles ON DELETE CASCADE,
    seller_id   bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    alliance_id bigint NOT NULL REFERENCES alliances ON DELETE CASCADE,
    buyer_id    bigint REFERENCES users ON DELETE CASCADE,
    kind        text   NOT NULL CHECK (kind IN ('SALE', 'LOAN')),
    price       bigint NOT NULL DEFAULT 0 CHECK (price >= 0),
    days        int    NOT NULL DEFAULT 0 CHECK (days >= 0),
    created_at  timestamptz NOT NULL DEFAULT now(),
    ends_at     timestamptz NOT NULL
);
CREATE INDEX vehicle_offers_alliance_ix ON vehicle_offers (alliance_id);
CREATE INDEX vehicle_offers_seller_ix ON vehicle_offers (seller_id);
CREATE INDEX vehicle_offers_buyer_ix ON vehicle_offers (buyer_id) WHERE buyer_id IS NOT NULL;

-- Verliehene Fahrzeuge. So lange gehören sie dem Entleiher, ihr Stellplatz zu Hause bleibt frei.
CREATE TABLE vehicle_loans (
    vehicle_id  bigint PRIMARY KEY REFERENCES vehicles ON DELETE CASCADE,
    owner_id    bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    home_id     bigint NOT NULL REFERENCES buildings ON DELETE CASCADE,
    borrower_id bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    ends_at     timestamptz NOT NULL,
    recalled    boolean NOT NULL DEFAULT false
);
CREATE INDEX vehicle_loans_owner_ix ON vehicle_loans (owner_id);
CREATE INDEX vehicle_loans_home_ix ON vehicle_loans (home_id);
CREATE INDEX vehicle_loans_borrower_ix ON vehicle_loans (borrower_id);

-- Kredite der Bank im Spiel. Je Spieler läuft höchstens einer.
CREATE TABLE bank_credits (
    id        bigserial PRIMARY KEY,
    user_id   bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    amount    bigint NOT NULL CHECK (amount > 0),
    interest  bigint NOT NULL CHECK (interest >= 0),
    days      int    NOT NULL CHECK (days > 0),
    rate      bigint NOT NULL,
    remaining bigint NOT NULL CHECK (remaining >= 0),
    arrears   bigint NOT NULL DEFAULT 0,
    fees      bigint NOT NULL DEFAULT 0,
    taken_at  timestamptz NOT NULL,
    next_at   timestamptz NOT NULL,
    paid_at   timestamptz
);
CREATE UNIQUE INDEX bank_credits_open_ux ON bank_credits (user_id) WHERE paid_at IS NULL;
CREATE INDEX bank_credits_user_ix ON bank_credits (user_id);
CREATE INDEX bank_credits_due_ix ON bank_credits (next_at) WHERE paid_at IS NULL;
