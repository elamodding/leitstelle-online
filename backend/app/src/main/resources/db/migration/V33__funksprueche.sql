-- Von der KI geschriebene Funksprüche. Sie ergänzen die festen Texte des Teams, ersetzen sie aber nie.
CREATE TABLE radio_lines (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    key        text        NOT NULL,
    text       text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (key, text)
);
