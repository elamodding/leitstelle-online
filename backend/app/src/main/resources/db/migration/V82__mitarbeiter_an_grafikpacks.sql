-- Mitarbeiter bearbeiten ein eigenes Pack eines anderen Spielers mit und dürfen es verwenden.
CREATE TABLE graphic_pack_members (
    pack_id  bigint      NOT NULL REFERENCES graphic_packs ON DELETE CASCADE,
    user_id  bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    added_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (pack_id, user_id)
);
CREATE INDEX graphic_pack_members_user_ix ON graphic_pack_members (user_id);

-- Bilder von Mitarbeitern gehören dem Besitzer des Packs. So bleiben sie erhalten, wenn jemand geht.
ALTER TABLE graphic_images ADD COLUMN pack_id bigint REFERENCES graphic_packs ON DELETE SET NULL,
    ADD COLUMN uploader_id bigint REFERENCES users ON DELETE SET NULL;
-- Fehlt der Hochladende, gibt es sein Konto nicht mehr.
UPDATE graphic_images SET uploader_id = user_id;
CREATE INDEX graphic_images_pack_ix ON graphic_images (pack_id) WHERE pack_id IS NOT NULL;
CREATE INDEX graphic_images_uploader_ix ON graphic_images (uploader_id) WHERE uploader_id IS NOT NULL;
