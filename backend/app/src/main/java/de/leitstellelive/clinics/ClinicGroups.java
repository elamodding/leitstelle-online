package de.leitstellelive.clinics;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.ClinicChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import java.sql.Types;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Klinikgruppen: Mehrere Häuser desselben Besitzers treten unter einem Namen auf, leihen sich Krankenwagen und lernen voneinander. */
@Service
public class ClinicGroups {

    /** @param allianceId {@code null} bei den Häusern eines Spielers */
    public record Group(long id, String name, Long allianceId, List<Long> clinics) {
    }

    /** Gruppe in der Verwaltung. @param owner Spieler oder Verbund */
    public record Listed(long id, String name, String owner, boolean alliance, List<String> clinics) {
    }

    /** So viel Prozent mehr Patienten kommen von selbst, so viel Prozent schneller wird behandelt. */
    public record Benefit(int walkIns, int speed) {
    }

    private static final Benefit NONE = new Benefit(0, 0);
    private static final int MIN_CLINICS = 2;

    private final JdbcClient db;
    private final GameSettings settings;
    private final BuildingService buildings;
    private final Memberships memberships;
    private final ApplicationEventPublisher events;

    ClinicGroups(JdbcClient db, GameSettings settings, BuildingService buildings, Memberships memberships, ApplicationEventPublisher events) {
        this.db = db;
        this.settings = settings;
        this.buildings = buildings;
        this.memberships = memberships;
        this.events = events;
    }

    /** Die übrigen Häuser der Gruppe. Wechselt eines den Besitzer, zählt es nicht mehr mit. */
    List<Building> partners(Building clinic) {
        if (!enabled()) {
            return List.of();
        }
        List<Long> ids = db.sql("SELECT o.building_id FROM clinics c JOIN clinics o ON o.group_id = c.group_id AND o.building_id <> c.building_id WHERE c.building_id = :id ORDER BY 1")
                .param("id", clinic.id()).query(Long.class).list();
        return ids.stream().flatMap(id -> buildings.find(id).stream()).filter(b -> sameOwner(b, clinic) && b.beds() > 0).toList();
    }

    Benefit benefit(Building clinic) {
        if (!enabled()) {
            return NONE;
        }
        // Wird oft gebraucht, deshalb nur gezählt und kein Haus geladen.
        int others = db.sql("SELECT count(*) FROM (SELECT 1 FROM clinics c JOIN clinics o ON o.group_id = c.group_id AND o.building_id <> c.building_id "
                        + "JOIN buildings me ON me.id = c.building_id JOIN buildings b ON b.id = o.building_id AND b.alliance_id IS NOT DISTINCT FROM me.alliance_id "
                        + "AND (b.alliance_id IS NOT NULL OR b.user_id = me.user_id) "
                        + "WHERE c.building_id = :id AND NOT EXISTS (SELECT 1 FROM constructions w WHERE w.building_id = b.id AND w.kind = 'BUILDING') LIMIT :max) x")
                .param("id", clinic.id()).param("max", settings.getLong("clinic.groupMax")).query(Integer.class).single();
        return others == 0 ? NONE : new Benefit((int) (others * settings.getLong("clinic.groupWalkIns")), (int) (others * settings.getLong("clinic.groupSpeed")));
    }

    boolean enabled() {
        return settings.getBoolean(ClinicService.FEATURE) && settings.getLong("clinic.groupMax") > 0;
    }

    /** Diese Kliniken darf der Spieler leiten: seine eigenen und mit dem Recht an der Kasse auch die des Verbunds. */
    Set<Long> manageable(long userId, List<Building> found) {
        Long alliance = memberships.of(userId).filter(m -> m.rank().has(Right.FINANCE)).map(Membership::allianceId).orElse(null);
        return found.stream().filter(b -> b.allianceId() == null ? b.userId() == userId : b.allianceId().equals(alliance)).map(Building::id).collect(Collectors.toSet());
    }

    /** Die eigenen Gruppen und die des Verbunds. */
    public List<Group> of(long userId) {
        Long alliance = memberships.of(userId).map(Membership::allianceId).orElse(null);
        return groups("g.user_id = :user AND g.alliance_id IS NULL OR g.alliance_id = :alliance", userId, alliance);
    }

