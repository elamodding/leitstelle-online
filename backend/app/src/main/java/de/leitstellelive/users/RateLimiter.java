package de.leitstellelive.users;

import de.leitstellelive.core.ApiException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Zählt Aktionen je Schlüssel in festen Zeitfenstern (Redis). */
@Component
public class RateLimiter {

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);
    /** Zählen und Ablauf setzen in einem Schritt, damit kein Schlüssel ohne Ablauf zurückbleibt. Antwort: Wartezeit in ms. */
    private static final RedisScript<Long> INCREMENT = new DefaultRedisScript<>("""
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
            if n <= tonumber(ARGV[2]) then return 0 end
            return math.max(redis.call('PTTL', KEYS[1]), 1)""", Long.class);
    private static final String PREFIX = "leitstelle:rate:";

    private final StringRedisTemplate redis;

    public RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Fasst IPv6-Adressen auf ihr /64-Netz zusammen, denn das bekommt jeder Anschluss für sich allein. */
    public static String network(String address) {
        if (!address.contains(":")) {
            return address;
        }
        try {
            // Eine reine Adresse löst keine DNS-Abfrage aus.
            byte[] bytes = InetAddress.getByName(address).getAddress();
            return bytes.length == 16 ? HexFormat.of().formatHex(bytes, 0, 8) : address;
        } catch (UnknownHostException e) {
            return address;
        }
    }

    public void check(String key, int max, Duration window) {
        Long wait;
        try {
            wait = redis.execute(INCREMENT, List.of(PREFIX + key), Long.toString(window.toMillis()), Integer.toString(max));
        } catch (DataAccessException e) {
            log.warn("Rate-Limit nicht prüfbar: {}", e.getMessage());
            return;
        }
        if (wait != null && wait > 0) {
            long minutes = (wait + 59_999) / 60_000;
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Zu viele Anfragen. Bitte warte "
                    + (minutes < 2 ? "einen Moment." : "noch " + minutes + " Minuten."));
        }
    }

    /** Ob {@link #check} die nächste Aktion ablehnt, ohne selbst zu zählen. */
    public boolean reached(String key, int max) {
        try {
            String count = redis.opsForValue().get(PREFIX + key);
            return count != null && Long.parseLong(count) >= max;
        } catch (DataAccessException e) {
            return false;
        }
    }

    /** Beginnt die Zählung neu, etwa nach einer erfolgreichen Anmeldung. */
    public void reset(String key) {
        try {
            redis.delete(PREFIX + key);
        } catch (DataAccessException e) {
            log.warn("Rate-Limit nicht zurückgesetzt: {}", e.getMessage());
        }
    }
}
