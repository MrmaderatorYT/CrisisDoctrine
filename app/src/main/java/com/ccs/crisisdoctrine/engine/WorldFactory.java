package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.InsurgentCell;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.RegionalFigure;
import com.ccs.crisisdoctrine.model.Terrain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Builds the opening scenario: the fictional republic of Veridia, six regions with a
 * mature insurgency in the Azar Highlands and a budding one in the Dust Basin.
 * Adjacency is a symmetric graph — every edge is declared on both regions.
 */
public final class WorldFactory {

    private WorldFactory() {
        // Static factory.
    }

    public static List<Region> createInitialWorld() {
        List<Region> world = new ArrayList<>();

        Region capital = new Region("verhava", "region_verhava",
                Arrays.asList("kestrel_coast", "north_reaches", "azar_highlands", "dust_basin", "port_meridian"),
                Terrain.URBAN, 500, 500, 1400.0);
        capital.setSupplyHub(true);
        capital.setRegionalFigure(new RegionalFigure("Governor Ilyan Voss", RegionalFigure.Role.GOVERNOR));
        setMetrics(capital, 78, 5, 70, 45, 60, 330, 95);
        world.add(capital);

        Region azar = new Region("azar_highlands", "region_azar_highlands",
                Arrays.asList("north_reaches", "verhava", "dust_basin"),
                // Mountains: suppression works at 0.65 here, which is why the Highlands are the
                // opening problem and cannot simply be garrisoned into submission.
                Terrain.MOUNTAINS, 760, 330, 260.0);
        setMetrics(azar, 50, 55, 25, 60, 35, 130, 120);
        azar.setInsurgentCell(new InsurgentCell(120, 60.0));
        azar.setRegionalFigure(new RegionalFigure("Colonel Mara Dain", RegionalFigure.Role.COMMANDER));
        world.add(azar);

        Region kestrel = new Region("kestrel_coast", "region_kestrel_coast",
                Arrays.asList("verhava", "north_reaches", "port_meridian"),
                Terrain.COAST, 210, 380, 520.0);
        setMetrics(kestrel, 66, 5, 55, 35, 55, 200, 70);
        world.add(kestrel);

        Region north = new Region("north_reaches", "region_north_reaches",
                Arrays.asList("kestrel_coast", "verhava", "azar_highlands"),
                Terrain.FOREST, 480, 170, 240.0);
        setMetrics(north, 60, 10, 35, 40, 50, 155, 80);
        north.setInsurgentCell(new InsurgentCell(15, 10.0));
        world.add(north);

        Region port = new Region("port_meridian", "region_port_meridian",
                Arrays.asList("kestrel_coast", "verhava", "dust_basin"),
                Terrain.COAST, 250, 720, 610.0);
        setMetrics(port, 58, 8, 60, 50, 48, 290, 90);
        world.add(port);

        Region dust = new Region("dust_basin", "region_dust_basin",
                Arrays.asList("azar_highlands", "verhava", "port_meridian"),
                Terrain.DESERT, 700, 780, 190.0);
        setMetrics(dust, 50, 25, 30, 55, 40, 310, 100);
        dust.setInsurgentCell(new InsurgentCell(40, 25.0));
        dust.setRegionalFigure(new RegionalFigure("Nadir Sef", RegionalFigure.Role.BROKER));
        world.add(dust);

        return world;
    }

    private static void setMetrics(Region region,
                                   double stability,
                                   double insurgentPresence,
                                   double infrastructure,
                                   double corruption,
                                   double populationSupport,
                                   double resourceOutput,
                                   double budgetPerTick) {
        region.setStability(stability);
        region.setInsurgentPresence(insurgentPresence);
        region.setInfrastructure(infrastructure);
        region.setCorruption(corruption);
        region.setPopulationSupport(populationSupport);
        region.setResourceOutput(resourceOutput);
        region.setBudgetPerTick(budgetPerTick);
    }
}
