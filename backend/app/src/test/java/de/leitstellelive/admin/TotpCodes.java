package de.leitstellelive.admin;

/** Ersatz für die Authenticator-App in Tests anderer Pakete. */
public final class TotpCodes {

    private TotpCodes() {
    }

    public static String current(String secret) {
        return Totp.code(secret, System.currentTimeMillis() / 30_000);
    }

    public static String next(String secret) {
        return Totp.code(secret, System.currentTimeMillis() / 30_000 + 1);
    }
}
