package de.leitstellelive.economy;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.OwnListChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.users.InboxService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Die Bank des Spiels verleiht Credits gegen Zinsen und bucht jeden Tag eine Rate ab. Spieler verleihen einander kein Geld. Solange ein Kredit
 * läuft, sind Spenden und der Handel mit Mitgliedern gesperrt, sonst ließe sich das Geld eines Zweitkontos weiterreichen.
 */
@Service
public class BankService {

    /**
     * @param interest  Zinsen für die ganze Laufzeit
     * @param rate      Rate je Tag
     * @param remaining Restschuld samt Zinsen und Gebühren
     * @param arrears   davon schon fällig, aber nicht gedeckt
     * @param payoff    so viel kostet es, sofort alles zurückzuzahlen
     */
    public record Credit(long id, long amount, long interest, int days, long rate, long remaining, long arrears, long fees, Instant takenAt,
                         Instant nextAt, long payoff) {
    }

    /** @param percent Zinsen in Prozent für die ganze Laufzeit */
    public record Term(int days, double percent) {
    }

    /** @param reason warum es gerade keinen Kredit gibt, sonst {@code null} */
    public record Overview(Credit credit, long max, String reason, List<Term> terms, double lateFee, long paidBack) {
    }

    private static final Logger log = LoggerFactory.getLogger(BankService.class);
    private static final long MIN = 1000;
    /** Alle Gebühren zusammen höchstens so viel Prozent des Kredits. */
    private static final int MAX_FEES = 10;

    private final JdbcClient db;
    private final GameSettings settings;
    private final EconomyService economy;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactions;

    BankService(JdbcClient db, GameSettings settings, EconomyService economy, InboxService inbox, ApplicationEventPublisher events,
                TransactionTemplate transactions) {
        this.db = db;
        this.settings = settings;
        this.economy = economy;
        this.inbox = inbox;
        this.events = events;
        this.transactions = transactions;
    }

    public Overview of(long userId) {
        Optional<Credit> credit = open(userId, false);
        return new Overview(credit.orElse(null), max(userId), credit.isPresent() ? null : problem(userId), terms(), settings.getDouble("bank.lateFee"),
                db.sql("SELECT count(*) FROM bank_credits WHERE user_id = :user AND paid_at IS NOT NULL").param("user", userId).query(Long.class).single());
    }

    /** Hält den Kontostand fest, damit nicht gleichzeitig ein Kredit beginnt. Aufruf vor allem, was Geld an andere weitergibt. */
    public void requireNoCredit(long userId) {
        db.sql("SELECT id FROM users WHERE id = :user FOR UPDATE").param("user", userId).query(Long.class).single();
        if (open(userId, false).isPresent()) {
            throw ApiException.conflict("Solange du einen Kredit abzahlst, geht das nicht. Zahle ihn zuerst unter „Übersicht“ → „Bank“ zurück.");
        }
    }

    @Transactional
    public void take(long userId, long amount, int days) {
        db.sql("SELECT id FROM users WHERE id = :user FOR UPDATE").param("user", userId).query(Long.class).single();
        if (open(userId, false).isPresent()) {
            throw ApiException.conflict("Du zahlst schon einen Kredit ab. Danach gibt es den nächsten.");
        }
        String problem = problem(userId);
        if (problem != null) {
            throw ApiException.conflict(problem);
        }
        Term term = terms().stream().filter(t -> t.days == days).findFirst().orElseThrow(() -> ApiException.badRequest("Diese Laufzeit gibt es nicht."));
        if (amount < MIN || amount > max(userId)) {
            throw ApiException.badRequest("Die Bank verleiht dir zwischen %,d und %,d Credits.".formatted(MIN, max(userId)));
        }
        long interest = Math.round(amount * term.percent / 100);
        Instant now = Sql.now();
        long id = db.sql("INSERT INTO bank_credits (user_id, amount, interest, days, rate, remaining, taken_at, next_at) "
                        + "VALUES (:user, :amount, :interest, :days, :rate, :total, :now, :next) RETURNING id")
                .param("user", userId).param("amount", amount).param("interest", interest).param("days", days)
                .param("rate", (amount + interest + days - 1) / days).param("total", amount + interest).param("now", Sql.ts(now))
                .param("next", Sql.ts(now.plus(Duration.ofDays(1)))).query(Long.class).single();
        economy.book(userId, amount, "Kredit der Bank", "credit", id);
        events.publishEvent(new OwnListChanged(userId, "bank"));
    }

