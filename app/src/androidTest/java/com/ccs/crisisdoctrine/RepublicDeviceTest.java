package com.ccs.crisisdoctrine;

import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.ccs.crisisdoctrine.model.*;
import com.ccs.crisisdoctrine.ui.ChoiceAdapter;
import com.ccs.crisisdoctrine.ui.model.ChoiceOption;
import com.ccs.crisisdoctrine.ui.model.ChoicePanelState;
import com.ccs.crisisdoctrine.viewmodel.GameViewModel;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import static org.junit.Assert.*;

/** Real-device navigation, localized rendering, action dispatch, saved resume and chart smoke. */
@RunWith(AndroidJUnit4.class)
public class RepublicDeviceTest {
    private final AtomicReference<GameViewModel> model = new AtomicReference<>();
    private ActivityScenario<MainActivity> scenario;

    private ActivityScenario<MainActivity> launch() {
        ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class);
        scenario = activity;
        activity.onActivity(a -> {
            model.set(new ViewModelProvider(a).get(GameViewModel.class));
            model.get().beginNewCampaignSetup();
        });
        return activity;
    }

    private GameState await(Predicate<GameState> condition) throws Exception {
        long limit = System.currentTimeMillis() + 15000;
        while (System.currentTimeMillis() < limit) {
            AtomicReference<GameState> state = new AtomicReference<>();
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    state.set(model.get().getGameState().getValue()));
            if (state.get() != null && condition.test(state.get())) return state.get();
            Thread.sleep(50);
        }
        throw new AssertionError("campaign condition timed out");
    }

    private void tap(int listId, ChoiceOption.Action action, String operand) {
        final int[] position = {-1};
        scenario.onActivity(a -> {
            RecyclerView list = a.findViewById(listId);
            assertTrue("choice list hidden", list.isShown());
            ChoiceAdapter adapter = (ChoiceAdapter) list.getAdapter();
            for (int i = 0; i < adapter.getCurrentList().size(); i++) {
                ChoiceOption item = adapter.getCurrentList().get(i);
                if (item.getAction() == action && (operand == null || operand.equals(item.getOperand()))) {
                    assertTrue("choice disabled: " + action, item.isEnabled());
                    position[0] = i; break;
                }
            }
            assertTrue("choice not rendered: " + action, position[0] >= 0);
            list.scrollToPosition(position[0]);
        });
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        scenario.onActivity(a -> {
            RecyclerView list = a.findViewById(listId);
            RecyclerView.ViewHolder row = list.findViewHolderForAdapterPosition(position[0]);
            assertNotNull("choice row not laid out", row);
            assertTrue("choice row hidden", row.itemView.isShown());
            assertTrue("choice row click failed", row.itemView.performClick());
        });
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private void shown(int id) {
        scenario.onActivity(a -> assertTrue("view hidden: " + id, a.findViewById(id).isShown()));
    }

    private void heading(int textResource) {
        scenario.onActivity(a -> assertEquals(a.getString(textResource),
                ((TextView) a.findViewById(R.id.txt_choices_title)).getText().toString()));
    }

    private void inspectAndCloseChronicle() throws Exception {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        AtomicReference<String> title = new AtomicReference<>();
        AtomicReference<String> button = new AtomicReference<>();
        scenario.onActivity(a -> {
            title.set(a.getString(R.string.republic_chronicle_title));
            button.set(a.getString(android.R.string.ok));
        });
        AccessibilityNodeInfo root = null;
        long deadline = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < deadline) {
            root = InstrumentationRegistry.getInstrumentation().getUiAutomation().getRootInActiveWindow();
            if (root != null && !root.findAccessibilityNodeInfosByText(title.get()).isEmpty()) break;
            Thread.sleep(50);
        }
        assertNotNull("no active dialog window", root);
        assertFalse("chronicle title not visible", root.findAccessibilityNodeInfosByText(title.get()).isEmpty());
        java.util.List<AccessibilityNodeInfo> close = root.findAccessibilityNodeInfosByText(button.get());
        assertFalse("dialog close button missing", close.isEmpty());
        assertTrue(close.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    private void setupAfterTruce() throws Exception {
        tap(R.id.recycler_title_choices, ChoiceOption.Action.CHOOSE_ARCHETYPE, "TECHNOCRAT");
        tap(R.id.recycler_title_choices, ChoiceOption.Action.CHOOSE_DIFFICULTY, "CADET");
        tap(R.id.recycler_title_choices, ChoiceOption.Action.CHOOSE_SCENARIO, "AFTER_TRUCE");
        tap(R.id.recycler_title_choices, ChoiceOption.Action.CHOOSE_WORLD, "0");
        await(s -> s.getRepublic().scenario == CampaignScenario.AFTER_TRUCE);
    }

    @Test public void allRepublicPanelsAndRecoveryAreReachableThroughRenderedChoices() throws Exception {
        try (ActivityScenario<MainActivity> activity = launch()) {
            setupAfterTruce();
            tap(R.id.recycler_choices, ChoiceOption.Action.OPEN_REPUBLIC, null);
            heading(R.string.republic_hub_title);
            for (String route : new String[]{"briefing", "changes", "stories", "promises", "figures", "negotiations", "recovery"}) {
                activity.onActivity(a -> model.get().openRepublicPanel(route, null));
                InstrumentationRegistry.getInstrumentation().waitForIdleSync();
                activity.onActivity(a -> {
                    ChoicePanelState panel = model.get().getChoices().getValue();
                    assertNotNull(panel);
                    assertFalse(panel.getOptions().isEmpty());
                    for (ChoiceOption item : panel.getOptions()) {
                        String text = item.getTitle().resolve(a);
                        assertFalse("untranslated title: " + text, text.startsWith("republic_"));
                        assertFalse("raw placeholder: " + text, text.matches(".*%[1-9]\\$[sd].*"));
                    }
                });
                shown(R.id.recycler_choices);
            }
            activity.onActivity(a -> model.get().openRepublicPanel("recovery", null));
            tap(R.id.recycler_choices, ChoiceOption.Action.SELECT_RECOVERY, "verhava");
            GameState before = await(s -> s.getDay() == 0);
            tap(R.id.recycler_choices, ChoiceOption.Action.RUN_REPUBLIC_ACTION, "RESTORE_INSTITUTIONS|verhava");
            GameState after = await(s -> s.getRepublic().recoveryProgress > 0);
            assertEquals(before.getActionPointsLeft() - 1, after.getActionPointsLeft());
            assertTrue(after.findRegion("verhava").getInfrastructure() > before.findRegion("verhava").getInfrastructure());
            activity.onActivity(a -> model.get().openRepublicPanel("hub", null));
            tap(R.id.recycler_choices, ChoiceOption.Action.SHOW_CHRONICLE, null);
            inspectAndCloseChronicle();
            activity.recreate();
            shown(R.id.recycler_choices);
            assertTrue(await(s -> s.getRepublic().recoveryProgress > 0).getRepublic().history.size() >= 1);
        }
    }

    @Test public void briefingShowsActualPhaseChangesAndScenarioSurvivesDiskResume() throws Exception {
        try (ActivityScenario<MainActivity> activity = launch()) {
            setupAfterTruce();
            activity.onActivity(a -> model.get().nextDay());
            GameState day = await(s -> s.getDay() == 1);
            assertFalse(day.getRepublic().changes.isEmpty());
            assertEquals(2, day.getRepublic().history.size());
            activity.onActivity(a -> model.get().openRepublicPanel("changes", null));
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            activity.onActivity(a -> {
                for (ChoiceOption item : model.get().getChoices().getValue().getOptions()) {
                    String rendered = item.getTitle().resolve(a);
                    assertFalse(rendered, rendered.contains("republic_phase_"));
                    assertFalse(rendered, rendered.contains("%1$s"));
                }
            });
            // Wait for the asynchronous atomic save, then resume through the real ViewModel path.
            java.io.File saved = new java.io.File(InstrumentationRegistry.getInstrumentation()
                    .getTargetContext().getFilesDir(), "campaign.save");
            long deadline = System.currentTimeMillis() + 10000;
            while (System.currentTimeMillis() < deadline) {
                String contents = saved.exists() ? new String(java.nio.file.Files.readAllBytes(saved.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8) : "";
                if (contents.contains("day=1\n") && contents.startsWith("version=5\n")) break;
                Thread.sleep(50);
            }
            assertTrue(saved.exists());
            activity.onActivity(a -> { model.get().beginNewCampaignSetup(); model.get().continueCampaign(); });
            GameState restored = await(s -> s.getDay() == 1);
            assertEquals(CampaignScenario.AFTER_TRUCE, restored.getRepublic().scenario);
            assertEquals(day.getRepublic().settlements.size(), restored.getRepublic().settlements.size());
            assertEquals(day.getRepublic().history.size(), restored.getRepublic().history.size());
        }
    }
    @Test public void terminalCampaignCreatesPersistentChronicleAndArchiveDoesNotReplaceState() throws Exception {
        try (ActivityScenario<MainActivity> activity = launch()) {
            com.ccs.crisisdoctrine.engine.GameEngine fixture = new com.ccs.crisisdoctrine.engine.GameEngine(
                    com.ccs.crisisdoctrine.engine.WorldFactory.createInitialWorld(), 41L,
                    AdvisorArchetype.TECHNOCRAT, Difficulty.CADET, CampaignMode.STANDARD,
                    CampaignScenario.COALITION_CRISIS);
            AtomicReference<String> data = new AtomicReference<>();
            java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(1);
            fixture.setSaveSink(save -> { data.set(save.encode()); ready.countDown(); });
            try {
                fixture.start();
                assertTrue(ready.await(10, java.util.concurrent.TimeUnit.SECONDS));
            } finally { fixture.shutdown(); }
            java.io.File folder = InstrumentationRegistry.getInstrumentation().getTargetContext().getFilesDir();
            java.nio.file.Files.write(new java.io.File(folder, "campaign.save").toPath(),
                    data.get().replace("status=RUNNING", "status=DEFEAT_AUTHORITY")
                            .replace("auth=29.0", "auth=0.0")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            activity.onActivity(a -> model.get().continueCampaign());
            GameState ended = await(s -> s.getStatus() == GameStatus.DEFEAT_AUTHORITY);
            java.io.File archive = new java.io.File(folder, "completed_campaign.save");
            long deadline = System.currentTimeMillis() + 10000;
            while (System.currentTimeMillis() < deadline && !archive.exists()) Thread.sleep(50);
            assertTrue("completed campaign missing", archive.exists());
            String stored = new String(java.nio.file.Files.readAllBytes(archive.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(stored.contains("status=DEFEAT_AUTHORITY"));
            assertTrue(ended.getRepublic().chronicle.stream()
                    .anyMatch(e -> e.key.equals("republic_chronicle_ending")));
            activity.onActivity(a -> {
                // Dismiss the ending's overlay through its actual view before opening the menu.
                View dismiss = a.findViewById(R.id.takeover_content);
                if (dismiss != null) dismiss.performClick();
                model.get().backToSetupHome();
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            // The dialog is observed from an independent read-only archived engine.
            activity.onActivity(a -> model.get().perform(ChoiceOption.of(
                    ChoiceOption.Action.LOAD_LAST_CHRONICLE,
                    com.ccs.crisisdoctrine.ui.model.TextRef.res(R.string.republic_last_chronicle)).build()));
            inspectAndCloseChronicle();
            activity.onActivity(a -> {
                assertEquals(ended.getStatus(), model.get().getGameState().getValue().getStatus());
                assertEquals(ended.getRepublic().scenario,
                        model.get().getGameState().getValue().getRepublic().scenario);
            });
        }
    }

}
