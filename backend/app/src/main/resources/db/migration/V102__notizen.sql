-- Eigene Notizen an Wachen, Fahrzeugen und Einsätzen. Andere Spieler sehen sie nie.
CREATE TABLE notes (
    id          bigserial PRIMARY KEY,
    user_id     bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    building_id bigint REFERENCES buildings ON DELETE CASCADE,
    vehicle_id  bigint REFERENCES vehicles ON DELETE CASCADE,
    mission_id  bigint REFERENCES missions ON DELETE CASCADE,
    text        text NOT NULL,
    CHECK (num_nonnulls(building_id, vehicle_id, mission_id) = 1)
);
CREATE UNIQUE INDEX notes_building_ux ON notes (building_id, user_id) WHERE building_id IS NOT NULL;
CREATE UNIQUE INDEX notes_vehicle_ux ON notes (vehicle_id, user_id) WHERE vehicle_id IS NOT NULL;
CREATE UNIQUE INDEX notes_mission_ux ON notes (mission_id, user_id) WHERE mission_id IS NOT NULL;
CREATE INDEX notes_user_ix ON notes (user_id);

-- Von wem ein Spieler im Chat nichts lesen möchte.
CREATE TABLE ignored_players (
    user_id    bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    ignored_id bigint NOT NULL REFERENCES users ON DELETE CASCADE,
    PRIMARY KEY (user_id, ignored_id),
    CHECK (user_id <> ignored_id)
);
CREATE INDEX ignored_players_ignored_ix ON ignored_players (ignored_id);
