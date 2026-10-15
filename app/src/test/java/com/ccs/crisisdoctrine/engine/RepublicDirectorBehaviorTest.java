package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.DiplomacyState;
import com.ccs.crisisdoctrine.model.Faction;
import com.ccs.crisisdoctrine.model.InsurgentCell;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.RepublicAction;
import com.ccs.crisisdoctrine.model.RepublicState;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

/** Behavioral checks for delayed branches, identity changes, deadlines and durable civil powers. */
public class RepublicDirectorBehaviorTest {
    @Test public void forceCreatesRadicalsAtNextStageAndAidChangesTheFollowingStage() {
        Fixture world = new Fixture();
        RepublicState state = new RepublicState();
        RepublicDirector director = new RepublicDirector(state);
        director.initialize(world);
        world.day = 2;
        director.onDay(world);
        assertEquals("strike", state.story.id);
        assertTrue(director.act(world, RepublicAction.STORY_FORCE, "province"));
        int fighters = world.region.getInsurgentCell().getFighters();
        world.day = 5;
        director.onDay(world);
        assertEquals("republic_story_strike_1_force", state.story.getDescriptionKey());
        assertEquals(fighters + 8, world.region.getInsurgentCell().getFighters());
        assertTrue(director.act(world, RepublicAction.STORY_AID, "province"));
        world.day = 8;
        director.onDay(world);
        assertEquals("republic_story_strike_2_aid", state.story.getDescriptionKey());
        assertTrue(world.region.hasConvoyEscort());
    }

    @Test public void replacingARegionalFigureChangesThePersonAndIsLimitedToOnceADay() {
        Fixture world = new Fixture();
        RepublicState state = new RepublicState();
        RepublicDirector director = new RepublicDirector(state);
        director.initialize(world);
        String oldName = world.region.getRegionalFigure().getName();
        assertTrue(director.act(world, RepublicAction.REPLACE_FIGURE, "province"));
        assertNotEquals(oldName, world.region.getRegionalFigure().getName());
        assertEquals(1, state.figures.get("province").replacements);
        double treasury = world.treasury;
        assertFalse(director.act(world, RepublicAction.SUPPORT_FIGURE, "province"));
        assertEquals(treasury, world.treasury, 0);
        assertEquals("republic_unavailable_figure_busy",
                director.unavailableReason(world, RepublicAction.SUPPORT_FIGURE, "province"));
    }

    @Test public void fulfillingAnExpiredPromiseDoesNotRewriteTheBreach() {
        Fixture world = new Fixture();
        RepublicState state = new RepublicState();
        RepublicDirector director = new RepublicDirector(state);
        director.initialize(world);
        world.day = 2;
        director.onDay(world);
        assertTrue(director.act(world, RepublicAction.STORY_NEGOTIATE, "province"));
        RepublicState.Promise promise = state.promises.get(0);
        world.day = promise.deadline + 1;
        world.region.setPopulationSupport(promise.targetProgress + 1);
        director.onDay(world);
        assertEquals(RepublicState.PromiseStatus.BROKEN, promise.status);
        assertEquals(1, state.brokenPromises);
        assertEquals(0, state.keptPromises);
    }

    @Test public void delayedAidCanFulfilAPromiseOnItsExactDeadline() {
        Fixture world = new Fixture();
        RepublicState state = new RepublicState();
        RepublicDirector director = new RepublicDirector(state);
        director.initialize(world);
        state.story = new RepublicState.Story();
        state.story.id = "strike";
        state.story.regionId = "province";
        state.story.branch = "aid";
        state.story.awaitingChoice = false;
        state.story.dueDay = 3;
        RepublicState.Promise promise = new RepublicState.Promise();
        promise.id = "strike_0";
        promise.regionId = "province";
        promise.objective = "republic_promise_support";
        promise.targetProgress = world.region.getPopulationSupport() + 2;
        promise.deadline = 3;
        state.promises.add(promise);
        world.day = 3;
        director.onDay(world);
        assertEquals(RepublicState.PromiseStatus.KEPT, promise.status);
        assertEquals(1, state.keptPromises);
    }

    @Test public void emergencyLiftCreatesDurableConsentAndMilitiaDemobilizationIsReal() {
        Fixture world = new Fixture();
        RepublicState state = new RepublicState();
        RepublicDirector director = new RepublicDirector(state);
        director.initialize(world);
        director.startRecovery(world);
        int before = world.region.getInsurgentCell().getFighters();
        assertTrue(director.act(world, RepublicAction.DEMOBILIZE, "province"));
        assertTrue(world.region.getInsurgentCell().getFighters() < before);
        assertTrue(director.act(world, RepublicAction.LIFT_EMERGENCY, "province"));
        double trust = world.advisor.getTrust();
        double support = world.region.getPopulationSupport();
        world.day = 1;
        director.onDay(world);
        assertTrue(world.advisor.getTrust() > trust);
        assertTrue(world.region.getPopulationSupport() > support);
        assertTrue(state.recoveryActions.contains("LIFT_EMERGENCY:province"));
        assertFalse(director.act(world, RepublicAction.LIFT_EMERGENCY, "province"));
    }

    @Test public void chronicleAndBriefingUseLocalizedNameKeysButTargetsRemainIds() {
        Fixture world = new Fixture();
        RepublicState state = new RepublicState();
        RepublicDirector director = new RepublicDirector(state);
        director.initialize(world);
        assertTrue(director.act(world, RepublicAction.SUPPORT_FIGURE, "province"));
        RepublicState.ChronicleEntry action = state.chronicle.get(state.chronicle.size() - 1);
        assertEquals("region_verhava", action.args[1]);
        assertTrue(state.figures.containsKey("province"));
        assertEquals("region_verhava", state.briefing.stream()
                .filter(b -> b.key.equals("republic_brief_region")).findFirst().get().args[0]);
        RepublicState copy = new RepublicState(state);
        copy.chronicle.get(0).args[0] = "mutated";
        assertNotEquals(copy.chronicle.get(0).args[0], state.chronicle.get(0).args[0]);
    }

    private static class Fixture implements RepublicDirector.World {
        final Region region = new Region("province", "region_verhava", Collections.emptyList());
        final List<Region> regions = new ArrayList<>();
        final List<Faction> factions = new ArrayList<>();
        final Advisor advisor = new Advisor(60, 60, 75);
        final DiplomacyState diplomacy = new DiplomacyState();
        long day;
        double treasury = 10000;
        double debt;
        Fixture() {
            region.setStability(60);
            region.setPopulationSupport(40);
            region.setCorruption(30);
            region.setInfrastructure(50);
            region.setResourceOutput(40);
            region.setInsurgentPresence(18);
            region.setInsurgentCell(new InsurgentCell(30, 100));
            regions.add(region);
        }
        public List<Region> regions() { return regions; }
        public List<Faction> factions() { return factions; }
        public Advisor advisor() { return advisor; }
        public long day() { return day; }
        public double treasury() { return treasury; }
        public double debt() { return debt; }
        public boolean spend(double amount) {
            if (treasury < amount) return false;
            treasury -= amount; return true;
        }
        public void addTreasury(double amount) { treasury += amount; }
        public void addDebt(double amount) { debt += amount; }
        public DiplomacyState diplomacy() { return diplomacy; }
    }
}
