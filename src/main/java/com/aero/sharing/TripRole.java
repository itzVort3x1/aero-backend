package com.aero.sharing;

public enum TripRole {
    OWNER(4),
    EDITOR(3),
    COMMENTER(2),
    VIEWER(1);

    private final int level;

    TripRole(int level) {
        this.level = level;
    }

    public boolean allows(TripRole required) {
        return this.level >= required.level;
    }
}
