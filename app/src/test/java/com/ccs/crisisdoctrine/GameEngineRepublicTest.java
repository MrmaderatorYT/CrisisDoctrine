package com.ccs.crisisdoctrine;

import com.ccs.crisisdoctrine.engine.GameEngine;
import com.ccs.crisisdoctrine.engine.WorldFactory;
import com.ccs.crisisdoctrine.model.*;
import org.junit.After;
import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Exercises the actual asynchronous engine, settlements, saves and political order economy. */
public class GameEngineRepublicTest {
    private final List<GameEngine> engines = new ArrayList<>();
    @After public void close() { for (GameEngine engine : engines) engine.shutdown(); }

    private GameEngine create(CampaignScenario scenario) {
        GameEngine engine = new GameEngine(WorldFactory.createInitialWorld(), 42L,
                AdvisorArchetype.TECHNOCRAT, Difficulty.CADET, CampaignMode.STANDARD, scenario);
        engines.add(engine);
        return engine;
    }

    /** A queued barrier captures the state even when the preceding command was rejected. */
    private GameState step(GameEngine engine, Runnable command) throws Exception {
        AtomicReference<GameState> result = new AtomicReference<>();
        CountDownLatch finished = new CountDownLatch(1);
        engine.setListener(new GameEngine.Listener() {
            @Override public void onGameStateUpdated(GameState state) {
                for (LogEntry entry : state.getEvents()) {
                    if (entry.getKind() == LogEntry.Kind.CAMPAIGN_RESUMED) {
                        result.set(state); finished.countDown();
                    }
                }
            }
            @Override public void onSimulationFaulted() { finished.countDown(); }
        });
        command.run();
        engine.startRestored();
        assertTrue("simulation timed out", finished.await(10, TimeUnit.SECONDS));
        assertFalse("simulation fault", engine.isFaulted());
        assertNotNull(result.get());
        return result.get();
    }

    @Test public void scenarioSetupIsDistinctAndInitializationIsIdempotent() throws Exception {
        GameEngine standard = create(CampaignScenario.STANDARD);
        GameState ordinary = step(standard, standard::start);
        assertEquals(6, ordinary.getRepublic().figures.size());
        assertFalse(ordinary.getRepublic().briefing.isEmpty());
        assertEquals(1, ordinary.getRepublic().history.size());
        GameEngine debt = create(CampaignScenario.DEBT_CRISIS);
        GameState indebted = step(debt, debt::start);
        assertTrue(indebted.getDebt() > ordinary.getDebt());
        assertEquals(indebted.getDebt(), step(debt, debt::start).getDebt(), .001);
        GameEngine coalition = create(CampaignScenario.COALITION_CRISIS);
        GameState divided = step(coalition, coalition::start);
        assertTrue(divided.getAdvisor().getAuthority() < ordinary.getAdvisor().getAuthority());
        GameEngine recovery = create(CampaignScenario.AFTER_TRUCE);
        assertTrue(step(recovery, recovery::start).getRepublic().recoveryActive);
    }

    @Test public void invalidTargetAndRepeatedRecoveryDoNotSpendOrdersOrMoney() throws Exception {
        GameEngine engine = create(CampaignScenario.AFTER_TRUCE);
        GameState initial = step(engine, engine::start);
        GameState invalid = step(engine, () -> engine.requestRepublicAction(
                RepublicAction.SUPPORT_FIGURE, "missing-region"));
        assertEquals(initial.getTreasury(), invalid.getTreasury(), .001);
        assertEquals(initial.getActionPointsLeft(), invalid.getActionPointsLeft());
        String region = initial.getRegions().get(0).getId();
        GameState rebuilt = step(engine, () -> engine.requestRepublicAction(
                RepublicAction.RESTORE_INSTITUTIONS, region));
        assertEquals(initial.getTreasury() - RepublicAction.RESTORE_INSTITUTIONS.getCost(),
                rebuilt.getTreasury(), .001);
        assertEquals(initial.getActionPointsLeft() - 1, rebuilt.getActionPointsLeft());
        assertTrue(rebuilt.getRepublic().recoveryProgress > 0);
        assertTrue(rebuilt.findRegion(region).getCorruption() < initial.findRegion(region).getCorruption());
        GameState duplicate = step(engine, () -> engine.requestRepublicAction(
                RepublicAction.RESTORE_INSTITUTIONS, region));
        assertEquals(rebuilt.getTreasury(), duplicate.getTreasury(), .001);
        assertEquals(rebuilt.getActionPointsLeft(), duplicate.getActionPointsLeft());
    }

