-- Bilder, die ihr Besitzer allen Spielern zur Verfügung stellt. NULL: nur für ihn selbst und seine Packs.
ALTER TABLE graphic_images ADD COLUMN share_state text CHECK (share_state IN ('PENDING', 'APPROVED', 'REJECTED')),
    -- Aus der Bildersuche übernommen: das Original. Löscht das Team es, verschwinden auch die Kopien.
    ADD COLUMN origin_id uuid REFERENCES graphic_images ON DELETE SET NULL;
CREATE INDEX graphic_images_share_ix ON graphic_images (share_state, created_at DESC) WHERE share_state IS NOT NULL;
CREATE INDEX graphic_images_origin_ix ON graphic_images (origin_id) WHERE origin_id IS NOT NULL;
