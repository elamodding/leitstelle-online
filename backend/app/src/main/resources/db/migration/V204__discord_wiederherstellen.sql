-- Mit „refresh_token“ darf der Bot dieses Mitglied auf einen anderen Server holen, sonst steht dort nichts.
-- „restore_app“: Nur diese Bot-Anwendung kann mit dem Token etwas anfangen. „restore_declined“: hat die Erlaubnis zurückgezogen.
-- „left_at“: Hat den Server verlassen, wird bald aufgelöst. „left_kept“: war ein Rauswurf oder Teil eines Angriffs, die Verknüpfung bleibt.
ALTER TABLE discord_links
    ADD COLUMN refresh_token  text,
    ADD COLUMN renewed_at     timestamptz,
    ADD COLUMN restore_app    text,
    ADD COLUMN restore_declined boolean NOT NULL DEFAULT false,
    ADD COLUMN restore_asked  int     NOT NULL DEFAULT 0,
    ADD COLUMN left_at        timestamptz,
    ADD COLUMN left_guild     bigint,
    ADD COLUMN left_kept      boolean NOT NULL DEFAULT false,
    ADD COLUMN restore_id     bigint,
    ADD COLUMN restore_result text;

-- Wann Verknüpfte gegangen sind, ohne zu wem. Daran erkennt der Bot einen Angriff, auch wenn Verknüpfungen schon gelöst sind.
CREATE TABLE discord_departures (
    guild_id bigint      NOT NULL,
    left_at  timestamptz NOT NULL
);
CREATE INDEX discord_departures_at ON discord_departures (guild_id, left_at);

CREATE TABLE discord_restores (
    id          bigint      GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    guild_id    bigint      NOT NULL,
    guild_name  text        NOT NULL,
    started_at  timestamptz NOT NULL DEFAULT now(),
    finished_at timestamptz,
    stopped     boolean     NOT NULL DEFAULT false
);
CREATE UNIQUE INDEX discord_restores_running ON discord_restores ((true)) WHERE finished_at IS NULL;