    @Test public void figureDecisionHasImmediateMemoryAndSnapshotsAreDetached() throws Exception {
        GameEngine engine = create(CampaignScenario.STANDARD);
        GameState before = step(engine, engine::start);
        double loyalty = before.getRepublic().figures.get("verhava").loyalty;
        GameState after = step(engine, () -> engine.requestRepublicAction(
                RepublicAction.SUPPORT_FIGURE, "verhava"));
        assertTrue(after.getRepublic().figures.get("verhava").loyalty > loyalty);
        assertEquals(loyalty, before.getRepublic().figures.get("verhava").loyalty, .001);
        RepublicState copy = after.getRepublic();
        copy.figures.get("verhava").loyalty = -100;
        copy.chronicle.clear();
        assertTrue(after.getRepublic().figures.get("verhava").loyalty >= 0);
        assertFalse(after.getRepublic().chronicle.isEmpty());
        assertFalse(after.getRepublic().changes.isEmpty());
    }

    @Test public void morningChangesMeasureRealEconomyAndHistoryHasOnePointPerDay() throws Exception {
        GameEngine engine = create(CampaignScenario.STANDARD);
        GameState initial = step(engine, engine::start);
        GameState tomorrow = step(engine, engine::requestNextDay);
        assertEquals(1, tomorrow.getDay());
        assertEquals(2, tomorrow.getRepublic().history.size());
        RepublicState.BriefingItem economy = null;
        for (RepublicState.BriefingItem item : tomorrow.getRepublic().changes) {
            if (item.key.equals("republic_change_phase")
                    && item.args[0].equals("republic_phase_economy")) economy = item;
        }
        assertNotNull("economy cause missing", economy);
        assertEquals(7, economy.args.length);
        assertTrue(Math.abs(Double.parseDouble(economy.args[5])) > .05);
        assertEquals(1, initial.getRepublic().history.size());
    }

    @Test public void scenarioAndPoliticalMemoryRoundTripThroughEngineSave() throws Exception {
        GameEngine engine = create(CampaignScenario.AFTER_TRUCE);
        AtomicReference<GameEngine.SaveData> save = new AtomicReference<>();
        engine.setSaveSink(save::set);
        step(engine, engine::start);
        GameState original = step(engine, () -> engine.requestRepublicAction(
                RepublicAction.RETURN_REFUGEES, "verhava"));
        String encoded = save.get().encode();
        assertTrue(encoded.startsWith("version=5\n"));
        GameEngine restored = GameEngine.fromSave(encoded);
        engines.add(restored);
        GameState reloaded = step(restored, () -> {});
        assertEquals(original.getRepublic().scenario, reloaded.getRepublic().scenario);
        assertEquals(original.getRepublic().recoveryProgress, reloaded.getRepublic().recoveryProgress, .001);
        assertEquals(original.getRepublic().recoveryActions, reloaded.getRepublic().recoveryActions);
        assertEquals(original.getRepublic().chronicle.size(), reloaded.getRepublic().chronicle.size());
        assertEquals(original.getTreasury(), reloaded.getTreasury(), .001);
        assertEquals(original.getRepublic().history.size(), reloaded.getRepublic().history.size());
    }
}
