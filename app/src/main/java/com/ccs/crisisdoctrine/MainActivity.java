package com.ccs.crisisdoctrine;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.ui.ChoiceAdapter;
import com.ccs.crisisdoctrine.ui.LogAdapter;
import com.ccs.crisisdoctrine.ui.RegionCardAdapter;
import com.ccs.crisisdoctrine.ui.SoundManager;
import com.ccs.crisisdoctrine.ui.model.ChoicePanelState;
import com.ccs.crisisdoctrine.ui.model.TextRef;
import com.ccs.crisisdoctrine.viewmodel.GameViewModel;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The single screen of the text RPG: status strip, region dashboard, campaign journal,
 * choice panel — plus chiptune feedback.
 *
 * <p>Pure View in MVVM terms — holds no game state. It renders whatever
 * {@link GameViewModel} publishes and forwards every tap back as a ViewModel call.
 * Region cards open the order panel directly; modal panels (story dilemma, level-up
 * perk offer) replace the regular choices until answered.</p>
 */
public class MainActivity extends AppCompatActivity {

    /** Journal kinds that trigger a negative sting; mirrors LogAdapter's red styling. */
    private static final Set<LogEntry.Kind> BAD_NEWS = EnumSet.of(
            LogEntry.Kind.TREASURY_EMPTY, LogEntry.Kind.INSURGENCY_RISE,
            LogEntry.Kind.REGION_COLLAPSE, LogEntry.Kind.SPREAD,
            LogEntry.Kind.EVENT_SCANDAL, LogEntry.Kind.EVENT_AMBUSH,
            LogEntry.Kind.EVENT_FUNDING, LogEntry.Kind.SCRIPT_OFFENSIVE,
            LogEntry.Kind.SCRIPT_ELECTIONS_LOST, LogEntry.Kind.SCRIPT_ATTRITION,
            LogEntry.Kind.TRUCE_BROKEN, LogEntry.Kind.KIDNAP_WAVE,
            LogEntry.Kind.AID_STRINGS, LogEntry.Kind.REFUGEE_BACKLASH);

    /** Journal kinds that trigger a positive chime; mirrors LogAdapter's green styling. */
    private static final Set<LogEntry.Kind> GOOD_NEWS = EnumSet.of(
            LogEntry.Kind.INSURGENCY_FALL, LogEntry.Kind.REGION_STABILIZED,
            LogEntry.Kind.EVENT_AID, LogEntry.Kind.EVENT_DEFECTION,
            LogEntry.Kind.SCRIPT_ELECTIONS_WON, LogEntry.Kind.PERK_GAINED,
            LogEntry.Kind.TRUCE_HELD, LogEntry.Kind.REFUGEE_GRATITUDE);

    private static final Set<LogEntry.Kind> ATTENTION_NEWS = EnumSet.of(
            LogEntry.Kind.DILEMMA_TRUCE_PROMPT, LogEntry.Kind.DILEMMA_HOSTAGE_PROMPT,
            LogEntry.Kind.DILEMMA_AID_PROMPT, LogEntry.Kind.DILEMMA_REFUGEE_PROMPT,
            LogEntry.Kind.LEVEL_UP);

    private GameViewModel viewModel;
    private LogAdapter logAdapter;
    private RegionCardAdapter cardAdapter;
    private ChoiceAdapter choiceAdapter;
    private SoundManager soundManager;

    private int soundedJournalSize;

    private RecyclerView journalView;
    private TextView dayView;
    private TextView treasuryView;
    private TextView nationalStabilityView;
    private TextView authorityView;
    private TextView trustView;
    private TextView resolveView;
    private TextView ordersView;
    private TextView levelView;
    private MaterialButton soundButton;
    private TextView choicesTitleView;
    private RecyclerView choicesView;

    private View stabilityGroup;
    private View authorityGroup;
    private View trustGroup;
    private View resolveGroup;
    private LinearProgressIndicator stabilityBar;
    private LinearProgressIndicator authorityBar;
    private LinearProgressIndicator trustBar;
    private LinearProgressIndicator resolveBar;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        soundManager = new SoundManager(this);
        bindViews();
        setUpJournal();
        setUpRegionCards();
        setUpChoices();

