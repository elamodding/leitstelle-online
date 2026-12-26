-- Weitere Spieler, die ein Ticket mitlesen und darin antworten.
CREATE TABLE ticket_players (
    ticket_id bigint      NOT NULL REFERENCES tickets ON DELETE CASCADE,
    user_id   bigint      NOT NULL REFERENCES users ON DELETE CASCADE,
    unread    boolean     NOT NULL DEFAULT true,
    added_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (ticket_id, user_id)
);
CREATE INDEX ticket_players_user_ix ON ticket_players (user_id);

-- Discord-Konten dieser Spieler, die den Kanal des Tickets gerade sehen dürfen.
CREATE TABLE discord_ticket_guests (
    ticket_id  bigint NOT NULL REFERENCES discord_game_tickets ON DELETE CASCADE,
    discord_id bigint NOT NULL,
    PRIMARY KEY (ticket_id, discord_id)
);
