package com.ccs.crisisdoctrine.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * A single province of the simulated country.
 *
 * <p>All metric fields are kept in the range {@code [0..100]} and are expressed as
 * {@code double} so that small per-tick deltas are not lost to rounding. The UI layer
 * rounds them for display.</p>
 *
 * <p><b>Threading contract:</b> live instances are owned exclusively by the simulation
 * thread inside {@code GameEngine}. The UI only ever sees detached {@link #copy()}
 * snapshots published through {@code GameState}, so no locking is required.</p>
 *
 * <p>This class is deliberately free of any Android framework imports: region names are
 * referenced by a stable {@link #nameKey} that the UI layer resolves to a localized
 * string resource (see {@code ui/RegionNames}).</p>
 */
public class Region {

    public static final double MIN_METRIC = 0.0;
    public static final double MAX_METRIC = 100.0;

    private final String id;
    private final String nameKey;

    private final List<String> adjacentRegionIds;

    // --- Core metrics (0..100) ---
    private double stability;
    private double insurgentPresence;
    private double infrastructure;
    private double corruption;
    private double populationSupport;

    /** Raw resource output; converted into treasury income each day, scaled by infrastructure. */
    private double resourceOutput;

    /** Government budget injected into this region every day (drawn from the treasury). */
    private double budgetPerTick;

    /** Government garrison stationed here; {@code null} when none is deployed. */
    private Army garrison;

    /** Local insurgent organisation; never null — a defeated cell simply has zero fighters. */
    private InsurgentCell insurgentCell;

    public Region(String id, String nameKey, List<String> adjacentRegionIds) {
        this.id = Objects.requireNonNull(id, "id");
        this.nameKey = Objects.requireNonNull(nameKey, "nameKey");
        this.adjacentRegionIds = Collections.unmodifiableList(new ArrayList<>(adjacentRegionIds));
        this.insurgentCell = new InsurgentCell(0, 0.0);
    }

    /** Deep copy used to build immutable {@code GameState} snapshots for the UI thread. */
    public Region copy() {
        Region copy = new Region(id, nameKey, adjacentRegionIds);
        copy.stability = stability;
        copy.insurgentPresence = insurgentPresence;
        copy.infrastructure = infrastructure;
        copy.corruption = corruption;
        copy.populationSupport = populationSupport;
        copy.resourceOutput = resourceOutput;
        copy.budgetPerTick = budgetPerTick;
        copy.garrison = garrison == null ? null : garrison.copy();
        copy.insurgentCell = insurgentCell.copy();
        return copy;
    }

    private static double clamp(double value) {
        return Math.max(MIN_METRIC, Math.min(MAX_METRIC, value));
    }

    // --- Identity ---

    public String getId() {
        return id;
    }

    public String getNameKey() {
        return nameKey;
    }

    public List<String> getAdjacentRegionIds() {
        return adjacentRegionIds;
    }

    // --- Metrics ---

    public double getStability() {
        return stability;
    }

    public void setStability(double stability) {
        this.stability = clamp(stability);
    }

    public double getInsurgentPresence() {
        return insurgentPresence;
    }

    public void setInsurgentPresence(double insurgentPresence) {
        this.insurgentPresence = clamp(insurgentPresence);
    }

    public double getInfrastructure() {
        return infrastructure;
    }

    public void setInfrastructure(double infrastructure) {
        this.infrastructure = clamp(infrastructure);
    }

    public double getCorruption() {
        return corruption;
    }

    public void setCorruption(double corruption) {
        this.corruption = clamp(corruption);
    }

    public double getPopulationSupport() {
        return populationSupport;
    }

    public void setPopulationSupport(double populationSupport) {
        this.populationSupport = clamp(populationSupport);
    }

    public double getResourceOutput() {
        return resourceOutput;
    }

    public void setResourceOutput(double resourceOutput) {
        this.resourceOutput = Math.max(0.0, resourceOutput);
    }

    public double getBudgetPerTick() {
        return budgetPerTick;
    }

    public void setBudgetPerTick(double budgetPerTick) {
        this.budgetPerTick = Math.max(0.0, budgetPerTick);
    }

    // --- Forces ---

    public Army getGarrison() {
        return garrison;
    }

    public void setGarrison(Army garrison) {
        this.garrison = garrison;
    }

    public boolean hasGarrison() {
        return garrison != null;
    }

    public InsurgentCell getInsurgentCell() {
        return insurgentCell;
    }

    public void setInsurgentCell(InsurgentCell insurgentCell) {
        this.insurgentCell = Objects.requireNonNull(insurgentCell, "insurgentCell");
    }

    /** Rounded value for UI display. */
    public int getStabilityPercent() {
        return (int) Math.round(stability);
    }

    public int getInsurgentPresencePercent() {
        return (int) Math.round(insurgentPresence);
    }

    public int getInfrastructurePercent() {
        return (int) Math.round(infrastructure);
    }

    public int getCorruptionPercent() {
        return (int) Math.round(corruption);
    }

    public int getPopulationSupportPercent() {
        return (int) Math.round(populationSupport);
    }

    @Override
    public String toString() {
        return "Region{" + id
                + ", stability=" + getStabilityPercent()
                + ", insurgency=" + getInsurgentPresencePercent()
                + ", infra=" + getInfrastructurePercent()
                + ", corruption=" + getCorruptionPercent()
                + ", support=" + getPopulationSupportPercent()
                + ", garrison=" + (garrison != null)
                + '}';
    }
}
