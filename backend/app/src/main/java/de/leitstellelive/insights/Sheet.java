package de.leitstellelive.insights;

import de.leitstellelive.core.Sql;
import de.leitstellelive.insights.Report.Chart;
import de.leitstellelive.insights.Report.Column;
import de.leitstellelive.insights.Report.Figure;
import de.leitstellelive.insights.Report.Kind;
import de.leitstellelive.insights.Report.Link;
import de.leitstellelive.insights.Report.Series;
import de.leitstellelive.insights.Report.Table;
import de.leitstellelive.insights.Report.Trend;
import de.leitstellelive.insights.Report.Unit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Baut die Auswertung eines Themas aus einzelnen Abfragen zusammen. In jeder Abfrage stehen {@code :since}, {@code :until} und
 * {@code :unit} (Einteilung für {@code date_trunc}) bereit.
 */
final class Sheet {

    /** Einsätze {@code m}, die zählen: keine von Social-Media-Konten, keine Proben und Übungen. */
    static final String COUNTED = "NOT EXISTS (SELECT 1 FROM users s WHERE s.id = m.user_id AND s.social) AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE')";
    /** Was {@link de.leitstellelive.system.Archive} löscht, samt den Zeilen, die daran hängen. */
    private static final Pattern ARCHIVED = Pattern.compile("\\b(missions|mission_vehicles|mission_persons|mission_reports|mission_tasks|transactions|alliance_transactions)\\b");
    private static final String[] WEEKDAYS = {"Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag"};

    private final JdbcClient db;
    private final Period period;
    private final Instant limit;
    private final List<Figure> figures = new ArrayList<>();
    private final List<Chart> charts = new ArrayList<>();
    private final List<Table> tables = new ArrayList<>();

    /** @param limit was davor lag, ist an Einsätzen und Buchungen gelöscht, siehe Archive, {@code null}: nichts */
    Sheet(JdbcClient db, Period period, Instant limit) {
        this.db = db;
        this.limit = limit;
        this.period = period;
    }

    Period period() {
        return period;
    }

    Report report() {
        return new Report(period.until(), List.copyOf(figures), List.copyOf(charts), List.copyOf(tables));
    }

    /** Teil eines Ausdrucks: der Abschnitt des Diagramms, in den der Zeitpunkt fällt. */
    static String slot(String time) {
        return "date_trunc(:unit, " + time + " AT TIME ZONE 'Europe/Berlin')";
    }

    static String within(String time) {
        return time + " >= :since AND " + time + " < :until";
    }

    private JdbcClient.StatementSpec ask(String sql, Period p) {
        Map<String, Object> params = new HashMap<>();
        // Nicht jede Abfrage braucht alle drei, überzählige Werte stören JdbcClient nicht.
        params.put("since", Sql.ts(p.since()));
        params.put("until", Sql.ts(p.until()));
        params.put("unit", p.unit());
        return db.sql(sql).params(params);
    }

    /** Bestand von jetzt, ohne Vergleich. */
    Sheet now(String label, Unit unit, String sql, String note) {
        figures.add(new Figure(label, value(sql, period), null, unit, Trend.NEUTRAL, note));
        return this;
    }

    Sheet now(String label, String sql) {
        return now(label, Unit.NUMBER, sql, null);
    }

    /** Kennzahl des Zeitraums, verglichen mit dem gleich langen davor. */
    Sheet figure(String label, Unit unit, Trend trend, String sql) {
        // Fehlt vom Zeitraum davor schon ein Teil, wäre der Vergleich falsch.
        figures.add(new Figure(label, value(sql, period), gone(sql, period.before()) ? null : value(sql, period.before()), unit, trend, gone(sql, period) ? "ältere sind gelöscht" : null));
        return this;
    }

    /** Zählt die Abfrage Einsätze oder Buchungen, von denen in diesem Zeitraum schon welche gelöscht sind? */
    private boolean gone(String sql, Period p) {
        return limit != null && p.since().isBefore(limit.minus(1, ChronoUnit.DAYS)) && ARCHIVED.matcher(sql).find();
    }

