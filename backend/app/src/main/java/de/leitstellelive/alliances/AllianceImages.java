package de.leitstellelive.alliances;

import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.content.Images;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.moderation.ModerationNews;
import de.leitstellelive.users.InboxService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Logo und Banner der Verbünde. Sie gehören dem Verbund, nicht dem Spieler, der sie hochgeladen hat. */
@Component
public class AllianceImages {

    public enum Kind {
        LOGO(256, 256, 1.6), BANNER(1200, 400, 6);

        private final int width;
        private final int height;
        /** So viel länger darf eine Seite sein. */
        private final double aspect;

        Kind(int width, int height, double aspect) {
            this.width = width;
            this.height = height;
            this.aspect = aspect;
        }
    }

    /** Bild für die Moderation. */
    public record Entry(UUID id, Kind kind, long allianceId, String alliance, Long userId, String user, Instant createdAt) {
    }

    private static final int PAGE = 60;

    public record File(String mediaType, byte[] data) {
    }

    private static final int MAX_UPLOAD_MB = 4;

    private final JdbcClient db;
    private final Memberships memberships;
    private final ModerationNews news;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    AllianceImages(JdbcClient db, Memberships memberships, ModerationNews news, InboxService inbox, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.memberships = memberships;
        this.news = news;
        this.inbox = inbox;
        this.events = events;
        this.tx = tx;
    }

    public Optional<File> file(UUID id) {
        return db.sql("SELECT media_type, data FROM alliance_images WHERE id = :id").param("id", id)
                .query((rs, i) -> new File(rs.getString(1), rs.getBytes(2))).optional();
    }

    /** Das Team sieht jedes neue Bild in seinen Hinweisen, denn alle Spieler können es sehen. */
    public void upload(long userId, Kind kind, byte[] upload) {
        memberships.require(userId, Right.PROFILE);
        if (db.sql("SELECT EXISTS (SELECT 1 FROM user_graphics WHERE user_id = :user AND blocked)").param("user", userId).query(Boolean.class).single()) {
            throw ApiException.forbidden("Das Team hat das Gestalten für dein Konto gesperrt.");
        }
        Images.Encoded image = encode(kind, upload);
        tx.executeWithoutResult(status -> {
            long allianceId = memberships.holdWith(userId, Right.PROFILE).allianceId();
            store(allianceId, kind, userId, image);
            news.add(ModerationNews.Kind.ALLIANCE_IMAGE, userId, db.sql("SELECT name FROM alliances WHERE id = :id").param("id", allianceId)
                    .query(String.class).single());
        });
    }

    /** @param log schreibt das Audit-Log in derselben Transaktion */
    public void uploadByTeam(long allianceId, Kind kind, long userId, byte[] upload, Runnable log) {
        Images.Encoded image = encode(kind, upload);
        tx.executeWithoutResult(status -> {
            memberships.lockAlliance(allianceId);
            store(allianceId, kind, userId, image);
            log.run();
        });
    }

    public void remove(long userId, Kind kind) {
        tx.executeWithoutResult(status -> delete(memberships.holdWith(userId, Right.PROFILE).allianceId(), kind));
    }

    public void removeByTeam(long allianceId, Kind kind) {
        tx.executeWithoutResult(status -> {
            memberships.lockAlliance(allianceId);
            delete(allianceId, kind);
        });
    }

    /** Bilder aller Verbünde, die neuesten zuerst. */
    public List<Entry> newest(String query, int page) {
        return db.sql(SELECT + "WHERE strpos(lower(a.name), :q) > 0 OR strpos(lower(a.tag), :q) > 0 ORDER BY i.created_at DESC, i.id LIMIT :size OFFSET :offset")
                .param("q", query.strip().toLowerCase()).param("size", PAGE).param("offset", (long) page * PAGE).query(AllianceImages::entry).list();
    }

