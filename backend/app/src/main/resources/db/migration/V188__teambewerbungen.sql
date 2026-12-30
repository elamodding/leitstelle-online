-- Bewerbungen von Spielern für das Team. Posten und Fragen stehen so da, wie sie beim Absenden lauteten.
CREATE TABLE team_applications (
    id            bigserial   PRIMARY KEY,
    user_id       bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    post          text        NOT NULL,
    -- [{"question": "...", "answer": "..."}]
    answers_json  jsonb       NOT NULL,
    state         text        NOT NULL DEFAULT 'NEW' CHECK (state IN ('NEW', 'REVIEW', 'ACCEPTED', 'REJECTED')),
    -- Notiz des Teams, die sich bewerbende Person sieht sie nicht.
    note          text        NOT NULL DEFAULT '',
    -- Nachricht des Teams zur Entscheidung.
    reply         text        NOT NULL DEFAULT '',
    created_at    timestamptz NOT NULL DEFAULT now(),
    decided_at    timestamptz,
    decided_by    bigint      REFERENCES users ON DELETE SET NULL,
    CHECK ((state IN ('ACCEPTED', 'REJECTED')) = (decided_at IS NOT NULL))
);
CREATE UNIQUE INDEX team_applications_open ON team_applications (user_id) WHERE state IN ('NEW', 'REVIEW');
CREATE INDEX team_applications_user ON team_applications (user_id);
CREATE INDEX team_applications_state ON team_applications (state, id DESC);
CREATE INDEX team_applications_decided_by ON team_applications (decided_by);

-- Wer einen Bereich leitet, darf Bewerbungen lesen und entscheiden. Der Owner kann das ändern.
INSERT INTO role_permissions (role, permission)
SELECT role, 'APPLICATIONS' FROM unnest(ARRAY['CONTENT_LEAD', 'COMMUNITY_MANAGER', 'HEAD_SUPPORT', 'HEAD_MODERATOR', 'ADMIN', 'HEAD_ADMIN', 'DEPUTY_OWNER']) AS role
ON CONFLICT DO NOTHING;
