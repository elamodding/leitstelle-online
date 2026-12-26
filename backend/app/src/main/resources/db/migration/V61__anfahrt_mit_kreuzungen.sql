-- Die gemerkten Anfahrtswege der Ehrenamtlichen kennen keine Kreuzungen. Beim nächsten Alarm berechnet das Spiel sie neu.
UPDATE buildings SET homes_json = NULL WHERE homes_json IS NOT NULL;
