package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.missions.Puzzles.Patient;
import de.leitstellelive.missions.Puzzles.Puzzle;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class PuzzlesTest {

    private static final int ROUNDS = 40;

    /** Probiert alle Möglichkeiten durch, die Sperren zu setzen. */
    private static boolean solvable(Puzzle puzzle, int barriers) {
        List<Integer> streets = IntStream.range(0, puzzle.cells().size()).filter(i -> puzzle.cells().get(i) == 0).boxed().toList();
        return search(puzzle, streets, 0, new ArrayList<>(), barriers);
    }

    private static boolean search(Puzzle puzzle, List<Integer> streets, int from, List<Integer> chosen, int left) {
        if (Puzzles.isSolved(puzzle, chosen)) {
            return true;
        }
        for (int i = from; left > 0 && i < streets.size(); i++) {
            chosen.add(streets.get(i));
            if (search(puzzle, streets, i + 1, chosen, left - 1)) {
                return true;
            }
            chosen.remove(chosen.size() - 1);
        }
        return false;
    }

    @Test
    void cordonsNeedExactlyTheAllowedBarriers() {
        for (int seed = 0; seed < ROUNDS; seed++) {
            Puzzle puzzle = Puzzles.create(PuzzleKind.CORDON, new Random(seed));
            assertThat(puzzle.limit()).isBetween(3, 5);
            if (puzzle.limit() < 5) {
                assertThat(solvable(puzzle, puzzle.limit())).as("Aufgabe %s", seed).isTrue();
                assertThat(solvable(puzzle, puzzle.limit() - 1)).as("Aufgabe %s", seed).isFalse();
            }
            int danger = puzzle.cells().indexOf(2);
            assertThat(Puzzles.isSolved(puzzle, List.of(danger))).isFalse();
            assertThat(Puzzles.isSolved(puzzle, List.of(danger - 1, danger + 1, danger - 7, danger + 7))).isFalse();
            assertThat(Puzzles.isSolved(puzzle, List.of(-1, 99))).isFalse();
        }
    }

    @Test
    void pipesStartDryAndCanBeConnected() {
        for (int seed = 0; seed < ROUNDS; seed++) {
            Puzzle puzzle = Puzzles.create(PuzzleKind.PIPES, new Random(seed));
            assertThat(Puzzles.isSolved(puzzle, puzzle.cells().stream().map(c -> 0).toList())).isFalse();
            assertThat(Puzzles.isSolved(puzzle, List.of())).isFalse();
            assertThat(connects(puzzle, 0, 3, new ArrayList<>(List.of()), new int[20])).as("Aufgabe %s", seed).isTrue();
        }
    }

    /** Sucht einen Weg, bei dem sich jedes Stück passend drehen lässt. {@code entry} ist die Seite, von der das Wasser kommt. */
    private static boolean connects(Puzzle puzzle, int cell, int entry, List<Integer> path, int[] turns) {
        if (path.contains(cell)) {
            return false;
        }
        path.add(cell);
        int[][] sides = {{-1, 0}, {0, 1}, {1, 0}, {0, -1}};
        for (int turn = 0; turn < 4; turn++) {
            int open = Puzzles.turn(puzzle.cells().get(cell), turn);
            if ((open & 1 << entry) == 0) {
                continue;
            }
            turns[cell] = turn;
            if (cell == 19 && (open & 2) != 0) {
                List<Integer> answer = IntStream.of(turns).boxed().toList();
                if (Puzzles.isSolved(puzzle, answer)) {
                    return true;
                }
            }
            for (int side = 0; side < 4; side++) {
                int r = cell / 5 + sides[side][0];
                int c = cell % 5 + sides[side][1];
                if (side != entry && (open & 1 << side) != 0 && r >= 0 && c >= 0 && r < 4 && c < 5
                        && connects(puzzle, r * 5 + c, (side + 2) % 4, path, turns)) {
                    return true;
                }
            }
        }
        path.remove(path.size() - 1);
        return false;
    }

    @Test
    void triageFollowsThePrintedRules() {
        assertThat(new Patient("A", "blutet", true, 40, false, false).category()).isEqualTo(3);
        assertThat(new Patient("A", "blutet", false, 31, true, true).category()).isEqualTo(1);
        assertThat(new Patient("A", "blutet", false, 20, false, true).category()).isEqualTo(1);
        assertThat(new Patient("A", "blutet", false, 20, true, false).category()).isEqualTo(1);
        assertThat(new Patient("A", "blutet", false, 20, true, true).category()).isEqualTo(2);
        for (int seed = 0; seed < ROUNDS; seed++) {
            Puzzle puzzle = Puzzles.create(PuzzleKind.TRIAGE, new Random(seed));
            List<Integer> right = puzzle.people().stream().map(Patient::category).toList();
            assertThat(right).hasSize(6).contains(1, 2, 3);
            assertThat(Puzzles.isSolved(puzzle, right)).isTrue();
            assertThat(Puzzles.isSolved(puzzle, List.of(1, 1, 1, 1, 1, 1))).isFalse();
        }
    }

    @Test
    void theSearchedFieldIsAlwaysFoundInTime() {
        for (int seed = 0; seed < 200; seed++) {
            Puzzle puzzle = Puzzles.create(PuzzleKind.SEARCH, new Random(seed));
            List<Integer> left = new ArrayList<>(IntStream.range(0, 64).boxed().toList());
            int probes = 0;
            boolean found = false;
            // Zuerst eine Ecke, dann die daneben. Danach bleiben nur noch wenige Felder.
            for (int cell : List.of(0, 7)) {
                probes++;
                found |= Puzzles.isSolved(puzzle, List.of(cell));
                int away = Puzzles.distance(puzzle, cell);
                left.removeIf(c -> Math.abs(c / 8 - cell / 8) + Math.abs(c % 8 - cell % 8) != away);
            }
            assertThat(left).hasSizeLessThanOrEqualTo(Puzzles.SEARCH_PROBES - probes);
            assertThat(found || left.contains(puzzle.target())).isTrue();
        }
    }
}
