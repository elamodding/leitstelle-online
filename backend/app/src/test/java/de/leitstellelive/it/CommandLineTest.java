package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.users.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Befehle wie {@code --create-admin} laufen ohne Webserver. Dafür muss alles starten, was sie brauchen. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
class CommandLineTest {

    @Autowired
    UserService users;

    @Test
    void theProgramStartsWithoutAWebServer() {
        assertThat(users.findLogin("gibt-es-nicht")).isEmpty();
    }
}
