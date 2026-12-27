-- Bilder, die ihr Besitzer allen Spielern zur Verfügung stellt. NULL: nur für ihn selbst und seine Packs.
-- WITHDRAWN und REJECTED halten ein Bild auch dann aus der Bildersuche, wenn es in einem Pack der Galerie steckt.
ALTER TABLE graphic_images ADD COLUMN share_state text CHECK (share_state IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    -- Aus der Bildersuche übernommen: Nummer des Originals. Sie bleibt auch, wenn es das Original nicht mehr gibt, sonst gälte die Kopie als eigenes Bild.
    ADD COLUMN origin_id uuid;
CREATE INDEX graphic_images_share_ix ON graphic_images (share_state, created_at DESC) WHERE share_state IS NOT NULL;
CREATE INDEX graphic_images_origin_ix ON graphic_images (origin_id) WHERE origin_id IS NOT NULL;
