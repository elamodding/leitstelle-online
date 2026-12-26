package de.leitstellelive.aao;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AaoChanged;
import de.leitstellelive.core.Json;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Alarm- und Ausrückeordnung: Vorlagen wie „B2 = 2 Löschfahrzeuge, 1 Drehleiter“. Welche Fahrzeuge das sind,
 * wählt das Einsatzfenster anhand der Fahrzeiten aus. Alarmiert wird über den normalen Weg mit allen Prüfungen.
 */
@Service
public class AaoService {

    /** @param kind {@code role} für eine Fahrzeugfunktion, {@code type} für genau einen Fahrzeugtyp */
    public record Kind(String kind, String key) {
    }

    /**
     * @param or gleichwertige Fahrzeuge, auch eines davon erfüllt den Eintrag. {@code null}, wenn es keine gibt
     * @param buildingId nur Fahrzeuge dieser Wache, {@code null} für alle
     */
    public record Item(String kind, String key, int count, List<Kind> or, Long buildingId) {
        List<Kind> kinds() {
            return Stream.concat(Stream.of(new Kind(kind, key)), or == null ? Stream.empty() : or.stream()).toList();
        }
    }

    /**
     * @param folder Gruppe im Einsatzfenster, leer für keine
     * @param words Teile des Stichworts, zu denen die Vorlage passt
     * @param orgs Organisationen, zu denen die Vorlage passt
     * @param fillUp zieht ab, was schon ausgewählt, unterwegs oder vor Ort ist
     * @param direct alarmiert sofort, wenn alle Fahrzeuge frei sind
     */
    public record Preset(long id, String name, Integer hotkey, String color, List<Item> items, String folder, List<String> words, List<String> orgs,
                         boolean fillUp, boolean direct) {
    }

    static final int MAX_PRESETS = 50;
    private static final TypeReference<List<Item>> ITEMS = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Catalog catalog;
    private final Json json;
    private final ApplicationEventPublisher events;

    AaoService(JdbcClient db, Catalog catalog, Json json, ApplicationEventPublisher events) {
        this.db = db;
        this.catalog = catalog;
        this.json = json;
        this.events = events;
    }

    public List<Preset> ofUser(long userId) {
        return db.sql("SELECT id, name, hotkey, color, requirements_json, folder, words, orgs, fill_up, direct FROM aao_presets "
                        + "WHERE user_id = :user ORDER BY sort, id")
                .param("user", userId).query((rs, i) -> new Preset(rs.getLong(1), rs.getString(2),
                        rs.getObject(3, Integer.class), rs.getString(4), json.read(rs.getString(5), ITEMS), rs.getString(6),
                        List.of((String[]) rs.getArray(7).getArray()), List.of((String[]) rs.getArray(8).getArray()), rs.getBoolean(9),
                        rs.getBoolean(10))).list();
    }

    /** @param draft Nummer 0 legt eine neue Vorlage an */
    @Transactional
    public List<Preset> save(long userId, Preset draft) {
        lock(userId);
        Long id = draft.id() == 0 ? null : draft.id();
        Integer hotkey = draft.hotkey();
        List<Item> items = draft.items();
        items.forEach(this::requireKnown);
        if (items.stream().map(i -> Set.copyOf(i.kinds()) + "@" + i.buildingId()).distinct().count() != items.size()) {
            throw ApiException.badRequest("Jede Fahrzeugart darf je Wache nur einmal vorkommen.");
        }
        List<Long> stations = items.stream().map(Item::buildingId).filter(Objects::nonNull).distinct().toList();
        if (!stations.isEmpty() && db.sql("SELECT count(*) FROM buildings WHERE user_id = :user AND id IN (:ids)").param("user", userId)
                .param("ids", stations).query(Integer.class).single() != stations.size()) {
            throw ApiException.badRequest("Eine der Wachen gibt es nicht mehr. Bitte wähle eine andere.");
        }
        List<Preset> existing = ofUser(userId);
        existing.stream().filter(p -> hotkey != null && hotkey.equals(p.hotkey()) && !Long.valueOf(p.id()).equals(id))
                .findFirst().ifPresent(p -> {
                    throw ApiException.conflict("Die Taste " + hotkey + " gehört schon zu „" + p.name() + "“.");
                });
        if (id == null) {
            if (existing.size() >= MAX_PRESETS) {
                throw ApiException.conflict("Mehr als " + MAX_PRESETS + " Vorlagen sind nicht möglich.");
            }
            fill(db.sql("INSERT INTO aao_presets (user_id, name, hotkey, color, requirements_json, folder, words, orgs, fill_up, direct, sort) "
                    + "VALUES (:user, :name, :hotkey, :color, :items::jsonb, :folder, :words, :orgs, :fillUp, :direct, "
                    + "(SELECT coalesce(max(sort), 0) + 1 FROM aao_presets WHERE user_id = :user))"), userId, draft).update();
        } else if (fill(db.sql("UPDATE aao_presets SET name = :name, hotkey = :hotkey, color = :color, requirements_json = :items::jsonb, "
                + "folder = :folder, words = :words, orgs = :orgs, fill_up = :fillUp, direct = :direct WHERE id = :id AND user_id = :user"),
                userId, draft).param("id", id).update() == 0) {
            throw ApiException.notFound("Diese Vorlage gibt es nicht mehr.");
        }
        return changed(userId);
    }