    /** Wer das Bild hochgeladen hat, leer ohne Konto. */
    public Optional<Long> uploader(UUID id) {
        return Optional.ofNullable(db.sql(SELECT + "WHERE i.id = :id").param("id", id).query(AllianceImages::entry).optional()
                .orElseThrow(AllianceImages::gone).userId);
    }

    private static ApiException gone() {
        return ApiException.notFound("Dieses Bild gibt es nicht mehr.");
    }

    /** Löscht genau dieses Bild, ein inzwischen ersetztes gibt es nicht mehr. Wer es hochgeladen hat, erfährt den Grund. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry judge(UUID id, String reason) {
        db.sql("SELECT alliance_id FROM alliance_images WHERE id = :id").param("id", id).query(Long.class).optional().ifPresent(memberships::lockAlliance);
        Entry image = db.sql(SELECT + "WHERE i.id = :id FOR UPDATE OF i").param("id", id).query(AllianceImages::entry).optional()
                .orElseThrow(AllianceImages::gone);
        delete(image.allianceId, image.kind);
        if (image.userId != null) {
            inbox.send(image.userId, "Verbundsbild gelöscht", "Das Team hat " + (image.kind == Kind.LOGO ? "das Logo" : "das Banner")
                    + " von " + image.alliance + " gelöscht. Begründung: " + reason);
        }
        return image;
    }

    private static final String SELECT = "SELECT i.id, i.kind, i.alliance_id, i.user_id, i.created_at, a.name AS alliance, u.name AS uploader "
            + "FROM alliance_images i JOIN alliances a ON a.id = i.alliance_id LEFT JOIN users u ON u.id = i.user_id ";

    private static Entry entry(ResultSet rs, int row) throws SQLException {
        return new Entry(rs.getObject("id", UUID.class), Kind.valueOf(rs.getString("kind")), rs.getLong("alliance_id"), rs.getString("alliance"),
                Sql.nullableLong(rs, "user_id"), rs.getString("uploader"), Sql.instant(rs, "created_at"));
    }

    /** Rechnen gehört vor die Transaktion, es dauert länger als alles andere. */
    private static Images.Encoded encode(Kind kind, byte[] upload) {
        Images.Encoded image = Images.encode(upload, MAX_UPLOAD_MB, kind.width, kind.height);
        if (kind == Kind.LOGO && Math.max(image.width(), image.height()) > kind.aspect * Math.min(image.width(), image.height())) {
            throw ApiException.badRequest("Das Logo sollte etwa quadratisch sein.");
        }
        if (kind == Kind.BANNER && (image.width() < 1.5 * image.height() || image.width() > kind.aspect * image.height())) {
            throw ApiException.badRequest("Das Banner muss im Querformat sein, etwa dreimal so breit wie hoch.");
        }
        return image;
    }

    /** Eine neue Nummer je Bild, die Browser behalten das alte sonst. */
    private void store(long allianceId, Kind kind, long userId, Images.Encoded image) {
        db.sql("INSERT INTO alliance_images (alliance_id, kind, media_type, data, user_id) VALUES (:alliance, :kind, :type, :data, :user) "
                        + "ON CONFLICT (alliance_id, kind) DO UPDATE SET id = gen_random_uuid(), media_type = excluded.media_type, "
                        + "data = excluded.data, user_id = excluded.user_id, created_at = now()")
                .param("alliance", allianceId).param("kind", kind.name()).param("type", image.mediaType()).param("data", image.data())
                .param("user", userId).update();
        changed(allianceId);
    }

    private void delete(long allianceId, Kind kind) {
        db.sql("DELETE FROM alliance_images WHERE alliance_id = :id AND kind = :kind").param("id", allianceId).param("kind", kind.name()).update();
        changed(allianceId);
    }

    private void changed(long allianceId) {
        db.sql("UPDATE alliances SET version = version + 1 WHERE id = :id").param("id", allianceId).update();
        events.publishEvent(new AllianceChanged(allianceId));
    }
}
