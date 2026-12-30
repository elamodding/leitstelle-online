package de.leitstellelive.team;

import de.leitstellelive.core.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Wie die Bewerbung für das Team aussieht. Das Team stellt es im Admin-Bereich ein.
 *
 * @param open     Spieler können sich bewerben
 * @param intro    Text über dem Formular
 * @param minAge   Mindestalter, das man beim Absenden bestätigt, 0 = keines
 * @param waitDays so viele Tage nach einer Entscheidung geht erst die nächste Bewerbung. Länger, als das Spiel die letzte aufhebt, ginge nicht
 */
public record ApplicationForm(
        boolean open,
        @NotNull(message = "Der Einleitungstext fehlt.") @Size(max = 2000, message = "Der Einleitungstext darf höchstens 2000 Zeichen haben.") String intro,
        @Min(value = 0, message = "Das Mindestalter liegt zwischen 0 und 99.") @Max(value = 99, message = "Das Mindestalter liegt zwischen 0 und 99.") int minAge,
        @Min(value = 0, message = "Die Wartezeit liegt zwischen 0 und 180 Tagen.") @Max(value = TeamApplications.KEEP_DAYS, message = "Die Wartezeit liegt zwischen 0 und 180 Tagen.") int waitDays,
        @NotNull(message = "Die Posten fehlen.") @Size(max = 20, message = "Höchstens 20 Posten.") List<@Valid @NotNull(message = "Ungültiger Posten.") Post> posts,
        @NotNull(message = "Die Fragen fehlen.") @Size(min = 1, max = 15, message = "Stelle mindestens eine und höchstens 15 Fragen.") List<@Valid @NotNull(message = "Ungültige Frage.") Question> questions) {

    static final String KEY = "[a-z0-9-]{1,40}";

    /** @param open gerade gesucht */
    public record Post(
            @NotNull(message = "Ungültiger Posten.") @jakarta.validation.constraints.Pattern(regexp = KEY, message = "Ungültiger Posten.") String key,
            @NotBlank(message = "Jeder Posten braucht einen Namen.") @Size(max = 60, message = "Der Name eines Postens darf höchstens 60 Zeichen haben.") String name,
            @NotNull(message = "Die Beschreibung fehlt.") @Size(max = 500, message = "Die Beschreibung eines Postens darf höchstens 500 Zeichen haben.") String text,
            boolean open) {
    }

    /** @param hint kleiner Text unter der Frage */
    public record Question(
            @NotNull(message = "Ungültige Frage.") @jakarta.validation.constraints.Pattern(regexp = KEY, message = "Ungültige Frage.") String key,
            @NotBlank(message = "Jede Frage braucht einen Text.") @Size(max = 200, message = "Eine Frage darf höchstens 200 Zeichen haben.") String text,
            @NotNull(message = "Der Hinweis fehlt.") @Size(max = 300, message = "Der Hinweis zu einer Frage darf höchstens 300 Zeichen haben.") String hint,
            boolean required) {
    }

    /** Posten, auf die man sich gerade bewerben kann. */
    List<Post> openPosts() {
        return open ? posts.stream().filter(Post::open).toList() : List.of();
    }

    ApplicationForm checked() {
        unique(posts.stream().map(Post::key).toList(), "Ein Posten steht doppelt da.");
        unique(questions.stream().map(Question::key).toList(), "Eine Frage steht doppelt da.");
        return new ApplicationForm(open, intro.strip(), minAge, waitDays,
                posts.stream().map(p -> new Post(p.key, p.name.strip(), p.text.strip(), p.open)).toList(),
                questions.stream().map(q -> new Question(q.key, q.text.strip(), q.hint.strip(), q.required)).toList());
    }

    private static void unique(List<String> keys, String message) {
        Set<String> seen = new HashSet<>();
        if (!keys.stream().allMatch(seen::add)) {
            throw ApiException.badRequest(message);
        }
    }
}
