package com.ccs.crisisdoctrine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.ccs.crisisdoctrine.engine.DilemmaCatalog;
import com.ccs.crisisdoctrine.engine.GameEngine;
import com.ccs.crisisdoctrine.engine.WorldFactory;
import com.ccs.crisisdoctrine.model.GameCommand;
import com.ccs.crisisdoctrine.model.DilemmaTemplate;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.GameStatus;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.model.PolicyDecision;
import com.ccs.crisisdoctrine.model.Region;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Headless smoke test of the turn-based engine: drives the real simulation thread and
 * asserts on the published snapshots. Runs on the plain JVM with a fixed random seed.
 */
public class GameEngineSmokeTest {

    private GameEngine engine;

    @Before
    public void setUp() {
        engine = new GameEngine(WorldFactory.createInitialWorld(), 42L);
    }

    @After
    public void tearDown() {
        engine.shutdown();
    }

    @Test
    public void start_publishesOpeningSceneAndInitialWorld() throws InterruptedException {
        GameState state = awaitNextSnapshot(engine::start);

        assertEquals(6, state.getRegions().size());
        assertEquals(0, state.getDay());
        assertEquals(GameStatus.RUNNING, state.getStatus());
        assertEquals(2, state.getActionPointsLeft()); // Resolve 50 -> 2 orders per day.
        assertTrue(containsKind(state, LogEntry.Kind.INTRO_ARRIVAL));
    }

    @Test
    public void order_resolvesImmediatelyAndSpendsActionPoint() throws InterruptedException {
        awaitNextSnapshot(engine::start);
        GameState state = awaitNextSnapshot(() ->
                engine.requestOrder(new GameCommand(PolicyDecision.DEPLOY_ARMY, "azar_highlands")));

        Region azar = state.findRegion("azar_highlands");
        assertNotNull(azar);
        assertTrue("garrison should be deployed", azar.hasGarrison());
        assertEquals(1, state.getArmiesInReserve());
        assertEquals(1, state.getActionPointsLeft());
        assertTrue(containsKind(state, LogEntry.Kind.ORDER_DEPLOY));
    }

    @Test
    public void nextDay_advancesWorldAndResetsActionPoints() throws InterruptedException {
        awaitNextSnapshot(engine::start);
        awaitNextSnapshot(() ->
                engine.requestOrder(new GameCommand(PolicyDecision.DEPLOY_ARMY, "azar_highlands")));

        GameState day1 = awaitNextSnapshot(engine::requestNextDay);
        assertEquals(1, day1.getDay());
        assertTrue(containsKind(day1, LogEntry.Kind.DAY_HEADER));
        assertTrue(containsKind(day1, LogEntry.Kind.ECONOMY));
        assertEquals(day1.getAdvisor().getOrdersPerDay(), day1.getActionPointsLeft());

        answerDilemmaIfPending(day1);
        GameState day2 = awaitNextSnapshot(engine::requestNextDay);
        assertEquals(2, day2.getDay());
        assertEquals(GameStatus.RUNNING, day2.getStatus());
    }

    @Test
    public void detachedAutosave_roundTripsOffSimulationThread() throws InterruptedException {
        CountDownLatch saveReady = new CountDownLatch(1);
        AtomicReference<GameEngine.SaveData> capturedSave = new AtomicReference<>();
        engine.setSaveSink(save -> {
            capturedSave.set(save);
            saveReady.countDown();
        });
        engine.start();
        assertTrue("engine did not capture autosave data", saveReady.await(5, TimeUnit.SECONDS));

        // Encoding deliberately happens here, outside the simulation callback, as it does on the
        // Android I/O executor.
        String encoded = capturedSave.get().encode();
        GameEngine restored = GameEngine.fromSave(encoded);
        try {
            CountDownLatch restoredReady = new CountDownLatch(1);
            AtomicReference<GameState> restoredState = new AtomicReference<>();
            restored.setListener(state -> {
                restoredState.set(state);
                restoredReady.countDown();
            });
            restored.startRestored();
            assertTrue("restored engine did not publish", restoredReady.await(5, TimeUnit.SECONDS));
            assertEquals(0, restoredState.get().getDay());
            assertEquals(6, restoredState.get().getRegions().size());
        } finally {
            restored.shutdown();
        }
    }

    /** A story dilemma blocks the next day; answer the free option to move on. */
    private void answerDilemmaIfPending(GameState state) throws InterruptedException {
        if (state.getPendingDilemma() != null) {
            // Dilemmas became data in P8: PendingDilemma carries a template id, and option costs
            // live on the template rather than on an enum.
            DilemmaTemplate template =
                    DilemmaCatalog.byId(state.getPendingDilemma().getTemplateId());
            int freeOption = template != null
                    && template.getOptions().get(0).getTreasuryCost() == 0.0 ? 0 : 1;
            GameState after = awaitNextSnapshot(() -> engine.resolveDilemma(freeOption));
            assertEquals(null, after.getPendingDilemma());
        }
    }

    @Test
    public void invalidOrder_isSkippedWithoutSpendingActionPoint() throws InterruptedException {
        awaitNextSnapshot(engine::start);
        // Withdrawing from a region with no garrison must be rejected: no log entry,
        // no action point spent.
        GameState state = awaitNextSnapshot(() -> {
            engine.requestOrder(new GameCommand(PolicyDecision.WITHDRAW_ARMY, "verhava"));
            // A valid order right behind it proves the invalid one was skipped silently.
            engine.requestOrder(new GameCommand(PolicyDecision.HEARTS_AND_MINDS, "dust_basin"));
        });

        assertEquals(1, state.getActionPointsLeft());
        assertFalse(containsKind(state, LogEntry.Kind.ORDER_WITHDRAW));
        assertTrue(containsKind(state, LogEntry.Kind.ORDER_HEARTS));
    }

    private static boolean containsKind(GameState state, LogEntry.Kind kind) {
        for (LogEntry entry : state.getEvents()) {
            if (entry.getKind() == kind) {
                return true;
            }
        }
        return false;
    }

    /** Registers a fresh listener, runs the action, waits for the resulting snapshot. */
    private GameState awaitNextSnapshot(Runnable action) throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<GameState> captured = new AtomicReference<>();
        engine.setListener(state -> {
            captured.set(state);
            latch.countDown();
        });
        action.run();
        assertTrue("engine did not publish a snapshot in time", latch.await(5, TimeUnit.SECONDS));
        return captured.get();
    }
}
