package de.leitstellelive.blueprints;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.vehicles.DutyHours;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Component;

/**
 * Liest aus der Beschreibung einer echten Wache, was dort steht. Eine Zeile ist ein Fahrzeug, ein Anhänger oder ein
 * Behälter. Was nicht sicher passt, entscheidet danach der Spieler.
 */
@Component
class StationReader {

    /**
     * @param key   erkannter Fahrzeug- oder Ausrüstungstyp, {@code null} = nicht erkannt
     * @param sure  eindeutig erkannt, nicht nur über eine Sammelbezeichnung wie „LF“
     * @param duty  Dienstzeiten aus der Liste, {@code null} = rund um die Uhr
     * @param note  was der Spieler zum Dienst wissen soll, sonst {@code null}
     * @param callsigns Funkrufnamen aus der Zeile, höchstens einer je Fahrzeug, leer ohne
     */
    record Line(String text, String key, int count, boolean sure, DutyHours duty, boolean reserve, String note, List<String> callsigns) {
    }

    /**
     * @param address steht nur in einer ganzen eingefügten Seite
     * @param staffing VOLUNTEER, PROFESSIONAL oder der Schlüssel einer Art der Wache
     */
    record Reading(String name, String type, String staffing, String address, List<Line> lines) {
    }

    /**
     * @param about  was über die Wache dasteht, ohne die Fahrzeuge
     * @param goods  die Zeilen mit den Fahrzeugen
     */
    private record Page(String name, List<String> about, List<String> goods, String address) {
    }

    /**
     * Eine Zeile, einmal zerlegt für alle Gebäudetypen.
     *
     * @param full   die Wörter mit den Klammern zum Dienst, falls der Typ nur dort steht: „1/83-1 (RTW, 24 h)“
     * @param likely sieht nach einem Fahrzeug aus, auch wenn keines passt
     * @param mountain steht unter „Bergwacht:“
     */
    private record Entry(String text, List<String> words, List<String> full, int count, boolean likely, LineTimes times, Section section, boolean mountain, List<String> callsigns) {
    }

    /** Was eine Überschrift über den Dienst aller Fahrzeuge darunter sagt: „Reserve:“, „Springerfahrzeuge:“, „Außer Dienst:“. */
    private enum Duty {
        RESERVE, JUMP, RETIRED
    }

    /**
     * Überschrift wie „Rollcontainer:“, unter der nur noch steht, was darin ist.
     *
     * @param firm mit Doppelpunkt: Auch was das Spiel nicht kennt, gehört sicher dazu
     */
    private record Section(Form form, boolean firm) {
    }

    /** Eine Zeile und die Überschriften darüber, {@code null} = keine. */
    private record Row(String text, Section section, Duty duty, boolean mountain) {
    }

    /** @param words so beginnen die Bezeichnungen dieser Art */
    private enum Form {
        RC(List.of("rc", "rollcontainer")), AB(List.of("ab", "abrollbehaelter")), ANH(List.of("anh", "fwa", "anhaenger"));

        private final List<String> words;

        Form(List<String> words) {
            this.words = words;
        }

        String label() {
            return this == ANH ? "Anh" : name();
        }
    }

