package com.ccs.crisisdoctrine.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Immutable snapshot of the entire simulation, produced by the {@code GameEngine}
 * after every order and every day, and published to the UI thread via {@code LiveData}.
 *
 * <p>Because every {@link Region}, the {@link Advisor} and the event list inside are
 * detached copies and the collections are unmodifiable, a {@code GameState} can be
 * read from any thread without locking. This is the cornerstone of the app's
 * thread-safety model.</p>
 */
public final class GameState {

    private final long day;
    private final double treasury;
    private final int armiesInReserve;
    private final List<Region> regions;
    private final List<Faction> factions;
    private final Advisor advisor;
    private final int actionPointsLeft;
    private final GameStatus status;

    /** Unanswered story dilemma; while non-null, orders and day advancement wait. */
    private final PendingDilemma pendingDilemma;

    /** Unclaimed level-up perk choice; blocks progress the same way a dilemma does. */
    private final PendingPerkOffer pendingPerkOffer;

    /** Narrative entries produced by the step that created this snapshot. */
    private final List<LogEntry> events;

    /** Currency for doctrines; accrues daily and is never spent on orders. */
    private final double politicalCapital;

    /** Deep copy: the UI must not be able to reach into the live doctrine state. */
    private final DoctrineState doctrines;

    /** Accumulated unpayable expenses. Non-zero means the state is borrowing to function. */
    private final double debt;

    private final BudgetPosture posture;

    /** False while the posture cooldown is still running. */
    private final boolean postureChangeable;

    /** Deep copy: the UI must not reach into live diplomatic state. */
    private final DiplomacyState diplomacy;

    private final int nationalStabilityPercent;
    private final int nationalSupportPercent;
    private final int nationalCorruptionPercent;

    /** Effective treasury multiplier for regional orders, after doctrines and temporary effects. */
    private final double orderCostMultiplier;
    private final CheatState cheats;
    private final boolean cheatsUsed;
    private final Pressure pressure;
    private final RepublicState republic;

    public GameState(long day,
                     double treasury,
                     int armiesInReserve,
                     List<Region> regionCopies,
                     List<Faction> factionCopies,
                     Advisor advisorCopy,
                     int actionPointsLeft,
                     GameStatus status,
                     PendingDilemma pendingDilemma,
                     PendingPerkOffer pendingPerkOffer,
                     double politicalCapital,
                     DoctrineState doctrineState,
                     double debt,
                     BudgetPosture posture,
                     boolean postureChangeable,
                     DiplomacyState diplomacyState,
                     double orderCostMultiplier,
                     CheatState cheats,
                     boolean cheatsUsed,
                     Pressure pressure,
                     List<LogEntry> events) {
        this(day, treasury, armiesInReserve, regionCopies, factionCopies, advisorCopy,
                actionPointsLeft, status, pendingDilemma, pendingPerkOffer, politicalCapital,
                doctrineState, debt, posture, postureChangeable, diplomacyState,
                orderCostMultiplier, cheats, cheatsUsed, pressure, new RepublicState(), events);
    }

