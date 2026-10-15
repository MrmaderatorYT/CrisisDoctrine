package com.ccs.crisisdoctrine.model;

/** Campaign outcome. Anything but {@link #RUNNING} freezes the game into an epilogue. */
public enum GameStatus {
    RUNNING,
    /** The republic holds because the insurgency was crushed. */
    VICTORY_MILITARY,
    /** The republic holds because legitimacy and stability carried it. */
    VICTORY_POLITICAL,
    /** The republic holds because the economy and debt were brought under control. */
    VICTORY_ECONOMIC,
    /** The republic holds because the foreign powers stood down. */
    VICTORY_DIPLOMATIC,
    /** Average stability collapsed. */
    DEFEAT_STABILITY,
    /** The advisor lost all political authority and was dismissed. */
    DEFEAT_AUTHORITY,
    /** Insurgents dominate most of the country. */
    DEFEAT_INSURGENCY,
    /** A quick campaign reached its deadline without achieving its scenario objective. */
    DEFEAT_OBJECTIVE;

    public boolean isGameOver() {
        return this != RUNNING;
    }
}
