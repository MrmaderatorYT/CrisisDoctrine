package com.ccs.crisisdoctrine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.ccs.crisisdoctrine.engine.SimulationRules;
import com.ccs.crisisdoctrine.model.Region;

import java.util.Arrays;

import org.junit.Test;

/**
 * Plain-JVM tests for the balance math. No Android runtime required — this is the
 * payoff of keeping SimulationRules pure and the model layer framework-free.
 */
public class SimulationRulesTest {

    private static final double EPSILON = 1e-9;

    @Test
    public void nextStability_matchesCoreFormula() {
        // S' = 50 + 20*0.05 - 30*0.10 - 0*0.08 + 0*0.06 = 48.0
        double next = SimulationRules.nextStability(50.0, 20.0, 30.0, 0.0, 0.0);
        assertEquals(48.0, next, EPSILON);
    }

    @Test
    public void nextStability_suppressionAndInsurgencyApplied() {
        // S' = 50 + 0 - 0 - 40*0.08 + 10*0.06 = 47.4
        double next = SimulationRules.nextStability(50.0, 0.0, 0.0, 40.0, 10.0);
        assertEquals(47.4, next, EPSILON);
    }

    @Test
    public void nextStability_clampsToMetricRange() {
        assertEquals(100.0, SimulationRules.nextStability(99.0, 100.0, 0.0, 0.0, 100.0), EPSILON);
        assertEquals(0.0, SimulationRules.nextStability(1.0, 0.0, 100.0, 100.0, 0.0), EPSILON);
    }

    @Test
    public void nextInsurgentPresence_suppressionReducesPresence() {
        double unsuppressed = SimulationRules.nextInsurgentPresence(50.0, 2.0, 40.0, 30.0, 0.0, 20.0);
        double suppressed = SimulationRules.nextInsurgentPresence(50.0, 2.0, 40.0, 30.0, 12.0, 20.0);
        assertTrue("suppression must reduce presence", suppressed < unsuppressed);
    }

    @Test
    public void regionIncome_growsWithInfrastructure_shrinksWithCorruption() {
        double poorInfra = SimulationRules.regionIncome(50.0, 10.0, 20.0);
        double richInfra = SimulationRules.regionIncome(50.0, 90.0, 20.0);
        assertTrue(richInfra > poorInfra);

        double clean = SimulationRules.regionIncome(50.0, 50.0, 0.0);
        double corrupt = SimulationRules.regionIncome(50.0, 50.0, 80.0);
        assertTrue(corrupt < clean);
    }

    @Test
    public void nextPopulationSupport_driftsTowardStabilityTarget() {
        // Stable, clean region: support should climb.
        double rising = SimulationRules.nextPopulationSupport(40.0, 90.0, 10.0);
        assertTrue(rising > 40.0);

        // Collapsed, corrupt region: support should fall.
        double falling = SimulationRules.nextPopulationSupport(60.0, 10.0, 80.0);
        assertTrue(falling < 60.0);
    }

    @Test
    public void nextCorruption_decaysWithoutBudget() {
        assertTrue(SimulationRules.nextCorruption(50.0, 0.0) < 50.0);
    }

    @Test
    public void spreadsToNeighbours_onlyAboveThreshold() {
        assertFalse(SimulationRules.spreadsToNeighbours(SimulationRules.SPREAD_THRESHOLD));
        assertTrue(SimulationRules.spreadsToNeighbours(SimulationRules.SPREAD_THRESHOLD + 1.0));
    }

    @Test
    public void transportRepairAndConvoyEscort_haveClearDurations() {
        Region region = new Region("test", "region_test", Arrays.asList("neighbour"));
        region.cutRoute("neighbour", 4);
        region.closePort(3);
        region.protectConvoys(6);

        region.repairRoutes();
        region.reopenPort();
        assertTrue(region.isRouteOpen("neighbour"));
        assertFalse(region.isPortClosed());
        assertTrue(region.hasConvoyEscort());

        for (int day = 0; day < 6; day++) {
            region.ageRoutes();
        }
        assertFalse(region.hasConvoyEscort());
    }
}