    Sheet figure(String label, String sql) {
        return figure(label, Unit.NUMBER, Trend.GOOD, sql);
    }

    /** Wie {@link #figure}, für Einträge, die der Server nach {@code keep} Tagen löscht. Reicht der Vergleich weiter zurück, entfällt er. */
    Sheet kept(int keep, String label, Trend trend, String sql) {
        boolean whole = period.days() * 2 <= keep;
        figures.add(new Figure(label, value(sql, period), whole ? value(sql, period.before()) : null, Unit.NUMBER, trend,
                shortened(keep)));
        return this;
    }

    /** Wie {@link #now}, für Einträge, die der Server nach {@code keep} Tagen löscht. */
    Sheet recent(int keep, String label, String sql) {
        return now(label, Unit.NUMBER, sql, shortened(keep));
    }

    private String shortened(int keep) {
        return period.days() > keep ? "nur die letzten " + keep + " Tage" : null;
    }

    Sheet figure(Figure figure) {
        figures.add(figure);
        return this;
    }

    private Double value(String sql, Period p) {
        List<Double> found = ask(sql, p).query((rs, i) -> number(rs, 1)).list();
        return found.isEmpty() ? null : found.get(0);
    }

    static Double number(ResultSet rs, int column) throws SQLException {
        BigDecimal value = rs.getBigDecimal(column);
        return value == null ? null : round(value.doubleValue());
    }

    static double round(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    /** Verlauf über den Zeitraum. Die Abfrage liefert Abschnitt ({@link #slot}) und je Reihe einen Wert. Fehlt ein Abschnitt, gilt {@code empty}. */
    Sheet over(String title, String hint, Kind kind, Unit unit, Double empty, String sql, String... names) {
        Map<LocalDateTime, Double[]> found = new HashMap<>();
        ask(sql, period).query(rs -> {
            Double[] values = new Double[names.length];
            for (int i = 0; i < names.length; i++) {
                values[i] = number(rs, i + 2);
            }
            found.put(rs.getObject(1, LocalDateTime.class), values);
        });
        List<LocalDateTime> starts = period.starts();
        List<Series> series = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            int column = i;
            series.add(new Series(names[i], starts.stream().map(s -> found.containsKey(s) ? orElse(found.get(s)[column], empty) : empty).toList()));
        }
        charts.add(new Chart(title, hint, kind, unit, starts.stream().map(period::shortName).toList(), starts.stream().map(period::longName).toList(), series));
        return this;
    }

    private static Double orElse(Double value, Double empty) {
        return value == null ? empty : value;
    }

    /** Mengen je Abschnitt, ohne Eintrag null. */
    Sheet amounts(String title, String hint, String sql, String... names) {
        return over(title, hint, names.length > 1 ? Kind.STACK : Kind.BARS, Unit.NUMBER, 0.0, sql, names);
    }

    /**
     * Verlauf, bei dem die Teile erst aus den Daten kommen: Abschnitt, Schlüssel, Wert. Die größten {@code most} Teile bekommen eine
     * eigene Reihe, der Rest heißt „Übrige“.
     */
    Sheet parts(String title, String hint, Unit unit, int most, String sql, UnaryOperator<String> name) {
        Map<String, Map<LocalDateTime, Double>> found = new LinkedHashMap<>();
        ask(sql, period).query(rs -> {
            found.computeIfAbsent(name.apply(rs.getString(2)), k -> new HashMap<>()).merge(rs.getObject(1, LocalDateTime.class), number(rs, 3), Double::sum);
        });
        List<String> keys = found.keySet().stream().sorted((a, b) -> Double.compare(sum(found.get(b)), sum(found.get(a)))).toList();
        List<LocalDateTime> starts = period.starts();
        List<Series> series = new ArrayList<>();
        int own = keys.size() <= most + 1 ? keys.size() : most;
        for (String key : keys.subList(0, own)) {
            series.add(new Series(key, starts.stream().map(s -> found.get(key).getOrDefault(s, 0.0)).toList()));
        }
        if (own < keys.size()) {
            series.add(new Series("Übrige", starts.stream().map(s -> keys.subList(own, keys.size()).stream()
                    .mapToDouble(k -> found.get(k).getOrDefault(s, 0.0)).sum()).toList()));
        }
        if (!series.isEmpty()) {
            charts.add(new Chart(title, hint, Kind.STACK, unit, starts.stream().map(period::shortName).toList(), starts.stream().map(period::longName).toList(), series));
        }
        return this;
    }

