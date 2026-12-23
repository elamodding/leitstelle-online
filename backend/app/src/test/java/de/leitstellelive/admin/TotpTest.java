package de.leitstellelive.admin;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TotpTest {

    /** Geheimnis „12345678901234567890“ aus RFC 6238, Anhang B. */
    private static final String SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    @Test
    void codesMatchTheRfcTestVectors() {
        assertThat(Totp.code(SECRET, 59 / 30)).isEqualTo("287082");
        assertThat(Totp.code(SECRET, 1111111109L / 30)).isEqualTo("081804");
        assertThat(Totp.code(SECRET, 20000000000L / 30)).isEqualTo("353130");
    }

    @Test
    void acceptsOneStepOfClockDriftButNoStepTwice() {
        long now = 1_111_111_109_000L;
        long step = now / 30_000;
        assertThat(Totp.match(SECRET, Totp.code(SECRET, step - 1), 0, now)).hasValue(step - 1);
        assertThat(Totp.match(SECRET, Totp.code(SECRET, step + 1), 0, now)).hasValue(step + 1);
        assertThat(Totp.match(SECRET, Totp.code(SECRET, step + 2), 0, now)).isEmpty();
        assertThat(Totp.match(SECRET, Totp.code(SECRET, step), step, now)).isEmpty();
    }

    @Test
    void newSecretsHave160Bits() {
        assertThat(Totp.newSecret()).matches("[A-Z2-7]{32}").isNotEqualTo(Totp.newSecret());
    }
}
