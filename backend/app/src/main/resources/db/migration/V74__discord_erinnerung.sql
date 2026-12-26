-- Wann das Spiel jemanden ohne verknüpftes Discord-Konto zuletzt daran erinnert hat.
ALTER TABLE users ADD COLUMN discord_reminded_at timestamptz;
