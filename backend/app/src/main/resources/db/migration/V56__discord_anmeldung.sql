-- Für das Verknüpfen über die Autorisierung von Discord. Leer: Es geht nur mit einem Code.
ALTER TABLE discord_settings ADD COLUMN client_secret text NOT NULL DEFAULT '';
