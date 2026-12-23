package de.leitstellelive.admin;

/** Ein Teammitglied hat den Admin-Bereich verlassen, der zweite Faktor gilt nicht mehr. */
public record AdminLeft(long userId) {
}
