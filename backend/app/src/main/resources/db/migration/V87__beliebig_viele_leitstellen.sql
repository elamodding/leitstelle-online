-- Eine Leitstelle je Spieler war die Vorgabe. Wer im Adminbereich etwas anderes eingestellt hat, behält es.
UPDATE building_types SET properties_json = jsonb_set(properties_json, '{maxPerPlayer}', '0')
WHERE key = 'leitstelle' AND properties_json ->> 'maxPerPlayer' = '1';
