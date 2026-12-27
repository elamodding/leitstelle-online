-- Fest gekoppelte Fahrzeuge, etwa RTW und NEF. Beide zeigen aufeinander.
ALTER TABLE vehicles ADD COLUMN partner_id bigint REFERENCES vehicles ON DELETE SET NULL;
CREATE INDEX vehicles_partner_ix ON vehicles (partner_id) WHERE partner_id IS NOT NULL;
