package de.leitstellelive.insights;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Einnahmen und Ausgaben eines einzelnen Spielers, mit denselben Arten wie in der Statistik „Wirtschaft“. */
@Service
public class PlayerMoney {

    /** Summen der letzten {@code days} Tage, beide positiv. */
    public record Span(int days, long income, long expense) {
    }

    /** Eine Art der Buchung in den letzten 30 Tagen. */
    public record Part(String label, long income, long expense, long count) {
    }

    public record Balance(List<Span> spans, List<Part> parts) {
    }

    private final JdbcClient db;

    PlayerMoney(JdbcClient db) {
        this.db = db;
    }

    public Balance of(long userId) {
        List<Span> spans = db.sql("""
                        SELECT d.days, coalesce(sum(t.amount) FILTER (WHERE t.amount > 0), 0), -coalesce(sum(t.amount) FILTER (WHERE t.amount < 0), 0)
                        FROM (VALUES (1), (7), (30)) d(days) LEFT JOIN transactions t ON t.user_id = :user AND t.created_at > now() - make_interval(days => d.days)
                        GROUP BY d.days ORDER BY d.days""").param("user", userId)
                .query((rs, i) -> new Span(rs.getInt(1), rs.getLong(2), rs.getLong(3))).list();
        List<Part> parts = db.sql("SELECT " + EconomySheet.KIND + ", coalesce(sum(t.amount) FILTER (WHERE t.amount > 0), 0), "
                        + "-coalesce(sum(t.amount) FILTER (WHERE t.amount < 0), 0), count(*) FROM transactions t WHERE t.user_id = :user "
                        + "AND t.created_at > now() - interval '30 days' GROUP BY 1 ORDER BY greatest(sum(t.amount) FILTER (WHERE t.amount > 0), "
                        + "-sum(t.amount) FILTER (WHERE t.amount < 0)) DESC NULLS LAST").param("user", userId)
                .query((rs, i) -> new Part(Names.money(rs.getString(1)), rs.getLong(2), rs.getLong(3), rs.getLong(4))).list();
        // Mehrere Arten können denselben Namen tragen, etwa „Sonstiges“.
        Map<String, Part> named = new LinkedHashMap<>();
        parts.forEach(p -> named.merge(p.label, p, (a, b) -> new Part(a.label, a.income + b.income, a.expense + b.expense, a.count + b.count)));
        return new Balance(spans, List.copyOf(named.values()));
    }
}
