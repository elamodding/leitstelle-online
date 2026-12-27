package de.leitstellelive.missions;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Die Aufgaben der Lagetafel: erzeugen und prüfen. Jede ist lösbar, und was gelöst ist, entscheidet nur der Server.
 */
final class Puzzles {

    /** Kantenlänge des Straßennetzes beim Absperren. */
    static final int STREETS = 7;
    static final int PIPE_ROWS = 4;
    static final int PIPE_COLUMNS = 5;
    static final int SEARCH_SIZE = 8;
    static final int SEARCH_PROBES = 5;
    private static final int PATIENTS = 6;
    private static final int[][] SIDES = {{-1, 0}, {0, 1}, {1, 0}, {0, -1}};

    /**
     * Was von einer Aufgabe gespeichert wird. Ungenutztes fehlt.
     *
     * @param cells  Absperren: 0 Straße, 1 Haus, 2 Gefahr, 3 zu nah. Leitung: offene Seiten je Stück als Bits (oben 1, rechts 2, unten 4, links 8)
     * @param limit  Absperren: so viele Sperren. Suche: so viele Trupps
     * @param people Sichtung
     * @param target Suche: das gesuchte Feld, geht nie an den Client
     * @param probes Suche: abgesuchte Felder
     */
    record Puzzle(PuzzleKind kind, List<Integer> cells, int limit, List<Patient> people, Integer target, List<Integer> probes) {

        Puzzle probed(int cell) {
            List<Integer> all = new ArrayList<>(probes);
            all.add(cell);
            return new Puzzle(kind, cells, limit, people, target, List.copyOf(all));
        }
    }

    /**
     * @param name    zum Beispiel „Frau, etwa 40“
     * @param finding Verletzung, die auch in die Irre führen kann
     * @param walks   kann selbst gehen
     * @param breaths Atemzüge je Minute
     * @param pulse   Puls am Handgelenk tastbar
     * @param answers folgt einfachen Aufforderungen
     */
    record Patient(String name, String finding, boolean walks, int breaths, boolean pulse, boolean answers) {

        /** 1 rot, 2 gelb, 3 grün. Die Regeln stehen auch auf der Karte im Spiel. */
        int category() {
            return walks ? 3 : breaths > 30 || breaths < 10 || !pulse || !answers ? 1 : 2;
        }
    }

    private Puzzles() {
    }

    static Puzzle create(PuzzleKind kind, Random random) {
        return switch (kind) {
            case CORDON -> cordon(random);
            case PIPES -> pipes(random);
            case TRIAGE -> triage(random);
            case SEARCH -> new Puzzle(kind, List.of(), SEARCH_PROBES, List.of(), random.nextInt(SEARCH_SIZE * SEARCH_SIZE), List.of());
        };
    }

    /** Eine Suche prüft jedes Feld einzeln, hier zählt das letzte. */
    static boolean isSolved(Puzzle puzzle, List<Integer> answer) {
        return switch (puzzle.kind) {
            case CORDON -> answer.size() <= puzzle.limit && Set.copyOf(answer).stream().allMatch(c -> c >= 0 && c < puzzle.cells.size() && puzzle.cells.get(c) == 0)
                    && !reaches(puzzle.cells, Set.copyOf(answer));
            case PIPES -> answer.size() == puzzle.cells.size() && answer.stream().allMatch(t -> t >= 0 && t < 4) && flows(turned(puzzle.cells, answer));
            case TRIAGE -> answer.equals(puzzle.people.stream().map(Patient::category).toList());
            case SEARCH -> !answer.isEmpty() && answer.get(answer.size() - 1).equals(puzzle.target);
        };
    }

    /** Wie viele Felder es von hier noch sind, waagerecht und senkrecht gezählt. */
    static int distance(Puzzle puzzle, int cell) {
        return Math.abs(cell / SEARCH_SIZE - puzzle.target / SEARCH_SIZE) + Math.abs(cell % SEARCH_SIZE - puzzle.target % SEARCH_SIZE);
    }

    // Absperren

    private static Puzzle cordon(Random random) {
        while (true) {
            Integer[] cells = new Integer[STREETS * STREETS];
            for (int i = 0; i < cells.length; i++) {
                cells[i] = random.nextInt(100) < 34 ? 1 : 0;
            }
            int row = 2 + random.nextInt(STREETS - 4);
            int column = 2 + random.nextInt(STREETS - 4);
            for (int r = row - 1; r <= row + 1; r++) {
                for (int c = column - 1; c <= column + 1; c++) {
                    int cell = r * STREETS + c;
                    boolean side = r == row || c == column;
                    if (side) {
                        // Direkt daneben ist es zu gefährlich, dort darf niemand stehen.
                        cells[cell] = 3;
                    }
                }
            }
            cells[row * STREETS + column] = 2;
            List<Integer> list = List.of(cells);
            int least = leastBarriers(list);
            if (least >= 3 && least <= 5) {
                return new Puzzle(PuzzleKind.CORDON, list, least, List.of(), null, List.of());
            }
        }
    }

