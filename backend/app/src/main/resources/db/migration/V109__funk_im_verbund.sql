-- Neues Recht: Sprechwünsche der Mitglieder beantworten. Wer Mitglieder verwaltet, bekommt es.
UPDATE alliance_ranks SET rights = array_append(rights, 'RADIO') WHERE 'MEMBERS' = ANY (rights) AND NOT 'RADIO' = ANY (rights);
