package de.leitstellelive.recruiting;

import com.anthropic.client.AnthropicClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * {@code --ai-models}: prüft einen API-Schlüssel und listet die damit nutzbaren Modelle, je Zeile Kennung, Tabulator
 * und Name. Der Schlüssel kommt über die Standardeingabe, damit er nicht in der Prozessliste steht.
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
        AnthropicClient client = AiRater.client(key.strip(), url);
        try {
            client.models().list().autoPager()
                    .forEach(m -> System.out.println(m.id() + "\t" + m.displayName().replaceAll("\\p{Cntrl}", " ")));
        } catch (AnthropicServiceException e) {
            fail(e.statusCode() == 401 ? "Der API-Schlüssel ist ungültig."
                    : "Die KI-Schnittstelle antwortet mit Fehler " + e.statusCode() + ".");
        } catch (AnthropicException e) {
            fail("Die KI-Schnittstelle ist nicht erreichbar. Darf der Server api.anthropic.com aufrufen?");
        } finally {
            client.close();
        }
    }

    /** Ohne Ausnahme, deren Ausgabe die Meldung unter einem Stacktrace begraben würde. Der Aufrufer sieht keine Modelle. */
    private static void fail(String message) {
        System.err.println("FEHLER: " + message);
    }
}
