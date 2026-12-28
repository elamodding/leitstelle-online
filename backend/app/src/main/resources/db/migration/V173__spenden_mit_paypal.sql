-- Zugang des Owners zu PayPal für die Spendenseite, eingerichtet im Admin-Bereich. Ohne Zeile gibt es keinen Knopf.
-- Über einzelne Spenden speichert das Spiel nichts.
CREATE TABLE donation_paypal (
    id boolean PRIMARY KEY DEFAULT true CHECK (id),
    active boolean NOT NULL,
    test boolean NOT NULL,
    client_id text NOT NULL,
    secret text NOT NULL,
    brand text NOT NULL,
    amounts integer[] NOT NULL
);
