package de.leitstellelive.admin;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Zählt Anfragen und Serverfehler der letzten Minuten für den Systemzustand im Dashboard. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class RequestStats extends OncePerRequestFilter {

    record Numbers(long requests, long errors) {
    }

    private static final int MINUTES = 15;

    private final long[] minute = new long[MINUTES];
    private final long[] requests = new long[MINUTES];
    private final long[] errors = new long[MINUTES];
    /** Seit der letzten Messung für den Verlauf. */
    private long total;
    private long failures;
    private long millis;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean failed = true;
        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
            failed = response.getStatus() >= 500;
        } finally {
            count(failed, (System.nanoTime() - start) / 1_000_000);
        }
    }

    private synchronized void count(boolean failed, long duration) {
        total++;
        millis += duration;
        failures += failed ? 1 : 0;
        long now = System.currentTimeMillis() / 60_000;
        int slot = (int) (now % MINUTES);
        if (minute[slot] != now) {
            minute[slot] = now;
            requests[slot] = 0;
            errors[slot] = 0;
        }
        requests[slot]++;
        if (failed) {
            errors[slot]++;
        }
    }

    /** Anfragen, Fehler und Dauer seit dem letzten Aufruf, danach beginnt die Zählung neu. */
    synchronized long[] drain() {
        long[] result = {total, failures, millis};
        total = 0;
        failures = 0;
        millis = 0;
        return result;
    }

    synchronized Numbers last15Minutes() {
        long now = System.currentTimeMillis() / 60_000;
        long all = 0;
        long bad = 0;
        for (int i = 0; i < MINUTES; i++) {
            if (minute[i] > now - MINUTES) {
                all += requests[i];
                bad += errors[i];
            }
        }
        return new Numbers(all, bad);
    }
}
