package com.ccs.crisisdoctrine.model;

/**
 * A player order targeting one region. Instances are data-only: the {@code GameEngine}
 * validates affordability and stat gates, then applies the effects on the simulation
 * thread.
 *
 * <p>Each order costs treasury and one of the advisor's daily action points. The RPG
 * layer lives in the last four parameters: minimum Authority/Trust required to issue
 * the order, and how issuing it changes those stats. {@link #DEPLOY_ARMY} and
 * {@link #WITHDRAW_ARMY} additionally move an {@link Army} between the strategic
 * reserve and the region, which is special-cased in the engine.</p>
 */
public enum PolicyDecision {

    /** Move an army from the strategic reserve into the region. */
    DEPLOY_ARMY(120.0, 0.0, 0.0, 0.0, 0.0, -2.0,
            25.0, 0.0, 0.0, 0.0),

    /** Return the region's garrison to the strategic reserve. Retreats look weak. */
    WITHDRAW_ARMY(0.0, 0.0, 0.0, 0.0, 0.0, 0.0,
            0.0, 0.0, -2.0, 0.0),

    /**
     * Aggressive counter-insurgency sweep: sharply cuts insurgent presence and kills
     * fighters, but collateral damage costs popular support and the people's trust.
     */
    COUNTER_INSURGENCY_SWEEP(200.0, -1.0, -18.0, 0.0, 0.0, -8.0,
            45.0, 0.0, 2.0, -8.0),

    /** Long-term investment: raises infrastructure and the per-day regional budget. */
    FUND_INFRASTRUCTURE(250.0, 1.0, 0.0, 12.0, 0.0, 2.0,
            0.0, 0.0, 0.0, 2.0),

    /** Purge local administration: cuts corruption, briefly shakes stability. */
    ANTI_CORRUPTION_CAMPAIGN(150.0, -3.0, 0.0, 0.0, -15.0, 4.0,
            30.0, 0.0, 3.0, 0.0),

    /** Aid, jobs and amnesty programmes: wins population support, starves recruitment. */
    HEARTS_AND_MINDS(180.0, 2.0, -4.0, 3.0, 2.0, 10.0,
            0.0, 20.0, 0.0, 5.0),

    /**
     * Makes the region a supply hub.
     *
     * <p>Exists because supply without this is punishment with no answer: a distant region sits at
     * a quarter suppression and the player has no move that changes it. A depot is that move, and
     * it is expensive enough to be a real commitment.</p>
     */
    BUILD_SUPPLY_DEPOT(320.0, 0.0, 0.0, 4.0, 0.0, 0.0,
            30.0, 0.0, 0.0, 0.0),

    /** Engineers reopen damaged roads and ports, trading a turn for a durable map response. */
    REPAIR_TRANSPORT(170.0, 1.0, 0.0, 8.0, 0.0, 2.0,
            15.0, 0.0, 0.0, 1.0),

    /** Escorts harden a region's supply approaches against ambushes for several days. */
    PROTECT_CONVOYS(110.0, 0.0, 0.0, 0.0, 0.0, 2.0,
            20.0, 0.0, 0.0, 1.0);

    private final double treasuryCost;
    private final double stabilityDelta;
    private final double insurgencyDelta;
    private final double infrastructureDelta;
    private final double corruptionDelta;
    private final double supportDelta;

    private final double requiredAuthority;
    private final double requiredTrust;
    private final double authorityDelta;
    private final double trustDelta;

    PolicyDecision(double treasuryCost,
                   double stabilityDelta,
                   double insurgencyDelta,
                   double infrastructureDelta,
                   double corruptionDelta,
                   double supportDelta,
                   double requiredAuthority,
                   double requiredTrust,
                   double authorityDelta,
                   double trustDelta) {
        this.treasuryCost = treasuryCost;
        this.stabilityDelta = stabilityDelta;
        this.insurgencyDelta = insurgencyDelta;
        this.infrastructureDelta = infrastructureDelta;
        this.corruptionDelta = corruptionDelta;
        this.supportDelta = supportDelta;
        this.requiredAuthority = requiredAuthority;
        this.requiredTrust = requiredTrust;
        this.authorityDelta = authorityDelta;
        this.trustDelta = trustDelta;
    }

    public double getTreasuryCost() {
        return treasuryCost;
    }

    public double getStabilityDelta() {
        return stabilityDelta;
    }

    public double getInsurgencyDelta() {
        return insurgencyDelta;
    }

    public double getInfrastructureDelta() {
        return infrastructureDelta;
    }

    public double getCorruptionDelta() {
        return corruptionDelta;
    }

    public double getSupportDelta() {
        return supportDelta;
    }

    public double getRequiredAuthority() {
        return requiredAuthority;
    }

    public double getRequiredTrust() {
        return requiredTrust;
    }

    public double getAuthorityDelta() {
        return authorityDelta;
    }

    public double getTrustDelta() {
        return trustDelta;
    }

    /** Whether the advisor's current stats allow this order at all. */
    public boolean isUnlockedFor(Advisor advisor) {
        return advisor.getAuthority() >= requiredAuthority
                && advisor.getTrust() >= requiredTrust;
    }
}
