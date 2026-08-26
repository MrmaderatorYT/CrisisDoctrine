package com.ccs.crisisdoctrine.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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

    /**
     * Geography. Final, because a region does not move: terrain and position are identity, and
     * making them mutable would mean the map could change under a snapshot the UI is drawing.
     */
    private final Terrain terrain;

    /** Abstract map coordinates, 0..1000. Not screen pixels — the map view scales them. */
    private final int mapX;
    private final int mapY;

    /** Thousands of people. Scales income and how many fighters the insurgency can draw on. */
    private double population;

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

    /** Whether supply originates here. The capital always is; others can be built. */
    private boolean supplyHub;

    /**
     * How well supplied this region currently is, 0..1. Derived each day by the supply pass, held
     * here so the UI can show it and the suppression formula can read it without recomputing.
     */
    private double supplyRatio = 1.0;

    /** A closed port loses commercial output until the closure expires. */
    private int portClosedDays;
    private int convoyEscortDays;
    private RegionalFigure regionalFigure;

    /**
     * Neighbour id → days the route to it stays cut.
     *
     * <p>A map, so {@link #copy()} must build a new one. Sharing it would let the UI thread read a
     * table the simulation is editing — the exact hazard the deep copy exists to prevent.</p>
     */
    private final Map<String, Integer> routeStatus = new HashMap<>();

    /**
     * Legacy constructor: plains at the origin.
     *
     * <p>Kept so the hand-authored scenario and existing callers compile unchanged. A generated
     * world always uses the full constructor.</p>
     */
    public Region(String id, String nameKey, List<String> adjacentRegionIds) {
        this(id, nameKey, adjacentRegionIds, Terrain.PLAINS, 0, 0, 100.0);
    }

    public Region(String id, String nameKey, List<String> adjacentRegionIds, Terrain terrain,
                  int mapX, int mapY, double population) {
        this.id = Objects.requireNonNull(id, "id");
        this.nameKey = Objects.requireNonNull(nameKey, "nameKey");
        this.adjacentRegionIds = Collections.unmodifiableList(new ArrayList<>(adjacentRegionIds));
        this.terrain = Objects.requireNonNull(terrain, "terrain");
        this.mapX = mapX;
        this.mapY = mapY;
        this.population = Math.max(0.0, population);
        this.insurgentCell = new InsurgentCell(0, 0.0);
    }

    /** Deep copy used to build immutable {@code GameState} snapshots for the UI thread. */
    public Region copy() {
        // Geography goes through the constructor because it is final. Everything mutable is copied
        // by value below; anything added later that is a collection must be copied, not shared —
        // a shared reference here would let the UI thread read half-mutated world state.
        Region copy = new Region(id, nameKey, adjacentRegionIds, terrain, mapX, mapY, population);
        copy.stability = stability;
        copy.insurgentPresence = insurgentPresence;
        copy.infrastructure = infrastructure;
        copy.corruption = corruption;
        copy.populationSupport = populationSupport;
        copy.resourceOutput = resourceOutput;
        copy.budgetPerTick = budgetPerTick;
        copy.garrison = garrison == null ? null : garrison.copy();
        copy.insurgentCell = insurgentCell.copy();
        copy.supplyHub = supplyHub;
        copy.supplyRatio = supplyRatio;
        copy.portClosedDays = portClosedDays;
        copy.convoyEscortDays = convoyEscortDays;
        copy.regionalFigure = regionalFigure;
        // A new map, not the same reference: see the field comment.
        copy.routeStatus.putAll(routeStatus);
        return copy;
    }

    public boolean isSupplyHub() {
        return supplyHub;
    }

    public void setSupplyHub(boolean supplyHub) {
        this.supplyHub = supplyHub;
    }

    public double getSupplyRatio() {
        return supplyRatio;
    }

    public void setSupplyRatio(double supplyRatio) {
        this.supplyRatio = Math.max(0.0, Math.min(1.0, supplyRatio));
    }

    public int getSupplyPercent() {
        return (int) Math.round(supplyRatio * 100.0);
    }

    public boolean isPortClosed() { return portClosedDays > 0; }

    public int getPortClosedDays() { return portClosedDays; }

    public void closePort(int days) { portClosedDays = Math.max(portClosedDays, Math.max(0, days)); }

    public void reopenPort() { portClosedDays = 0; }

    public int getConvoyEscortDays() { return convoyEscortDays; }
    public boolean hasConvoyEscort() { return convoyEscortDays > 0; }
    public void protectConvoys(int days) { convoyEscortDays = Math.max(convoyEscortDays, Math.max(0, days)); }

    /** Engineers restore every adjacent edge from this region, mirroring the cut on both ends. */
    public void repairRoutes() {
        for (String neighbourId : adjacentRegionIds) {
            routeStatus.remove(neighbourId);
        }
    }

    public void repairRoute(String neighbourId) { routeStatus.remove(neighbourId); }

    public RegionalFigure getRegionalFigure() { return regionalFigure; }
    public void setRegionalFigure(RegionalFigure regionalFigure) { this.regionalFigure = regionalFigure; }

    /** Whether the road to a neighbour is currently passable for supply. */
    public boolean isRouteOpen(String neighbourId) {
        Integer daysCut = routeStatus.get(neighbourId);
        return daysCut == null || daysCut <= 0;
    }

    public void cutRoute(String neighbourId, int days) {
        routeStatus.put(neighbourId, Math.max(0, days));
    }

    /** Called once per day; a route reopens on its own once nobody is ambushing it. */
    public void ageRoutes() {
        for (Map.Entry<String, Integer> entry : routeStatus.entrySet()) {
            if (entry.getValue() > 0) {
                entry.setValue(entry.getValue() - 1);
            }
        }
        if (portClosedDays > 0) {
            portClosedDays--;
        }
        if (convoyEscortDays > 0) {
            convoyEscortDays--;
        }
    }

    public Map<String, Integer> getRouteStatus() {
        return Collections.unmodifiableMap(routeStatus);
    }

    public Terrain getTerrain() {
        return terrain;
    }

    public int getMapX() {
        return mapX;
    }

    public int getMapY() {
        return mapY;
    }

    public double getPopulation() {
        return population;
    }

    public void setPopulation(double population) {
        this.population = Math.max(0.0, population);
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
