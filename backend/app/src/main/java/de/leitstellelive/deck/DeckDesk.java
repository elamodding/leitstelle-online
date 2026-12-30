package de.leitstellelive.deck;

import de.leitstellelive.aao.AaoService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.DeckCommand;
import de.leitstellelive.users.InboxService;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Was auf den Tasten steht und was sie auslösen. Zahlen kommen aus der Datenbank. Drückt jemand eine Taste, führt das offene Spiel im Browser
 * sie aus, genau wie ein Klick dort. So gelten dieselben Regeln, Töne und Meldungen, und das Stream Deck kann nichts, was der Spieler nicht auch kann.
 */
@Service
class DeckDesk {

    /** Was das Spiel im Browser gerade zeigt. {@code lacking}: Einsätze, denen noch etwas fehlt. */
    record View(Long mission, String keyword, int selected, int missing, int open, int lacking, boolean muted, int volume) {
    }

    record Key(long id, String callsign, String type, String org, int status) {
    }

    /**
     * @param browser Ist das Spiel in einem Browser offen? Ohne geht keine Taste.
     * @param fms     Zahl der eigenen Fahrzeuge je Organisation und Status
     */
    record State(String player, long credits, boolean browser, View view, int calls, boolean crewCall, int requests, long mail,
                 Map<String, Map<Integer, Integer>> fms, List<Key> vehicles) {
    }

    record PresetChoice(long id, String name, String color, String folder, Integer hotkey) {
    }

    record VehicleChoice(long id, String callsign, String type, String org, String station) {
    }

    record Options(List<PresetChoice> presets, List<VehicleChoice> vehicles) {
    }

    private record Tab(View view, Instant at, Instant activeAt) {
    }

    /** Browser bremsen verdeckte Fenster auf eine Meldung je Minute. */
    private static final Duration SILENT = Duration.ofSeconds(150);
    private static final int MAX_TABS = 10;

    private final JdbcClient db;
    private final Catalog catalog;
    private final AaoService aao;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;
    /** Je Spieler seine offenen Fenster. */
    private final Map<Long, Map<String, Tab>> tabs = new ConcurrentHashMap<>();

    DeckDesk(JdbcClient db, Catalog catalog, AaoService aao, InboxService inbox, ApplicationEventPublisher events) {
        this.db = db;
        this.catalog = catalog;
        this.aao = aao;
        this.inbox = inbox;
        this.events = events;
    }

    /** @param idle so lange ist das Fenster schon unbenutzt. Mit mehreren offenen führt nur das zuletzt benutzte die Tasten aus. */
    void show(long userId, String tab, Duration idle, View view) {
        Instant now = Instant.now();
        tabs.compute(userId, (id, open) -> {
            Map<String, Tab> next = open == null ? new ConcurrentHashMap<>() : open;
            next.put(tab, new Tab(view, now, now.minus(idle)));
            while (next.size() > MAX_TABS) {
                next.entrySet().stream().min(Comparator.comparing(e -> e.getValue().at)).ifPresent(e -> next.remove(e.getKey()));
            }
            return next;
        });
    }

    void close(long userId, String tab) {
        tabs.computeIfPresent(userId, (id, open) -> {
            open.remove(tab);
            return open.isEmpty() ? null : open;
        });
    }

    private Optional<Map.Entry<String, Tab>> current(long userId) {
        Instant oldest = Instant.now().minus(SILENT);
        return tabs.getOrDefault(userId, Map.of()).entrySet().stream().filter(e -> e.getValue().at.isAfter(oldest))
                .max(Comparator.comparing(e -> e.getValue().activeAt));
    }

    @Scheduled(fixedDelay = 60_000)
    void forget() {
        Instant oldest = Instant.now().minus(SILENT);
        List.copyOf(tabs.keySet()).forEach(user -> tabs.computeIfPresent(user, (id, open) -> {
            open.values().removeIf(t -> t.at.isBefore(oldest));
            return open.isEmpty() ? null : open;
        }));
    }