        viewModel = new ViewModelProvider(this).get(GameViewModel.class);
        viewModel.getGameState().observe(this, this::renderState);
        viewModel.getJournal().observe(this, this::renderJournal);
        viewModel.getSoundEnabled().observe(this, this::renderSoundToggle);
        // One observer for the whole panel. Previously three LiveData were observed only to
        // discard their value and call renderChoices(), which then pulled the state it needed
        // back out of the ViewModel — the panel is derived there now.
        viewModel.getChoices().observe(this, this::renderChoices);

        soundButton.setOnClickListener(v -> viewModel.toggleSound());
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        soundManager.release();
    }

    private void bindViews() {
        journalView = findViewById(R.id.recycler_journal);
        dayView = findViewById(R.id.txt_day);
        treasuryView = findViewById(R.id.txt_treasury);
        nationalStabilityView = findViewById(R.id.txt_national_stability);
        authorityView = findViewById(R.id.txt_authority);
        trustView = findViewById(R.id.txt_trust);
        resolveView = findViewById(R.id.txt_resolve);
        ordersView = findViewById(R.id.txt_orders);
        levelView = findViewById(R.id.txt_level);
        soundButton = findViewById(R.id.btn_sound);
        choicesTitleView = findViewById(R.id.txt_choices_title);
        choicesView = findViewById(R.id.recycler_choices);

        stabilityGroup = findViewById(R.id.group_stability);
        authorityGroup = findViewById(R.id.group_authority);
        trustGroup = findViewById(R.id.group_trust);
        resolveGroup = findViewById(R.id.group_resolve);
        stabilityBar = findViewById(R.id.bar_national_stability);
        authorityBar = findViewById(R.id.bar_authority);
        trustBar = findViewById(R.id.bar_trust);
        resolveBar = findViewById(R.id.bar_resolve);
    }

    private void setUpChoices() {
        choiceAdapter = new ChoiceAdapter(option -> viewModel.perform(option));
        choicesView.setLayoutManager(new LinearLayoutManager(this));
        choicesView.setAdapter(choiceAdapter);
    }

    private void renderChoices(ChoicePanelState panel) {
        if (panel == null) {
            return;
        }
        String title = TextRef.resolveOrNull(this, panel.getTitle());
        if (title == null) {
            choicesTitleView.setVisibility(View.GONE);
        } else {
            choicesTitleView.setVisibility(View.VISIBLE);
            choicesTitleView.setText(title);
        }
        choiceAdapter.submitList(panel.getOptions());
    }

    private void setUpJournal() {
        logAdapter = new LogAdapter();
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(true);
        journalView.setLayoutManager(layoutManager);
        journalView.setAdapter(logAdapter);
    }

    private void setUpRegionCards() {
        RecyclerView cardsView = findViewById(R.id.recycler_region_cards);
        cardAdapter = new RegionCardAdapter(regionId -> viewModel.pickOrderRegion(regionId));
        cardsView.setLayoutManager(
                new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        cardsView.setAdapter(cardAdapter);
    }

    // ------------------------------------------------------------------
    // Rendering (main thread; inputs are immutable snapshots)
    // ------------------------------------------------------------------

    private void renderJournal(List<LogEntry> entries) {
        playSoundForNewEntries(entries);
        logAdapter.submitList(entries, () -> {
            if (!entries.isEmpty()) {
                journalView.smoothScrollToPosition(entries.size() - 1);
            }
        });
    }

    /**
     * One sound per journal update: the most dramatic new entry wins.
     *
     * <p>How much of the journal has already been heard is ViewModel state, not Activity state.
     * It used to be an Activity field, so rotating the screen reset it to zero, the whole journal
     * was redelivered as "new", and the loudest cue of the entire campaign played again — a defeat
     * sting on a healthy republic, purely because the phone was turned.</p>
     */
    private void playSoundForNewEntries(List<LogEntry> entries) {
        int alreadyHeard = viewModel.getSoundedJournalSize();
        SoundManager.Sfx best = null;
        for (int i = alreadyHeard; i < entries.size(); i++) {
            SoundManager.Sfx candidate = sfxFor(entries.get(i).getKind());
            if (candidate != null && (best == null || candidate.ordinal() > best.ordinal())) {
                best = candidate;
            }
        }
        viewModel.setSoundedJournalSize(entries.size());
        if (best != null) {
            soundManager.play(best);
        }
    }

    /** Sfx enum order doubles as drama priority: BLIP < DAY < ALERT < ... < DEFEAT. */
    private SoundManager.Sfx sfxFor(LogEntry.Kind kind) {
        if (kind == LogEntry.Kind.DEFEAT_STABILITY || kind == LogEntry.Kind.DEFEAT_AUTHORITY
                || kind == LogEntry.Kind.DEFEAT_INSURGENCY) {
            return SoundManager.Sfx.DEFEAT;
        }
        if (kind == LogEntry.Kind.VICTORY) {
            return SoundManager.Sfx.VICTORY;
        }
        if (BAD_NEWS.contains(kind)) {
            return SoundManager.Sfx.BAD;
        }
        if (GOOD_NEWS.contains(kind)) {
            return SoundManager.Sfx.GOOD;
        }
        if (ATTENTION_NEWS.contains(kind)) {
            return SoundManager.Sfx.ALERT;
        }
        if (kind == LogEntry.Kind.DAY_HEADER) {
            return SoundManager.Sfx.DAY;
        }
        if (kind.name().startsWith("ORDER_")) {
            return SoundManager.Sfx.BLIP;
        }
        return null;
    }

    private void renderSoundToggle(Boolean enabled) {
        boolean on = enabled == null || enabled;
        soundManager.setEnabled(on);
        soundButton.setText(getString(on ? R.string.sound_on : R.string.sound_off));
    }

    private void renderState(GameState state) {
        Advisor advisor = state.getAdvisor();
        int treasury = (int) Math.round(state.getTreasury());
        int stability = state.getNationalStabilityPercent();

        dayView.setText(getString(R.string.metric_day, state.getDay()));
        dayView.setContentDescription(getString(R.string.cd_day, state.getDay()));

        treasuryView.setText(String.valueOf(treasury));
        treasuryView.setContentDescription(getString(R.string.cd_treasury, treasury));

        // Figures and their bars are set together, and the spoken description goes on the group
        // rather than the figure: a screen reader should say "Advisor authority 52 of 100" once,
        // not read a caption, a bare number and a progress bar as three separate nodes.
        bindStat(stabilityGroup, nationalStabilityView, stabilityBar,
                stability, getString(R.string.cd_stability_national, stability));
        bindStat(authorityGroup, authorityView, authorityBar,
                advisor.getAuthorityPercent(),
                getString(R.string.cd_authority, advisor.getAuthorityPercent()));
        bindStat(trustGroup, trustView, trustBar,
                advisor.getTrustPercent(), getString(R.string.cd_trust, advisor.getTrustPercent()));
        bindStat(resolveGroup, resolveView, resolveBar,
                advisor.getResolvePercent(),
                getString(R.string.cd_resolve, advisor.getResolvePercent()));

        ordersView.setText(String.valueOf(state.getActionPointsLeft()));
        ordersView.setContentDescription(
                getString(R.string.cd_orders_badge, state.getActionPointsLeft()));
        levelView.setText(getString(R.string.metric_level, advisor.getLevel()));
        levelView.setContentDescription(getString(R.string.cd_level,
                advisor.getLevel(), advisor.getXpToNextLevel()));

        cardAdapter.submitList(state.getRegions());
        // The choice panel is not refreshed from here any more: it observes its own derived
        // LiveData, which already has GameState as one of its sources.
    }

    private void bindStat(View group, TextView figure, LinearProgressIndicator bar,
                          int percent, String spoken) {
        figure.setText(String.valueOf(percent));
        bar.setProgress(percent);
        group.setContentDescription(spoken);
    }

}
