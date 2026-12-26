-- Jedes HLF hat den Rüstsatz an Bord und zählt als Lösch- und als Rüstfahrzeug, auch wenn die Funktion inzwischen fehlte.
UPDATE vehicle_types SET capabilities_json = jsonb_set(capabilities_json, '{roles}', coalesce(capabilities_json -> 'roles', '[]') || '["RW"]')
WHERE key IN ('hlf-10', 'hlf-16', 'hlf-20', 'hlf-schiene') AND NOT coalesce(capabilities_json -> 'roles', '[]') ? 'RW';
