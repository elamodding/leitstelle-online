-- Alle Hauptamtlichen bekommen Gehalt, nicht mehr nur Berufsfeuerwehr und hauptamtliches THW. Betrag und Abstand sind neu, der alte Stundensatz entfällt.
DELETE FROM game_settings WHERE key = 'staff.salaryPerHour';
UPDATE building_types SET properties_json = properties_json - 'freeStaff' WHERE key = 'rettungswache';
-- Wasser-, Berg- und Seenotrettung leben vom Ehrenamt, dort gibt es beim Bau aber keine Wahl.
UPDATE building_types SET properties_json = properties_json || '{"freeStaff": true}'
WHERE key IN ('wasserrettungswache', 'bergrettungswache', 'seenotrettungsstation');
