package de.leitstellelive.users;

import java.time.Duration;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Bestätigung durch den zweiten Faktor. Sie steht in der Sitzung und gilt nur begrenzt. */
public final class Verified {

    /** Sitzungswert mit dem Zeitpunkt (Millisekunden) der letzten Bestätigung. */
    public static final String KEY = "adminVerifiedAt";
    private static final Duration VALID = Duration.ofHours(12);

    private Verified() {
    }

    /** @param at Sitzungswert {@link #KEY} */
    public static boolean valid(Object at) {
        return at instanceof Long time && System.currentTimeMillis() - time < VALID.toMillis();
    }

    /** Ob die laufende Anfrage aus einer bestätigten Sitzung kommt. */
    public static boolean here() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes request && request.getRequest().getSession(false) != null
                && valid(request.getRequest().getSession(false).getAttribute(KEY));
    }
}
