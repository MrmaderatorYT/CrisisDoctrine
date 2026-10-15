package com.ccs.crisisdoctrine.model;

import java.util.Locale;

/** A campaign changes its initial political problem as well as its map. */
public enum CampaignScenario {
    STANDARD, DEBT_CRISIS, COALITION_CRISIS, BORDER_CRISIS, AFTER_TRUCE;

    public String getNameKey() { return "republic_scenario_" + name().toLowerCase(Locale.ROOT); }
    public String getDescriptionKey() { return getNameKey() + "_desc"; }
    public String getObjectiveKey() { return getNameKey() + "_objective"; }
}
