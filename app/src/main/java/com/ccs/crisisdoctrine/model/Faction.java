package com.ccs.crisisdoctrine.model;

import java.util.Objects;

/**
 * A named insurgency with its own aims.
 *
 * <p>The enemy used to be an anonymous {@link InsurgentCell} per region — two numbers, no identity,
 * no memory. The player fought a metric that went up. A faction is something that wants things,
 * acts on its own schedule, and can be beaten, bought or lived with.</p>
 *
 * <h2>Intel</h2>
 *
 * <p>{@link #knownLevel} is what the state actually knows, and it gates narration rather than
 * mechanics: at level 0 the same attack is reported as an unclaimed bombing. That is a cheap way to
 * make intelligence feel like information rather than a stat, because the identical engine event
 * simply reads differently.</p>
 *
 * <p>Mutable and sim-thread only, like {@link Region}; {@link #copy()} exists for snapshots.</p>
 */
public final class Faction {

    /** Nothing is known about the group; its actions are reported as unattributed. */
    public static final int INTEL_UNKNOWN = 0;
    /** The name is known, strength only as a band. */
    public static final int INTEL_RUMOURED = 1;
    /** Ideology, leader and current aim are known. */
    public static final int INTEL_IDENTIFIED = 2;
    /** Everything, including exact strength. */
    public static final int INTEL_PENETRATED = 3;

    private final String id;
    private final String namePrefixId;
    private final String rootName;
    private final String leaderName;
    private final Ideology ideology;
    private LeaderTrait leaderTrait = LeaderTrait.ORGANIZER;
    private boolean leaderAlive = true;

    /** Where it started. Used for narration and for its objective preferences. */
    private final String homeRegionId;

    /** Its own money, separate from any region's. Funds recruitment and attacks. */
    private double treasury;

    /** 0..100. Cohesion: how well it converts money and fighters into action. */
    private double organization;

    /** 0..100. Standing with the population; feeds recruitment. */
    private double legitimacy;

    /** 0..100. Willingness to keep fighting the government rather than deal. */
    private double hostility;

    private int knownLevel;

    /** Accumulates toward the next intel threshold. */
    private double intelProgress;

    /** Set when the faction is destroyed or integrated; a defunct faction stops acting. */
    private boolean defunct;

    public Faction(String id, String namePrefixId, String rootName, String leaderName, Ideology ideology,
                   String homeRegionId) {
        this.id = Objects.requireNonNull(id, "id");
        this.namePrefixId = Objects.requireNonNull(namePrefixId, "namePrefixId");
        this.rootName = Objects.requireNonNull(rootName, "rootName");
        this.leaderName = Objects.requireNonNull(leaderName, "leaderName");
        this.ideology = Objects.requireNonNull(ideology, "ideology");
        this.homeRegionId = Objects.requireNonNull(homeRegionId, "homeRegionId");
        this.organization = 50.0;
        this.legitimacy = 40.0;
        this.hostility = 70.0;
    }

    public Faction copy() {
        Faction copy = new Faction(id, namePrefixId, rootName, leaderName, ideology, homeRegionId);
        copy.treasury = treasury;
        copy.organization = organization;
        copy.legitimacy = legitimacy;
        copy.hostility = hostility;
        copy.leaderTrait = leaderTrait;
        copy.leaderAlive = leaderAlive;
        copy.knownLevel = knownLevel;
        copy.intelProgress = intelProgress;
        copy.defunct = defunct;
        return copy;
    }

    public String getId() {
        return id;
    }

    public String getNamePrefixId() {
        return namePrefixId;
    }

    public String getRootName() {
        return rootName;
    }

    public String getNameKey() {
        return namePrefixId + ":" + rootName;
    }

    public String getLeaderName() {
        return leaderName;
    }

    public Ideology getIdeology() {
        return ideology;
    }

    public LeaderTrait getLeaderTrait() { return leaderTrait; }

    public void setLeaderTrait(LeaderTrait leaderTrait) {
        this.leaderTrait = Objects.requireNonNull(leaderTrait, "leaderTrait");
    }

    public boolean isLeaderAlive() { return leaderAlive; }

    /** Replaces a removed leader with a successor whose style changes the faction's behaviour. */
    public void replaceLeader(LeaderTrait successorTrait) {
        leaderAlive = false;
        leaderTrait = Objects.requireNonNull(successorTrait, "successorTrait");
    }

    public String getHomeRegionId() {
        return homeRegionId;
    }

    public double getTreasury() {
        return treasury;
    }

    public void setTreasury(double treasury) {
        this.treasury = Math.max(0.0, treasury);
    }

    public double getOrganization() {
        return organization;
    }

    public void setOrganization(double organization) {
        this.organization = clamp(organization);
    }

    public double getLegitimacy() {
        return legitimacy;
    }

    public void setLegitimacy(double legitimacy) {
        this.legitimacy = clamp(legitimacy);
    }

    public double getHostility() {
        return hostility;
    }

    public void setHostility(double hostility) {
        this.hostility = clamp(hostility);
    }

    public int getKnownLevel() {
        return knownLevel;
    }

    public void setKnownLevel(int knownLevel) {
        this.knownLevel = Math.max(INTEL_UNKNOWN, Math.min(INTEL_PENETRATED, knownLevel));
    }

    public double getIntelProgress() {
        return intelProgress;
    }

    public void setIntelProgress(double intelProgress) {
        this.intelProgress = Math.max(0.0, intelProgress);
    }

    public boolean isDefunct() {
        return defunct;
    }

    public void setDefunct(boolean defunct) {
        this.defunct = defunct;
    }

    /** Whether the player has learned enough to see this group's name at all. */
    public boolean isNamed() {
        return knownLevel >= INTEL_RUMOURED;
    }

    /** A zealot never deals, however low its hostility drops. */
    public boolean canNegotiate() {
        return ideology.getNegotiability() > 0.0 && !defunct;
    }

    private static double clamp(double value) {
        return Math.max(0.0, Math.min(100.0, value));
    }

    @Override
    public String toString() {
        return "Faction{" + id + " " + ideology + '}';
    }
}
