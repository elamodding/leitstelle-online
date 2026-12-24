package de.leitstellelive.recruiting;

import de.leitstellelive.core.ApiException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * CLI: {@code --ai-models} prüft einen API-Schlüssel und listet die Kennungen der damit nutzbaren Modelle, je Zeile eine.
 * {@code --ai-save} speichert Schlüssel und Modell, {@code --ai-off} schaltet die KI ab. Schlüssel, Modell und
 * Adresse des Anbieters kommen je Zeile über die Standardeingabe, damit sie nicht in der Prozessliste stehen. Ohne Adresse gilt
 * die aus der Serverkonfiguration.
 */
@Component
class AiCommand implements ApplicationRunner {

    private final AiSettings settings;

    AiCommand(AiSettings settings) {
        this.settings = settings;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (args.containsOption("ai-off")) {
            settings.off();
            System.out.println("Die KI ist abgeschaltet. Ab jetzt bewerten feste Regeln.");
        } else if (args.containsOption("ai-models")) {
            try {
                BufferedReader input = input();
                String key = input.readLine();
                settings.models(key, url(input)).forEach(System.out::println);
            } catch (ApiException e) {
                // Ohne Ausnahme, deren Ausgabe die Meldung unter einem Stacktrace begraben würde. Der Aufrufer sieht keine Modelle.
                System.err.println("FEHLER: " + e.getMessage());
            }
        } else if (args.containsOption("ai-save")) {
            BufferedReader input = input();
            String key = input.readLine();
            String model = input.readLine();
            settings.save(key, model, url(input));
            System.out.println("Die KI ist eingerichtet. Das gilt in wenigen Sekunden, ohne Neustart.");
        }
    }

    private String url(BufferedReader input) throws IOException {
        String url = input.readLine();
        return url == null || url.isBlank() ? settings.serverUrl() : url;
    }

    private static BufferedReader input() {
        return new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
    }
}