    /** Wer eine Lagemeldung ankündigt, zeigt wie im Spiel Status 5. */
    private static final String STATUS = "CASE WHEN v.status = 4 AND EXISTS (SELECT 1 FROM radio_messages r WHERE r.user_id = v.user_id AND r.vehicle_id = v.id "
            + "AND r.status = 5 AND NOT r.handled AND r.request IS NOT NULL) THEN 5 ELSE v.status END";

    State state(long userId, Collection<Long> wanted) {
        View view = current(userId).map(e -> e.getValue().view).orElse(null);
        Map<String, Map<Integer, Integer>> fms = new TreeMap<>();
        db.sql("SELECT v.type_id, " + STATUS + ", count(*) FROM vehicles v WHERE v.user_id = :user GROUP BY 1, 2").param("user", userId)
                .query((rs, i) -> fms.computeIfAbsent(catalog.vehicleType(rs.getLong(1)).org(), o -> new TreeMap<>()).merge(rs.getInt(2), rs.getInt(3), Integer::sum)).list();
        // Vorher holen: Innerhalb der Abfrage bräuchte jede eine zweite Verbindung zur Datenbank.
        long mail = inbox.unread(userId);
        List<Key> vehicles = keys(userId, wanted);
        return db.sql("SELECT coalesce(u.session_name, u.name), u.credits, "
                        + "(SELECT count(*) FROM missions m WHERE m.user_id = u.id AND m.state = 'OPEN' AND m.call_state = 'RINGING' AND (m.call_json ->> 'answered')::boolean IS FALSE), "
                        + "EXISTS (SELECT 1 FROM crew_calls c WHERE c.user_id = u.id AND c.state = 'RINGING' AND c.expires_at > now()), "
                        + "(SELECT count(*) FROM radio_messages r JOIN vehicles v ON v.id = r.vehicle_id WHERE r.user_id = u.id AND r.status = 5 AND NOT r.handled "
                        + "AND (r.request IS NOT NULL OR v.status <> 6)) FROM users u WHERE u.id = :user").param("user", userId)
                .query((rs, i) -> new State(rs.getString(1), rs.getLong(2), view != null, view, rs.getInt(3), rs.getBoolean(4), rs.getInt(5), mail, fms, vehicles)).single();
    }

    private List<Key> keys(long userId, Collection<Long> wanted) {
        if (wanted.isEmpty()) {
            return List.of();
        }
        return db.sql("SELECT v.id, v.callsign, v.type_id, " + STATUS + " FROM vehicles v WHERE v.user_id = :user AND v.id IN (:ids)")
                .param("user", userId).param("ids", wanted).query((rs, i) -> {
                    var type = catalog.vehicleType(rs.getLong(3));
                    return new Key(rs.getLong(1), rs.getString(2), type.shortName(), type.org(), rs.getInt(4));
                }).list();
    }

    Options options(long userId) {
        return new Options(aao.ofUser(userId).stream().map(p -> new PresetChoice(p.id(), p.name(), p.color(), p.folder(), p.hotkey())).toList(),
                db.sql("SELECT v.id, v.callsign, v.type_id, b.name FROM vehicles v JOIN buildings b ON b.id = v.building_id WHERE v.user_id = :user ORDER BY b.name, v.callsign, v.id")
                        .param("user", userId).query((rs, i) -> {
                            var type = catalog.vehicleType(rs.getLong(3));
                            return new VehicleChoice(rs.getLong(1), rs.getString(2), type.shortName(), type.org(), rs.getString(4));
                        }).list());
    }

    /** Reicht den Tastendruck an das Fenster weiter, das der Spieler zuletzt benutzt hat. */
    void press(long userId, String action, String value) {
        String tab = current(userId).map(Map.Entry::getKey)
                .orElseThrow(() -> ApiException.conflict("Öffne Leitstelle-Live im Browser, dann gehen die Tasten."));
        events.publishEvent(new DeckCommand(userId, tab, action, value));
    }
}
