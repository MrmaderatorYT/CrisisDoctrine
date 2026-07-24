package com.ccs.crisisdoctrine.model;

/**
 * A government military formation garrisoned in a {@link Region}.
 *
 * <p>Armies suppress insurgent presence each tick and slowly gain experience while
 * engaged. Upkeep is charged against the national treasury by the economy phase of
 * the game tick.</p>
 */
public class Army {

    public static final int DEFAULT_UNIT_COUNT = 10;
    public static final double MAX_EXPERIENCE = 1.0;
    private static final double BASE_SUPPRESSION_PER_UNIT = 1.2;

    private final String id;
    private int unitCount;

    /** Combat experience in {@code [0..1]}; multiplies suppression effectiveness. */
    private double experience;

    public Army(String id, int unitCount, double experience) {
        this.id = id;
        this.unitCount = Math.max(0, unitCount);
        this.experience = clampExperience(experience);
    }

    public Army copy() {
        return new Army(id, unitCount, experience);
    }

    private static double clampExperience(double value) {
        return Math.max(0.0, Math.min(MAX_EXPERIENCE, value));
    }

    public String getId() {
        return id;
    }

    public int getUnitCount() {
        return unitCount;
    }

    public void setUnitCount(int unitCount) {
        this.unitCount = Math.max(0, unitCount);
    }

    public double getExperience() {
        return experience;
    }

    public void gainExperience(double delta) {
        this.experience = clampExperience(this.experience + delta);
    }

    /** Points of insurgent presence removed per tick before terrain/support modifiers. */
    public double getSuppressionPower() {
        return unitCount * BASE_SUPPRESSION_PER_UNIT * (0.5 + experience);
    }

    /** Treasury cost per tick. */
    public double getUpkeepPerTick() {
        return unitCount * 0.8;
    }

    @Override
    public String toString() {
        return "Army{" + id + ", units=" + unitCount + ", xp=" + experience + '}';
    }
}
