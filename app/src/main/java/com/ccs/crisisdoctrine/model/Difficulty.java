package com.ccs.crisisdoctrine.model;

/**
 * Campaign difficulty: starting treasury and a global multiplier on insurgent
 * recruitment power. Picked at campaign start.
 */
public enum Difficulty {

    CADET("difficulty_cadet", "difficulty_cadet_desc", 1300.0, 0.85),
    ADVISOR("difficulty_advisor", "difficulty_advisor_desc", 1000.0, 1.0),
    MARSHAL("difficulty_marshal", "difficulty_marshal_desc", 800.0, 1.2);

    private final String nameKey;
    private final String descriptionKey;
    private final double startingTreasury;
    private final double insurgencyFactor;

    Difficulty(String nameKey, String descriptionKey,
               double startingTreasury, double insurgencyFactor) {
        this.nameKey = nameKey;
        this.descriptionKey = descriptionKey;
        this.startingTreasury = startingTreasury;
        this.insurgencyFactor = insurgencyFactor;
    }

    public String getNameKey() {
        return nameKey;
    }

    public String getDescriptionKey() {
        return descriptionKey;
    }

    public double getStartingTreasury() {
        return startingTreasury;
    }

    public double getInsurgencyFactor() {
        return insurgencyFactor;
    }
}
