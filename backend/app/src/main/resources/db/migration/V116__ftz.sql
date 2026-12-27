-- Feuerwehrtechnisches Zentrum: Umrüstungen der Fahrzeuge und was dort gerade in Arbeit ist.
ALTER TABLE vehicles ADD COLUMN refits_json jsonb NOT NULL DEFAULT '{}';

CREATE TABLE refits (
    vehicle_id  bigint PRIMARY KEY REFERENCES vehicles (id) ON DELETE CASCADE,
    user_id     bigint NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    building_id bigint NOT NULL REFERENCES buildings (id) ON DELETE CASCADE,
    kind        text NOT NULL CHECK (kind IN ('TANK', 'PUMP', 'LOAD', 'SPEED')),
    level       int NOT NULL,
    cost        bigint NOT NULL,
    started_at  timestamptz NOT NULL,
    ends_at     timestamptz NOT NULL
);
CREATE INDEX refits_user_idx ON refits (user_id);
CREATE INDEX refits_building_idx ON refits (building_id);

-- Das Gebäude selbst kommt beim Start aus seed/building-types.json. Vorhandene Fahrzeuge und Ausrüstung dürfen jetzt auch dorthin.
UPDATE vehicle_types SET allowed_building_types_json = allowed_building_types_json || '["ftz"]'
WHERE key IN ('elw-1', 'elw-2', 'kdow', 'mtf', 'gw-l1', 'gw-l2', 'gw-l2-wasser', 'gw-nachschub', 'lkw-fw', 'gw-mess', 'wlf', 'sw-1000', 'sw-2000', 'sw-2000-tr', 'sw-kats', 'gw-atemschutz', 'gw-as', 'gw-al') AND NOT jsonb_exists(allowed_building_types_json, 'ftz');
UPDATE equipment_types SET allowed_building_types_json = allowed_building_types_json || '["ftz"]'
WHERE key IN ('ab-ruest', 'ab-atemschutz', 'ab-schlauch', 'ab-einsatzleitung', 'ab-l', 'ab-tank', 'ab-loesch', 'rc-atemschutz', 'rc-schlauch', 'rc-schlauch-klein', 'rc-ruest', 'anh-schlauch') AND NOT jsonb_exists(allowed_building_types_json, 'ftz');
