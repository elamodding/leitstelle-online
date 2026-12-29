package de.leitstellelive.sounds;

import com.fasterxml.jackson.annotation.JsonInclude;
import de.leitstellelive.core.ApiException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Inhalt eines Soundpacks. Was fehlt, klingt wie im Spiel üblich.
 *
 * @param sounds Anlass → Ton
 * @param horns  Fahrzeugtyp → Horn, geht dem der Organisation vor
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record SoundContent(Map<String, Sound> sounds, Map<String, Sound> horns) {

    /** @param volume Prozent, der Spieler gleicht damit leise und laute Aufnahmen aus */
    public record Sound(UUID file, int volume) {
    }

    /** Dieselben Schlüssel kennt der Client in {@code lib/soundpack.ts}. Dazu kommt {@code horn-} mit jeder Organisation. */
    static final List<String> PLACES = List.of("alert", "ring", "call", "chat", "alarm", "done", "horn-all", "horn-air", "horn-electric");

    static SoundContent empty() {
        return new SoundContent(Map.of(), Map.of());
    }

    /** Prüft alles, was der Spieler geschickt hat. */
    SoundContent checked(Set<String> orgs, Set<String> vehicles, Set<UUID> files) {
        Set<String> places = Stream.concat(PLACES.stream(), orgs.stream().map(o -> "horn-" + o)).collect(Collectors.toSet());
        return new SoundContent(checked(sounds, places, files), checked(horns, vehicles, files));
    }

    private static Map<String, Sound> checked(Map<String, Sound> part, Set<String> keys, Set<UUID> files) {
        Map<String, Sound> result = new TreeMap<>();
        (part == null ? Map.<String, Sound>of() : part).forEach((key, sound) -> {
            if (!keys.contains(key)) {
                // Das Team kann ein Fahrzeug gelöscht haben, daran soll das ganze Pack nicht scheitern.
                return;
            }
            if (sound == null || sound.file == null || !files.contains(sound.file)) {
                throw ApiException.conflict("Einen der Töne gibt es nicht mehr. Bitte wähle einen anderen.");
            }
            if (sound.volume < 10 || sound.volume > 200) {
                throw ApiException.badRequest("Die Lautstärke geht von 10 bis 200 Prozent.");
            }
            result.put(key, sound);
        });
        return result;
    }

    boolean isEmpty() {
        return sounds.isEmpty() && horns.isEmpty();
    }

    SoundContent without(UUID file) {
        return new SoundContent(without(sounds, file), without(horns, file));
    }

    private static Map<String, Sound> without(Map<String, Sound> part, UUID file) {
        return part.entrySet().stream().filter(e -> !e.getValue().file.equals(file))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue, (a, b) -> a, TreeMap::new));
    }
}
