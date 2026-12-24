package de.leitstellelive.admin;

import java.security.SecureRandom;

/** Erzeugt Passwörter, die das Team weitergibt. Leicht verwechselbare Zeichen fehlen. */
final class Passwords {

    private static final String CHARS = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private Passwords() {
    }

    static String create() {
        StringBuilder password = new StringBuilder();
        for (int i = 0; i < 14; i++) {
            password.append(CHARS.charAt(RANDOM.nextInt(CHARS.length())));
        }
        return password.toString();
    }
}
