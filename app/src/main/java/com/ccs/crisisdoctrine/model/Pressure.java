package com.ccs.crisisdoctrine.model;

/**
 * Which axis is closest to ending the campaign, and roughly how long it has.
 *
 * <p>Campaigns end and the player is not told why. Every quantity that can kill a republic is
 * visible somewhere on screen, but which of them is actually killing this one — and whether the
 * trend is a week away or a fortnight — is left to be inferred from four bars that all move every
 * day. So a losing run reads as bad luck rather than as a decision that went wrong.</p>
 *
 * <h2>Days are a projection, not a promise</h2>
 *
 * <p>{@link #getDaysLeft()} extrapolates the current smoothed trend, which is exactly as reliable as
 * "nothing changes from here" — which is to say, wrong the moment the player acts on it. That is the
 * point: the number exists to be falsified by a decision. It is deliberately not a countdown the
 * simulation then honours, because a warning the player cannot avert is scenery.</p>
 */
public final class Pressure {

    /** What is closing in. Ordered by how directly it ends a campaign. */
    public enum Axis {
        /** Authority reaching zero. The one terminal condition. */
        AUTHORITY("pressure_axis_authority"),
        /** Average stability falling to the emergency threshold. */
        STABILITY("pressure_axis_stability"),
        /** Regions passing to insurgent control. */
        PARTITION("pressure_axis_partition"),
        /** Debt heading for a default. */
        DEBT("pressure_axis_debt"),
        /** Nothing is closing in. */
        NONE("pressure_axis_none");

        private final String nameKey;

        Axis(String nameKey) {
            this.nameKey = nameKey;
        }

        public String getNameKey() {
            return nameKey;
        }
    }

    /** Beyond this many projected days an axis is not worth reporting as pressure. */
    public static final int HORIZON_DAYS = 30;

    /** First warning: far enough out that there is still time to change course. */
    public static final int WARN_FAR_DAYS = 14;

    /** Second warning: the decision is now about which loss, not whether. */
    public static final int WARN_NEAR_DAYS = 5;

    public static final Pressure NONE = new Pressure(Axis.NONE, -1, 0.0);

    private final Axis axis;
    private final int daysLeft;
    private final double value;

    public Pressure(Axis axis, int daysLeft, double value) {
        this.axis = axis == null ? Axis.NONE : axis;
        this.daysLeft = daysLeft;
        this.value = value;
    }

    public Axis getAxis() {
        return axis;
    }

    /** Projected days until this axis ends the campaign, or -1 when it is not closing at all. */
    public int getDaysLeft() {
        return daysLeft;
    }

    /** The axis's current reading, for display beside the projection. */
    public double getValue() {
        return value;
    }

    public boolean isPressing() {
        return axis != Axis.NONE && daysLeft >= 0;
    }

    /** True once this is close enough that the UI should shout rather than mention. */
    public boolean isCritical() {
        return isPressing() && daysLeft <= WARN_NEAR_DAYS;
    }

    @Override
    public String toString() {
        return "Pressure{" + axis + " in " + daysLeft + "d at " + Math.round(value) + '}';
    }
}