    /** Zahlt den ganzen Rest auf einmal. Zinsen für die nicht genutzten Tage entfallen. */
    @Transactional
    public void payOff(long userId, long expected) {
        db.sql("SELECT id FROM users WHERE id = :user FOR UPDATE").param("user", userId).query(Long.class).single();
        if (suspended(userId)) {
            // Was in der Übungsstadt gebucht wird, ist danach ungeschehen. Der Kredit wäre sonst geschenkt.
            throw ApiException.conflict("Gerade spielst du nicht mit deinem eigenen Geld. Zahle den Kredit danach zurück.");
        }
        Credit credit = open(userId, true).orElseThrow(() -> ApiException.conflict("Du hast gerade keinen Kredit."));
        if (credit.payoff != expected) {
            throw ApiException.conflict("Der Betrag hat sich geändert. Bitte sieh ihn dir noch einmal an.");
        }
        economy.book(userId, -credit.payoff, "Kredit zurückgezahlt", "credit", credit.id);
        close(credit.id);
        events.publishEvent(new OwnListChanged(userId, "bank"));
    }

    /** Bucht fällige Raten ab. Fehlt Geld, wartet der Rest bis zum nächsten Tag und kostet eine kleine Gebühr. */
    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    public void collect() {
        db.sql("SELECT c.user_id FROM bank_credits c JOIN users u ON u.id = c.user_id WHERE c.paid_at IS NULL AND c.next_at <= now() AND NOT u.social "
                + "AND u.practice_json IS NULL ORDER BY c.next_at LIMIT 500").query(Long.class).list().forEach(user -> {
            try {
                transactions.executeWithoutResult(t -> installment(user));
            } catch (RuntimeException e) {
                log.warn("Rate von Spieler {} nicht abgebucht", user, e);
            }
        });
    }

    private void installment(long userId) {
        long funds = db.sql("SELECT " + EconomyService.FUNDS + " FROM users WHERE id = :user FOR UPDATE").param("user", userId).query(Long.class).single();
        Credit credit = open(userId, true).orElse(null);
        if (credit == null || credit.nextAt.isAfter(Sql.now()) || suspended(userId)) {
            return;
        }
        long due = Math.min(credit.remaining, credit.rate + credit.arrears);
        long paid = Math.min(due, Math.max(0, funds));
        long open = due - paid;
        long fee = Math.min(Math.round(open * settings.getDouble("bank.lateFee") / 100), Math.max(0, credit.amount * MAX_FEES / 100 - credit.fees));
        if (paid > 0) {
            economy.book(userId, -paid, "Kreditrate", "credit", credit.id);
        }
        long left = credit.remaining - paid + fee;
        if (left == 0) {
            close(credit.id);
            inbox.send(userId, "Kredit abbezahlt", "Dein Kredit über %,d Credits ist vollständig zurückgezahlt. Du kannst jederzeit einen neuen aufnehmen.".formatted(credit.amount));
        } else {
            // Nach einem Stillstand des Servers kommt je Lauf eine Rate dran, bis alle Tage aufgeholt sind.
            db.sql("UPDATE bank_credits SET remaining = :left, arrears = :arrears, fees = fees + :fee, next_at = next_at + interval '1 day' WHERE id = :id")
                    .param("left", left).param("arrears", open == 0 ? 0 : open + fee).param("fee", fee).param("id", credit.id).update();
            if (open > 0 && credit.arrears == 0) {
                inbox.send(userId, "Kreditrate nicht gedeckt", "Für die Rate deines Kredits fehlten %,d Credits. Der Rest wird morgen mit abgebucht%s. "
                        .formatted(open, fee > 0 ? ", dazu kommen %,d Credits Gebühr".formatted(fee) : "") + "Fahrzeuge und Gebäude nimmt dir die Bank nie weg.");
            }
        }
        events.publishEvent(new OwnListChanged(userId, "bank"));
    }

