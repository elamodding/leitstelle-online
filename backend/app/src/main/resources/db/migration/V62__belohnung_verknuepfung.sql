-- Wer die Credits für das Verknüpfen schon bekommen hat: jedes Spielkonto und jedes Discord-Konto nur einmal.
-- Die Zeile überlebt das Spielkonto, sonst brächte jedes neue Konto mit demselben Discord wieder Credits.
CREATE TABLE discord_link_rewards (
    discord_id bigint PRIMARY KEY,
    user_id    bigint UNIQUE REFERENCES users (id) ON DELETE SET NULL
);
