-- Erweiterungen, die aufeinander aufbauen, stehen im Ausbau als ein Block mit Stufen. Eigene Blocknamen des Teams bleiben.
UPDATE building_types b
SET extensions_json = (SELECT jsonb_agg(CASE WHEN s.series IS NOT NULL AND NOT jsonb_exists(e.value, 'series')
                                             THEN e.value || jsonb_build_object('series', s.series) ELSE e.value END ORDER BY e.ordinality)
                       FROM jsonb_array_elements(b.extensions_json) WITH ORDINALITY e
                       LEFT JOIN (VALUES
                           ('abroll-stellplatz-1', 'Abrollbehälter-Stellplätze', ARRAY['feuerwache']),
                           ('abroll-stellplatz-2', 'Abrollbehälter-Stellplätze', ARRAY['feuerwache']),
                           ('anhaenger-stellplatz-1', 'Anhänger-Stellplätze', ARRAY['feuerwache']),
                           ('anhaenger-stellplatz-2', 'Anhänger-Stellplätze', ARRAY['feuerwache']),
                           ('lagerraum', 'Lagerraum', ARRAY['feuerwache']),
                           ('lagerraum-zusatz-1', 'Lagerraum', ARRAY['feuerwache']),
                           ('lagerraum-zusatz-2', 'Lagerraum', ARRAY['feuerwache']),
                           ('einsatzleitraum-2', 'Einsatzleiträume', ARRAY['feuerwache', 'leitstelle']),
                           ('einsatzleitraum-3', 'Einsatzleiträume', ARRAY['feuerwache', 'leitstelle']),
                           ('netzersatzanlage-50', 'Netzersatzanlagen', ARRAY['feuerwache']),
                           ('netzersatzanlage-200', 'Netzersatzanlagen', ARRAY['feuerwache']),
                           ('zellentrakt', 'Zellen', ARRAY['polizeirevier']),
                           ('zelle-1', 'Zellen', ARRAY['polizeirevier']),
                           ('zelle-2', 'Zellen', ARRAY['polizeirevier']),
                           ('rettungswache', 'Rettungswache', ARRAY['krankenhaus']),
                           ('rettungswache-ausbau', 'Rettungswache', ARRAY['krankenhaus']),
                           ('lehrsaal', 'Lehrsäle', ARRAY['feuerwehrschule', 'rettungsschule', 'polizeischule', 'katastrophenschutzschule', 'wasserrettungsschule', 'bergrettungsschule', 'seenotrettungsschule', 'bundeswehr-ausbildungszentrum', 'bundespolizeiakademie', 'zollschule', 'kampfmittelschule', 'abschleppschule']),
                           ('lehrsaal-2', 'Lehrsäle', ARRAY['feuerwehrschule', 'rettungsschule', 'polizeischule', 'katastrophenschutzschule', 'wasserrettungsschule', 'bergrettungsschule', 'seenotrettungsschule', 'bundeswehr-ausbildungszentrum', 'bundespolizeiakademie', 'zollschule', 'kampfmittelschule', 'abschleppschule']),
                           ('gewahrsamstrakt', 'Gewahrsamstrakt', ARRAY['zentralgewahrsam']),
                           ('gewahrsamstrakt-2', 'Gewahrsamstrakt', ARRAY['zentralgewahrsam']),
                           ('einsatzgebiet-1', 'Größeres Einsatzgebiet', ARRAY['thw-ortsverband', 'kaserne', 'raeumdienst-stuetzpunkt', 'balm-kontrollstelle', 'notfallmanagement-bahn']),
                           ('einsatzgebiet-2', 'Größeres Einsatzgebiet', ARRAY['thw-ortsverband', 'kaserne', 'raeumdienst-stuetzpunkt', 'balm-kontrollstelle', 'notfallmanagement-bahn']),
                           ('einsatzgebiet-3', 'Größeres Einsatzgebiet', ARRAY['thw-ortsverband', 'kaserne', 'raeumdienst-stuetzpunkt', 'balm-kontrollstelle', 'notfallmanagement-bahn']),
                           ('einsatzgebiet-4', 'Größeres Einsatzgebiet', ARRAY['thw-ortsverband', 'kaserne', 'raeumdienst-stuetzpunkt']),
                           ('einsatzgebiet-5', 'Größeres Einsatzgebiet', ARRAY['thw-ortsverband', 'kaserne', 'raeumdienst-stuetzpunkt']),
                           ('bettenhaus', 'Bettenhaus', ARRAY['bundeswehrkrankenhaus']),
                           ('bettenhaus-2', 'Bettenhaus', ARRAY['bundeswehrkrankenhaus']),
                           ('bootsliegeplatz', 'Liegeplätze', ARRAY['bundespolizei-see']),
                           ('bootsliegeplatz-2', 'Liegeplätze', ARRAY['bundespolizei-see']),
                           ('bootssteg', 'Bootsstege', ARRAY['wasserschutzpolizei']),
                           ('bootssteg-2', 'Bootsstege', ARRAY['wasserschutzpolizei']),
                           ('fahrzeugwerkstatt', 'Fahrzeugwerkstatt', ARRAY['ftz']),
                           ('fahrzeugwerkstatt-2', 'Fahrzeugwerkstatt', ARRAY['ftz'])
                       ) s (key, series, buildings) ON s.key = e.value ->> 'key' AND b.key = ANY (s.buildings))
WHERE jsonb_array_length(b.extensions_json) > 0;
