package de.leitstellelive;

import java.util.List;
import java.util.Set;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Einstiegspunkt des Spiel-Backends. Mit einem Befehl aus {@link #COMMANDS} läuft das JAR
 * als Kommandozeilenwerkzeug: ohne Webserver, Jobs und Zeitpläne, dafür mit Datenbankmigration.
 */
@SpringBootApplication
public class LeitstelleApplication {

    private static final Set<String> COMMANDS = Set.of("--create-admin", "--reset-password", "--reset-2fa",
            "--import-geodata", "--ai-models", "--ai-save", "--ai-off", "--hard-reset");

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(LeitstelleApplication.class);
        if (List.of(args).stream().anyMatch(COMMANDS::contains)) {
            app.setWebApplicationType(WebApplicationType.NONE);
            System.exit(SpringApplication.exit(app.run(args)));
        }
        app.run(args);
    }

    /** Zeitpläne nur im Serverbetrieb. */
    @org.springframework.context.annotation.Configuration
    @EnableScheduling
    @org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
    static class SchedulingConfig {
    }
}
