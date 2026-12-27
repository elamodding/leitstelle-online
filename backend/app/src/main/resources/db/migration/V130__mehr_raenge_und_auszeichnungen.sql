-- 50 statt 20 Ränge. Die bisherigen behalten Punkte, Prämie und Rolle auf Discord, niemand fällt zurück. Für neue Ränge unter dem
-- eigenen Punktestand gibt es keine Prämie, dafür sorgt „rank_rewarded“.
-- Discord erlaubt nur 250 Rollen, deshalb hat nicht jeder Rang eine.
ALTER TABLE player_ranks ADD COLUMN discord boolean NOT NULL DEFAULT true;

CREATE OR REPLACE FUNCTION default_player_ranks() RETURNS void LANGUAGE sql AS $$
    INSERT INTO player_ranks (name, icon, color, points, reward, discord) VALUES
        ('Neuling', '🌱', '#81C784', 0, 0, true),
        ('Schnupperkraft', '🐣', '#8EC974', 1000, 500, false),
        ('Praktikant', '📎', '#9CCC65', 2500, 1000, true),
        ('Telefonlehrling', '☎️', '#AECB4C', 5000, 1500, false),
        ('Funkschüler', '📻', '#C0CA33', 7500, 2000, true),
        ('Protokollführer', '📝', '#DED134', 12000, 2500, false),
        ('Anrufannehmer', '📞', '#FDD835', 17500, 3000, true),
        ('Notrufabfrager', '🆘', '#FEC51A', 25000, 3500, false),
        ('Jungdisponent', '🎧', '#FFB300', 35000, 4000, true),
        ('Wachgänger', '🚪', '#FD9F00', 50000, 4500, false),
        ('Disponent', '🖥️', '#FB8C00', 65000, 5000, true),
        ('Kartenkundiger', '📍', '#F76E0F', 90000, 6000, false),
        ('Stammdisponent', '⌨️', '#F4511E', 120000, 7500, true),
        ('Alarmplaner', '🔔', '#EC4529', 160000, 8500, false),
        ('Oberdisponent', '🚨', '#E53935', 200000, 10000, true),
        ('Einsatzkoordinator', '🧩', '#DE2A4A', 275000, 12500, false),
        ('Hauptdisponent', '🚒', '#D81B60', 350000, 15000, true),
        ('Fernmelder', '📟', '#C1318E', 475000, 17500, false),
        ('Funkmeister', '📡', '#AB47BC', 600000, 20000, true),
        ('Fernmeldemeister', '🛰️', '#944FBF', 800000, 25000, false),
        ('Lagebeobachter', '🔭', '#7E57C2', 1000000, 30000, true),
        ('Lagekartenführer', '📌', '#6D61C1', 1300000, 35000, false),
        ('Lageführer', '🗺️', '#5C6BC0', 1600000, 40000, true),
        ('Gruppenführer der Leitstelle', '🎽', '#4F88DA', 2000000, 45000, false),
        ('Schichtführer', '🕐', '#42A5F5', 2500000, 50000, true),
        ('Wachabteilungsführer', '🧯', '#35ADF5', 3200000, 60000, false),
        ('Schichtleiter', '📋', '#29B6F6', 4000000, 75000, true),
        ('Lagedienstführer', '🗂️', '#27BEE8', 5200000, 85000, false),
        ('Einsatzplaner', '🧭', '#26C6DA', 6500000, 100000, true),
        ('Sachgebietsleiter', '🖇️', '#26B6BA', 8000000, 125000, false),
        ('Bereichsleiter', '🏢', '#26A69A', 10000000, 150000, true),
        ('Abteilungsleiter', '🗄️', '#6BB2AF', 13500000, 175000, false),
        ('Leitstellenchef', '⭐', '#B0BEC5', 17500000, 200000, true),
        ('Kreiskoordinator', '🏘️', '#BFCBD0', 23000000, 225000, false),
        ('Krisenmanager', '🌪️', '#CFD8DC', 30000000, 250000, true),
        ('Bezirkskoordinator', '🏙️', '#E7D695', 42000000, 300000, false),
        ('Landeskoordinator', '🏅', '#FFD54F', 60000000, 350000, true),
        ('Bundeskoordinator', '🦅', '#FFCB2B', 85000000, 425000, false),
        ('Leitstellenlegende', '👑', '#FFC107', 120000000, 500000, true),
        ('Bundeslagechef', '🏛️', '#FFB74D', 175000000, 600000, false),
        ('Ehrendisponent', '🎖️', '#FF8A65', 250000000, 750000, false),
        ('Großmeister des Funks', '📶', '#F06292', 350000000, 900000, false),
        ('Hüter der 112', '🛡️', '#BA68C8', 500000000, 1100000, false),
        ('Nachtwächter der Nation', '🌃', '#9575CD', 700000000, 1300000, false),
        ('Träger der Goldenen Kordel', '🪢', '#FFD700', 1000000000, 1500000, false),
        ('Diamantener Disponent', '💎', '#80DEEA', 1500000000, 1750000, false),
        ('Unvergessener', '🗿', '#D7CCC8', 2500000000, 2000000, false),
        ('Mythos der Leitstelle', '🐉', '#69F0AE', 4000000000, 2500000, false),
        ('Legende der Legenden', '🌟', '#FFF176', 6500000000, 3000000, false),
        ('Stimme der 112', '🌌', '#FF5252', 10000000000, 4000000, false)
$$;

-- Nur, wo noch die alte Vorgabe steht. Eigene Ränge des Teams bleiben, wie sie sind.
DO $$
DECLARE
    keep bigint;
BEGIN
    IF (SELECT count(*) FROM player_ranks) = 20 AND NOT EXISTS (SELECT name, points FROM player_ranks EXCEPT SELECT * FROM (VALUES
        ('Neuling', 0::bigint),
        ('Praktikant', 2500::bigint),
        ('Funkschüler', 7500::bigint),
        ('Anrufannehmer', 17500::bigint),
        ('Jungdisponent', 35000::bigint),
        ('Disponent', 65000::bigint),
        ('Stammdisponent', 120000::bigint),
        ('Oberdisponent', 200000::bigint),
        ('Hauptdisponent', 350000::bigint),
        ('Funkmeister', 600000::bigint),
        ('Lagebeobachter', 1000000::bigint),
        ('Lageführer', 1600000::bigint),
        ('Schichtführer', 2500000::bigint),
        ('Schichtleiter', 4000000::bigint),
        ('Einsatzplaner', 6500000::bigint),
        ('Bereichsleiter', 10000000::bigint),
        ('Leitstellenchef', 17500000::bigint),
        ('Krisenmanager', 30000000::bigint),
        ('Landeskoordinator', 60000000::bigint),
        ('Leitstellenlegende', 120000000::bigint)
    ) AS v (name, points)) THEN
        SELECT max(id) INTO keep FROM player_ranks;
        PERFORM default_player_ranks();
        DELETE FROM player_ranks n WHERE n.id > keep AND EXISTS (SELECT 1 FROM player_ranks o WHERE o.id <= keep AND o.points = n.points);
    END IF;
END
$$;

-- Hat das Team die Auszeichnungen geändert, kommen neue des Spiels einmal dazu. Stand 1 kennt nur die bis 0.76.
ALTER TABLE medal_plan ADD COLUMN edition int NOT NULL DEFAULT 1;
