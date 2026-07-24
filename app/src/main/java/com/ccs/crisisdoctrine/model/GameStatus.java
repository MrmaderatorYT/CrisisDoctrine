package com.ccs.crisisdoctrine.model;

/** Campaign outcome. Anything but {@link #RUNNING} freezes the game into an epilogue. */
public enum GameStatus {
    RUNNING,
    /** Every insurgency eradicated and the nation stable. */
    VICTORY,
    /** Average stability collapsed. */
    DEFEAT_STABILITY,
    /** The advisor lost all political authority and was dismissed. */
    DEFEAT_AUTHORITY,
    /** Insurgents dominate most of the country. */
    DEFEAT_INSURGENCY;

    public boolean isGameOver() {
        return this != RUNNING;
    }
}
