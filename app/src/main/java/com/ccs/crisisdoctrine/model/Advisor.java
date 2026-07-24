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
    private static final int[] LEVEL_THRESHOLDS = {120, 300, 550, 850};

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
        for (int threshold : LEVEL_THRESHOLDS) {
            if (experience >= threshold) {
                level++;
            }
        }
        return level;
    }

    /** XP still needed for the next level, or 0 at the cap. */
    public int getXpToNextLevel() {
        for (int threshold : LEVEL_THRESHOLDS) {
            if (experience < threshold) {
                return threshold - experience;
            }
        }
        return 0;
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
