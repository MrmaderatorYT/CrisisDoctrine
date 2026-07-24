package com.ccs.crisisdoctrine.model;

/**
 * Advisor specializations, offered on level-up (pick one of two random unowned
 * perks). Numeric effects are applied by the engine; the {@code nameKey}/{@code
 * descriptionKey} resolve to localized strings in the UI.
 */
public enum Perk {

    /** +15% treasury income from all regions. */
    LOGISTICIAN("perk_logistician", "perk_logistician_desc"),

    /** Garrisons suppress insurgents 25% harder. */
    FIELD_COMMANDER("perk_commander", "perk_commander_desc"),

    /** Anti-corruption and infrastructure orders are 50% stronger. */
    REFORMER("perk_reformer", "perk_reformer_desc"),

    /** Trust gains and hearts-and-minds effects are 50% stronger. */
    ORATOR("perk_orator", "perk_orator_desc");

    private final String nameKey;
    private final String descriptionKey;

    Perk(String nameKey, String descriptionKey) {
        this.nameKey = nameKey;
        this.descriptionKey = descriptionKey;
    }

    public String getNameKey() {
        return nameKey;
    }

    public String getDescriptionKey() {
        return descriptionKey;
    }
}
