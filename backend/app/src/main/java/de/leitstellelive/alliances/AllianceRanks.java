package de.leitstellelive.alliances;

import de.leitstellelive.alliances.Rank.Kind;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceChanged;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Welche Ränge ein Verbund hat, wie sie heißen und was sie dürfen. */
@Component
public class AllianceRanks {

    /**
     * Gewünschter Rang.
     *
     * @param id {@code null} für einen neuen
     */
    public record Draft(Long id, @NotBlank(message = NAME) @Size(min = 2, max = 30, message = NAME)
                        @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.") String name,
                        @NotNull(message = "Die Farbe fehlt.") String color, @NotNull(message = "Die Rechte fehlen.") Set<Right> rights) {
        public Draft {
            name = name == null ? null : name.strip();
            color = color == null ? null : color.toLowerCase();
        }
    }

    /**
     * Alle Ränge von oben nach unten, zuerst die Leitung, zuletzt der Rang für neue Mitglieder.
     *
     * @param known Ränge, von denen der Entwurf ausging. Kam inzwischen einer dazu, würde er sonst unbemerkt gestrichen
     */
    public record Request(@NotNull(message = MISSING) List<@Valid @NotNull(message = MISSING) Draft> ranks, Set<Long> known) {
    }

    private static final String NAME = "Jeder Rang braucht einen Namen mit 2 bis 30 Zeichen.";
    private static final String MISSING = "Die Ränge fehlen.";

    public static final int MAX = 20;
    private static final String COLOR = "#[0-9a-f]{6}";
    /** Womit ein neuer Verbund anfängt. */
    private static final List<Rank> DEFAULTS = List.of(
            new Rank(0, "Leitung", "#e3121b", 0, Kind.LEADER, List.of()),
            new Rank(0, "Co-Leitung", "#f76707", 1, Kind.CUSTOM, List.of(Right.values())),
            new Rank(0, "Ausbildung", "#fab005", 2, Kind.CUSTOM, List.of(Right.SCHOOLS, Right.MAJOR, Right.EVENTS)),
            new Rank(0, "Finanzen", "#40c057", 3, Kind.CUSTOM, List.of(Right.FINANCE, Right.SCHOOLS)),
            new Rank(0, "Moderation", "#cc5de8", 4, Kind.CUSTOM, List.of(Right.NOTICE, Right.MEMBERS, Right.CHAT, Right.BOARD, Right.RADIO)),
            new Rank(0, "Mitglied", "#adb5bd", 5, Kind.MEMBER, List.of()));

    private final JdbcClient db;
    private final Memberships memberships;
    private final ApplicationEventPublisher events;

    AllianceRanks(JdbcClient db, Memberships memberships, ApplicationEventPublisher events) {
        this.db = db;
        this.memberships = memberships;
        this.events = events;
    }

    /** Von der Leitung bis zum Rang für neue Mitglieder. */
    public List<Rank> of(long allianceId) {
        return db.sql("SELECT " + Rank.COLUMNS + " FROM alliance_ranks k WHERE k.alliance_id = :id ORDER BY k.position, k.id")
                .param("id", allianceId).query((rs, i) -> Rank.read(rs)).list();
    }

    Rank find(long allianceId, long rankId) {
        return of(allianceId).stream().filter(r -> r.id() == rankId).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Diesen Rang gibt es in diesem Verbund nicht."));
    }

    Rank of(long allianceId, Kind kind) {
        return of(allianceId).stream().filter(r -> r.kind() == kind).findFirst().orElseThrow();
    }

