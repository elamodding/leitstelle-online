-- Phase 3: Patienten, Gefangene, Krankenhäuser, Zellen, Sprechwunsch.

-- {"beds": 10, "cells": 0, "departments": ["Innere Medizin"]}
ALTER TABLE building_types ADD COLUMN properties_json jsonb NOT NULL DEFAULT '{}';

-- NULL heißt: noch nie befüllt (siehe V3). {} bedeutet: keine Personen.
ALTER TABLE mission_templates ADD COLUMN patients_json jsonb;
ALTER TABLE mission_templates ADD COLUMN prisoners_json jsonb;

-- Das Fahrzeug hat jemanden abtransportiert. Es zählt weiter für die Anforderungen, denn seine Aufgabe an der
-- Einsatzstelle ist erfüllt, auch wenn es später zum selben Einsatz zurückkehrt.
ALTER TABLE mission_vehicles ADD COLUMN transported boolean NOT NULL DEFAULT false;

-- Patienten und Gefangene. An der Einsatzstelle: WAITING, TREATING, READY (Fahrzeug meldet Status 5).
-- Danach TRANSPORT (7), HANDOVER (8), ADMITTED (belegt Bett oder Zelle) und DONE.
CREATE TABLE mission_persons (
    id              bigserial PRIMARY KEY,
    user_id         bigint  NOT NULL REFERENCES users ON DELETE CASCADE,
    mission_id      bigint  NOT NULL REFERENCES missions ON DELETE CASCADE,
    kind            text    NOT NULL CHECK (kind IN ('PATIENT', 'PRISONER')),
    name            text    NOT NULL,
    department      text,
    needs_doctor    boolean NOT NULL DEFAULT false,
    needs_transport boolean NOT NULL,
    role            text    NOT NULL,
    state           text    NOT NULL DEFAULT 'WAITING'
                    CHECK (state IN ('WAITING', 'TREATING', 'READY', 'TRANSPORT', 'HANDOVER', 'ADMITTED', 'DONE')),
    treatment_ms    bigint  NOT NULL,
    remaining_ms    bigint  NOT NULL,
    treated_until   timestamptz,
    vehicle_id      bigint  REFERENCES vehicles ON DELETE SET NULL,
    building_id     bigint  REFERENCES buildings ON DELETE SET NULL
);
CREATE INDEX mission_persons_mission_ix ON mission_persons (mission_id, id);
CREATE INDEX mission_persons_vehicle_ix ON mission_persons (vehicle_id) WHERE vehicle_id IS NOT NULL;
CREATE INDEX mission_persons_building_ix ON mission_persons (building_id)
    WHERE state IN ('TRANSPORT', 'HANDOVER', 'ADMITTED');

CREATE INDEX radio_messages_open_ix ON radio_messages (vehicle_id) WHERE status = 5 AND NOT handled;
