package com.ccs.crisisdoctrine.model;

/**
 * What the ground does to the war.
 *
 * <p>Every region was previously identical terrain, so the only thing distinguishing one from
 * another was its numbers — and numbers alone do not produce doctrine. Terrain gives each region a
 * character the player has to answer: mountains cannot be held by force, cities pay for themselves
 * and burn loudly, marshes swallow garrisons.</p>
 *
 * <p>The intended payoff is a region you genuinely cannot subdue militarily, which is what makes
 * negotiating a real strategy rather than a weaker version of winning.</p>
 */
public enum Terrain {

    /** Open ground: nothing helps, nothing hinders. */
    PLAINS("terrain_plains", 1.00, 1.00, 0.00),

    /** Broken ground, easy to disappear into. */
    HILLS("terrain_hills", 0.85, 0.95, 0.10),

    /** Suppression barely functions here. */
    MOUNTAINS("terrain_mountains", 0.65, 0.80, 0.25),

    /** Cover everywhere. */
    FOREST("terrain_forest", 0.75, 0.90, 0.20),

    /** Dense, rich, and politically loud. */
    URBAN("terrain_urban", 1.10, 1.30, 0.15),

    /** Long distances, thin population. */
    DESERT("terrain_desert", 0.90, 0.75, 0.05),

    /** Worse than mountains for a garrison, and poorer. */
    MARSH("terrain_marsh", 0.70, 0.70, 0.25),

    /** Ports and trade. */
    COAST("terrain_coast", 1.00, 1.15, 0.05);

    private final String nameKey;
    private final double suppressionFactor;
    private final double incomeFactor;
    private final double insurgentDefenceBonus;

    Terrain(String nameKey, double suppressionFactor, double incomeFactor,
            double insurgentDefenceBonus) {
        this.nameKey = nameKey;
        this.suppressionFactor = suppressionFactor;
        this.incomeFactor = incomeFactor;
        this.insurgentDefenceBonus = insurgentDefenceBonus;
    }

    public String getNameKey() {
        return nameKey;
    }

    /** Multiplies the suppression a garrison here projects. */
    public double getSuppressionFactor() {
        return suppressionFactor;
    }

    /** Multiplies the region's income. */
    public double getIncomeFactor() {
        return incomeFactor;
    }

    /** Added to insurgent recruitment effectiveness: cover is worth fighters. */
    public double getInsurgentDefenceBonus() {
        return insurgentDefenceBonus;
    }
}
