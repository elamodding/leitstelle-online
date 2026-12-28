-- Neuigkeiten stehen auch auf der News-Website, außer das Team nimmt sie dort heraus.
ALTER TABLE news
    ADD COLUMN on_site boolean NOT NULL DEFAULT true,
    ADD COLUMN pinned  boolean NOT NULL DEFAULT false;

CREATE TABLE news_images (
    news_id    bigint      PRIMARY KEY REFERENCES news ON DELETE CASCADE,
    media_type text        NOT NULL,
    data       bytea       NOT NULL,
    updated_at timestamptz NOT NULL DEFAULT now()
);

-- Kommende Events verrät die Website nur, wenn das Team es will.
ALTER TABLE events ADD COLUMN announced boolean NOT NULL DEFAULT false;