    static final int MAX_LENGTH = 40_000;
    private static final int MAX_LINES = 200;
    private static final int MAX_ROWS = 1500;
    private static final int MAX_ROW = 300;
    private static final int MAX_COUNT = 20;
    private static final Pattern FRONT_COUNT = Pattern.compile("^(\\d{1,2})\\s*[x×]\\s*(?=\\S)", Pattern.CASE_INSENSITIVE);
    private static final Pattern BACK_COUNT = Pattern.compile("\\(?(?<![\\p{L}\\d])[x×]\\s*(\\d{1,2})\\)?\\s*$|\\((\\d{1,2})\\s*[x×]\\)\\s*$|\\((\\d)\\)\\s*$", Pattern.CASE_INSENSITIVE);
    /** „Unimog 4x4“ sind keine vier Fahrzeuge. */
    private static final Pattern DRIVE = Pattern.compile("\\b[468]\\s?[x×]\\s?[468]\\b", Pattern.CASE_INSENSITIVE);
    /** Überschriften einer Wachen-Seite, deren ganzer Text eingefügt wurde. */
    private static final Pattern GOODS_START = Pattern.compile("^(Fahrzeuge\\s*/\\s*Einsatzmittel|Fuhrpark|Fahrzeugliste)\\s*:?\\s*", Pattern.CASE_INSENSITIVE);
    /** „30–78–01“ und „1/46–1“ sind Funkkennungen mit langem Strich. „7–19“ bleibt eine Uhrzeit. */
    private static final Pattern LONG_DASH = Pattern.compile("(?<![\\d.:])\\d{1,3}(?:/\\d{1,3}[–—]|[–—]\\d{1,3}[–—-]|-\\d{1,3}[–—])\\d{1,3}(?![\\d–—]|[.:]\\d)");
    private static final Pattern DATE = Pattern.compile("\\b\\d{1,2}[-/]\\d{1,2}[-/](19|20)\\d\\d\\b");
    private static final Pattern GOODS_END = Pattern.compile("^(Adresse|Anschrift|Kontakt.*|Website.*|Impressum)\\b.*", Pattern.CASE_INSENSITIVE);
    private static final Pattern NAME = Pattern.compile("^Wache:\\s*(.+)$", Pattern.CASE_INSENSITIVE);
    /** „Stapler (ehem. Radlader)“ ist ein Stapler. */
    static final Pattern FORMER = Pattern.compile("\\((ehem|früher|vorher|ex)\\b[^)]{0,80}\\)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern RETIRED = Pattern.compile("\\(?\\ba\\. ?D\\.\\)?|außer Dienst", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Übliche Kürzel und Funkkennungen. Eine unbekannte Zeile ohne beides ist meistens gar kein Fahrzeug. */
    private static final Pattern VEHICLE_LIKE = Pattern.compile("\\b(H?LF|TLF|TSF|KLF|MLF|DLA?K?|RW|GW|SW|ELW|KDOW|MTW|MTF|MZF|WLF|AB|RC|ANH|FWA|LKW|PKW|RTW|NEF|KTW|ITW|NAW|RTH|ITH"
            + "|GKW|MZKW|MZGW|MLW|NEA|BOOT|KRAD|FUSTW|GRUKW)\\b|\\d{1,3}[/-]\\d{1,3}([/-]\\d{1,3})?", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Wörter, die auf den Typ des Gebäudes schließen lassen. */
    private static final Map<String, String> NAME_HINTS = new LinkedHashMap<>();

    static {
        NAME_HINTS.put("feuerwehrtechnisches zentrum", "ftz");
        NAME_HINTS.put("bundespolizei", "bundespolizeirevier");
        NAME_HINTS.put("wasserschutzpolizei", "wasserschutzpolizei");
        NAME_HINTS.put("bereitschaftspolizei", "bereitschaftspolizei");
        NAME_HINTS.put("polizei", "polizeirevier");
        NAME_HINTS.put("zoll", "zollamt");
        NAME_HINTS.put("technisches hilfswerk", "thw-ortsverband");
        NAME_HINTS.put("thw", "thw-ortsverband");
        NAME_HINTS.put("bergwacht", "bergrettungswache");
        NAME_HINTS.put("bergrettung", "bergrettungswache");
        NAME_HINTS.put("wasserwacht", "wasserrettungswache");
        NAME_HINTS.put("dlrg", "wasserrettungswache");
        NAME_HINTS.put("feuerwehr", "feuerwache");
        NAME_HINTS.put("feuerwache", "feuerwache");
        NAME_HINTS.put("loeschzug", "feuerwache");
        NAME_HINTS.put("wasserrettungswache", "wasserrettungswache");
        NAME_HINTS.put("rettungswache", "rettungswache");
        NAME_HINTS.put("notarztstandort", "notarztstandort");
        NAME_HINTS.put("bereitschaft", "seg-standort");
        NAME_HINTS.put("abschlepp", "betriebshof");
    }

    /** Hilfsorganisationen und ihre Kennwörter im Funk. */
    private static final Pattern AID = Pattern.compile("\\b(?:rotkreuz|rotes kreuz|drk|brk|johanniter|malteser|asb|samariter|akkon|johannes|sama)\\b");

    private static final Map<String, List<String>> SHORT_FORMS = Map.of("Abrollbehälter", List.of("AB"), "Anhänger", List.of("Anh", "FwA"), "Rollcontainer", List.of("RC"));

    /** Unter so einer Überschrift steht oft nur noch, was darin ist: „Rollcontainer:“, darunter „Atemschutz“, „Licht“. */
    private static final Pattern SECTION = Pattern.compile("^(?:(Roll-?\\s?container|RC)|(Abroll-?\\s?behälter|AB)|(Feuerwehranhänger|Anhänger|FwA))\\s*(?:\\([^)]{0,60}\\)\\s*)?(?::\\s*(.*)|)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** „Reserve:“, „Reservefahrzeuge“ oder „Reserve: HLF 10, RTW“. Zusätze gehen nur mit Doppelpunkt, denn „Reservefahrzeug (RTW)“ ist ein Fahrzeug. */
    private static final Pattern DUTY_HEAD = Pattern.compile("^(?:in |als |technische |taktische )?(?:(Reserve(?:n|[- ]?fahrzeuge?|bestand|pool)?|Ersatz(?:[- ]?fahrzeuge?)?|Fahrzeuge (?:in|der) Reserve)"
            + "|(Springer(?:[- ]?fahrzeuge?|besatzung)?)|((?:ehemalige|ausgemusterte|außer Dienst(?: gestellte)?)(?: Fahrzeuge)?|ausgemustert|ehemals|(?:Fahrzeuge )?(?:a\\. ?D\\.|außer Dienst)))"
            + "\\s*(?:(?:\\([^)]{0,60}\\)|(?:der|des|im|in|bei) [^:]{1,40})?\\s*:\\s*(.*)|)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Andere Überschriften ohne Doppelpunkt, unter denen wieder Fahrzeuge im Dienst stehen. */
    private static final Pattern OTHER_HEAD = Pattern.compile("^(?:Einsatz|Lösch|Sonder|Rettungsdienst|Dienst)?fahrzeuge|^(?:Rettungsdienst|Löschzug|Im Dienst|Brandschutz|Fuhrpark|Führungsdienst)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** „Bergwacht:“, „Fahrzeuge der Bergwacht Musterstadt:“ oder „Bergwacht: Quad, Schneemobil“. Mit Ort nur mit Doppelpunkt, sonst ist es der Name der Wache. */
    private static final Pattern MOUNTAIN_HEAD = Pattern.compile("^(?:(?:Einsatz)?fahrzeuge (?:der )?)?(?:[DB]RK[- ])?Berg(?:wacht|rettung)(?:(?:[- ](?! ?[-–])[^:\\d()]{1,40})?(?:\\([^:()]{1,40}\\))?\\s*:\\s*(.*)|)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Unter „Bergwacht:“ steht oft nur die Marke. Der erste Eintrag mit einem passenden Wort zählt. */
    private static final Map<String, Set<String>> MOUNTAIN_WORDS = new LinkedHashMap<>();

    static {
        MOUNTAIN_WORDS.put("berg-hundefahrzeug", Set.of("hund", "hunde", "suchhund", "suchhunde", "hundefahrzeug", "hundestaffel", "lawinenhund", "lawinenhunde"));
        MOUNTAIN_WORDS.put("gw-hoehle", Set.of("hoehle", "hoehlenrettung"));
        MOUNTAIN_WORDS.put("drohne-berg", Set.of("drohne", "drohnen", "drohnenfahrzeug"));
        MOUNTAIN_WORDS.put("schneemobil", Set.of("schneemobil", "schneemobile", "motorschlitten", "skidoo", "snowmobil", "schneefahrzeug"));
        MOUNTAIN_WORDS.put("gelaende-quad", Set.of("quad", "quads", "atv", "utv"));
        MOUNTAIN_WORDS.put("berg-geraetewagen", Set.of("gw", "geraetewagen", "geraetefahrzeug", "unimog"));
        MOUNTAIN_WORDS.put("bergrettungsfahrzeug", Set.of("vw", "volkswagen", "transporter", "bus", "bulli", "amarok", "land", "landrover", "rover", "defender", "mercedes", "sprinter", "vito", "ford", "ranger", "transit",
                "toyota", "hilux", "nissan", "mitsubishi", "dacia", "duster", "jeep", "suzuki", "isuzu", "skoda", "audi", "opel", "fiat", "puch", "pinzgauer", "gelaendewagen", "gelaendefahrzeug", "einsatzfahrzeug",
                "mannschaftswagen", "mtw", "mtf", "mzf", "kdow", "pkw", "pickup"));
    }

    /** Telefon, Adresse und Links unter „Bergwacht:“ sind keine Fahrzeuge. */
    private static final Pattern CONTACT = Pattern.compile("\\b(?:Tel|Telefon|Fax|Mobil|E-?Mail|Internet|Website)\\b|@|www\\.|https?:|\\d{5}", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Set<String> TRAILER_WORDS = Set.of("anh", "fwa", "anhaenger", "quadanhaenger", "trailer",
            "bootsanhaenger", "bootstrailer");
    /**
     * Boote tragen im Funk 77 bis 79, in Sachsen unter „Kater“ auch 88. In den Listen der Wasserrettung steht daneben oft nur ihr Name:
     * „30-78-01 – „Klaar Kimming““. „Boot“ zählt am Anfang oder nach der Kennung, denn „GW-Boot“ und „Zugfahrzeug Boot“ sind keine.
     */
    private static final Pattern BOAT = Pattern.compile("(?<![\\d/-])\\d{1,3}[/-]7[789][/-]\\d{1,2}(?![\\d/-])|\\bKater\\b.{0,40}(?<![\\d/-])\\d{1,3}[/-]88[/-]\\d{1,2}(?![\\d/-])"
            + "|(?:^|[-–:]\\s|\\d\\s)\\s*Boot\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern NO_BOAT = Pattern.compile("\\b(?:Zugfahrzeug|GW|Gerätewagen|LKW|PKW|Quad|ATV|UTV|Drohne)\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Längere Zeilen sind Sätze. */
    private static final int MAX_BOAT_WORDS = 9;
    /** Damit ist auf Listen der Wasserrettung irgendein Boot mit Motor gemeint, anderswo das RTB 1. */
    private static final String RESCUE_BOAT = "rettungsboot";
    private static final String WATER_RESCUE = "wasserrettungswache";
    private static final String USUAL_BOAT = "anh-mrb";
    /** Heißen wie Fahrzeuge anderer Wachen. Beim Erkennen der Wache zählen sie nur, wenn die Überschrift die Wasserrettung nennt. */
    private static final Set<String> COMMON_NAMES = Set.of("mtw-wasser", "kdow-wasser", "elw-wasser");
    private static final Pattern LAST_NUMBER = Pattern.compile("\\p{L}[ -]?(\\d)\\s*$");
    private static final int MAX_CONTENT = 60;
    /** Kommas in Klammern trennen nichts: „Boot (Mo, Mi, 8-16 Uhr)“. */
    private static final Pattern PART = Pattern.compile("[,;](?![^()]*\\))");
    private static final Pattern AND_MORE = Pattern.compile("[(,;]?\\s*(u\\. ?a\\. ?m?\\.?|u\\. ?v\\. ?m\\.?|usw\\.?|etc\\.?|und (vieles )?(weitere|mehr)[ns]?|\\.{2,}|…)\\)?\\s*$", Pattern.CASE_INSENSITIVE);

    /** Sagen allein wenig: In „Kommandowagen LNA“ oder „NEF (KdoW)“ entscheidet das andere Wort. */
    private static final Map<String, Set<String>> GENERAL_WORDS = Map.of("kdow-rd", Set.of("kdow", "kommandowagen"), "sef", Set.of("sichter"));

    /** @param sure eigener Name des Typs oder eine eindeutige andere Schreibweise */
    private record Alias(List<String> tokens, String key, boolean sure) {
        int length() {
            return tokens.stream().mapToInt(String::length).sum();
        }

        boolean general() {
            return tokens.size() == 1 && GENERAL_WORDS.getOrDefault(key, Set.of()).contains(tokens.get(0));
        }
    }

    private final Catalog catalog;
    private final Map<String, List<String>> others;

    StationReader(Catalog catalog, ObjectMapper mapper) throws IOException {
        this.catalog = catalog;
        try (InputStream in = StationReader.class.getResourceAsStream("/bos-aliases.json")) {
            this.others = mapper.readValue(in, new TypeReference<Map<String, List<String>>>() { });
        }
    }

    Map<String, List<String>> others() {
        return others;
    }

    /** @param wanted Schlüssel des Gebäudetyps, {@code null} = selbst erkennen */
    Reading read(String text, String wanted) {
        List<String> rows = text.lines().map(StationReader::clean).filter(r -> !r.isEmpty()).limit(MAX_ROWS).toList();
        Page page = page(rows);
        String all = String.join(" ", tokens(withoutMountain(page.about) + " " + withoutMountain(page.goods)));
        List<BuildingType> stations = catalog.buildingTypes().stream()
                .filter(t -> t.active() && t.baseSlots() > 0 && t.capacity().buildableBy(false)).toList();
        BuildingType type = wanted == null ? guess(page, all, stations)
                : stations.stream().filter(t -> t.key().equals(wanted)).findFirst()
                        .orElseThrow(() -> ApiException.badRequest("Diese Wache kannst du nicht bauen."));
        String name = page.name == null ? name(rows, type) : page.name;
        List<Alias> aliases = aliases(type);
        List<Line> lines = lines(entries(page.goods), aliases);
        if (type.key().equals(WATER_RESCUE) && aliases.stream().anyMatch(a -> a.key.equals(USUAL_BOAT))) {
            lines = lines.stream().map(StationReader::unnamedBoat).toList();
        }
        return new Reading(name.length() > 60 ? name.substring(0, 60).strip() : name, type.key(), staffing(type, all), page.address, boatsWithTrailers(lines));
    }

    /** Aus einer ganzen Seite zählen nur der Abschnitt mit den Fahrzeugen und die Angaben davor, nicht das Menü. */
    private static Page page(List<String> rows) {
        List<Integer> starts = IntStream.range(0, rows.size()).filter(i -> GOODS_START.matcher(rows.get(i)).find()).boxed().toList();
        if (starts.isEmpty()) {
            return new Page(null, rows.subList(0, Math.min(5, rows.size())), rows, null);
        }
        // Meistens ist nur der letzte Treffer die Liste, die davor sind Menüpunkte. Zwei eingefügte Listen zählen beide.
        List<String> earlier = new ArrayList<>();
        for (int i = 0; i + 1 < starts.size(); i++) {
            List<String> part = new ArrayList<>(rows.subList(starts.get(i) + 1, goodsEnd(rows, starts.get(i) + 1, starts.get(i + 1))));
            part.add(0, GOODS_START.matcher(rows.get(starts.get(i))).replaceFirst(""));
            Set<String> likely = part.stream().filter(r -> VEHICLE_LIKE.matcher(DATE.matcher(r).replaceAll("")).find()).collect(Collectors.toSet());
            // Nennt schon das Menü einer Seite die Fahrzeuge, stehen sie weiter unten alle noch einmal.
            boolean repeated = likely.size() > 1 && rows.subList(starts.get(i + 1), rows.size()).containsAll(likely);
            if (!repeated && (likely.size() > 2 || likely.stream().anyMatch(r -> r.chars().anyMatch(Character::isDigit)))) {
                earlier.addAll(part);
                // Beendet eine „Reserve:“ aus der vorigen Liste.
                earlier.add("Fahrzeuge:");
            }
        }
        int start = starts.get(starts.size() - 1);
        int end = goodsEnd(rows, start + 1, rows.size());
        List<String> goods = new ArrayList<>(earlier);
        String first = GOODS_START.matcher(rows.get(start)).replaceFirst("");
        if (!first.isEmpty()) {
            goods.add(first);
        }
        goods.addAll(rows.subList(start + 1, end));
        int head = Math.max(0, start - 15);
        String name = null;
        for (int i = start - 1; i >= 0 && name == null; i--) {
            Matcher found = NAME.matcher(rows.get(i));
            if (found.matches()) {
                name = found.group(1).replaceAll("\\s+-\\s+BOS-Fahrzeuge.*$", "").strip();
                head = i;
            }
        }
        return new Page(name, rows.subList(head, start), goods, address(rows, end));
    }

    private static int goodsEnd(List<String> rows, int from, int limit) {
        int end = from;
        while (end < limit && !GOODS_END.matcher(rows.get(end)).matches()) {
            end++;
        }
        return end;
    }

    /** Straße und Ort nach „Adresse“, wenn eine Postleitzahl folgt. */
    private static String address(List<String> rows, int at) {
        StringBuilder text = new StringBuilder();
        for (int i = at; i < Math.min(rows.size(), at + 4); i++) {
            String row = i == at ? rows.get(i).replaceFirst("(?i)^(Adresse|Anschrift)\\s*:?\\s*", "") : rows.get(i);
            text.append(text.isEmpty() || row.isEmpty() ? "" : ", ").append(row);
            if (row.matches(".*\\b\\d{5}\\b.*")) {
                return text.length() > 120 ? null : text.toString();
            }
        }
        return null;
    }

    /** Der Typ, bei dem die meisten Zeilen passen. Bei Gleichstand entscheidet, was in der Überschrift steht. */
    private BuildingType guess(Page page, String all, List<BuildingType> stations) {
        String head = " " + String.join(" ", tokens(page.name + " " + withoutMountain(page.about))) + " ";
        // „RTH (DRF Luftrettung)“ in der Liste macht aus einer Rettungswache noch keine Luftrettungsstation, deshalb zählt nur die Überschrift.
        String hinted = hint(head) == null && heading(page).contains("luftrettung") ? "luftrettungsstation" : hint(head);
        String anywhere = hinted == null ? hint(" " + all + " ") : hinted;
        List<Entry> entries = entries(page.goods);
        boolean water = onlyWaterRescue(page);
        // RTW und MZF gibt es auch bei der Feuerwehr. „Rotkreuz …“ ohne ein einziges „Florian …“ ist trotzdem keine Feuerwache.
        // Steht ein Löschfahrzeug dabei, das nur die Feuerwache kennt, bleibt es eine Feuerwache mit einem RTW des DRK.
        boolean aid = !"feuerwache".equals(anywhere) && AID.matcher(all).find() && !all.contains("florian") && !onlyFireKnows(entries, stations);
        BuildingType best = null;
        double most = -1;
        for (BuildingType type : stations) {
            List<Alias> aliases = aliases(type);
            // Was unter „Bergwacht:“ steht, zählt nur für Gebäude, die eine Bergwacht haben können.
            boolean alpine = aliases.stream().anyMatch(a -> a.key.equals("bergrettungsfahrzeug"));
            List<Line> known = lines(alpine ? entries : entries.stream().filter(e -> !e.mountain).toList(), aliases).stream()
                    .filter(l -> l.key != null && (water || !COMMON_NAMES.contains(l.key))).toList();
            // Bei gleich vielen Treffern passt das Gebäude, das dafür weniger Ausbauten braucht.
            double score = known.stream().mapToDouble(l -> (l.sure ? 1 : 0.6) - (type.unlocking(l.key).isEmpty() ? 0 : 0.001)).sum();
            if (type.key().equals(anywhere)) {
                score = score * 1.5 + 1;
            }
            if (aid && (type.key().equals("feuerwache") || type.key().equals("ftz") && !type.key().equals(anywhere))) {
                score /= 2;
            }
            if (score > most) {
                most = score;
                best = type;
            }
        }
        return best;
    }

    /** Mindestens eine Zeile passt zur Feuerwache, aber zu keinem Gebäude des Rettungsdienstes. */
    private boolean onlyFireKnows(List<Entry> entries, List<BuildingType> stations) {
        Map<Boolean, Set<String>> texts = stations.stream().filter(s -> Set.of("feuerwache", "rettungswache", "seg-standort").contains(s.key()))
                .collect(Collectors.partitioningBy(s -> s.key().equals("feuerwache"),
                        Collectors.flatMapping(s -> lines(entries, aliases(s)).stream().filter(l -> l.key != null).map(Line::text), Collectors.toSet())));
        return !texts.get(false).containsAll(texts.get(true));
    }

    /** „DLRG OV Musterstadt“ oder „BRK Wasserwacht“, aber nicht „Rettungszentrum (DRK, DLRG)“ und nicht „Feuerwehr und DLRG“. */
    private static boolean onlyWaterRescue(Page page) {
        String heading = heading(page);
        String rest = heading.replaceAll("dlrg|wasserwacht|wasserrettung\\w*", "");
        return WATER_RESCUE.equals(hint(heading)) && hint(rest) == null && (heading.contains("wasserwacht") || heading.contains(WATER_RESCUE) || !AID.matcher(rest).find());
    }

    /** Der Name der Wache oder die Zeilen vor dem ersten Fahrzeug. */
    private static String heading(Page page) {
        List<String> title = page.name != null ? List.of(page.name) : page.about.stream().takeWhile(r -> !VEHICLE_LIKE.matcher(r).find()).toList();
        return String.join(" ", tokens(String.join(" ", title)));
    }

    private static String hint(String text) {
        String found = NAME_HINTS.entrySet().stream().filter(e -> text.contains(e.getKey())).map(Map.Entry::getValue).findFirst().orElse(null);
        // „Rettungswache und Bergwacht Musterstadt“ ist eine Rettungswache mit Bergwacht.
        return "bergrettungswache".equals(found) && text.contains(" rettungswache") ? "rettungswache" : found;
    }

    /** „Bergwacht:“ mitten in der Liste sagt nur etwas über die Fahrzeuge darunter, nicht über die ganze Wache. */
    private static String withoutMountain(List<String> rows) {
        return rows.stream().filter(r -> !MOUNTAIN_HEAD.matcher(r).matches()).collect(Collectors.joining(" "));
    }

    private static String staffing(BuildingType type, String all) {
        String text = " " + all + " ";
        String kind = type.extensions().stream().filter(Catalog.Extension::atBuild)
                .filter(e -> text.contains(" " + String.join(" ", tokens(e.name())) + " ") || e.key().equals("werkfeuerwehr") && text.contains(" wf "))
                .map(Catalog.Extension::key).findFirst().orElse(null);
        if (kind != null) {
            return kind;
        }
        if (!type.capacity().volunteerOption()) {
            return "PROFESSIONAL";
        }
        if (text.contains("berufsfeuerwehr") || text.contains(" bf ") || text.contains(" furw ") || text.contains("hauptamtlich")) {
            return "PROFESSIONAL";
        }
        return "VOLUNTEER";
    }

    /** Die erste Zeile, die wie eine Wache klingt, sonst ein Vorschlag. */
    private String name(List<String> rows, BuildingType type) {
        return rows.stream().limit(15).filter(r -> r.length() >= 4 && r.length() <= 60 && !VEHICLE_LIKE.matcher(r).find() && !MOUNTAIN_HEAD.matcher(r).matches())
                .filter(r -> hint(" " + String.join(" ", tokens(r)) + " ") != null || Stream.of("wache", "luftrettung").anyMatch(r.toLowerCase(Locale.GERMAN)::contains)).findFirst().orElse(type.name());
    }

    private static List<Entry> entries(List<String> rows) {
        return sections(joined(rows)).stream().map(line -> {
            // „MTW/MTF“ nennt dasselbe Fahrzeug zweimal und meint nicht die Medizinische Task Force.
            String row = line.text.replaceAll("(?i)\\b(MTW|MTF)\\s*/\\s*(?:MTW|MTF)\\b", "$1");
            int count = 1;
            String rest = LineTimes.without(DRIVE.matcher(row).replaceAll(" ")).strip();
            Matcher front = FRONT_COUNT.matcher(rest);
            Matcher back = BACK_COUNT.matcher(rest);
            if (front.find()) {
                count = Integer.parseInt(front.group(1));
                rest = rest.substring(front.end());
            } else if (back.find()) {
                count = Integer.parseInt(Stream.of(1, 2, 3).map(back::group).filter(Objects::nonNull).findFirst().orElse("1"));
                rest = rest.substring(0, back.start());
            }
            // Außer Dienst gestellte Fahrzeuge stehen zwar noch in der Liste, aber nicht mehr in der Halle.
            boolean retired = line.duty == Duty.RETIRED || RETIRED.matcher(row).find();
            List<String> words = retired ? List.of() : tokens(FORMER.matcher(rest).replaceAll(" "));
            List<String> full = retired ? List.of() : tokens(FORMER.matcher(LineTimes.withoutOthers(DRIVE.matcher(row).replaceAll(" "))).replaceAll(" "));
            int pieces = Math.max(1, Math.min(MAX_COUNT, count));
            return new Entry(row.length() > 120 ? row.substring(0, 119) + "…" : row, words, full, pieces,
                    line.duty != Duty.RETIRED && VEHICLE_LIKE.matcher(row).find(), LineTimes.of(row).below(line.duty == Duty.RESERVE, line.duty == Duty.JUMP), line.section, line.mountain, ListedCallsigns.of(row, pieces));
        }).toList();
    }

    /** Merkt sich zu jeder Zeile die Überschriften darüber. Ob sie dorthin gehört, zeigt sich erst beim Vergleich mit den Bezeichnungen. */
    private static List<Row> sections(List<String> rows) {
        List<Row> result = new ArrayList<>();
        Section section = null;
        Duty duty = null;
        boolean mountain = false;
        for (String row : rows) {
            Matcher alpine = MOUNTAIN_HEAD.matcher(row);
            if (alpine.matches()) {
                section = null;
                duty = null;
                String rest = alpine.group(1);
                mountain = rest == null || rest.isBlank();
                if (!mountain) {
                    for (String part : PART.split(AND_MORE.matcher(rest).replaceAll(""))) {
                        add(result, part, null, null, true);
                    }
                }
                continue;
            }
            Matcher service = DUTY_HEAD.matcher(row);
            // „außer Dienst“ allein in einer Zeile ist meistens der Zustand des Fahrzeugs darüber. Als Überschrift ließe es alles darunter weg.
            if (service.matches() && (service.group(3) == null || service.group(4) != null)) {
                section = null;
                mountain = false;
                duty = service.group(1) != null ? Duty.RESERVE : service.group(2) != null ? Duty.JUMP : Duty.RETIRED;
                String rest = service.group(4);
                if (rest != null && !rest.isBlank()) {
                    // „Reserve: HLF 10, RTW“ steht in einer Zeile, danach geht es normal weiter.
                    for (String part : PART.split(AND_MORE.matcher(rest).replaceAll(""))) {
                        add(result, part, null, duty, false);
                    }
                    duty = null;
                }
                continue;
            }
            Matcher head = SECTION.matcher(row);
            if (head.matches()) {
                Form form = head.group(1) != null ? Form.RC : head.group(2) != null ? Form.AB : Form.ANH;
                String rest = head.group(4);
                section = new Section(form, rest != null);
                duty = rest == null ? duty : null;
                mountain = false;
                if (rest != null && !rest.isBlank()) {
                    // „Rollcontainer: Atemschutz, Licht, Hochwasser“ steht in einer Zeile.
                    for (String part : PART.split(AND_MORE.matcher(rest).replaceAll(""))) {
                        // Eigene Überschrift je Teil, damit ein unbekannter die übrigen nicht mitnimmt.
                        add(result, part, new Section(form, true), null, false);
                    }
                    section = null;
                }
                continue;
            }
            if (row.endsWith(":") || row.length() > MAX_CONTENT || GOODS_END.matcher(row).matches()) {
                section = null;
            }
            // Eine andere Überschrift oder ein Fahrzeug mit eigener Dienstzeit wie „RTW (24 h)“ gehört nicht mehr zur Reserve.
            if (row.endsWith(":") || OTHER_HEAD.matcher(row).find() || GOODS_END.matcher(row).matches() || duty != null && duty != Duty.RETIRED && LineTimes.of(row).staffed()) {
                duty = null;
            }
            if (row.endsWith(":") || row.length() > MAX_CONTENT || OTHER_HEAD.matcher(row).find() || GOODS_END.matcher(row).matches()) {
                mountain = false;
            }
            add(result, section == null ? row : AND_MORE.matcher(row).replaceAll(""), section, duty, mountain);
        }
        return result;
    }

    private static void add(List<Row> rows, String text, Section section, Duty duty, boolean mountain) {
        if (!text.isBlank()) {
            rows.add(new Row(text.strip(), section, duty, mountain));
        }
    }

    /** Eine Klammer allein in einer Zeile gehört zum Fahrzeug darüber, wenn sie nur etwas zum Dienst sagt: „(Springerbesatzung von BF-RTW)“. */
    private static List<String> joined(List<String> rows) {
        List<String> result = new ArrayList<>();
        for (String row : rows) {
            int last = result.size() - 1;
            if (last >= 0 && LineTimes.without(row).isBlank() && (LineTimes.others(row) || !VEHICLE_LIKE.matcher(row).find()) && VEHICLE_LIKE.matcher(result.get(last)).find() && result.get(last).length() + row.length() < MAX_ROW) {
                result.set(last, result.get(last) + " " + row);
            } else {
                result.add(row);
            }
        }
        return result;
    }

    private static List<Line> lines(List<Entry> entries, List<Alias> aliases) {
        List<Line> result = new ArrayList<>();
        Section over = null;
        for (Entry entry : entries) {
            Section section = entry.section == over ? null : entry.section;
            Alias hit = section == null ? null : inside(entry.words, section.form, aliases);
            boolean within = hit != null;
            if (hit == null) {
                hit = match(entry.words, aliases);
                hit = hit == null ? match(entry.full, aliases) : hit;
                if (entry.mountain) {
                    boolean trailer = entry.words.stream().anyMatch(TRAILER_WORDS::contains);
                    Alias alpine = trailer ? null : alpine(entry.words, aliases);
                    // „Anhänger Quad“ ist kein Quad, den Anhänger ordnet der Spieler selbst zu.
                    // „MTW“ oder „MZF“ meint hier das Fahrzeug der Bergwacht, nicht das des Sanitätsdienstes.
                    boolean general = hit != null && hit.tokens.size() == 1 && MOUNTAIN_WORDS.get("bergrettungsfahrzeug").contains(hit.tokens.get(0));
                    hit = trailer || hit == null || alpine != null && (general || alpine.key.equals(hit.key)) ? alpine : hit;
                }
            }
            if (!within && section != null) {
                boolean complete = !entry.words.isEmpty() && section.form.words.contains(entry.words.get(0));
                within = hit == null && !entry.likely && section.firm && !entry.words.isEmpty();
                // Das nächste Fahrzeug beendet den Abschnitt, ohne Doppelpunkt auch jede andere Zeile.
                over = within || complete ? over : section;
            }
            if (hit != null || entry.likely || within || entry.mountain && !entry.words.isEmpty() && !CONTACT.matcher(entry.text).find()) {
                String text = within ? section.form.label() + " " + entry.text : entry.text;
                result.add(new Line(text, hit == null ? null : hit.key, entry.count, hit != null && hit.sure, entry.times.duty(), entry.times.reserve(), entry.times.note(), entry.callsigns));
            }
            if (result.size() >= MAX_LINES) {
                break;
            }
        }
        return result;
    }

    /** Steht von einem Boot nur der Name da, wird es ein Motorrettungsboot. Der Spieler sieht, dass es geraten ist, und kann es ändern. */
    private static Line unnamedBoat(Line line) {
        List<String> words = tokens(line.text);
        boolean boat = line.key == null ? !RETIRED.matcher(line.text).find() && BOAT.matcher(line.text).find() && !NO_BOAT.matcher(line.text).find()
                && !onTrailer(line) && words.stream().filter(w -> w.length() > 1 && !Character.isDigit(w.charAt(0))).count() <= MAX_BOAT_WORDS
                : line.key.equals("anh-rtb-1") && words.contains(RESCUE_BOAT) && words.stream().noneMatch(Set.of("rtb", "schlauchboot", "irb")::contains);
        return boat ? new Line(line.text, USUAL_BOAT, line.count, false, line.duty, line.reserve, line.note, line.callsigns) : line;
    }

    /** „MRB“ und „Anh-MRB“ sind Boot und Anhänger. Im Spiel ist das zusammen ein Stück. */
    private List<Line> boatsWithTrailers(List<Line> lines) {
        Set<String> boats = catalog.equipmentTypes().stream().filter(e -> "TRAILER".equals(e.kind().name())
                && StreamSupport.stream(e.capabilities().path("roles").spliterator(), false).anyMatch(r -> r.asText().equals("BOOT"))).map(Catalog.EquipmentType::key).collect(Collectors.toSet());
        List<Line> result = new ArrayList<>(lines);
        for (Line trailer : lines) {
            if (trailer.key == null || !boats.contains(trailer.key) || !onTrailer(trailer)) {
                continue;
            }
            // Ein Boot, das schon seinen Anhänger hat, nennt ihn in der Zeile und passt deshalb nicht noch einmal.
            for (int i = 0; i < result.size(); i++) {
                Line boat = result.get(i);
                if (trailer.key.equals(boat.key) && boat.count == trailer.count && !onTrailer(boat) && sameNumber(boat.text, trailer.text)) {
                    result.set(i, new Line(boat.text + " + " + trailer.text, boat.key, boat.count, boat.sure || trailer.sure && !BOAT.matcher(boat.text).find(), boat.duty, boat.reserve, boat.note, boat.callsigns));
                    result.remove(trailer);
                    break;
                }
            }
        }
        return result;
    }

    /** „MZB 1“ und „FwA-MZB 2“ gehören nicht zusammen. Ohne Nummer in einer der Zeilen passt es. */
    private static boolean sameNumber(String boat, String trailer) {
        Matcher first = LAST_NUMBER.matcher(boat);
        Matcher second = LAST_NUMBER.matcher(trailer);
        return !first.find() || !second.find() || first.group(1).equals(second.group(1));
    }

    private static boolean onTrailer(Line line) {
        return tokens(line.text).stream().anyMatch(TRAILER_WORDS::contains);
    }

    /** Was unter „Bergwacht:“ nur mit Marke oder Sammelbegriff dasteht. */
    private static Alias alpine(List<String> words, List<Alias> aliases) {
        return MOUNTAIN_WORDS.entrySet().stream().filter(e -> words.stream().anyMatch(e.getValue()::contains))
                .flatMap(e -> aliases.stream().filter(a -> a.key.equals(e.getKey())).limit(1)).findFirst().map(a -> new Alias(a.tokens, a.key, true)).orElse(null);
    }

    /** Mit dem Kürzel der Überschrift davor muss die Bezeichnung gleich am Anfang passen. */
    private static Alias inside(List<String> words, Form form, List<Alias> aliases) {
        if (words.isEmpty() || form.words.contains(words.get(0))) {
            return null;
        }
        return aliases.stream().filter(a -> a.tokens.size() > 1 && a.tokens.size() <= words.size() + 1 && form.words.contains(a.tokens.get(0))
                && words.subList(0, a.tokens.size() - 1).equals(a.tokens.subList(1, a.tokens.size()))).findFirst().orElse(null);
    }

    /** Die längste passende Bezeichnung, damit „LF 20 KatS“ nicht als „LF 20“ gilt. */
    private static Alias match(List<String> words, List<Alias> aliases) {
        Set<String> known = Set.copyOf(words);
        for (Alias alias : aliases) {
            if (!known.contains(alias.tokens.get(0))) {
                continue;
            }
            for (int i = 0; i + alias.tokens.size() <= words.size(); i++) {
                if (words.subList(i, i + alias.tokens.size()).equals(alias.tokens)) {
                    return alias;
                }
            }
        }
        return null;
    }

    /** Bezeichnungen für alles, was es in diesem Gebäude mit allen Ausbauten gibt, die längsten zuerst und allgemeine Wörter ganz am Ende. */
    private List<Alias> aliases(BuildingType type) {
        Map<List<String>, Alias> found = new HashMap<>();
        catalog.vehicleTypes().stream().filter(v -> v.active() && v.allowedBuildings().contains(type.key()))
                .forEach(v -> add(found, v.key(), v.shortName(), v.name()));
        catalog.equipmentTypes().stream().filter(e -> e.active() && e.allowedBuildings().contains(type.key()))
                .forEach(e -> add(found, e.key(), e.shortName(), e.name()));
        return found.values().stream().sorted(Comparator.comparing(Alias::general)
                .thenComparing(Comparator.comparingInt(Alias::length).reversed()).thenComparing(Alias::key)).toList();
    }

    private void add(Map<List<String>, Alias> found, String key, String shortName, String name) {
        put(found, new Alias(tokens(shortName), key, true), true);
        put(found, new Alias(tokens(name), key, true), true);
        // Listen kürzen gern nur das erste Wort: „AB-Atem- und Strahlenschutz“, „FwA-Mehrzweckboot“.
        SHORT_FORMS.forEach((word, forms) -> {
            if (name.startsWith(word + " ")) {
                forms.forEach(form -> put(found, new Alias(tokens(form + name.substring(word.length())), key, true), false));
            }
        });
        for (String other : others.getOrDefault(key, List.of())) {
            List<String> tokens = tokens(other);
            // Ein einzelnes Kürzel wie „LF“ kann vieles sein. „MZF“ meint in einem Gebäude des Rettungsdienstes aber genau das „MZF SAN“, „MTW“ bei der Wasserrettung den „MTW WR“.
            boolean sure = tokens.size() > 1 || other.length() > 6 || shortName.equals(other + " SAN") || shortName.equals(other + " WR");
            Alias alias = new Alias(tokens, key, sure);
            put(found, alias.general() ? new Alias(tokens, key, false) : alias, false);
        }
    }

    /** Der eigene Name eines Typs geht vor einer anderen Schreibweise. */
    private static void put(Map<List<String>, Alias> found, Alias alias, boolean own) {
        if (!alias.tokens.isEmpty()) {
            if (own) {
                found.put(alias.tokens, alias);
            } else {
                found.putIfAbsent(alias.tokens, alias);
            }
        }
    }

    private static String clean(String row) {
        // Gekürzt wird zuerst, damit keine überlange Zeile die Suche ausbremst.
        String start = row.length() > MAX_ROW ? row.substring(0, MAX_ROW) : row;
        String plain = start.replaceAll("[\\p{Cntrl}\\s\\u00a0]+", " ").replaceAll("[\\u2010-\\u2012\\u2212]", "-").replaceAll("^[\\s•·*–-]+", "").strip();
        return LONG_DASH.matcher(plain).replaceAll(m -> m.group().replaceAll("[–—]", "-"));
    }

    /** Kleinbuchstaben ohne Umlaute, an Sonderzeichen und zwischen Buchstaben und Ziffern getrennt: „HLF20/16“ → hlf, 20, 16. */
    static List<String> tokens(String text) {
        String plain = text.toLowerCase(Locale.GERMAN).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
        plain = Normalizer.normalize(plain, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replaceAll("(?<=[a-z])(?=\\d)|(?<=\\d)(?=[a-z])", " ");
        return Pattern.compile("[^a-z0-9]+").splitAsStream(plain).filter(t -> !t.isEmpty()).toList();
    }
}