    /** Rang, den die bisherige Leitung nach der Übergabe bekommt: der nächste unter ihr. */
    Rank second(long allianceId) {
        return of(allianceId).get(1);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    void createDefaults(long allianceId) {
        DEFAULTS.forEach(r -> insert(allianceId, r.name(), r.color(), r.position(), r.kind(), Set.copyOf(r.rights())));
    }

    /** Die Leitung legt alle Ränge auf einmal fest. */
    @Transactional
    public void save(long userId, Request request) {
        long allianceId = memberships.require(userId).allianceId();
        memberships.lockAlliance(allianceId);
        Memberships.Membership me = memberships.require(userId);
        if (me.allianceId() != allianceId || !me.rank().leads()) {
            throw ApiException.forbidden("Nur die Leitung kann die Ränge ändern.");
        }
        store(allianceId, request);
    }

    /**
     * Der Verbund muss mit {@link Memberships#lockAlliance} gesperrt sein. Wer einen gestrichenen Rang hatte, bekommt den für neue Mitglieder.
     */
    void store(long allianceId, Request request) {
        List<Draft> drafts = request.ranks;
        Map<Long, Rank> current = of(allianceId).stream().collect(Collectors.toMap(Rank::id, Function.identity()));
        Rank leader = of(allianceId, Kind.LEADER);
        Rank member = of(allianceId, Kind.MEMBER);
        if (drafts.size() > MAX) {
            throw ApiException.badRequest("Ein Verbund kann höchstens " + MAX + " Ränge haben.");
        }
        if (drafts.size() < 2 || !Long.valueOf(leader.id()).equals(drafts.get(0).id) || !Long.valueOf(member.id()).equals(drafts.get(drafts.size() - 1).id)) {
            throw ApiException.badRequest("Oben steht immer die Leitung und unten der Rang für neue Mitglieder.");
        }
        if (request.known != null && !request.known.equals(current.keySet())) {
            throw outdated();
        }
        Set<Long> kept = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (Draft d : drafts) {
            if (d.id != null && (!current.containsKey(d.id) || !kept.add(d.id))) {
                throw outdated();
            }
            if (!names.add(d.name.toLowerCase())) {
                throw ApiException.badRequest("Der Rang „" + d.name + "“ kommt doppelt vor.");
            }
            requireColor(d.color);
        }
        for (int i = 0; i < drafts.size(); i++) {
            Draft d = drafts.get(i);
            if (d.id == null) {
                insert(allianceId, d.name, d.color, i, Kind.CUSTOM, d.rights);
            } else {
                db.sql("UPDATE alliance_ranks SET name = :name, color = :color, position = :position, rights = CAST(:rights AS text[]) WHERE id = :id")
                        .param("name", d.name).param("color", d.color).param("position", i)
                        .param("rights", d.id == leader.id() ? "{}" : array(d.rights)).param("id", d.id).update();
            }
        }
        Set<Long> gone = current.keySet().stream().filter(id -> !kept.contains(id)).collect(Collectors.toSet());
        if (!gone.isEmpty()) {
            db.sql("UPDATE alliance_members SET rank_id = :member WHERE alliance_id = :alliance AND rank_id IN (:gone)")
                    .param("member", member.id()).param("alliance", allianceId).param("gone", gone).update();
            db.sql("DELETE FROM alliance_ranks WHERE id IN (:gone)").param("gone", gone).update();
        }
        db.sql("UPDATE alliances SET version = version + 1 WHERE id = :id").param("id", allianceId).update();
        events.publishEvent(new AllianceChanged(allianceId));
    }

    private static ApiException outdated() {
        return ApiException.conflict("Die Ränge haben sich gerade geändert. Öffne die Seite noch einmal.");
    }

    static void requireColor(String color) {
        if (!color.matches(COLOR)) {
            throw ApiException.badRequest("Diese Farbe gibt es nicht.");
        }
    }

    private void insert(long allianceId, String name, String color, int position, Kind kind, Set<Right> rights) {
        db.sql("INSERT INTO alliance_ranks (alliance_id, name, color, position, kind, rights) "
                        + "VALUES (:alliance, :name, :color, :position, :kind, CAST(:rights AS text[]))")
                .param("alliance", allianceId).param("name", name).param("color", color).param("position", position)
                .param("kind", kind.name()).param("rights", array(rights)).update();
    }

    private static String array(Set<Right> rights) {
        return rights.stream().sorted().map(Enum::name).collect(Collectors.joining(",", "{", "}"));
    }
}