    private static List<Integer> beside(int cell) {
        List<Integer> result = new ArrayList<>(4);
        for (int[] side : SIDES) {
            int r = cell / STREETS + side[0];
            int c = cell % STREETS + side[1];
            if (r >= 0 && r < STREETS && c >= 0 && c < STREETS) {
                result.add(r * STREETS + c);
            }
        }
        return result;
    }

    private static boolean isEdge(int cell) {
        int r = cell / STREETS;
        int c = cell % STREETS;
        return r == 0 || c == 0 || r == STREETS - 1 || c == STREETS - 1;
    }

    /** Kommt vom Rand noch jemand bis zur Gefahrenstelle? */
    private static boolean reaches(List<Integer> cells, Set<Integer> barriers) {
        Set<Integer> seen = new HashSet<>();
        Deque<Integer> open = new ArrayDeque<>();
        open.add(cells.indexOf(2));
        while (!open.isEmpty()) {
            int cell = open.poll();
            if (cells.get(cell) == 1 || barriers.contains(cell) || !seen.add(cell)) {
                continue;
            }
            if (isEdge(cell)) {
                return true;
            }
            open.addAll(beside(cell));
        }
        return false;
    }

    /**
     * Kleinste Zahl von Sperren, die reicht: So viele Wege vom Rand zur Gefahrenstelle gibt es, die sich keine Kreuzung teilen.
     * Jede Kreuzung ist dafür in Eingang und Ausgang zerlegt und lässt nur einen Weg durch.
     */
    private static int leastBarriers(List<Integer> cells) {
        int count = cells.size();
        int target = 2 * count;
        int[][] free = new int[target + 1][target + 1];
        int many = 100;
        for (int cell = 0; cell < count; cell++) {
            if (cells.get(cell) == 1) {
                continue;
            }
            free[cell][cell + count] = cells.get(cell) == 0 ? 1 : many;
            if (isEdge(cell)) {
                free[cell + count][target] = many;
            }
            for (int next : beside(cell)) {
                if (cells.get(next) != 1) {
                    free[cell + count][next] = many;
                }
            }
        }
        int source = cells.indexOf(2);
        int flow = 0;
        while (flow < many) {
            int[] from = new int[target + 1];
            Arrays.fill(from, -1);
            from[source] = source;
            Deque<Integer> open = new ArrayDeque<>(List.of(source));
            while (!open.isEmpty() && from[target] < 0) {
                int node = open.poll();
                for (int next = 0; next <= target; next++) {
                    if (free[node][next] > 0 && from[next] < 0) {
                        from[next] = node;
                        open.add(next);
                    }
                }
            }
            if (from[target] < 0) {
                return flow;
            }
            int least = many;
            for (int node = target; node != source; node = from[node]) {
                least = Math.min(least, free[from[node]][node]);
            }
            for (int node = target; node != source; node = from[node]) {
                free[from[node]][node] -= least;
                free[node][from[node]] += least;
            }
            flow += least;
        }
        return flow;
    }

    // Wasserleitung. Sie beginnt links oben und endet rechts unten.

    private static Puzzle pipes(Random random) {
        while (true) {
            int[] open = new int[PIPE_ROWS * PIPE_COLUMNS];
            List<Integer> path = path(random);
            if (path.size() < PIPE_COLUMNS + PIPE_ROWS) {
                continue;
            }
            open[path.get(0)] |= 8;
            open[path.get(path.size() - 1)] |= 2;
            for (int i = 1; i < path.size(); i++) {
                int side = side(path.get(i - 1), path.get(i));
                open[path.get(i - 1)] |= 1 << side;
                open[path.get(i)] |= 1 << (side + 2) % 4;
            }
            int[] shapes = {5, 3, 7};
            List<Integer> cells = new ArrayList<>();
            for (int shape : open) {
                int piece = shape == 0 ? shapes[random.nextInt(shapes.length)] : shape;
                cells.add(turn(piece, random.nextInt(4)));
            }
            if (!flows(cells)) {
                return new Puzzle(PuzzleKind.PIPES, List.copyOf(cells), 0, List.of(), null, List.of());
            }
        }
    }

