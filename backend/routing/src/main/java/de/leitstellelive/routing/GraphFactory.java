package de.leitstellelive.routing;

import static com.graphhopper.json.Statement.If;

import com.graphhopper.GraphHopper;
import com.graphhopper.config.CHProfile;
import com.graphhopper.config.Profile;
import com.graphhopper.json.Statement.Op;
import com.graphhopper.util.CustomModel;
import java.nio.file.Files;
import java.nio.file.Path;

/** Baut bzw. lädt den GraphHopper-Graphen mit dem Profil „einsatzfahrt“. */
final class GraphFactory {

    static final String PROFILE = "einsatzfahrt";

    private GraphFactory() {
    }

    /**
     * Fußwege sind über car_access ausgeschlossen, Feld- und Waldwege (TRACK) zusätzlich über die
     * Priorität. Der Sonderrechte-Faktor steckt bewusst nicht im Graphen: Er gilt für alle Straßen
     * gleich, ändert also keine Route und bleibt so ohne Neuimport im Spiel einstellbar.
     */
    private static GraphHopper configure(Path graphDir) {
        CustomModel model = new CustomModel()
                .setDistanceInfluence(20d)
                .addToPriority(If("!car_access", Op.MULTIPLY, "0"))
                .addToPriority(If("road_class == TRACK", Op.MULTIPLY, "0"))
                .addToSpeed(If("true", Op.LIMIT, "car_average_speed"));
        GraphHopper hopper = new GraphHopper();
        hopper.setGraphHopperLocation(graphDir.toString());
        hopper.setEncodedValuesString("car_access, car_average_speed, road_class, road_access");
        hopper.setProfiles(new Profile(PROFILE).setCustomModel(model));
        hopper.getCHPreparationHandler().setCHProfiles(new CHProfile(PROFILE));
        return hopper;
    }

    static void importGraph(Path osmFile, Path graphDir) {
        if (!Files.isReadable(osmFile)) {
            throw new IllegalArgumentException("OSM-Datei nicht lesbar: " + osmFile);
        }
        GraphHopper hopper = configure(graphDir);
        hopper.setOSMFile(osmFile.toString());
        hopper.importOrLoad();
        hopper.close();
    }

    static GraphHopper load(Path graphDir) {
        GraphHopper hopper = configure(graphDir);
        if (!hopper.load()) {
            throw new IllegalStateException("Kein Routing-Graph unter " + graphDir + " – bitte zuerst importieren.");
        }
        return hopper;
    }
}
