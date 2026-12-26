-- THW-Ortsverbände können ihr Einsatzgebiet in fünf Stufen vergrößern. Neue Installationen haben sie aus den Startdaten.
UPDATE building_types SET extensions_json = extensions_json || '[
    {"key": "einsatzgebiet-1", "name": "Größeres Einsatzgebiet, Stufe 1", "cost": 40000, "minutes": 60, "extraRadius": 7000, "extraMissions": 2},
    {"key": "einsatzgebiet-2", "name": "Größeres Einsatzgebiet, Stufe 2", "cost": 80000, "minutes": 120, "extraRadius": 10000, "extraMissions": 2, "requires": ["einsatzgebiet-1"]},
    {"key": "einsatzgebiet-3", "name": "Größeres Einsatzgebiet, Stufe 3", "cost": 150000, "minutes": 240, "extraRadius": 10000, "extraMissions": 2, "requires": ["einsatzgebiet-2"]},
    {"key": "einsatzgebiet-4", "name": "Größeres Einsatzgebiet, Stufe 4", "cost": 250000, "minutes": 360, "extraRadius": 15000, "extraMissions": 2, "requires": ["einsatzgebiet-3"]},
    {"key": "einsatzgebiet-5", "name": "Größeres Einsatzgebiet, Stufe 5", "cost": 400000, "minutes": 480, "extraRadius": 15000, "extraMissions": 2, "requires": ["einsatzgebiet-4"]}
]'::jsonb
WHERE key = 'thw-ortsverband' AND NOT extensions_json @> '[{"key": "einsatzgebiet-1"}]';
