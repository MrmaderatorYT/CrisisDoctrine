package com.ccs.crisisdoctrine.model;

/**
 * The insurgent organisation active inside one {@link Region}.
 *
 * <p>Fighters and funding drive the growth of {@link Region#getInsurgentPresence()}.
 * Recruitment scales with popular discontent and corruption; funding decays without
 * resupply and caps how fast the cell can recruit.</p>
 */
public class InsurgentCell {

    /**
     * Which faction these fighters belong to, or null for an unaffiliated cell.
     *
     * <p>Nullable rather than mandatory because a save written before factions existed has cells
     * with no owner, and because spread can seed a cell a moment before its parent is resolved.
     * Unowned cells still fight — they simply have nobody to narrate.</p>
     */
    private String factionId;

    private int fighters;
    private double funding;

    public InsurgentCell(int fighters, double funding) {
        this.fighters = Math.max(0, fighters);
        this.funding = Math.max(0.0, funding);
    }

    public String getFactionId() {
        return factionId;
    }

    public void setFactionId(String factionId) {
        this.factionId = factionId;
    }

    public InsurgentCell copy() {
        InsurgentCell copy = new InsurgentCell(fighters, funding);
        copy.factionId = factionId;
        return copy;
    }

    public int getFighters() {
        return fighters;
    }

    public void setFighters(int fighters) {
        this.fighters = Math.max(0, fighters);
    }

    public double getFunding() {
        return funding;
    }

    public void setFunding(double funding) {
        this.funding = Math.max(0.0, funding);
    }

    public boolean isActive() {
        return fighters > 0;
    }

    /** How many presence points this cell can add per tick, before modifiers. */
    public double getRecruitmentPower() {
        if (fighters == 0) {
            return 0.0;
        }
        double fundingFactor = Math.min(1.0, funding / 100.0);
        return Math.min(4.0, fighters * 0.05) * (0.4 + 0.6 * fundingFactor);
    }

    @Override
    public String toString() {
        return "InsurgentCell{fighters=" + fighters + ", funding=" + funding + '}';
    }
}
