package de.leitstellelive.content;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Alter eines Patienten. */
public final class Age {

    public static final String PAEDIATRICS = "Pädiatrie";
    /** Hier werden nur Kinder und Jugendliche behandelt. */
    public static final String YOUTH_PSYCHIATRY = "Kinder- und Jugendpsychiatrie";
    public static final List<String> CHILDREN = List.of(PAEDIATRICS, YOUTH_PSYCHIATRY);
    public static final int ADULT = 18;
    private static final int OLDEST = 90;
    private static final int OLDEST_CHILD = 15;
    private static final int YOUNGEST_IN_PSYCHIATRY = 7;

    private Age() {
    }

    public static boolean forChildren(String department) {
        return department != null && CHILDREN.contains(department);
    }

    /**
     * Ein zufälliges Alter, das zur Fachabteilung passt.
     *
     * @param child auch ohne Fachabteilung für Kinder ein Kind
     * @param from  jüngstes Alter des Krankheitsbilds, {@code null} = ohne Grenze, ebenso {@code to}
     */
    public static int draw(String department, boolean child, Integer from, Integer to) {
        boolean teenager = YOUTH_PSYCHIATRY.equals(department);
        boolean young = child || forChildren(department);
        int least = !young ? ADULT : teenager ? YOUNGEST_IN_PSYCHIATRY : 1;
        int most = !young ? OLDEST : teenager ? ADULT - 1 : OLDEST_CHILD;
        if (from != null && (from > least || from == 0 && young)) {
            least = Math.min(from, most);
        }
        if (to != null && (!young || to < ADULT)) {
            most = to;
        }
        most = Math.max(least, most);
        return ThreadLocalRandom.current().nextInt(least, most + 1);
    }
}
