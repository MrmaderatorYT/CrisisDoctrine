package com.ccs.crisisdoctrine.ui.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Looper;

import androidx.lifecycle.Observer;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.engine.WorldFactory;
import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.BudgetPosture;
import com.ccs.crisisdoctrine.model.CampaignScenario;
import com.ccs.crisisdoctrine.model.CheatState;
import com.ccs.crisisdoctrine.model.DiplomacyState;
import com.ccs.crisisdoctrine.model.DoctrineState;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.GameStatus;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.model.Pressure;
import com.ccs.crisisdoctrine.model.RepublicAction;
import com.ccs.crisisdoctrine.model.RepublicState;
import com.ccs.crisisdoctrine.ui.LogAdapter;
import com.ccs.crisisdoctrine.ui.RegionNames;
import com.ccs.crisisdoctrine.viewmodel.GameViewModel;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.Shadows;

import java.util.Collections;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Tests the presentation boundary: dynamic localization, route operands and real engine dispatch. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RepublicUiRobolectricTest {
    @Test public void dynamicKeysAndEveryStoryBranch_resolveInBothLanguages() {
        for (String language : new String[]{"en", "uk"}) {
            Context context = localized(language);
            for (CampaignScenario scenario : CampaignScenario.values()) {
                clean(context, scenario.getNameKey());
                clean(context, scenario.getDescriptionKey());
                clean(context, scenario.getObjectiveKey());
            }
            for (RepublicAction action : RepublicAction.values()) {
                clean(context, action.getNameKey());
                clean(context, action.getDescriptionKey());
            }
            for (String id : new String[]{"strike", "corruption", "border"}) {
                RepublicState.Story story = new RepublicState.Story();
                story.id = id;
                clean(context, story.getTitleKey());
                for (int stage = 0; stage < 3; stage++) {
                    story.stage = stage;
                    for (String branch : new String[]{"", "negotiate", "force", "aid"}) {
                        story.branch = branch;
                        String text = RegionNames.resolve(context, story.getDescriptionKey(),
                                "region_azar_highlands");
                        assertFalse(text, text.contains("republic_story_"));
                        assertFalse(text, text.matches("(?s).*%[0-9]+\\$[sdf].*"));
                        assertTrue(text, text.contains(context.getString(R.string.region_azar_highlands)));
                        clean(context, story.getBranchKey());
                    }
                }
            }
            for (String legacy : new String[]{"rebuilt", "iron_order", "fragile_peace",
                    "compromise", "consensus", "survival"}) {
                clean(context, "republic_legacy_" + legacy);
                clean(context, "republic_legacy_" + legacy + "_desc");
            }
            String event = LogAdapter.resolveText(context,
                    new LogEntry(LogEntry.Kind.REPUBLIC_EVENT, 3, "republic_chronicle_promise_made",
                            "republic_promise_support", "region_azar_highlands", "9"));
            assertFalse(event, event.contains("republic_"));
            assertFalse(event, event.contains("%"));
            assertTrue(event, event.contains(context.getString(R.string.region_azar_highlands)));
        }
    }

    @Test public void storyRows_keepCostAndAuthoritativeDisabledReason() {
        RepublicState republic = new RepublicState();
        republic.story = new RepublicState.Story();
        republic.story.id = "strike";
        republic.story.regionId = "azar_highlands";
        republic.story.dueDay = 5;
        GameState state = state(republic, 20);
        int actions = 0;
        for (ChoiceOption option : RepublicChoiceFactory.create(state, "stories", null).getOptions()) {
            if (option.getAction() != ChoiceOption.Action.RUN_REPUBLIC_ACTION) continue;
            actions++;
            assertFalse(option.isEnabled());
            assertNotNull(option.getCost());
            assertTrue(option.getOperand(), option.getOperand().endsWith("|azar_highlands"));
            String reason = option.getDisabledReason().resolve(localized("uk"));
            assertFalse(reason, reason.contains("republic_"));
        }
        assertEquals(3, actions);
    }

    @Test public void setupRoutesAndActionOperand_reachRealEngine() throws Exception {
        TestModel model = new TestModel(RuntimeEnvironment.getApplication());
        Observer<ChoicePanelState> choicesObserver = value -> { };
        model.getChoices().observeForever(choicesObserver);
        try {
            model.beginNewCampaignSetup();
            model.perform(ChoiceOption.of(ChoiceOption.Action.CHOOSE_ARCHETYPE,
                    TextRef.literal("test")).operand("TECHNOCRAT").build());
            model.perform(ChoiceOption.of(ChoiceOption.Action.CHOOSE_DIFFICULTY,
                    TextRef.literal("test")).operand("ADVISOR").build());
            assertEquals(GameViewModel.ChoicePanel.SETUP_SCENARIO, model.getChoicePanel().getValue());
            model.perform(ChoiceOption.of(ChoiceOption.Action.CHOOSE_SCENARIO,
                    TextRef.literal("test")).operand("AFTER_TRUCE").build());
            assertEquals(GameViewModel.ChoicePanel.SETUP_WORLD, model.getChoicePanel().getValue());
            model.perform(ChoiceOption.of(ChoiceOption.Action.CHOOSE_WORLD,
                    TextRef.literal("test")).operand("0").build());
            await(() -> model.getGameState().getValue() != null);
            GameState before = model.getGameState().getValue();
            assertEquals(CampaignScenario.AFTER_TRUCE, before.getRepublic().scenario);
            assertTrue(before.getRepublic().recoveryActive);
            model.perform(ChoiceOption.of(ChoiceOption.Action.SELECT_FIGURE,
                    TextRef.literal("test")).operand("azar_highlands").build());
            ChoiceOption support = null;
            for (ChoiceOption option : model.getChoices().getValue().getOptions()) {
                if ("SUPPORT_FIGURE|azar_highlands".equals(option.getOperand())) support = option;
            }
            assertNotNull(support);
            assertTrue(support.isEnabled());
            model.perform(support);
            await(() -> model.getGameState().getValue().getActionPointsLeft()
                    < before.getActionPointsLeft());
            GameState after = model.getGameState().getValue();
            assertEquals(before.getActionPointsLeft() - 1, after.getActionPointsLeft());
            assertEquals(before.getRepublic().figures.get("azar_highlands").loyalty + 12,
                    after.getRepublic().figures.get("azar_highlands").loyalty, .001);
            assertEquals(before.getTreasury() - RepublicAction.SUPPORT_FIGURE.getCost(),
                    after.getTreasury(), .001);
            assertEquals(GameViewModel.ChoicePanel.REPUBLIC, model.getChoicePanel().getValue());
        } finally {
            model.getChoices().removeObserver(choicesObserver);
            model.close();
        }
    }

    private static Context localized(String tag) {
        Configuration configuration = new Configuration(
                RuntimeEnvironment.getApplication().getResources().getConfiguration());
        configuration.setLocale(Locale.forLanguageTag(tag));
        RegionNames.clearCaches();
        return RuntimeEnvironment.getApplication().createConfigurationContext(configuration);
    }
    private static void clean(Context context, String key) {
        String text = RegionNames.resolve(context, key);
        assertNotEquals(key, text);
        assertFalse(text, text.matches("(?s).*%[0-9]+\\$[sdf].*"));
    }
    private static GameState state(RepublicState republic, double treasury) {
        return new GameState(3, treasury, 2, WorldFactory.createInitialWorld(),
                Collections.emptyList(), new Advisor(50, 50, 50), 2, GameStatus.RUNNING,
                null, null, 0, new DoctrineState(), 0, BudgetPosture.BALANCED, true,
                new DiplomacyState(), 1, CheatState.OFF, false, Pressure.NONE, republic,
                Collections.emptyList());
    }
    private static void await(BooleanSupplier ready) throws Exception {
        long deadline = System.currentTimeMillis() + 5000;
        while (!ready.getAsBoolean() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue("simulation snapshot did not reach the ViewModel", ready.getAsBoolean());
    }
    private static final class TestModel extends GameViewModel {
        TestModel(Application app) { super(app); }
        void close() { super.onCleared(); }
    }
}
