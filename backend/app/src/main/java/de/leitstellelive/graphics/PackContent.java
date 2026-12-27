package de.leitstellelive.graphics;

import de.leitstellelive.core.ApiException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * Inhalt eines Grafikpacks.
 *
 * @param vehicles Aussehen je Schlüssel eines Fahrzeugtyps
 * @param equipment Aussehen je Schlüssel eines Anhängers oder Abrollbehälters
 * @param icons    Symbol auf der Karte je Schlüssel eines Gebäudetyps
 * @param banners  Banner im Fenster der Wache je Schlüssel eines Gebäudetyps
 */
public record PackContent(Map<String, VehicleLook> vehicles, Map<String, EquipmentLook> equipment, Map<String, UUID> icons,
                          Map<String, UUID> banners) {

    /** So viele Takte hat ein Blitzmuster. */
    static final int STEPS = 16;
    private static final int MAX_ENTRIES = 1000;
    private static final int MAX_SHIFT = 40;
    private static final Pattern PATTERN = Pattern.compile("[01]{" + STEPS + "}");
    private static final Pattern COLOR = Pattern.compile("#[0-9a-f]{6}");

    /**
     * @param side von der Seite: im Fahrzeugfenster, beim Kauf und ohne {@code top} auch auf der Karte
     * @param top  von oben mit der Front nach oben: dreht sich auf der Karte in Fahrtrichtung
     */
    public record VehicleLook(Picture side, Picture top) {
    }

    /**
     * Anhänger oder Abrollbehälter, Bilder wie bei {@link VehicleLook}. Abstände in Bildpunkten der Karte bei einfacher Größe.
     *
     * @param shift     von oben: so viel weiter hinten
     * @param sideShift von der Seite: so viel weiter hinten
     * @param lift      von der Seite: so viel höher
     * @param aside     von oben: so viel weiter rechts
     */
    public record EquipmentLook(Picture side, Picture top, double shift, double sideShift, double lift, double aside) {
    }

    /**
     * @param ratio  Höhe im Verhältnis zur Breite, setzt der Server
     * @param right  das Fahrzeug schaut auf dem Bild nach rechts, nur für die Seitenansicht
     * @param size   Größe auf der Karte, 1 = wie die mitgelieferten Fahrzeuge
     * @param cycle  Dauer eines Durchgangs durch das Blitzmuster in Millisekunden
     * @param lights Leuchten auf dem Bild
     * @param motion bewegt sich nur im Flug, {@code null} = nichts
     * @param tune   nachbearbeitet, {@code null} = wie hochgeladen
     */
    public record Picture(UUID image, double ratio, boolean right, double size, int cycle, List<Light> lights, Motion motion, Tune tune) {
        /** Ohne ein gelöschtes Bild in der Bewegung. Ein Rotor daraus fällt ganz weg. */
        private Picture without(UUID gone) {
            if (motion == null) {
                return this;
            }
            Motion rest = new Motion(motion.rotors.stream().filter(r -> !gone.equals(r.image)).toList(),
                    motion.frames.stream().filter(f -> !gone.equals(f)).toList(), motion.frameMs);
            return new Picture(image, ratio, right, size, cycle, lights, rest.rotors.isEmpty() && rest.frames.isEmpty() ? null : rest, tune);
        }
    }

    /**
     * Nachbearbeitung eines Bildes.
     *
     * @param stretch    Höhe des Bildes auf der Karte im Verhältnis zum Original
     * @param turn       auf der Karte so viele Grad im Uhrzeigersinn gedreht
     * @param bright     Helligkeit, 1 = wie hochgeladen
     * @param contrast   Kontrast, 1 = wie hochgeladen
     * @param saturation Farbkraft, 0 = schwarz-weiß, 1 = wie hochgeladen
     * @param hue        alle Farben um so viele Grad im Farbkreis verschoben
     */
    public record Tune(double stretch, double turn, double bright, double contrast, double saturation, double hue) {
        private static final Tune NONE = new Tune(1, 0, 1, 1, 1, 0);

        private Tune checked() {
            require(within(stretch, 0.4, 2.5) && within(turn, -180, 180) && within(bright, 0.3, 2) && within(contrast, 0.3, 2)
                    && within(saturation, 0, 2) && within(hue, -180, 180), "Die Bearbeitung eines Bildes ist ungültig.");
            Tune rounded = new Tune(round(stretch), round(turn), round(bright), round(contrast), round(saturation), round(hue));
            return rounded.equals(NONE) ? null : rounded;
        }

        private static boolean within(double value, double least, double most) {
            return value >= least && value <= most;
        }
    }

    /**
     * Bewegung im Flug, für Hubschrauber.
     *
     * @param rotors  drehen sich auf dem Bild
     * @param frames  weitere Bilder, die sich mit dem ersten abwechseln
     * @param frameMs so lange steht jedes davon in Millisekunden
     */
    public record Motion(List<Rotor> rotors, List<UUID> frames, int frameMs) {
        public Motion {
            rotors = rotors == null ? List.of() : rotors;
            frames = frames == null ? List.of() : frames;
        }
    }

    /**
     * @param image  eigenes Bild, {@code null} = gezeichneter Rotor
     * @param x      Drehpunkt im Verhältnis zur Bildbreite
     * @param y      Drehpunkt im Verhältnis zur Bildhöhe
     * @param size   Durchmesser im Verhältnis zur Bildbreite
     * @param blades Blätter des gezeichneten Rotors
     * @param turnMs Dauer einer Umdrehung in Millisekunden
     * @param flat   genau von der Seite gesehen: Die Blätter werden kürzer und länger, statt sich im Kreis zu drehen
     */
    public record Rotor(UUID image, double x, double y, double size, int blades, String color, int turnMs, boolean flat) {
    }

    /** Form einer Leuchte: rund, Balken oder kurzer Balken für Frontblitzer. */
    public enum Shape { ROUND, BAR, FLASH }

    /** Wann eine Leuchte an ist: immer, beim Bremsen oder nachts. Ohne Angabe nur mit Blaulicht. */
    public enum When { ALWAYS, BRAKE, NIGHT }

    /**
     * @param x       Mitte im Verhältnis zur Bildbreite
     * @param y       Mitte im Verhältnis zur Bildhöhe
     * @param size    Durchmesser im Verhältnis zur Bildbreite
     * @param pattern {@link #STEPS} Takte, 1 = leuchtet
     * @param when    {@code null} = mit Blaulicht
     */
    public record Light(double x, double y, double size, Shape shape, String color, String pattern, When when) {
    }

    /**
     * @param lights Leuchten je Bild
     * @param rotors drehende Teile je Bild
     * @param frames weitere Bilder je Ansicht für den Flug
     */
    record Limits(long lights, long rotors, long frames) {
    }

    /** Ein hochgeladenes Bild, wie es zum Prüfen nötig ist. */
    record Known(String kind, double ratio) {
    }

    public PackContent {
        vehicles = vehicles == null ? Map.of() : vehicles;
        equipment = equipment == null ? Map.of() : equipment;
        icons = icons == null ? Map.of() : icons;
        banners = banners == null ? Map.of() : banners;
    }

    static PackContent empty() {
        return new PackContent(null, null, null, null);
    }

    /**
     * Prüft alles, was vom Client kommt, und rundet die Werte. Aus Farbe und Muster entstehen später Stilangaben,
     * deshalb ist hier nur die eine erlaubte Schreibweise gültig. Typen, die das Team inzwischen gelöscht hat, fallen weg.
     *
     * @param images Bilder des Spielers
     */
    PackContent checked(Set<String> vehicleTypes, Set<String> equipmentTypes, Set<String> buildingTypes, Map<UUID, Known> images, Limits limits) {
        if (vehicles.size() + equipment.size() + icons.size() + banners.size() > MAX_ENTRIES) {
            throw ApiException.badRequest("Das Pack enthält zu viele Einträge.");
        }
        Map<String, VehicleLook> looks = new TreeMap<>();
        vehicles.forEach((key, look) -> {
            require(look != null, "Ein Fahrzeug im Pack ist leer.");
            if (vehicleTypes.contains(key) && (look.side != null || look.top != null)) {
                looks.put(key, new VehicleLook(picture(look.side, images, limits), picture(look.top, images, limits)));
            }
        });
        Map<String, EquipmentLook> gear = new TreeMap<>();
        equipment.forEach((key, look) -> {
            require(look != null && inReach(look.shift) && inReach(look.sideShift) && inReach(look.lift) && inReach(look.aside), "Der Abstand eines Anhängers oder Behälters ist ungültig.");
            if (equipmentTypes.contains(key) && (look.side != null || look.top != null)) {
                gear.put(key, new EquipmentLook(picture(look.side, images, limits), picture(look.top, images, limits),
                        round(look.shift), round(look.sideShift), round(look.lift), round(look.aside)));
            }
        });
        return new PackContent(looks, gear, checked(icons, "ICON", buildingTypes, images), checked(banners, "BANNER", buildingTypes, images));
    }

    private static Map<String, UUID> checked(Map<String, UUID> source, String kind, Set<String> types, Map<UUID, Known> images) {
        Map<String, UUID> result = new TreeMap<>();
        source.forEach((key, image) -> {
            if (types.contains(key)) {
                image(image, kind, images);
                result.put(key, image);
            }
        });
        return result;
    }

    private static Known image(UUID id, String kind, Map<UUID, Known> images) {
        Known image = id == null ? null : images.get(id);
        require(image != null && image.kind.equals(kind), "Ein Bild aus dem Pack gibt es nicht mehr. Wähle es neu aus.");
        return image;
    }

    private static Picture picture(Picture picture, Map<UUID, Known> images, Limits limits) {
        if (picture == null) {
            return null;
        }
        Known image = image(picture.image, "VEHICLE", images);
        List<Light> lights = picture.lights == null ? List.of() : picture.lights;
        require(lights.size() <= limits.lights, "Je Bild sind höchstens " + limits.lights + " Leuchten möglich.");
        require(picture.size >= 0.2 && picture.size <= 4, "Die Größe auf der Karte ist ungültig.");
        require(picture.cycle >= 800 && picture.cycle <= 4000, "Die Geschwindigkeit des Blaulichts ist ungültig.");
        return new Picture(picture.image, round(image.ratio), picture.right, round(picture.size), picture.cycle,
                lights.stream().map(PackContent::light).toList(), motion(picture.motion, images, limits),
                picture.tune == null ? null : picture.tune.checked());
    }

    private static Motion motion(Motion motion, Map<UUID, Known> images, Limits limits) {
        if (motion == null || motion.rotors.isEmpty() && motion.frames.isEmpty()) {
            return null;
        }
        require(motion.rotors.size() <= limits.rotors, "Je Bild sind höchstens " + limits.rotors + " Rotoren möglich.");
        require(motion.frames.size() <= limits.frames, "Je Ansicht sind höchstens " + limits.frames + " weitere Bilder für den Flug möglich.");
        require(motion.frameMs >= 40 && motion.frameMs <= 2000, "Die Geschwindigkeit der Bildfolge ist ungültig.");
        motion.frames.forEach(f -> image(f, "VEHICLE", images));
        return new Motion(motion.rotors.stream().map(r -> rotor(r, images)).toList(), motion.frames, motion.frameMs);
    }

    private static Rotor rotor(Rotor r, Map<UUID, Known> images) {
        require(r != null && r.x >= 0 && r.x <= 1 && r.y >= 0 && r.y <= 1 && r.size >= 0.03 && r.size <= 3 && r.blades >= 2 && r.blades <= 8
                && r.turnMs >= 100 && r.turnMs <= 5000 && r.color != null && COLOR.matcher(r.color).matches(), "Ein Rotor ist ungültig.");
        if (r.image != null) {
            image(r.image, "VEHICLE", images);
        }
        return new Rotor(r.image, round(r.x), round(r.y), round(r.size), r.blades, r.color, r.turnMs, r.flat);
    }

    private static Light light(Light light) {
        require(light != null && light.x >= 0 && light.x <= 1 && light.y >= 0 && light.y <= 1 && light.size >= 0.01 && light.size <= 0.6
                && light.shape != null && light.color != null && COLOR.matcher(light.color).matches()
                && light.pattern != null && PATTERN.matcher(light.pattern).matches(), "Eine Leuchte ist ungültig.");
        return new Light(round(light.x), round(light.y), round(light.size), light.shape, light.color, light.pattern, light.when);
    }

    private static boolean inReach(double shift) {
        return Math.abs(shift) <= MAX_SHIFT;
    }

    private static double round(double value) {
        return Math.round(value * 10_000) / 10_000.0;
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw ApiException.badRequest(message);
        }
    }

    /** Dasselbe Pack ohne ein gelöschtes Bild. */
    PackContent without(UUID image) {
        UnaryOperator<Picture> left = p -> p == null || p.image.equals(image) ? null : p.without(image);
        Map<String, VehicleLook> looks = new TreeMap<>();
        vehicles.forEach((key, look) -> {
            VehicleLook rest = new VehicleLook(left.apply(look.side), left.apply(look.top));
            if (rest.side != null || rest.top != null) {
                looks.put(key, rest);
            }
        });
        Map<String, EquipmentLook> gear = new TreeMap<>();
        equipment.forEach((key, look) -> {
            EquipmentLook rest = new EquipmentLook(left.apply(look.side), left.apply(look.top),
                    look.shift, look.sideShift, look.lift, look.aside);
            if (rest.side != null || rest.top != null) {
                gear.put(key, rest);
            }
        });
        Map<String, UUID> leftIcons = new HashMap<>(icons);
        leftIcons.values().removeIf(image::equals);
        Map<String, UUID> leftBanners = new HashMap<>(banners);
        leftBanners.values().removeIf(image::equals);
        return new PackContent(looks, gear, leftIcons, leftBanners);
    }
}
