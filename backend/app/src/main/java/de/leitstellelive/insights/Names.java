package de.leitstellelive.insights;

import de.leitstellelive.content.Organization;
import de.leitstellelive.support.TicketService;
import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

/** Deutsche Namen für Schlüssel aus der Datenbank. */
final class Names {

    private static final Map<String, String> ORGANIZATIONS = Arrays.stream(Organization.values()).collect(Collectors.toMap(Organization::key, Organization::label));

    private static final Map<String, String> MONEY = Map.ofEntries(Map.entry("mission", "Einsätze"), Map.entry("person", "Transporte und Versorgung"),
            Map.entry("clinic", "Klinikbetrieb"), Map.entry("building", "Gebäude und Ausbau"), Map.entry("vehicle", "Fahrzeuge"),
            Map.entry("start", "Startkapital"), Map.entry("equipment", "Anhänger und Behälter"), Map.entry("refit", "Umrüstungen"),
            Map.entry("salary", "Gehälter"), Map.entry("course", "Lehrgänge"), Map.entry("dispatcher", "Disponenten"), Map.entry("campaign", "Werbeaktionen"),
            Map.entry("daily", "Tägliche Belohnung"), Map.entry("special", "Besondere Belohnungen"), Map.entry("event", "Events"),
            Map.entry("quest", "Missionen"), Map.entry("medal", "Auszeichnungen"), Map.entry("rank", "Beförderungen"), Map.entry("creator", "Creator-Codes"), Map.entry("board", "Lagetafel"),
            Map.entry("discord", "Discord verknüpft"), Map.entry("email", "E-Mail und Newsletter"), Map.entry("crewcall", "Einzelrufe"),
            Map.entry("promotion", "Beförderung von Personal"), Map.entry("alliance", "Verbünde"), Map.entry("credit", "Bankkredite"),
            Map.entry("trade", "Fahrzeugmarkt"), Map.entry("sale", "Verkäufe"), Map.entry("refund", "Erstattungen"), Map.entry("demolition", "Abriss"),
            Map.entry("relocation", "Umzüge"), Map.entry("doctor", "Notarztabholung"), Map.entry("admin", "Buchungen des Teams"));

    static String priority(String priority) {
        return TicketService.Priority.valueOf(priority).label();
    }

    static String ticket(String category) {
        return TicketService.Category.valueOf(category).label();
    }

    private Names() {
    }

    static String organization(String key) {
        return key == null ? "ohne Organisation" : ORGANIZATIONS.getOrDefault(key, key);
    }

    static String money(String type) {
        return type == null ? "Sonstiges" : MONEY.getOrDefault(type, "Sonstiges");
    }
}
