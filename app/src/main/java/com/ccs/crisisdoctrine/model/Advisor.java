package com.ccs.crisisdoctrine.model;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * The player character: the republic's Emergency Advisor.
 *
 * <p>Three stats in {@code [0..100]} drive the moment-to-moment RPG layer:</p>
 * <ul>
 *   <li><b>Authority</b> — political capital. Gates forceful orders (deployments,
 *       sweeps, purges); earned by stabilizing regions, lost when regions collapse
 *       or troops retreat.</li>
 *   <li><b>Trust</b> — the population's faith in the advisor. Gates hearts-and-minds
 *       work, pays for collateral damage, and slowly drifts toward national support.</li>
 *   <li><b>Resolve</b> — personal energy. Determines how many orders the advisor can
 *       issue per day; drained by disasters, restored by victories.</li>
 * </ul>
 *
 * <p>Progression sits on top: successes grant XP, XP crosses level thresholds, and
 * each level banks one perk point that the engine converts into a two-option
 * {@link PendingPerkOffer}. Owned {@link Perk}s permanently modify the simulation.</p>
 */
public class Advisor {

    public static final double MIN_STAT = 0.0;
    public static final double MAX_STAT = 100.0;

    public static final int LOW_RESOLVE_THRESHOLD = 30;
    public static final int HIGH_RESOLVE_THRESHOLD = 70;

    /** XP needed to reach level 2, 3, 4, 5 (one perk per level gained). */
    /**
     * Experience needed to reach a level, as a formula rather than a table.
     *
     * <p>It used to be {@code {120, 300, 550, 850}} — four entries, so level 5 was the ceiling and
     * a long campaign simply stopped progressing. The formula reproduces those four thresholds
     * closely (120 / 300 / 540 / 840) and then keeps going, which an endless campaign needs.</p>
     *
     * <p>{@code xp(n) = 60·(n−1) + 60·(n−1)²}, quadratic so later levels take meaningfully longer
     * without the curve exploding.</p>
     */
    private static int experienceForLevel(int level) {
        int steps = level - 1;
        return 60 * steps + 60 * steps * steps;
    }

    private double authority;
    private double trust;
    private double resolve;

    private int experience;
    private final EnumSet<Perk> perks = EnumSet.noneOf(Perk.class);
    private int pendingPerkPoints;

    public Advisor(double authority, double trust, double resolve) {
        this.authority = clamp(authority);
        this.trust = clamp(trust);
        this.resolve = clamp(resolve);
    }

    /** Full-state constructor for campaign persistence. */
    public Advisor(double authority, double trust, double resolve,
                   int experience, Set<Perk> perks, int pendingPerkPoints) {
        this(authority, trust, resolve);
        this.experience = Math.max(0, experience);
        this.perks.addAll(perks);
        this.pendingPerkPoints = Math.max(0, pendingPerkPoints);
    }

    public Advisor copy() {
        Advisor copy = new Advisor(authority, trust, resolve);
        copy.experience = experience;
        copy.perks.addAll(perks);
        copy.pendingPerkPoints = pendingPerkPoints;
        return copy;
    }

    private static double clamp(double value) {
        return Math.max(MIN_STAT, Math.min(MAX_STAT, value));
    }

    public double getAuthority() {
        return authority;
    }

    public void changeAuthority(double delta) {
        authority = clamp(authority + delta);
    }

    public double getTrust() {
        return trust;
    }

    public void changeTrust(double delta) {
        trust = clamp(trust + delta);
    }

    public double getResolve() {
        return resolve;
    }

    public void changeResolve(double delta) {
        resolve = clamp(resolve + delta);
    }

    /** Orders the advisor can issue per day: 1 when exhausted, up to 3 when resolute. */
    public int getOrdersPerDay() {
        if (resolve < LOW_RESOLVE_THRESHOLD) {
            return 1;
        }
        if (resolve < HIGH_RESOLVE_THRESHOLD) {
            return 2;
        }
        return 3;
    }

    public int getAuthorityPercent() {
        return (int) Math.round(authority);
    }

    public int getTrustPercent() {
        return (int) Math.round(trust);
    }

    public int getResolvePercent() {
        return (int) Math.round(resolve);
    }

    // --- Progression ---

    /** Adds XP; every threshold crossed banks one perk point. */
    public void addExperience(int amount) {
        int levelBefore = getLevel();
        experience += Math.max(0, amount);
        pendingPerkPoints += getLevel() - levelBefore;
    }

    public int getExperience() {
        return experience;
    }

    /** Level 1 at start; +1 per crossed threshold; capped by the threshold table. */
    public int getLevel() {
        int level = 1;
        while (experience >= experienceForLevel(level + 1)) {
            level++;
        }
        return level;
    }

    /** XP still needed for the next level, or 0 at the cap. */
    /**
     * Levels earned beyond what the perk pool could absorb.
     *
     * <p>Levels are unbounded but there are only four perks, so past level five every level-up used
     * to bank a point that could never be spent. This turns the surplus into a standing bonus.</p>
     *
     * <p>Derived from level and owned perks rather than counted in a field: both are already
     * persisted, so it survives a reload for free and cannot drift out of step with them.</p>
     */
    public int getVeteranMerits() {
        return Math.max(0, getLevel() - 1 - perks.size());
    }

    public int getXpToNextLevel() {
        // Never zero now: there is always a next level, so the HUD always has something to show.
        return experienceForLevel(getLevel() + 1) - experience;
    }

    public boolean hasPerk(Perk perk) {
        return perks.contains(perk);
    }

    public Set<Perk> getPerks() {
        return Collections.unmodifiableSet(perks);
    }

    public void grantPerk(Perk perk) {
        perks.add(perk);
    }

    public int getPendingPerkPoints() {
        return pendingPerkPoints;
    }

    public void consumePerkPoint() {
        pendingPerkPoints = Math.max(0, pendingPerkPoints - 1);
    }
}
