package com.ccs.crisisdoctrine.ui.model;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.engine.DilemmaCatalog;
import com.ccs.crisisdoctrine.engine.WorldFactory;
import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.BudgetPosture;
import com.ccs.crisisdoctrine.model.CheatState;
import com.ccs.crisisdoctrine.model.DiplomacyState;
import com.ccs.crisisdoctrine.model.DilemmaTemplate;
import com.ccs.crisisdoctrine.model.DoctrineState;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.GameStatus;
import com.ccs.crisisdoctrine.model.PendingDilemma;
import com.ccs.crisisdoctrine.model.Pressure;
import com.ccs.crisisdoctrine.ui.RegionNames;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Collections;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "uk")
public class ChoiceFactoryRobolectricTest {

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        RegionNames.clearCaches();
    }

    @Test
    public void dilemmaPrompt_formatsLocalizedRegionName() {
        PendingDilemma dilemma = new PendingDilemma(
                "defector", "azar_highlands", "region_azar_highlands");
        GameState state = createState(dilemma);

        String body = ChoiceFactory.dilemma(state, dilemma).getBody().resolve(context);

        assertFalse(body.contains("%1$s"));
        assertTrue(body.contains(context.getString(R.string.region_azar_highlands)));
    }

    @Test
    public void everyDilemmaPrompt_resolvesRegionPlaceholder() {
        PendingDilemma initialDilemma = new PendingDilemma(
                "defector", "azar_highlands", "region_azar_highlands");
        GameState state = createState(initialDilemma);

        for (DilemmaTemplate template : DilemmaCatalog.all()) {
            PendingDilemma dilemma = new PendingDilemma(
                    template.getId(), "azar_highlands", "region_azar_highlands");
            String body = ChoiceFactory.dilemma(state, dilemma).getBody().resolve(context);

            assertFalse(template.getId() + " leaked an Android format placeholder", body.contains("%1$s"));
        }
    }

    private GameState createState(PendingDilemma dilemma) {
        return new GameState(
                3, 1000.0, 2, WorldFactory.createInitialWorld(), Collections.emptyList(),
                new Advisor(50.0, 50.0, 50.0), 2, GameStatus.RUNNING, dilemma, null,
                0.0, new DoctrineState(), 0.0, BudgetPosture.BALANCED, true,
                new DiplomacyState(), 1.0, CheatState.OFF, false, Pressure.NONE,
                Collections.emptyList());
    }
}
