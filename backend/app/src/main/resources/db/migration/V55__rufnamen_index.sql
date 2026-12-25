-- THW-Funkrufnamen sind im ganzen Spiel einmalig, jeder Kauf sucht danach.
CREATE INDEX vehicles_callsign_ix ON vehicles (callsign);
