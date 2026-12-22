package de.leitstellelive.users;

public enum Role {
    PLAYER, SUPPORT, CONTENT_EDITOR, MODERATOR, ADMIN, OWNER;

    public boolean isStaff() {
        return this != PLAYER;
    }
}
