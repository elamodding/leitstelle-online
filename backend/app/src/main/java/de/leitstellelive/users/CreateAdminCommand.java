package de.leitstellelive.users;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * CLI: {@code --create-admin --name=... --email=... [--role=OWNER]}. Das Passwort kommt über die
 * Standardeingabe, damit es nicht in der Prozessliste auftaucht. Existiert das Konto (gleicher Name und
 * gleiche E-Mail), werden Rolle und Passwort neu gesetzt. {@code --reset-password --name=...} setzt nur das Passwort,
 * {@code --reset-2fa --name=...} entfernt den zweiten Faktor, etwa nach dem Verlust des Telefons.
 */
@Component
@Order(20)
class CreateAdminCommand implements ApplicationRunner {

    private final UserService users;

    CreateAdminCommand(UserService users) {
        this.users = users;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (args.containsOption("reset-2fa")) {
            String name = args.getOptionValues("name").get(0);
            if (!users.resetSecondFactor(name)) {
                throw new IllegalArgumentException("Es gibt kein Konto mit dem Namen „" + name + "“.");
            }
            System.out.println("Zweiter Faktor für „" + name + "“ zurückgesetzt, alle Sitzungen sind beendet.");
            return;
        }
        boolean reset = args.containsOption("reset-password");
        if (!reset && !args.containsOption("create-admin")) {
            return;
        }
        String name = args.getOptionValues("name").get(0);
        String password = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
        if (password == null || password.length() < 10) {
            throw new IllegalArgumentException("Das Passwort braucht mindestens 10 Zeichen.");
        }
        AuthController.checkPasswordLength(password);
        if (reset) {
            if (!users.resetPassword(name, password)) {
                throw new IllegalArgumentException("Es gibt kein Konto mit dem Namen „" + name + "“.");
            }
            System.out.println("Neues Passwort für „" + name + "“ gesetzt, alle Sitzungen sind beendet.");
            return;
        }
        String email = args.getOptionValues("email").get(0);
        Role role = args.containsOption("role") ? Role.valueOf(args.getOptionValues("role").get(0)) : Role.OWNER;
        if (users.promote(name, email, password, role)) {
            System.out.println("Konto „" + name + "“ aktualisiert (Rolle " + role + ").");
        } else {
            users.register(name, email, password, role);
            System.out.println("Konto „" + name + "“ angelegt (Rolle " + role + ").");
        }
    }
}
