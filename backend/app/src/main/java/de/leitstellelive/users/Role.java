package de.leitstellelive.users;

/** Ränge im Team, von unten nach oben. Namen und Farben sind Vorgaben, der Owner kann sie ändern. */
public enum Role {
    PLAYER("Spieler", "#9E9E9E"),
    TRIAL_SUPPORT("Supporter auf Probe", "#80CBC4"),
    SUPPORT("Supporter", "#26A69A"),
    SENIOR_SUPPORT("Erfahrener Supporter", "#00897B"),
    DESIGNER("Grafikteam", "#F06292"),
    CONTENT_EDITOR("Content-Editor", "#BA68C8"),
    CONTENT_LEAD("Content-Leitung", "#8E24AA"),
    EVENT_MANAGER("Eventteam", "#FF8A65"),
    COMMUNITY_MANAGER("Community-Management", "#4FC3F7"),
    TRIAL_MODERATOR("Moderator auf Probe", "#FFF176"),
    MODERATOR("Moderator", "#F2C311"),
    SENIOR_MODERATOR("Erfahrener Moderator", "#FFA000"),
    HEAD_MODERATOR("Moderationsleitung", "#EF6C00"),
    DEVELOPER("Entwicklung", "#64B5F6"),
    ADMIN("Admin", "#EF5350"),
    HEAD_ADMIN("Leitender Admin", "#E53935"),
    DEPUTY_OWNER("Stellvertretende Projektleitung", "#D32F2F"),
    OWNER("Owner", "#E3141B");

    private final String label;
    private final String color;

    Role(String label, String color) {
        this.label = label;
        this.color = color;
    }

    /** Rang eines Teammitglieds für andere Spieler, {@code null} bei Spielern oder wenn das Team verborgen bleibt. */
    public static Role visible(String name, boolean shown) {
        Role role = valueOf(name);
        return shown && role.isStaff() ? role : null;
    }

    public String label() {
        return label;
    }

    public String color() {
        return color;
    }

    public boolean isStaff() {
        return this != PLAYER;
    }
}
