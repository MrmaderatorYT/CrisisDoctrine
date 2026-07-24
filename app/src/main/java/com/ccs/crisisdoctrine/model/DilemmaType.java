package com.ccs.crisisdoctrine.model;

/**
 * Narrative dilemmas: two-option story events that interrupt the campaign and must be
 * answered before the next day can begin. Effects are applied by the engine; option
 * treasury costs live here so the UI can disable unaffordable choices consistently.
 */
public enum DilemmaType {

    /** Insurgent commanders offer a truce in exchange for amnesty. */
    TRUCE_OFFER(0.0, 0.0),

    /** Officials taken hostage: storm the site or pay the ransom. */
    HOSTAGE_CRISIS(0.0, 150.0),

    /** A foreign support package — with strings attached. */
    FOREIGN_AID(0.0, 0.0),

    /** A refugee column arrives: open shelters or close the roads. */
    REFUGEE_WAVE(120.0, 0.0);

    public static final int OPTION_COUNT = 2;

    private final double option0Cost;
    private final double option1Cost;

    DilemmaType(double option0Cost, double option1Cost) {
        this.option0Cost = option0Cost;
        this.option1Cost = option1Cost;
    }

    public double getOptionCost(int optionIndex) {
        return optionIndex == 0 ? option0Cost : option1Cost;
    }
}
