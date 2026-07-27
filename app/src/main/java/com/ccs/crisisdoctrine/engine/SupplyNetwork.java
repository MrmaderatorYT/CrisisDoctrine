package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Region;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Works out how well supplied each region is, by walking the adjacency graph out from the hubs.
 *
 * <p>Deployment used to be free of geography: a garrison in the furthest mountain valley suppressed
 * exactly as hard as one beside the capital. The map existed but distance meant nothing. Now
 * suppression is scaled by supply, and supply runs along roads that can be cut.</p>
 *
 * <h2>What the player actually does</h2>
 *
 * <p>Nothing routes convoys. The player reads "supply 38% — the road through Dust Basin is cut" and
 * decides whether to clear that region, build a depot, or pull the garrison back. That is the whole
 * intended interaction: logistics as a constraint on where force works, not as a second game.</p>
 *
 * <h2>Why hostile ground blocks</h2>
 *
 * <p>A region deep in insurgent hands does not pass supply through, so losing one region can strand
 * everything behind it. That is what turns the graph from decoration into terrain the player has to
 * think about, and it is what makes a faction's convoy ambush worth doing.</p>
 */
final class SupplyNetwork {

    /**
     * Hops a hub can supply. Three is deliberately small on a 6-12 region map: large enough that
     * the core is always fed, small enough that the periphery is a decision.
     */
    private static final int BASE_RANGE = 3;

    /** Above this insurgent presence a region stops passing supply through itself. */
    private static final double BLOCKING_PRESENCE = 65.0;

    /**
     * Floor on suppression for a completely unsupplied garrison.
     *
     * <p>Not zero: a garrison with no supply is badly degraded, not absent, and zeroing it would
     * make an unlucky route cut instantly hand a region to the insurgency with no way back.</p>
     */
    static final double UNSUPPLIED_SUPPRESSION = 0.25;

    private SupplyNetwork() {
        // Static utility class.
    }

    /**
     * Recomputes {@link Region#getSupplyRatio()} for every region.
     *
     * @param extraRange added to {@link #BASE_RANGE}, from the modifier bag
     */
    static void recompute(List<Region> regions, double extraRange) {
        Map<String, Region> byId = new HashMap<>();
        for (Region region : regions) {
            byId.put(region.getId(), region);
        }

        int baseRange = 3 + Math.max(0, (regions.size() - 6) / 3);
        int range = Math.max(1, baseRange + (int) Math.round(extraRange));
        Map<String, Integer> distance = new HashMap<>();
        Deque<String> queue = new ArrayDeque<>();

        for (Region region : regions) {
            if (region.isSupplyHub()) {
                distance.put(region.getId(), 0);
                queue.add(region.getId());
            }
        }
        // No hub at all would strand the whole country; treat the most developed region as one so a
        // legacy save or an odd generated world cannot end up with a nationwide supply blackout.
        if (queue.isEmpty() && !regions.isEmpty()) {
            Region fallback = regions.get(0);
            for (Region region : regions) {
                if (region.getInfrastructure() > fallback.getInfrastructure()) {
                    fallback = region;
                }
            }
            fallback.setSupplyHub(true);
            distance.put(fallback.getId(), 0);
            queue.add(fallback.getId());
        }

        while (!queue.isEmpty()) {
            Region current = byId.get(queue.poll());
            if (current == null) {
                continue;
            }
            int currentDistance = distance.get(current.getId());
            if (currentDistance >= range) {
                continue;
            }
            // Supply cannot be pushed THROUGH hostile ground, though a hostile region can still be
            // reached — the check is on the region being left, not the one being entered.
            if (currentDistance > 0 && current.getInsurgentPresence() >= BLOCKING_PRESENCE) {
                continue;
            }
            for (String neighbourId : current.getAdjacentRegionIds()) {
                if (!current.isRouteOpen(neighbourId)) {
                    continue; // Road cut.
                }
                Region neighbour = byId.get(neighbourId);
                if (neighbour == null || !neighbour.isRouteOpen(current.getId())) {
                    continue;
                }
                Integer known = distance.get(neighbourId);
                if (known != null && known <= currentDistance + 1) {
                    continue;
                }
                distance.put(neighbourId, currentDistance + 1);
                queue.add(neighbourId);
            }
        }

        for (Region region : regions) {
            Integer hops = distance.get(region.getId());
            double reach = hops == null
                    ? 0.0
                    : Math.max(0.0, (range - hops) / (double) range);
            // Infrastructure is the other half: a road that exists but is bad still throttles.
            // Terrain is deliberately NOT a factor here — it already scales suppression directly,
            // and applying it twice would make mountains punishing beyond what either number says.
            double throughput = 0.35 + 0.65 * region.getInfrastructure() / 100.0;
            region.setSupplyRatio(reach * throughput);
        }
    }

    /** Multiplier applied to a garrison's suppression for its current supply. */
    static double suppressionFactor(Region region) {
        return UNSUPPLIED_SUPPRESSION
                + (1.0 - UNSUPPLIED_SUPPRESSION) * region.getSupplyRatio();
    }
}