    private static double sum(Map<LocalDateTime, Double> values) {
        return values.values().stream().mapToDouble(Double::doubleValue).sum();
    }

    /** Rangfolge: Name und Wert je Zeile. */
    Sheet rank(String title, String hint, Unit unit, String sql, UnaryOperator<String> name) {
        return listed(title, hint, Kind.RANK, unit, sql, name);
    }

    Sheet rank(String title, String hint, String sql) {
        return rank(title, hint, Unit.NUMBER, sql, UnaryOperator.identity());
    }

    /** Verteilung über feste Klassen, etwa Kontostände: Name und Wert je Zeile in der Reihenfolge der Abfrage. */
    Sheet spread(String title, String hint, String sql) {
        return listed(title, hint, Kind.BARS, Unit.NUMBER, sql, UnaryOperator.identity());
    }

    private Sheet listed(String title, String hint, Kind kind, Unit unit, String sql, UnaryOperator<String> name) {
        Map<String, Double> rows = new LinkedHashMap<>();
        ask(sql, period).query(rs -> {
            rows.merge(name.apply(rs.getString(1)), number(rs, 2), Double::sum);
        });
        charts.add(new Chart(title, hint, kind, unit, List.copyOf(rows.keySet()), List.of(), List.of(new Series(title, new ArrayList<>(rows.values())))));
        return this;
    }

    /** Wochentag und Stunde: Tag (1 = Montag), Stunde, Wert. */
    Sheet grid(String title, String hint, Unit unit, String sql) {
        Double[][] values = new Double[7][24];
        ask(sql, period).query(rs -> {
            values[rs.getInt(1) - 1][rs.getInt(2)] = number(rs, 3);
        });
        List<Series> days = new ArrayList<>();
        for (int day = 0; day < 7; day++) {
            days.add(new Series(WEEKDAYS[day], Arrays.asList(values[day])));
        }
        List<String> hours = java.util.stream.IntStream.range(0, 24).mapToObj(String::valueOf).toList();
        charts.add(new Chart(title, hint, Kind.GRID, unit, hours, List.of(), days));
        return this;
    }

    static Column column(String label, Unit unit) {
        return new Column(label, unit.name());
    }

    static Column text(String label) {
        return new Column(label, "TEXT");
    }

    static Column organization(String label) {
        return new Column(label, "ORG");
    }

    static Column stamp(String label) {
        return new Column(label, "STAMP");
    }

    /** Verbraucht zwei Spalten der Abfrage: Nummer und Name. */
    static Column player(String label) {
        return new Column(label, "PLAYER");
    }

    static Column alliance(String label) {
        return new Column(label, "ALLIANCE");
    }

    Sheet table(String title, String hint, String sql, Column... columns) {
        List<List<Object>> rows = ask(sql, period).query((rs, i) -> {
            List<Object> row = new ArrayList<>();
            int at = 1;
            for (Column column : columns) {
                switch (column.type()) {
                    case "TEXT" -> row.add(rs.getString(at++));
                    case "ORG" -> row.add(Names.organization(rs.getString(at++)));
                    case "MONEY" -> row.add(Names.money(rs.getString(at++)));
                    case "STAMP" -> {
                        OffsetDateTime time = rs.getObject(at++, OffsetDateTime.class);
                        Instant instant = time == null ? null : time.toInstant();
                        row.add(instant);
                    }
                    case "PLAYER", "ALLIANCE" -> {
                        long id = rs.getLong(at++);
                        boolean gone = rs.wasNull();
                        String name = rs.getString(at++);
                        row.add(gone ? null : new Link(id, name));
                    }
                    default -> row.add(number(rs, at++));
                }
            }
            return row;
        }).list();
        tables.add(new Table(title, hint, List.of(columns), rows));
        return this;
    }
}