    public GameState(long day,
                     double treasury,
                     int armiesInReserve,
                     List<Region> regionCopies,
                     List<Faction> factionCopies,
                     Advisor advisorCopy,
                     int actionPointsLeft,
                     GameStatus status,
                     PendingDilemma pendingDilemma,
                     PendingPerkOffer pendingPerkOffer,
                     double politicalCapital,
                     DoctrineState doctrineState,
                     double debt,
                     BudgetPosture posture,
                     boolean postureChangeable,
                     DiplomacyState diplomacyState,
                     double orderCostMultiplier,
                     CheatState cheats,
                     boolean cheatsUsed,
                     Pressure pressure,
                     RepublicState republic,
                     List<LogEntry> events) {
        this.day = day;
        this.treasury = treasury;
        this.armiesInReserve = armiesInReserve;
        this.regions = Collections.unmodifiableList(new ArrayList<>(regionCopies));
        List<Faction> factionSnapshot = new ArrayList<>();
        for (Faction faction : factionCopies) {
            factionSnapshot.add(faction.copy());
        }
        this.factions = Collections.unmodifiableList(factionSnapshot);
        this.advisor = advisorCopy;
        this.actionPointsLeft = actionPointsLeft;
        this.status = status;
        this.pendingDilemma = pendingDilemma;
        this.pendingPerkOffer = pendingPerkOffer;
        this.politicalCapital = politicalCapital;
        this.doctrines = new DoctrineState(doctrineState);
        this.debt = debt;
        this.posture = posture;
        this.postureChangeable = postureChangeable;
        this.diplomacy = new DiplomacyState(diplomacyState);
        this.orderCostMultiplier = Math.max(0.0, orderCostMultiplier);
        this.cheats = cheats == null ? CheatState.OFF : cheats;
        this.cheatsUsed = cheatsUsed;
        this.pressure = pressure == null ? Pressure.NONE : pressure;
        this.republic = republic == null ? new RepublicState() : new RepublicState(republic);
        this.events = Collections.unmodifiableList(new ArrayList<>(events));

        double stabilitySum = 0.0;
        double supportSum = 0.0;
        double corruptionSum = 0.0;
        for (Region region : this.regions) {
            stabilitySum += region.getStability();
            supportSum += region.getPopulationSupport();
            corruptionSum += region.getCorruption();
        }
        int count = Math.max(1, this.regions.size());
        this.nationalStabilityPercent = (int) Math.round(stabilitySum / count);
        this.nationalSupportPercent = (int) Math.round(supportSum / count);
        this.nationalCorruptionPercent = (int) Math.round(corruptionSum / count);
    }

    public DiplomacyState getDiplomacy() {
        return diplomacy;
    }

    /** A defensive copy, so presentation code cannot mutate the published snapshot. */
    public RepublicState getRepublic() {
        return new RepublicState(republic);
    }

    public BudgetPosture getPosture() {
        return posture;
    }

    public boolean isPostureChangeable() {
        return postureChangeable;
    }

    public double getDebt() {
        return debt;
    }

    public double getPoliticalCapital() {
        return politicalCapital;
    }

    public DoctrineState getDoctrines() {
        return doctrines;
    }

    public long getDay() {
        return day;
    }

    public double getTreasury() {
        return treasury;
    }

    public int getArmiesInReserve() {
        return armiesInReserve;
    }

    public List<Region> getRegions() {
        return regions;
    }

    public List<Faction> getFactions() { return factions; }

    public Faction findFaction(String factionId) {
        for (Faction faction : factions) {
            if (faction.getId().equals(factionId)) return faction;
        }
        return null;
    }

    public Advisor getAdvisor() {
        return advisor;
    }

    public int getActionPointsLeft() {
        return actionPointsLeft;
    }

    /** What this campaign is closest to losing to, and roughly when. */
    public Pressure getPressure() {
        return pressure;
    }

    /** The active debug switches, so the settings screen shows the engine's truth. */
    public CheatState getCheats() {
        return cheats;
    }

    /** Whether any cheat has ever been on in this campaign. Latched, never cleared. */
    public boolean isCheatsUsed() {
        return cheatsUsed;
    }

    public GameStatus getStatus() {
        return status;
    }

    public PendingDilemma getPendingDilemma() {
        return pendingDilemma;
    }

    public PendingPerkOffer getPendingPerkOffer() {
        return pendingPerkOffer;
    }

    /** True while any modal choice (dilemma or perk offer) awaits the player. */
    public boolean hasBlockingChoice() {
        return pendingDilemma != null || pendingPerkOffer != null;
    }

    public List<LogEntry> getEvents() {
        return events;
    }

    /** Linear scan is fine for the handful of regions a scenario contains. */
    public Region findRegion(String regionId) {
        for (Region region : regions) {
            if (region.getId().equals(regionId)) {
                return region;
            }
        }
        return null;
    }

    public int getNationalStabilityPercent() {
        return nationalStabilityPercent;
    }

    public int getNationalSupportPercent() {
        return nationalSupportPercent;
    }

    public int getNationalCorruptionPercent() {
        return nationalCorruptionPercent;
    }

    public double getOrderCostMultiplier() {
        return orderCostMultiplier;
    }
}
