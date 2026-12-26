package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.VehicleType;
import java.util.List;
import java.util.Map;

/**
 * Eine Art von Einsatzanforderung. Neue Anforderungsarten entstehen als weitere Spring-Komponente mit
 * eigenem {@link #type()}. Einsatzlogik und Oberfläche bleiben dabei unverändert.
 */
public interface RequirementRule {

    /**
     * Fahrzeug mit seiner Besatzung, das für die Auswertung zählt.
     *
     * @param trainings wie viele Personen der Besatzung welche Ausbildung haben
     */
    record Unit(VehicleType type, int crew, Map<String, Integer> trainings) {
    }

    /**
     * Ergebnis: {@code category} ist die Überschrift in der Oberfläche, z. B. „Fahrzeuge“.
     *
     * @param type Art der Anforderung wie in {@link RequirementRule#type()}
     * @param key  Fahrzeugfunktion, Organisation, Lehrgang oder Fähigkeit
     */
    record Status(String type, String key, String category, String label, long required, long present) {
        public long missing() {
            return Math.max(0, required - present);
        }
    }

    String type();

    Status evaluate(JsonNode requirement, List<Unit> units);
}
