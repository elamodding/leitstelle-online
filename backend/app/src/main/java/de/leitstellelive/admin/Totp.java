package de.leitstellelive.admin;

import java.nio.ByteBuffer;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Einmalcodes nach RFC 6238 (SHA-1, 6 Stellen, 30 Sekunden), wie sie alle Authenticator-Apps erzeugen. */
final class Totp {

    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int STEP_SECONDS = 30;

    private Totp() {
    }

    static String newSecret() {
        byte[] bytes = new byte[20];
        new SecureRandom().nextBytes(bytes);
        StringBuilder result = new StringBuilder();
        for (int bit = 0; bit < bytes.length * 8; bit += 5) {
            int value = 0;
            for (int i = 0; i < 5; i++) {
                value = value << 1 | (bytes[(bit + i) / 8] >> (7 - (bit + i) % 8) & 1);
            }
            result.append(BASE32.charAt(value));
        }
        return result.toString();
    }

    /**
     * Sucht das Zeitfenster, zu dem der Code passt. Eine Abweichung von einem Fenster gleicht ungenaue Uhren aus.
     *
     * @param after nur Fenster nach diesem gelten, damit kein Code zweimal funktioniert
     */
    static OptionalLong match(String secret, String code, long after, long nowMillis) {
        long current = nowMillis / 1000 / STEP_SECONDS;
        for (long step = current - 1; step <= current + 1; step++) {
            if (step > after && code(secret, step).equals(code)) {
                return OptionalLong.of(step);
            }
        }
        return OptionalLong.empty();
    }

    static String code(String secret, long step) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(decode(secret), "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
            int number = ByteBuffer.wrap(hash, hash[hash.length - 1] & 15, 4).getInt() & 0x7fffffff;
            return "%06d".formatted(number % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] decode(String secret) {
        byte[] result = new byte[secret.length() * 5 / 8];
        for (int bit = 0; bit < result.length * 8; bit++) {
            int value = BASE32.indexOf(secret.charAt(bit / 5));
            result[bit / 8] |= (byte) ((value >> (4 - bit % 5) & 1) << (7 - bit % 8));
        }
        return result;
    }
}
