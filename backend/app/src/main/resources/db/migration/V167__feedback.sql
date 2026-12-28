-- Eine Frage am Pop-up. Die Art bestimmt, wie Spieler antworten.
ALTER TABLE popups
    ADD COLUMN question text,
    ADD COLUMN question_kind text CHECK (question_kind IN ('STARS', 'FACES', 'SCALE', 'YES_NO', 'CHOICE', 'MULTI', 'TEXT')),
    -- Nur bei CHOICE und MULTI.
    ADD COLUMN question_options text[] NOT NULL DEFAULT '{}',
    -- Darf zusätzlich etwas geschrieben werden?
    ADD COLUMN question_comment boolean NOT NULL DEFAULT false,
    ADD CHECK ((question IS NULL) = (question_kind IS NULL));

CREATE TABLE popup_answers (
    popup_id   bigint      NOT NULL REFERENCES popups ON DELETE CASCADE,
    user_id    bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    -- Sterne und Gesichter 1 bis 5, Skala 0 bis 10, Ja 1, Nein 0.
    rating     smallint,
    -- Gewählte Antworten, ab 0 gezählt.
    picks      integer[]   NOT NULL DEFAULT '{}',
    text       text,
    created_at timestamptz NOT NULL DEFAULT now(),
    -- Steht im Kanal auf Discord.
    logged     boolean     NOT NULL DEFAULT false,
    PRIMARY KEY (popup_id, user_id)
);
CREATE INDEX popup_answers_user_ix ON popup_answers (user_id);
CREATE INDEX popup_answers_open_ix ON popup_answers (created_at) WHERE NOT logged;
