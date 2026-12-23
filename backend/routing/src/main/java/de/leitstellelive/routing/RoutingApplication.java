package de.leitstellelive.routing;

import java.nio.file.Path;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Einstiegspunkt des Routing-Dienstes.
 *
 * <pre>
 *   java -jar leitstelle-live-routing.jar                                      Dienst starten
 *   java -jar leitstelle-live-routing.jar --import OSM-DATEI ZIEL GEODATEN     Graph und Ortsdaten erzeugen
 *   java -jar leitstelle-live-routing.jar --geodata OSM-DATEI GEODATEN         nur Ortsdaten erzeugen
 * </pre>
 */
@SpringBootApplication
public class RoutingApplication {

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--geodata")) {
            if (args.length != 3) {
                System.err.println("Aufruf: --geodata <osm-datei> <geodaten.tsv.gz>");
                System.exit(2);
            }
            try (ImportProgress progress = new ImportProgress(Path.of(args[1]), true).start()) {
                GeodataExtractor.extract(Path.of(args[1]), Path.of(args[2]), progress::enter);
            }
            return;
        }
        if (args.length > 0 && args[0].equals("--import")) {
            if (args.length != 4) {
                System.err.println("Aufruf: --import <osm-datei> <graph-verzeichnis> <geodaten.tsv.gz>");
                System.exit(2);
            }
            try (ImportProgress progress = new ImportProgress(Path.of(args[1]), false).start()) {
                GeodataExtractor.extract(Path.of(args[1]), Path.of(args[3]), progress::enter);
                GraphFactory.importGraph(Path.of(args[1]), Path.of(args[2]));
            }
            System.out.println("Import abgeschlossen.");
            return;
        }
        SpringApplication.run(RoutingApplication.class, args);
    }
}