    /** Übungsstadt oder Social-Media-Account: Das Geld dort ist nicht echt. */
    private boolean suspended(long userId) {
        return db.sql("SELECT social OR practice_json IS NOT NULL FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single();
    }

    private void close(long id) {
        db.sql("UPDATE bank_credits SET remaining = 0, arrears = 0, paid_at = now() WHERE id = :id").param("id", id).update();
    }

    private Optional<Credit> open(long userId, boolean lock) {
        return db.sql("SELECT * FROM bank_credits WHERE user_id = :user AND paid_at IS NULL" + (lock ? " FOR UPDATE" : "")).param("user", userId)
                .query((rs, i) -> read(rs)).optional();
    }

    private static Credit read(ResultSet rs) throws SQLException {
        long interest = rs.getLong("interest");
        long remaining = rs.getLong("remaining");
        int days = rs.getInt("days");
        Instant taken = Sql.instant(rs, "taken_at");
        Instant next = Sql.instant(rs, "next_at");
        // Angefangene Tage zählen ganz. So ändert sich der Betrag nur mit einer Rate, nicht jede Minute.
        long used = Math.min(days, Math.max(1, Duration.between(taken, next).toDays()));
        return new Credit(rs.getLong("id"), rs.getLong("amount"), interest, days, rs.getLong("rate"), remaining, rs.getLong("arrears"),
                rs.getLong("fees"), taken, next, Math.max(0, remaining - interest * (days - used) / days));
    }

    private List<Term> terms() {
        return List.of(new Term(7, settings.getDouble("bank.interest7")), new Term(14, settings.getDouble("bank.interest14")),
                new Term(30, settings.getDouble("bank.interest30")));
    }

    private long max(long userId) {
        return Math.min(settings.getLong("bank.maxCredit"), settings.getLong("bank.perStation") * stations(userId));
    }

    private long stations(long userId) {
        return db.sql("SELECT count(*) FROM buildings b WHERE b.user_id = :user AND b.alliance_id IS NULL AND NOT EXISTS (SELECT 1 FROM constructions c "
                + "WHERE c.building_id = b.id AND c.kind = 'BUILDING')").param("user", userId).query(Long.class).single();
    }

    private String problem(long userId) {
        if (!settings.getBoolean("feature.bank")) {
            return "Die Bank ist derzeit geschlossen.";
        }
        Map<String, Object> user = db.sql("SELECT social, practice_json IS NOT NULL AS practice, created_at > now() - make_interval(days => CAST(:days AS int)) AS young FROM users WHERE id = :id")
                .param("days", settings.getLong("bank.minDays")).param("id", userId).query().singleRow();
        if (Boolean.TRUE.equals(user.get("social"))) {
            return "Ein Social-Media-Account hat unbegrenzt Geld und braucht keinen Kredit.";
        }
        if (Boolean.TRUE.equals(user.get("practice"))) {
            return "In der Übungsstadt gibt es keinen Kredit.";
        }
        if (Boolean.TRUE.equals(user.get("young"))) {
            return "Die Bank verleiht erst Geld, wenn du " + settings.getLong("bank.minDays") + " Tage dabei bist.";
        }
        if (stations(userId) < settings.getLong("bank.minStations")) {
            return "Die Bank verleiht erst ab " + settings.getLong("bank.minStations") + " fertigen Gebäuden Geld.";
        }
        return null;
    }
}
