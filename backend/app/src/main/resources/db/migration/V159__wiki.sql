-- Texte des Teams im Wiki. Alles andere darin kommt aus den Inhalten des Spiels.
CREATE TABLE wiki_articles (
    id         BIGSERIAL PRIMARY KEY,
    title      VARCHAR(100) NOT NULL,
    text       TEXT NOT NULL,
    subject    VARCHAR(100),
    visible    BOOLEAN NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by BIGINT REFERENCES users (id) ON DELETE SET NULL
);
