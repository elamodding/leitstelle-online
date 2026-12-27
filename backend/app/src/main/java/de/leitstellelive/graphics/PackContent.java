package de.leitstellelive.graphics;

import de.leitstellelive.core.ApiException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;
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
    private static final int MAX_SHIFT = 20;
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
     */
    public record EquipmentLook(Picture side, Picture top, double shift, double sideShift, double lift) {
    }

    /**
     * @param ratio  Höhe im Verhältnis zur Breite, setzt der Server
     * @param right  das Fahrzeug schaut auf dem Bild nach rechts, nur für die Seitenansicht
     * @param size   Größe auf der Karte, 1 = wie die mitgelieferten Fahrzeuge
     * @param cycle  Dauer eines Durchgangs durch das Blitzmuster in Millisekunden
     * @param lights Leuchten auf dem Bild
     */
    public record Picture(UUID image, double ratio, boolean right, double size, int cycle, List<Light> lights) {
    }

    /** Form einer Leuchte: rund, Balken oder kurzer Balken für Frontblitzer. */
    public enum Shape { ROUND, BAR, FLASH }

    /**
     * @param x       Mitte im Verhältnis zur Bildbreite
     * @param y       Mitte im Verhältnis zur Bildhöhe
     * @param size    Durchmesser im Verhältnis zur Bildbreite
     * @param pattern {@link #STEPS} Takte, 1 = leuchtet
     */
    public record Light(double x, double y, double size, Shape shape, String color, String pattern) {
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
    PackContent checked(Set<String> vehicleTypes, Set<String> equipmentTypes, Set<String> buildingTypes, Map<UUID, Known> images, long maxLights) {
        if (vehicles.size() + equipment.size() + icons.size() + banners.size() > MAX_ENTRIES) {
            throw ApiException.badRequest("Das Pack enthält zu viele Einträge.");
        }
        Map<String, VehicleLook> looks = new TreeMap<>();
        vehicles.forEach((key, look) -> {
            require(look != null, "Ein Fahrzeug im Pack ist leer.");
            if (vehicleTypes.contains(key) && (look.side != null || look.top != null)) {
                looks.put(key, new VehicleLook(picture(look.side, images, maxLights), picture(look.top, images, maxLights)));
            }
        });
        Map<String, EquipmentLook> gear = new TreeMap<>();
        equipment.forEach((key, look) -> {
            require(look != null && inReach(look.shift) && inReach(look.sideShift) && inReach(look.lift), "Der Abstand eines Anhängers oder Behälters ist ungültig.");
            if (equipmentTypes.contains(key) && (look.side != null || look.top != null)) {
                gear.put(key, new EquipmentLook(picture(look.side, images, maxLights), picture(look.top, images, maxLights),
                        round(look.shift), round(look.sideShift), round(look.lift)));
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

    private static Picture picture(Picture picture, Map<UUID, Known> images, long maxLights) {
        if (picture == null) {
            return null;
        }
        Known image = image(picture.image, "VEHICLE", images);
        List<Light> lights = picture.lights == null ? List.of() : picture.lights;
        require(lights.size() <= maxLights, "Je Bild sind höchstens " + maxLights + " Leuchten möglich.");
        require(picture.size >= 0.5 && picture.size <= 2.5, "Die Größe auf der Karte ist ungültig.");
        require(picture.cycle >= 800 && picture.cycle <= 4000, "Die Geschwindigkeit des Blaulichts ist ungültig.");
        return new Picture(picture.image, round(image.ratio), picture.right, round(picture.size), picture.cycle,
                lights.stream().map(PackContent::light).toList());
    }

    private static Light light(Light light) {
        require(light != null && light.x >= 0 && light.x <= 1 && light.y >= 0 && light.y <= 1 && light.size >= 0.01 && light.size <= 0.6
                && light.shape != null && light.color != null && COLOR.matcher(light.color).matches()
                && light.pattern != null && PATTERN.matcher(light.pattern).matches(), "Eine Leuchte ist ungültig.");
        return new Light(round(light.x), round(light.y), round(light.size), light.shape, light.color, light.pattern);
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
        Predicate<Picture> keep = p -> p != null && !p.image.equals(image);
        Map<String, VehicleLook> looks = new TreeMap<>();
        vehicles.forEach((key, look) -> {
            VehicleLook left = new VehicleLook(keep.test(look.side) ? look.side : null, keep.test(look.top) ? look.top : null);
            if (left.side != null || left.top != null) {
                looks.put(key, left);
            }
        });
        Map<String, EquipmentLook> gear = new TreeMap<>();
        equipment.forEach((key, look) -> {
            EquipmentLook left = new EquipmentLook(keep.test(look.side) ? look.side : null, keep.test(look.top) ? look.top : null,
                    look.shift, look.sideShift, look.lift);
            if (left.side != null || left.top != null) {
                gear.put(key, left);
            }
        });
        Map<String, UUID> leftIcons = new HashMap<>(icons);
        leftIcons.values().removeIf(image::equals);
        Map<String, UUID> leftBanners = new HashMap<>(banners);
        leftBanners.values().removeIf(image::equals);
        return new PackContent(looks, gear, leftIcons, leftBanners);
    }
}
