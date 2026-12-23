package de.leitstellelive.users;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Gesperrte Adressen und Netze. Von dort geht weder Spielen noch Registrieren. Das Team kommt immer hinein, sonst
 * könnte es sich selbst aussperren: Die Anmeldung prüft die Sperre deshalb erst, wenn die Rolle bekannt ist.
 */
@Component
public class IpBlocks extends OncePerRequestFilter {

    /** @param network Adresse oder Netz in CIDR-Schreibweise */
    public record Block(long id, String network, String reason, Instant untilAt, String createdBy,
                        Instant createdAt) {
    }

    private record Active(IpAddressMatcher matcher, Instant until) {
    }

    private record Cached(List<Active> blocks, long loadedAt) {
    }

    public static final String MESSAGE = "Von diesem Anschluss ist Leitstelle-Live zurzeit nicht erreichbar.";
    private static final long CACHE_MILLIS = 5_000;
    private static final String IP4 = "(25[0-5]|2[0-4]\\d|1?\\d?\\d)(\\.(25[0-5]|2[0-4]\\d|1?\\d?\\d)){3}";
    private static final Pattern NETWORK = Pattern.compile("(" + IP4 + "|[0-9a-fA-F:]*:[0-9a-fA-F:.]*)(/\\d{1,3})?");

    private final JdbcClient db;
    private volatile Cached cache = new Cached(List.of(), 0);

    IpBlocks(JdbcClient db) {
        this.db = db;
    }

    public boolean isBlocked(String address) {
        Cached current = cache;
        if (current.loadedAt == 0 || System.currentTimeMillis() - current.loadedAt > CACHE_MILLIS) {
            current = new Cached(db.sql("SELECT network, until_at FROM ip_blocks WHERE until_at IS NULL OR until_at > now()")
                    .query((rs, i) -> new Active(new IpAddressMatcher(rs.getString(1)), Sql.instant(rs, "until_at")))
                    .list(), System.currentTimeMillis());
            cache = current;
        }
        Instant now = Instant.now();
        return current.blocks.stream().anyMatch(b -> (b.until == null || b.until.isAfter(now))
                && b.matcher.matches(address));
    }

    public List<Block> all() {
        return db.sql("SELECT * FROM ip_blocks ORDER BY id DESC").query((rs, i) -> new Block(rs.getLong("id"),
                rs.getString("network"), rs.getString("reason"), Sql.instant(rs, "until_at"),
                rs.getString("created_by"), Sql.instant(rs, "created_at"))).list();
    }

    /** @param own Adresse des Teammitglieds, sie darf nicht betroffen sein */
    @Transactional(propagation = Propagation.MANDATORY)
    public long add(String network, String reason, Instant until, String createdBy, String own) {
        if (parse(network).matches(own)) {
            throw ApiException.conflict("Darin liegt deine eigene Adresse.");
        }
        // Eine abgelaufene Sperre steht noch in der Liste und macht der neuen Platz.
        db.sql("DELETE FROM ip_blocks WHERE network = :network AND until_at <= now()").param("network", network).update();
        try {
            return db.sql("INSERT INTO ip_blocks (network, reason, until_at, created_by) "
                            + "VALUES (:network, :reason, :until, :by) RETURNING id")
                    .param("network", network).param("reason", reason)
                    .param("until", Sql.ts(until), Types.TIMESTAMP_WITH_TIMEZONE).param("by", createdBy)
                    .query(Long.class).single();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("Diese Adresse steht schon auf der Liste.");
        } finally {
            forget();
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String remove(long id) {
        forget();
        return db.sql("DELETE FROM ip_blocks WHERE id = :id RETURNING network").param("id", id).query(String.class)
                .optional().orElseThrow(() -> ApiException.notFound("Dieser Eintrag ist schon weg."));
    }

    private void forget() {
        cache = new Cached(List.of(), 0);
    }

    /** Sehr große Netze träfen viele Unbeteiligte. */
    private static IpAddressMatcher parse(String network) {
        if (NETWORK.matcher(network).matches()) {
            try {
                int slash = network.indexOf('/');
                boolean v6 = network.contains(":");
                int bits = slash < 0 ? 128 : Integer.parseInt(network.substring(slash + 1));
                if (bits < (v6 ? 32 : 16)) {
                    throw ApiException.badRequest("Dieses Netz ist zu groß. Erlaubt sind höchstens /16 oder bei IPv6 /32.");
                }
                if (slash < 0 || bits <= (v6 ? 128 : 32)) {
                    return new IpAddressMatcher(network);
                }
            } catch (IllegalArgumentException e) {
                // Meldung unten
            }
        }
        throw ApiException.badRequest("Das ist keine gültige IP-Adresse, zum Beispiel 203.0.113.7 oder 203.0.113.0/24.");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        // Ohne Sitzung bleibt der Weg zur Anmeldung offen, sonst käme auch das Team nicht hinein. Spieler weist sie ab.
        boolean player = auth != null && auth.getPrincipal() instanceof SessionUser user && !user.role().isStaff()
                && !path.equals("/api/v1/auth/login") && !path.equals("/api/v1/auth/logout");
        boolean register = path.equals("/api/v1/auth/register");
        if ((player || register) && isBlocked(request.getRemoteAddr())) {
            // 401 führt eine laufende Sitzung zur Anmeldung, dort steht der Grund.
            SecurityConfig.message(response, register ? 403 : 401, MESSAGE);
            return;
        }
        chain.doFilter(request, response);
    }
}
