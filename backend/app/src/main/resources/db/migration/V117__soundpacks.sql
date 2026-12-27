-- Hochgeladene Töne der Spieler, immer als WAV mit einem Kanal. Die zufällige Nummer ist nicht zu erraten.
CREATE TABLE sound_packs (
    id           bigserial PRIMARY KEY,
    user_id      bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    origin_id    bigint      REFERENCES sound_packs ON DELETE CASCADE,
    state        text        NOT NULL CHECK (state IN ('OWN', 'PENDING', 'REJECTED', 'APPROVED')),
    name         text        NOT NULL,
    description  text        NOT NULL DEFAULT '',
    content_json jsonb       NOT NULL,
    reason       text,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CHECK ((state = 'OWN') = (origin_id IS NULL))
);
CREATE INDEX sound_packs_user_ix ON sound_packs (user_id);
CREATE INDEX sound_packs_state_ix ON sound_packs (state, updated_at DESC);
CREATE UNIQUE INDEX sound_packs_approved_ux ON sound_packs (origin_id) WHERE state = 'APPROVED';
CREATE UNIQUE INDEX sound_packs_submitted_ux ON sound_packs (origin_id) WHERE state IN ('PENDING', 'REJECTED');

-- Wie bei den Bildern gehört auch, was Mitarbeiter hochladen, dem Besitzer des Packs.
CREATE TABLE sound_files (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    pack_id     bigint      REFERENCES sound_packs ON DELETE SET NULL,
    uploader_id bigint      REFERENCES users ON DELETE SET NULL,
    name        text        NOT NULL,
    seconds     real        NOT NULL,
    bytes       int         NOT NULL,
    data        bytea       NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX sound_files_user_ix ON sound_files (user_id, created_at DESC);
CREATE INDEX sound_files_created_ix ON sound_files (created_at DESC);
CREATE INDEX sound_files_pack_ix ON sound_files (pack_id) WHERE pack_id IS NOT NULL;
CREATE INDEX sound_files_uploader_ix ON sound_files (uploader_id) WHERE uploader_id IS NOT NULL;

CREATE TABLE sound_pack_members (
    pack_id  bigint      NOT NULL REFERENCES sound_packs ON DELETE CASCADE,
    user_id  bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    added_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (pack_id, user_id)
);
CREATE INDEX sound_pack_members_user_ix ON sound_pack_members (user_id);

CREATE TABLE sound_adoptions (
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    pack_id    bigint      NOT NULL REFERENCES sound_packs ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, pack_id)
);
CREATE INDEX sound_adoptions_pack_ix ON sound_adoptions (pack_id);

-- Gewähltes Pack. Die Zeile ordnet auch alle Änderungen eines Spielers. Gesperrt wird wie bei den Grafiken in user_graphics.
CREATE TABLE user_sounds (
    user_id bigint PRIMARY KEY REFERENCES users ON DELETE CASCADE,
    pack_id bigint REFERENCES sound_packs ON DELETE SET NULL
);
CREATE INDEX user_sounds_pack_ix ON user_sounds (pack_id);

CREATE TABLE sound_reports (
    pack_id     bigint      NOT NULL REFERENCES sound_packs ON DELETE CASCADE,
    reporter_id bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    reason      text        NOT NULL,
    created_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (pack_id, reporter_id)
);
CREATE INDEX sound_reports_reporter_ix ON sound_reports (reporter_id);
