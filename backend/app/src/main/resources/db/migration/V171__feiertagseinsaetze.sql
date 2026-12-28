-- Anteil der Feiertagseinsätze. Pläne, die das Team schon geändert hat, bekommen dieselbe Vorgabe wie alle anderen. Der Winter ist kein Feiertag.
UPDATE holiday_plans SET plan_json = plan_json || jsonb_build_object('missionPercent', CASE WHEN holiday = 'WINTER' THEN 0 ELSE 25 END)
WHERE plan_json ->> 'missionPercent' IS NULL;
