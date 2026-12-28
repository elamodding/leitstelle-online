-- Der Abrollbehälter Kommunikation bekommt in der Feuerwache Freischaltung und Stellplatz, überall dort, wo auch der AB-Hochvolt steht.
UPDATE building_types SET extensions_json = replace(extensions_json::text, '"ab-hochvolt"', '"ab-hochvolt", "ab-kommunikation"')::jsonb
WHERE key = 'feuerwache' AND NOT extensions_json::text LIKE '%"ab-kommunikation"%';
