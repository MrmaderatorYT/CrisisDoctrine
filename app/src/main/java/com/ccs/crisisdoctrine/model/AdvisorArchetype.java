package com.ccs.crisisdoctrine.model;

/**
 * Who you were before the crisis. Picked at campaign start; sets the advisor's
 * starting stats and, for the Technocrat, a treasury bonus. Name/description keys
 * resolve to localized strings in the UI.
 */
public enum AdvisorArchetype {

    /** Career military: commands respect, the street distrusts him. */
    GENERAL("archetype_general", "archetype_general_desc", 65, 40, 55, 0),

    /** Ex-finance official: balanced, arrives with donor money. */
    TECHNOCRAT("archetype_technocrat", "archetype_technocrat_desc", 45, 50, 60, 200),

    /** Opposition tribune: the people believe, the elites do not. */
    POPULIST("archetype_populist", "archetype_populist_desc", 40, 70, 50, 0);

    private final String nameKey;
    private final String descriptionKey;
    private final double authority;
    private final double trust;
    private final double resolve;
    private final double treasuryBonus;

    AdvisorArchetype(String nameKey, String descriptionKey,
                     double authority, double trust, double resolve, double treasuryBonus) {
        this.nameKey = nameKey;
        this.descriptionKey = descriptionKey;
        this.authority = authority;
        this.trust = trust;
        this.resolve = resolve;
        this.treasuryBonus = treasuryBonus;
    }

    public String getNameKey() {
        return nameKey;
    }

    public String getDescriptionKey() {
        return descriptionKey;
    }

    public double getAuthority() {
        return authority;
    }

    public double getTrust() {
        return trust;
    }

    public double getResolve() {
        return resolve;
    }

    public double getTreasuryBonus() {
        return treasuryBonus;
    }
}