    /** Zufälliger Weg ohne Kreuzung von links oben nach rechts unten. */
    private static List<Integer> path(Random random) {
        List<Integer> path = new ArrayList<>(List.of(0));
        while (path.get(path.size() - 1) != PIPE_ROWS * PIPE_COLUMNS - 1) {
            int cell = path.get(path.size() - 1);
            List<Integer> next = new ArrayList<>();
            for (int side = 0; side < 4; side++) {
                int beside = pipeBeside(cell, side);
                if (beside >= 0 && !path.contains(beside)) {
                    next.add(beside);
                }
            }
            if (next.isEmpty()) {
                return List.of();
            }
            path.add(next.get(random.nextInt(next.size())));
        }
        return path;
    }

    private static int pipeBeside(int cell, int side) {
        int r = cell / PIPE_COLUMNS + SIDES[side][0];
        int c = cell % PIPE_COLUMNS + SIDES[side][1];
        return r < 0 || c < 0 || r >= PIPE_ROWS || c >= PIPE_COLUMNS ? -1 : r * PIPE_COLUMNS + c;
    }

    private static int side(int from, int to) {
        for (int side = 0; side < 4; side++) {
            if (pipeBeside(from, side) == to) {
                return side;
            }
        }
        throw new IllegalArgumentException(from + " und " + to + " liegen nicht nebeneinander.");
    }

    /** Dreht ein Stück im Uhrzeigersinn. */
    static int turn(int open, int turns) {
        return (open << turns | open >> 4 - turns) & 15;
    }

    private static List<Integer> turned(List<Integer> cells, List<Integer> turns) {
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            result.add(turn(cells.get(i), turns.get(i)));
        }
        return result;
    }

    static boolean flows(List<Integer> cells) {
        if ((cells.get(0) & 8) == 0) {
            return false;
        }
        Set<Integer> wet = new HashSet<>();
        Deque<Integer> open = new ArrayDeque<>(List.of(0));
        while (!open.isEmpty()) {
            int cell = open.poll();
            if (!wet.add(cell)) {
                continue;
            }
            for (int side = 0; side < 4; side++) {
                int next = pipeBeside(cell, side);
                if (next >= 0 && (cells.get(cell) & 1 << side) != 0 && (cells.get(next) & 1 << (side + 2) % 4) != 0) {
                    open.add(next);
                }
            }
        }
        int last = cells.size() - 1;
        return wet.contains(last) && (cells.get(last) & 2) != 0;
    }

    // Sichtung

    private static final List<String> NAMES = List.of("Frau, etwa 30", "Mann, etwa 50", "Junge, etwa 12", "Frau, etwa 70", "Mann, etwa 25", "Mädchen, etwa 15",
            "Mann, etwa 65", "Frau, etwa 45", "Mann, etwa 35", "Frau, etwa 20");
    private static final List<String> MILD = List.of("weint und zittert", "Schürfwunden an den Händen", "Platzwunde an der Stirn, blutet stark", "verstauchter Knöchel", "hustet, Ruß im Gesicht", "Schnitt am Unterarm");
    private static final List<String> SERIOUS = List.of("Unterschenkel steht schief", "Schmerzen im Rücken, bewegt sich nicht", "großflächige Prellung am Becken", "Verbrennung am Arm", "ruhig, sagt kaum etwas",
            "hält sich den Bauch", "Tuch um den Oberschenkel gebunden");

    private static Puzzle triage(Random random) {
        List<String> names = new ArrayList<>(NAMES);
        List<String> mild = new ArrayList<>(MILD);
        List<String> serious = new ArrayList<>(SERIOUS);
        Collections.shuffle(names, random);
        Collections.shuffle(mild, random);
        Collections.shuffle(serious, random);
        List<Patient> people = new ArrayList<>();
        for (int i = 0; i < PATIENTS; i++) {
            // Von jeder Stufe mindestens einer.
            int category = i < 3 ? i + 1 : 1 + random.nextInt(3);
            int trouble = random.nextInt(3);
            boolean red = category == 1;
            int breaths = red && trouble == 0 ? random.nextBoolean() ? 32 + random.nextInt(8) : 6 + random.nextInt(3) : 14 + random.nextInt(14);
            String finding = category == 3 ? mild.remove(mild.size() - 1) : serious.remove(serious.size() - 1);
            people.add(new Patient(names.get(i), finding, category == 3, breaths, !(red && trouble == 1), !(red && trouble == 2)));
        }
        Collections.shuffle(people, random);
        return new Puzzle(PuzzleKind.TRIAGE, List.of(), 0, List.copyOf(people), null, List.of());
    }
}
