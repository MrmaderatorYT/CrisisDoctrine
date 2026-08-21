package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Faction;
import com.ccs.crisisdoctrine.model.Ideology;
import com.ccs.crisisdoctrine.model.InsurgentCell;
import com.ccs.crisisdoctrine.model.LeaderTrait;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.Terrain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Creates the insurgencies a world starts with, and names them.
 *
 * <p>Every region with fighters used to have its own anonymous cell, so a world with four hot
 * regions had four unrelated problems. Cells are grouped into a handful of named factions instead:
 * one enemy operating in three regions is a story, three separate cells are bookkeeping.</p>
 *
 * <p>Ideology follows the ground. A mountain insurgency that wants its own valley is a separatist;
 * one rooted in the capital is revolutionary. That is what makes the map's terrain readable as
 * politics rather than only as combat modifiers.</p>
 */
final class FactionForge {

    /** Deliberately few. Six named enemies is a political landscape; twelve is a spreadsheet. */
    private static final int MAX_FACTIONS = 4;

    private FactionForge() {
        // Static factory.
    }

    /**
     * Builds factions for whichever regions already have fighters, and assigns the cells to them.
     *
     * <p>Called once when a campaign starts. Regions with no fighters get no faction — an
     * insurgency has to come from somewhere.</p>
     */
    static Map<String, Faction> createFor(List<Region> regions, Rng rng) {
        List<Region> seeded = new ArrayList<>();
        for (Region region : regions) {
            if (region.getInsurgentCell().getFighters() > 0) {
                seeded.add(region);
            }
        }
        Map<String, Faction> factions = new LinkedHashMap<>();
        if (seeded.isEmpty()) {
            return factions;
        }

        // Strongest regions found first, so the largest insurgency gets its own identity rather
        // than being absorbed into a neighbour's.
        seeded.sort((a, b) -> Double.compare(
                b.getInsurgentCell().getFighters(), a.getInsurgentCell().getFighters()));

        int wanted = Math.min(MAX_FACTIONS, Math.max(1, seeded.size() / 2 + 1));
        List<Faction> created = new ArrayList<>(wanted);
        for (int i = 0; i < wanted && i < seeded.size(); i++) {
            Region home = seeded.get(i);
            Ideology ideology = ideologyFor(home, rng);
            String prefixId = NameForge.factionPrefix(rng, ideology);
            String root = NameForge.factionRoot(rng);
            String leader = NameForge.personName(rng);
            Faction faction = new Faction("fac_" + i + "_" + home.getId(), prefixId, root, leader,
                    ideology, home.getId());
            faction.setTreasury(40.0 + rng.nextInt(80));
            faction.setLegitimacy(30.0 + rng.nextInt(35));
            faction.setLeaderTrait(LeaderTrait.values()[rng.nextInt(LeaderTrait.values().length)]);
            factions.put(faction.getId(), faction);
            created.add(faction);
            home.getInsurgentCell().setFactionId(faction.getId());
        }

        // Remaining seeded regions join whichever faction is nearest, so a faction holds ground
        // rather than existing in exactly one place.
        for (int i = wanted; i < seeded.size(); i++) {
            Region region = seeded.get(i);
            Faction nearest = nearestFaction(created, regions, region);
            if (nearest != null) {
                region.getInsurgentCell().setFactionId(nearest.getId());
            }
        }
        return factions;
    }

    private static Ideology ideologyFor(Region home, Rng rng) {
        Terrain terrain = home.getTerrain();
        if (terrain == Terrain.MOUNTAINS || terrain == Terrain.MARSH) {
            int r = rng.nextInt(100);
            return r < 50 ? Ideology.SEPARATIST : r < 80 ? Ideology.ZEALOT : Ideology.WARLORD;
        }
        if (terrain == Terrain.URBAN) {
            int r = rng.nextInt(100);
            return r < 50 ? Ideology.REVOLUTIONARY : r < 80 ? Ideology.CARTEL : Ideology.WARLORD;
        }
        if (terrain == Terrain.COAST || terrain == Terrain.DESERT) {
            int r = rng.nextInt(100);
            return r < 40 ? Ideology.CARTEL : r < 70 ? Ideology.SEPARATIST : Ideology.WARLORD;
        }
        int roll = rng.nextInt(100);
        return roll < 25 ? Ideology.REVOLUTIONARY
                : roll < 50 ? Ideology.SEPARATIST
                : roll < 70 ? Ideology.CARTEL
                : roll < 85 ? Ideology.ZEALOT : Ideology.WARLORD;
    }

    private static Faction nearestFaction(List<Faction> factions, List<Region> regions,
                                          Region from) {
        Map<String, Region> byId = new LinkedHashMap<>();
        for (Region region : regions) {
            byId.put(region.getId(), region);
        }
        Faction best = null;
        long bestDistance = Long.MAX_VALUE;
        for (Faction faction : factions) {
            Region home = byId.get(faction.getHomeRegionId());
            if (home == null) {
                continue;
            }
            long dx = home.getMapX() - from.getMapX();
            long dy = home.getMapY() - from.getMapY();
            long distance = dx * dx + dy * dy;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = faction;
            }
        }
        return best;
    }

    /**
     * Attaches any unowned cell to a faction.
     *
     * <p>Spread seeds cells in neighbouring regions, and those arrive with no owner. Without this a
     * campaign would slowly fill up with anonymous insurgents again, which is the exact situation
     * factions replaced.</p>
     */
    static void adoptOrphanCells(List<Region> regions, Map<String, Faction> factions) {
        if (factions.isEmpty()) {
            return;
        }
        List<Faction> living = new ArrayList<>();
        for (Faction faction : factions.values()) {
            if (!faction.isDefunct()) {
                living.add(faction);
            }
        }
        if (living.isEmpty()) {
            return;
        }
        for (Region region : regions) {
            InsurgentCell cell = region.getInsurgentCell();
            if (cell.getFighters() <= 0 || cell.getFactionId() != null) {
                continue;
            }
            Faction nearest = nearestFaction(living, regions, region);
            if (nearest != null) {
                cell.setFactionId(nearest.getId());
            }
        }
    }
}
