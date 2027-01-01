-- Der RTW versorgt und fährt ohne den Notarzt los, das NEF trifft ihn auf dem Weg zur Klinik.
ALTER TABLE mission_persons ADD COLUMN rendezvous boolean NOT NULL DEFAULT false;
