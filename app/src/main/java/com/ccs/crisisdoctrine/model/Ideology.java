package com.ccs.crisisdoctrine.model;

/**
 * What an insurgency wants, and therefore how it fights.
 *
 * <p>The insurgency used to be one anonymous {@link InsurgentCell} per region with no identity at
 * all — the player fought a metric. An ideology gives an enemy preferences the player can learn and
 * exploit: a separatist digs into one region and is negotiable, zealots do not negotiate at all,
 * a cartel would rather be paid than win.</p>
 *
 * <p>The biases are read by the faction AI when it scores its options, so ideology is visible in
 * behaviour rather than only in a label.</p>
 */
public enum Ideology {

    /** Wants one region, permanently. Digs in, negotiable. */
    SEPARATIST("ideology_separatist", 1.3, 0.6, 0.7, 1.4),

    /** Wants the capital. Attacks the state directly, bargains reluctantly. */
    REVOLUTIONARY("ideology_revolutionary", 1.0, 1.3, 1.0, 0.8),

    /** Wants money. Extorts, avoids pitched fights, always has a price. */
    CARTEL("ideology_cartel", 0.7, 0.6, 1.6, 1.6),

    /** Wants the state gone. Terror over territory, and will not be bought. */
    ZEALOT("ideology_zealot", 0.8, 1.5, 0.5, 0.0),

    /** Wants personal power and territory. Consolidates heavily, extorts, highly negotiable. */
    WARLORD("ideology_warlord", 1.5, 0.8, 1.2, 1.3);

    private final String nameKey;
    private final double entrenchBias;
    private final double violenceBias;
    private final double extortionBias;
    private final double negotiability;

    Ideology(String nameKey, double entrenchBias, double violenceBias, double extortionBias,
             double negotiability) {
        this.nameKey = nameKey;
        this.entrenchBias = entrenchBias;
        this.violenceBias = violenceBias;
        this.extortionBias = extortionBias;
        this.negotiability = negotiability;
    }

    public String getNameKey() {
        return nameKey;
    }

    /** Preference for consolidating where it already is, over spreading. */
    public double getEntrenchBias() {
        return entrenchBias;
    }

    /** Preference for attacks and terror. */
    public double getViolenceBias() {
        return violenceBias;
    }

    /** Preference for taking money out of the population. */
    public double getExtortionBias() {
        return extortionBias;
    }

    /** How readily it will take a deal. Zero means never — a zealot cannot be co-opted. */
    public double getNegotiability() {
        return negotiability;
    }
}
