-- Vom Team erzeugt, für Spieler aber nicht von einem gewöhnlichen Einsatz zu unterscheiden. `special` bleibt dann leer.
ALTER TABLE missions ADD COLUMN disguised boolean NOT NULL DEFAULT false;
