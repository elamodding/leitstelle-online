package de.leitstellelive.aao;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AaoChanged;
import de.leitstellelive.core.Json;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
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
    public record Item(String kind, String key, int count) {
    }

    public record Preset(long id, String name, Integer hotkey, String color, List<Item> items) {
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
        return db.sql("SELECT id, name, hotkey, color, requirements_json FROM aao_presets WHERE user_id = :user "
                        + "ORDER BY sort, id")
                .param("user", userId).query((rs, i) -> new Preset(rs.getLong(1), rs.getString(2),
                        rs.getObject(3, Integer.class), rs.getString(4), json.read(rs.getString(5), ITEMS))).list();
    }

    /** @param id {@code null} legt eine neue Vorlage an */
    @Transactional
    public List<Preset> save(long userId, Long id, String name, Integer hotkey, String color, List<Item> items) {
        lock(userId);
        items.forEach(this::requireKnown);
        if (items.stream().map(i -> i.kind() + ":" + i.key()).distinct().count() != items.size()) {
            throw ApiException.badRequest("Jede Fahrzeugart darf nur einmal vorkommen.");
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
            db.sql("INSERT INTO aao_presets (user_id, name, hotkey, color, requirements_json, sort) VALUES (:user, "
                            + ":name, :hotkey, :color, :items::jsonb, (SELECT coalesce(max(sort), 0) + 1 "
                            + "FROM aao_presets WHERE user_id = :user))")
                    .param("user", userId).param("name", name.trim()).param("hotkey", hotkey).param("color", color)
                    .param("items", json.write(items)).update();
        } else if (db.sql("UPDATE aao_presets SET name = :name, hotkey = :hotkey, color = :color, "
                        + "requirements_json = :items::jsonb WHERE id = :id AND user_id = :user")
                .param("user", userId).param("name", name.trim()).param("hotkey", hotkey).param("color", color)
                .param("items", json.write(items)).param("id", id).update() == 0) {
            throw ApiException.notFound("Diese Vorlage gibt es nicht mehr.");
        }
        return changed(userId);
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
        boolean known = switch (item.kind()) {
            case "role" -> catalog.roles().stream().anyMatch(r -> r.key().equals(item.key()));
            case "type" -> catalog.vehicleTypes().stream().anyMatch(t -> t.key().equals(item.key()));
            default -> false;
        };
        if (!known) {
            throw ApiException.badRequest("Unbekannte Fahrzeugart.");
        }
    }
}
