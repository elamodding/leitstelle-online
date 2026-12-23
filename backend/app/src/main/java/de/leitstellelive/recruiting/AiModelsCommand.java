package de.leitstellelive.recruiting;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * {@code --ai-models}: prüft einen API-Schlüssel und listet die Kennungen der damit nutzbaren Modelle, je Zeile
 * eine. Der Schlüssel kommt über die Standardeingabe, damit er nicht in der Prozessliste steht.
 */
@Component
class AiModelsCommand implements ApplicationRunner {

    private final String url;

    AiModelsCommand(@Value("${app.ai.url}") String url) {
        this.url = url;
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (!args.containsOption("ai-models")) {
            return;
        }
        String key = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
        if (key == null || key.isBlank()) {
            fail("Der API-Schlüssel fehlt.");
            return;
        }
        try {
            new AiClient(key.strip(), url).models().forEach(System.out::println);
        } catch (AiClient.StatusException e) {
            fail(e.status == 401 ? "Der API-Schlüssel ist ungültig."
                    : "Die KI-Schnittstelle antwortet mit Fehler " + e.status + ".");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | IllegalArgumentException e) {
            fail("Die KI-Schnittstelle " + url + " ist nicht erreichbar.");
        }
    }

    /** Ohne Ausnahme, deren Ausgabe die Meldung unter einem Stacktrace begraben würde. Der Aufrufer sieht keine Modelle. */
    private static void fail(String message) {
        System.err.println("FEHLER: " + message);
    }
}