    /** @param groupId {@code null} gründet eine neue Gruppe */
    @Transactional
    public void save(long userId, Long groupId, String name, Collection<Long> chosen) {
        if (!enabled()) {
            throw ApiException.conflict("Klinikgruppen gibt es zurzeit nicht.");
        }
        String title = title(name);
        Set<Long> ids = new HashSet<>(chosen);
        if (ids.size() < MIN_CLINICS) {
            throw ApiException.badRequest("Eine Klinikgruppe braucht mindestens zwei Kliniken.");
        }
        List<Building> clinics = buildings.usableBy(userId).stream().filter(b -> ids.contains(b.id()) && b.beds() > 0).toList();
        if (clinics.size() != ids.size()) {
            throw ApiException.notFound("Eine dieser Kliniken gibt es nicht.");
        }
        if (manageable(userId, clinics).size() != clinics.size()) {
            throw ApiException.forbidden("Dafür fehlt dir im Verbund das Recht.");
        }
        Building first = clinics.get(0);
        if (!clinics.stream().allMatch(b -> sameOwner(b, first))) {
            throw ApiException.badRequest("Deine eigenen Kliniken und die des Verbunds können nicht in dieselbe Gruppe.");
        }
        // Auch die Häuser, deren Gruppe dadurch kleiner wird oder sich auflöst.
        Set<Long> touched = new HashSet<>(db.sql("SELECT o.building_id FROM clinics c JOIN clinics o ON o.group_id = c.group_id WHERE c.building_id IN (:ids)")
                .param("ids", ids).query(Long.class).list());
        touched.addAll(ids);
        long id;
        if (groupId == null) {
            id = db.sql("INSERT INTO clinic_groups (name, user_id, alliance_id) VALUES (:name, :user, :alliance) RETURNING id").param("name", title)
                    .param("user", first.allianceId() == null ? userId : null, Types.BIGINT).param("alliance", first.allianceId(), Types.BIGINT).query(Long.class).single();
        } else {
            Group old = owned(userId, groupId);
            if (!Objects.equals(old.allianceId, first.allianceId())) {
                throw ApiException.badRequest("Deine eigenen Kliniken und die des Verbunds können nicht in dieselbe Gruppe.");
            }
            id = groupId;
            touched.addAll(old.clinics);
            db.sql("UPDATE clinic_groups SET name = :name WHERE id = :id").param("name", title).param("id", id).update();
            db.sql("UPDATE clinics SET group_id = NULL WHERE group_id = :id").param("id", id).update();
        }
        for (long clinic : ids.stream().sorted().toList()) {
            db.sql("INSERT INTO clinics (building_id, group_id) VALUES (:clinic, :id) ON CONFLICT (building_id) DO UPDATE SET group_id = excluded.group_id")
                    .param("clinic", clinic).param("id", id).update();
        }
        tidy();
        changed(touched);
    }

    @Transactional
    public void dissolve(long userId, long groupId) {
        remove(owned(userId, groupId));
    }

    /** Gruppe, die der Spieler ändern darf. */
    private Group owned(long userId, long groupId) {
        Group group = of(userId).stream().filter(g -> g.id == groupId).findFirst().orElseThrow(() -> ApiException.notFound("Diese Klinikgruppe gibt es nicht."));
        if (group.allianceId != null && memberships.of(userId).filter(m -> m.rank().has(Right.FINANCE)).isEmpty()) {
            throw ApiException.forbidden("Dafür fehlt dir im Verbund das Recht.");
        }
        return group;
    }

    public List<Listed> all() {
        return db.sql("SELECT g.id, g.name, coalesce(a.name, u.name) AS owner, g.alliance_id IS NOT NULL AS alliance, "
                        + "array(SELECT b.name FROM clinics c JOIN buildings b ON b.id = c.building_id WHERE c.group_id = g.id ORDER BY b.name) AS clinics "
                        + "FROM clinic_groups g LEFT JOIN users u ON u.id = g.user_id LEFT JOIN alliances a ON a.id = g.alliance_id ORDER BY g.id DESC")
                .query((rs, i) -> new Listed(rs.getLong("id"), rs.getString("name"), rs.getString("owner"), rs.getBoolean("alliance"),
                        List.of((String[]) rs.getArray("clinics").getArray()))).list();
    }

    /** Durch das Team. Liefert den bisherigen Namen. */
    @Transactional
    public String rename(long groupId, String name) {
        Group group = single(groupId);
        db.sql("UPDATE clinic_groups SET name = :name WHERE id = :id").param("name", title(name)).param("id", groupId).update();
        changed(group.clinics);
        return group.name;
    }

    /** Durch das Team. Liefert den Namen. */
    @Transactional
    public String dissolve(long groupId) {
        Group group = single(groupId);
        remove(group);
        return group.name;
    }

    private Group single(long id) {
        return groups("g.id = :user AND :alliance::bigint IS NULL", id, null).stream().findFirst().orElseThrow(() -> ApiException.notFound("Diese Klinikgruppe gibt es nicht."));
    }

    private void remove(Group group) {
        db.sql("DELETE FROM clinic_groups WHERE id = :id").param("id", group.id).update();
        changed(group.clinics);
    }

    /** Eine Gruppe aus weniger als zwei Häusern ist keine mehr. */
    void tidy() {
        db.sql("DELETE FROM clinic_groups g WHERE (SELECT count(*) FROM clinics c WHERE c.group_id = g.id) < :min").param("min", MIN_CLINICS).update();
    }

    /** Ohne Leerzeichen am Rand muss der Name immer noch lang genug sein. */
    private static String title(String name) {
        String title = name.strip();
        if (title.length() < 3 || title.length() > 50) {
            throw ApiException.badRequest("Der Name braucht 3 bis 50 Zeichen.");
        }
        return title;
    }

    private void changed(Collection<Long> ids) {
        ids.stream().flatMap(id -> buildings.find(id).stream()).forEach(b -> events.publishEvent(new ClinicChanged(b.id(), b.userId(), b.allianceId(), false)));
    }

    private static boolean sameOwner(Building a, Building b) {
        return a.allianceId() == null ? b.allianceId() == null && Objects.equals(a.userId(), b.userId()) : a.allianceId().equals(b.allianceId());
    }

    /** @param where nie eine Eingabe */
    private List<Group> groups(String where, long user, Long alliance) {
        return db.sql("SELECT g.id, g.name, g.alliance_id, array(SELECT c.building_id FROM clinics c WHERE c.group_id = g.id ORDER BY 1) AS clinics FROM clinic_groups g WHERE "
                        + where + " ORDER BY g.name, g.id").param("user", user).param("alliance", alliance, Types.BIGINT)
                .query((rs, i) -> new Group(rs.getLong("id"), rs.getString("name"), Sql.nullableLong(rs, "alliance_id"), List.of((Long[]) rs.getArray("clinics").getArray()))).list();
    }
}
