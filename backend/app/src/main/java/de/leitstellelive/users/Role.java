package de.leitstellelive.users;

/**
 * Ränge im Team, von unten nach oben und nach Bereichen geordnet. Namen und Farben sind Vorgaben, der Owner kann sie ändern. In jedem
 * Bereich steht der Einstieg unten und die Leitung oben, die Farbe wird nach oben kräftiger.
 */
public enum Role {
    PLAYER("Spieler", "#9E9E9E", null),
    DESIGNER("Grafikteam", "#CE93D8", Area.CONTENT),
    CONTENT_EDITOR("Content-Team", "#AB47BC", Area.CONTENT),
    CONTENT_LEAD("Content-Leitung", "#7B1FA2", Area.CONTENT),
    EVENT_MANAGER("Eventteam", "#F48FB1", Area.COMMUNITY),
    COMMUNITY_MANAGER("Community-Leitung", "#D81B60", Area.COMMUNITY),
    TRIAL_SUPPORT("Test-Supporter", "#A5D6A7", Area.SUPPORT),
    SUPPORT("Supporter", "#66BB6A", Area.SUPPORT),
    SENIOR_SUPPORT("Senior-Supporter", "#388E3C", Area.SUPPORT),
    HEAD_SUPPORT("Support-Leitung", "#1B5E20", Area.SUPPORT),
    TRIAL_MODERATOR("Test-Moderator", "#FFE082", Area.MODERATION),
    MODERATOR("Moderator", "#FFC107", Area.MODERATION),
    SENIOR_MODERATOR("Senior-Moderator", "#FB8C00", Area.MODERATION),
    HEAD_MODERATOR("Moderations-Leitung", "#E65100", Area.MODERATION),
    DEVELOPER("Entwicklung", "#BDBDBD", Area.TECHNOLOGY),
    ADMIN("Admin", "#EF5350", Area.MANAGEMENT),
    HEAD_ADMIN("Admin-Leitung", "#E53935", Area.MANAGEMENT),
    DEPUTY_OWNER("Co-Owner", "#C62828", Area.MANAGEMENT),
    OWNER("Owner", "#E3141B", Area.MANAGEMENT);

    /** Bereiche des Teams. */
    public enum Area {
        CONTENT("Inhalte", "🎨"), COMMUNITY("Community", "🎉"), SUPPORT("Support", "🎧"), MODERATION("Moderation", "🛡️"),
        TECHNOLOGY("Technik", "🔧"), MANAGEMENT("Leitung und Administration", "👑");

        private final String label;
        private final String icon;

        Area(String label, String icon) {
            this.label = label;
            this.icon = icon;
        }

        /** Steht auf Discord vor dem Namen des Rangs. */
        public String icon() {
            return icon;
        }

        public String label() {
            return label;
        }
    }

    private final String label;
    private final String color;
    private final Area area;

    Role(String label, String color, Area area) {
        this.label = label;
        this.color = color;
        this.area = area;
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

    /** {@code null} bei Spielern */
    public Area area() {
        return area;
    }

    public boolean isStaff() {
        return this != PLAYER;
    }
}
