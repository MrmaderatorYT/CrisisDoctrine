package com.ccs.crisisdoctrine.model;

/**
 * A foreign state with its own interest in the republic's crisis.
 *
 * <p>Foreign influence used to be a constant: a {@code +2.0/day} funding drip that switched on at
 * day 50 and never changed. Nobody was behind it, nothing could be done about it, and it carried no
 * decision. A power is the opposite of that — it wants something, its attitude moves in response to
 * what the player does, and it can be dealt with or refused.</p>
 *
 * <p>Four is deliberate. Each one is a distinct answer to "what does an outside state want from a
 * country coming apart", and a fifth would repeat one of them.</p>
 */
public enum ForeignPower {

    /**
     * Wants the republic stable and aligned. Generous, and expects gratitude in public.
     */
    HEGEMON("power_hegemon", "power_hegemon_desc", Interest.STABILITY, 1.4, 0.6),

    /**
     * Wants the republic weak enough to stay dependent. Will fund whoever keeps it that way.
     */
    RIVAL("power_rival", "power_rival_desc", Interest.WEAKNESS, 0.7, 1.6),

    /**
     * Wants the resources and the contracts. Indifferent to who governs.
     */
    TRADER("power_trader", "power_trader_desc", Interest.COMMERCE, 1.2, 0.8),

    /**
     * Wants the fighting to stop and the cameras to see it stopping.
     */
    BLOC("power_bloc", "power_bloc_desc", Interest.LEGITIMACY, 1.0, 0.4);

    /**
     * What the power is actually optimising for; drives how its attitude moves.
     *
     * <p>Each carries the key of a sentence naming the national figures it watches. Attitude is
     * earned by governing rather than by anything on the diplomacy screen, so a player who cannot
     * see which numbers a power reads has no way to work out why it is cooling — and diplomacy
     * becomes a list of deals that unlock for reasons of their own.</p>
     */
    public enum Interest {
        /** Approves of a stable, governable republic. */
        STABILITY("diplo_driver_stability"),
        /** Approves of a republic too weak to act independently. */
        WEAKNESS("diplo_driver_weakness"),
        /** Approves of infrastructure, income and open roads. */
        COMMERCE("diplo_driver_commerce"),
        /** Approves of popular support and clean government. */
        LEGITIMACY("diplo_driver_legitimacy");

        private final String driverKey;

        Interest(String driverKey) {
            this.driverKey = driverKey;
        }

        public String getDriverKey() {
            return driverKey;
        }
    }

    private final String nameKey;
    private final String descriptionKey;
    private final Interest interest;

    /** Scales what its agreements are worth when it is well disposed. */
    private final double generosity;

    /** Scales how much it is willing to fund insurgents when it is not. */
    private final double subversion;

    ForeignPower(String nameKey, String descriptionKey, Interest interest, double generosity,
                 double subversion) {
        this.nameKey = nameKey;
        this.descriptionKey = descriptionKey;
        this.interest = interest;
        this.generosity = generosity;
        this.subversion = subversion;
    }

    public String getNameKey() {
        return nameKey;
    }

    public String getDescriptionKey() {
        return descriptionKey;
    }

    public Interest getInterest() {
        return interest;
    }

    public double getGenerosity() {
        return generosity;
    }

    public double getSubversion() {
        return subversion;
    }
}
