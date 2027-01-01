-- AAO-Vorlagen freigeben: für den Verbund ('alliance') oder zusätzlich für Freunde ('friends').
-- source_id: Die Vorlage folgt der Vorlage eines anderen Spielers und übernimmt dessen Änderungen.
ALTER TABLE aao_presets
    ADD COLUMN share     text   NOT NULL DEFAULT 'none' CHECK (share IN ('none', 'alliance', 'friends')),
    ADD COLUMN source_id bigint REFERENCES aao_presets ON DELETE SET NULL;
CREATE INDEX aao_presets_source_ix ON aao_presets (source_id) WHERE source_id IS NOT NULL;
CREATE UNIQUE INDEX aao_presets_follow_ux ON aao_presets (user_id, source_id) WHERE source_id IS NOT NULL;