    private JdbcClient.StatementSpec fill(JdbcClient.StatementSpec sql, long userId, Preset draft) {
        return sql.param("user", userId).param("name", draft.name().trim()).param("hotkey", draft.hotkey()).param("color", draft.color())
                .param("items", json.write(draft.items())).param("folder", draft.folder().trim())
                .param("words", draft.words().stream().map(String::trim).distinct().toArray(String[]::new))
                .param("orgs", draft.orgs().stream().distinct().toArray(String[]::new)).param("fillUp", draft.fillUp()).param("direct", draft.direct());
    }

    @Transactional
    public List<Preset> delete(long userId, long id) {
        lock(userId);
        if (db.sql("DELETE FROM aao_presets WHERE id = :id AND user_id = :user").param("id", id)
                .param("user", userId).update() == 0) {
            throw ApiException.notFound("Diese Vorlage gibt es nicht mehr.");
        }
        return changed(userId);
    }

    /** @param ids alle Vorlagen des Spielers in der neuen Reihenfolge */
    @Transactional
    public List<Preset> reorder(long userId, List<Long> ids) {
        lock(userId);
        Set<Long> known = ofUser(userId).stream().map(Preset::id).collect(Collectors.toSet());
        if (ids.size() != known.size() || !known.equals(Set.copyOf(ids))) {
            throw ApiException.conflict("Die Vorlagen haben sich inzwischen geändert.");
        }
        for (int i = 0; i < ids.size(); i++) {
            db.sql("UPDATE aao_presets SET sort = :sort WHERE id = :id").param("sort", i + 1).param("id", ids.get(i))
                    .update();
        }
        return changed(userId);
    }

    private List<Preset> changed(long userId) {
        events.publishEvent(new AaoChanged(userId));
        return ofUser(userId);
    }

    /** Gleichzeitige Änderungen eines Spielers laufen nacheinander, damit Höchstzahl und Tasten stimmen. */
    private void lock(long userId) {
        db.sql("SELECT pg_advisory_xact_lock(hashtext('aao'), :user::int)").param("user", userId)
                .query((rs, i) -> 0).single();
    }

    private void requireKnown(Item item) {
        List<Kind> kinds = item.kinds();
        if (!kinds.stream().allMatch(this::known)) {
            throw ApiException.badRequest("Unbekannte Fahrzeugart.");
        }
        if (Set.copyOf(kinds).size() != kinds.size()) {
            throw ApiException.badRequest("Eine Alternative darf nicht doppelt vorkommen.");
        }
    }

    private boolean known(Kind kind) {
        return switch (kind.kind()) {
            case "role" -> catalog.roles().stream().anyMatch(r -> r.key().equals(kind.key()));
            case "type" -> catalog.vehicleTypes().stream().anyMatch(t -> t.key().equals(kind.key()));
            default -> false;
        };
    }
}
