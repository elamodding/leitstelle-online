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
    /** Zählen und Ablauf setzen in einem Schritt, damit kein Schlüssel ohne Ablauf zurückbleibt. */
    private static final RedisScript<Long> INCREMENT = new DefaultRedisScript<>("""
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
            return n""", Long.class);

    private final StringRedisTemplate redis;

    public RateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Fasst IPv6-Adressen auf ihr /64-Netz zusammen, denn das bekommt jeder Anschluss für sich allein. */
    static String network(String address) {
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
        Long count;
        try {
            count = redis.execute(INCREMENT, List.of("leitstelle:rate:" + key), Long.toString(window.toMillis()));
        } catch (DataAccessException e) {
            log.warn("Rate-Limit nicht prüfbar: {}", e.getMessage());
            return;
        }
        if (count != null && count > max) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Zu viele Anfragen. Bitte warte einen Moment.");
        }
    }
}
