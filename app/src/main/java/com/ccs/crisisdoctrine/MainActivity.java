package com.ccs.crisisdoctrine;

import android.os.Bundle;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.ColorRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.model.Perk;
import com.ccs.crisisdoctrine.ui.ChoiceAdapter;
import com.ccs.crisisdoctrine.ui.LogAdapter;
import com.ccs.crisisdoctrine.ui.RegionCardAdapter;
import com.ccs.crisisdoctrine.ui.RegionMapView;
import com.ccs.crisisdoctrine.ui.RegionNames;
import com.ccs.crisisdoctrine.ui.RepublicChronicleDialog;
import com.ccs.crisisdoctrine.model.Pressure;
import com.ccs.crisisdoctrine.ui.SoundManager;
import com.ccs.crisisdoctrine.ui.model.ChoiceOption;
import com.ccs.crisisdoctrine.ui.model.ChoicePanelState;
import com.ccs.crisisdoctrine.ui.model.TakeoverState;
import com.ccs.crisisdoctrine.ui.model.TextRef;
import com.ccs.crisisdoctrine.viewmodel.GameViewModel;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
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

    private RecyclerView journalView;
    private TextView dayView;
    private TextView treasuryView;
    private TextView nationalStabilityView;
    private TextView authorityView;
    private TextView trustView;
    private TextView resolveView;
    private TextView ordersView;
    private TextView levelView;
    private TextView capitalView;
    private TextView debtView;
    private TextView choicesTitleView;
    private RecyclerView choicesView;
    private RecyclerView regionCardsView;
    private MaterialButton toggleRegionsButton;
    private MaterialButton regionModeButton;
    private RegionMapView regionMapView;
    private View campaignSurface;
    private View titleSurface;
    private TextView titleStepView;
    private RecyclerView titleChoicesView;
    private ChoiceAdapter titleChoiceAdapter;
    private boolean onTitleScreen = true;
    private View mapLegendView;
    private TextView pressureView;
    private MaterialButtonToggleGroup segmentGroup;

    private View stabilityGroup;
    private View authorityGroup;
    private View trustGroup;
    private View resolveGroup;
    private LinearProgressIndicator stabilityBar;
    private LinearProgressIndicator authorityBar;
    private LinearProgressIndicator trustBar;
    private LinearProgressIndicator resolveBar;

    private ChoiceAdapter takeoverAdapter;
    private android.view.ViewStub takeoverStub;
    private View takeoverView;
    private ImageView takeoverArtView;
    private ImageView takeoverIconView;
    private TextView takeoverKickerView;
    private TextView takeoverTitleView;
    private TextView takeoverBodyView;
    private TextView takeoverHintView;
    private RecyclerView takeoverOptionsView;
    private MaterialButton takeoverConfirmView;
    private boolean takeoverRequiresConfirmation;
    private boolean takeoverDismissible;
    /** Latest immutable snapshot, retained only to refresh the region surface when its mode flips. */
    private GameState latestState;

    private static final String PREFS_FILE = "crisis_settings";
    private static final String PREF_THEME_MODE = "theme_mode";
    private static final int OLED_THEME_MODE = 3;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        applyThemeFromPrefs();
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // The transliteration flag in RegionNames is read from resources and cached, so it is
        // locale-dependent. A language switch recreates this Activity, and without clearing here
        // generated names would keep the script of the language the player just left.
        RegionNames.clearCaches();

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
        // Before getChoices, so a panel is never bound to a surface that is about to be hidden.
        viewModel.getOnTitleScreen().observe(this, this::renderTitleScreen);
        viewModel.getChoices().observe(this, this::renderChoices);
        viewModel.getTakeover().observe(this, this::renderTakeover);
        viewModel.getRegionsExpanded().observe(this, this::renderRegionsExpanded);
        viewModel.getRegionMapMode().observe(this, this::renderRegionMapMode);
        viewModel.getSegment().observe(this, this::renderSegment);
        viewModel.getChoicePanel().observe(this, this::renderSegmentVisibility);
        viewModel.getCompletedChronicle().observe(this, state -> {
            if (state != null) {
                RepublicChronicleDialog.show(this, state);
                viewModel.clearCompletedChronicle();
            }
        });

        setUpBackHandling();
    }

    private void applyThemeFromPrefs() {
        SharedPreferences prefs = getSharedPreferences(PREFS_FILE, MODE_PRIVATE);
        int mode = prefs.getInt(PREF_THEME_MODE,
                androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        if (mode == OLED_THEME_MODE) {
            setTheme(R.style.Theme_CrisisDoctrine_Oled);
            androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(
                    androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES);
        } else {
            setTheme(R.style.Theme_CrisisDoctrine);
            androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(mode);
        }
    }

    /**
     * Back means "step out of where I am", and there are two places worth stepping out of.
     *
     * <p>While a decision or a reward is open, back is swallowed. The engine already refuses orders
     * and day advancement until one is answered, so letting back dismiss the surface would leave
     * the player looking at a screen where nothing works, with no way to get the decision back. An
     * ending is different: the campaign is over, so leaving the app is a reasonable thing to want.
     * From a region's order list, back returns to the main panel instead of quitting.</p>
     */
    private void setUpBackHandling() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                TakeoverState current = viewModel.getTakeover().getValue();
                if (current != null && current.getMood() != TakeoverState.Mood.TRIUMPH
                        && current.getMood() != TakeoverState.Mood.DISASTER) {
                    return; // Modal: answer it.
                }
                GameViewModel.ChoicePanel panel = viewModel.getChoicePanel().getValue();
                if (panel == GameViewModel.ChoicePanel.REPUBLIC) {
                    viewModel.backFromRepublic();
                    return;
                }
                // Only a sub-panel is worth backing out of now: tabs are switched with the control,
                // not with the back gesture, so intercepting back for them would trap the player.
                if (panel == GameViewModel.ChoicePanel.POSTURES
                        || panel == GameViewModel.ChoicePanel.DIPLOMACY
                        || panel == GameViewModel.ChoicePanel.INTELLIGENCE
                        || panel == GameViewModel.ChoicePanel.SETTINGS
                        || panel == GameViewModel.ChoicePanel.CHEATS
                        || panel == GameViewModel.ChoicePanel.HOW_TO_PLAY) {
                    if (onTitleScreen) {
                        viewModel.backToSetupHome();
                    } else {
                        viewModel.backToMain();
                    }
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
                setEnabled(true);
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        soundManager.release();
    }

    private void bindViews() {
        journalView = findViewById(R.id.recycler_journal);
        dayView = findViewById(R.id.txt_day);
        pressureView = findViewById(R.id.txt_pressure);
        treasuryView = findViewById(R.id.txt_treasury);
        nationalStabilityView = findViewById(R.id.txt_national_stability);
        authorityView = findViewById(R.id.txt_authority);
        trustView = findViewById(R.id.txt_trust);
        resolveView = findViewById(R.id.txt_resolve);
        ordersView = findViewById(R.id.txt_orders);
        levelView = findViewById(R.id.txt_level);
        capitalView = findViewById(R.id.txt_capital);
        debtView = findViewById(R.id.txt_debt);
        choicesTitleView = findViewById(R.id.txt_choices_title);
        choicesView = findViewById(R.id.recycler_choices);
        regionCardsView = findViewById(R.id.recycler_region_cards);
        toggleRegionsButton = findViewById(R.id.btn_toggle_regions);
        regionModeButton = findViewById(R.id.btn_region_mode);
        campaignSurface = findViewById(R.id.campaign_scroll);
        titleSurface = findViewById(R.id.title_surface);
        titleStepView = findViewById(R.id.txt_title_step);
        titleChoicesView = findViewById(R.id.recycler_title_choices);
        regionMapView = findViewById(R.id.view_region_map);
        mapLegendView = findViewById(R.id.view_map_legend);
        segmentGroup = findViewById(R.id.group_segments);

        stabilityGroup = findViewById(R.id.group_stability);
        authorityGroup = findViewById(R.id.group_authority);
        trustGroup = findViewById(R.id.group_trust);
        resolveGroup = findViewById(R.id.group_resolve);
        stabilityBar = findViewById(R.id.bar_national_stability);
        authorityBar = findViewById(R.id.bar_authority);
        trustBar = findViewById(R.id.bar_trust);
        resolveBar = findViewById(R.id.bar_resolve);

        takeoverStub = findViewById(R.id.stub_takeover);
        levelView.setOnClickListener(v -> showSpecializations());
        stabilityGroup.setOnClickListener(v -> viewModel.openRepublicPanel("changes", null));
        authorityGroup.setOnClickListener(v -> viewModel.openRepublicPanel("changes", null));
        trustGroup.setOnClickListener(v -> viewModel.openRepublicPanel("changes", null));
        resolveGroup.setOnClickListener(v -> viewModel.openRepublicPanel("changes", null));
        treasuryView.setOnClickListener(v -> viewModel.openRepublicPanel("changes", null));
    }

    private void setUpChoices() {
        choiceAdapter = new ChoiceAdapter(this::performChoice);
        // A second adapter over the same option model. Sharing one instance between two
        // RecyclerViews would have them fight over the same ViewHolders.
        titleChoiceAdapter = new ChoiceAdapter(this::performChoice);
        titleChoicesView.setLayoutManager(new LinearLayoutManager(this));
        titleChoicesView.setAdapter(titleChoiceAdapter);
        titleChoicesView.setItemAnimator(null);
        choicesView.setLayoutManager(new LinearLayoutManager(this));
        choicesView.setAdapter(choiceAdapter);
        choicesView.setItemAnimator(null);

        segmentGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) {
                return; // Single-selection fires twice: ignore the button being cleared.
            }
            viewModel.selectSegment(segmentOf(checkedId));
        });
    }

    private void performChoice(ChoiceOption option) {
        if (option.getAction() == ChoiceOption.Action.SHOW_CHRONICLE) {
            GameState state = viewModel.getGameState().getValue();
            if (state != null) RepublicChronicleDialog.show(this, state);
        } else {
            viewModel.perform(option);
        }
    }

    private static GameViewModel.ChoiceSegment segmentOf(int buttonId) {
        if (buttonId == R.id.btn_segment_orders) {
            return GameViewModel.ChoiceSegment.ORDERS;
        }
        if (buttonId == R.id.btn_segment_doctrine) {
            return GameViewModel.ChoiceSegment.DOCTRINE;
        }
        return GameViewModel.ChoiceSegment.STATE;
    }

    private void renderSegment(GameViewModel.ChoiceSegment segment) {
        int target = segment == GameViewModel.ChoiceSegment.ORDERS ? R.id.btn_segment_orders
                : segment == GameViewModel.ChoiceSegment.DOCTRINE ? R.id.btn_segment_doctrine
                : R.id.btn_segment_state;
        // check() is a no-op when already checked, so this cannot loop back through the listener.
        segmentGroup.check(target);
    }

    /**
     * The control only makes sense during play.
     *
     * <p>During setup and at game over there are no categories to move between, and leaving three
     * dead tabs on screen would suggest there were.</p>
     */
    private void renderSegmentVisibility(GameViewModel.ChoicePanel panel) {
        boolean inPlay = panel == GameViewModel.ChoicePanel.IN_GAME
                || panel == GameViewModel.ChoicePanel.POSTURES
                || panel == GameViewModel.ChoicePanel.DIPLOMACY
                || panel == GameViewModel.ChoicePanel.INTELLIGENCE
                || panel == GameViewModel.ChoicePanel.REPUBLIC;
        segmentGroup.setVisibility(inPlay ? View.VISIBLE : View.GONE);
    }

    /**
     * Inflates and binds the takeover surface, once, the first time one is shown.
     *
     * <p>It used to be part of the activity's layout, so a card, a banner image, a RecyclerView and
     * a button were inflated on every cold start for a surface a session may not reach for minutes
     * — and a campaign that never hits a dilemma never reached at all.</p>
     *
     * <p>Everything that touches these views goes through here first, which is why
     * {@link #renderTakeover} checks for a null state before calling it: a hidden takeover has
     * nothing to inflate for.</p>
     */
    private void ensureTakeoverInflated() {
        if (takeoverView != null) {
            return;
        }
        takeoverView = takeoverStub.inflate();
        takeoverArtView = takeoverView.findViewById(R.id.img_takeover_art);
        takeoverIconView = takeoverView.findViewById(R.id.img_takeover_icon);
        takeoverKickerView = takeoverView.findViewById(R.id.txt_takeover_kicker);
        takeoverTitleView = takeoverView.findViewById(R.id.txt_takeover_title);
        takeoverBodyView = takeoverView.findViewById(R.id.txt_takeover_body);
        takeoverHintView = takeoverView.findViewById(R.id.txt_takeover_hint);
        takeoverOptionsView = takeoverView.findViewById(R.id.recycler_takeover_options);
        takeoverConfirmView = takeoverView.findViewById(R.id.btn_takeover_confirm);

        takeoverAdapter = new ChoiceAdapter(this::onTakeoverOptionTapped);
        takeoverOptionsView.setLayoutManager(new LinearLayoutManager(this));
        takeoverOptionsView.setAdapter(takeoverAdapter);
        takeoverOptionsView.setItemAnimator(null);
        takeoverConfirmView.setOnClickListener(v -> {
            ChoiceOption chosen = takeoverAdapter.getSelected();
            if (chosen != null) {
                viewModel.perform(chosen);
            }
        });
        takeoverView.findViewById(R.id.takeover_content)
                .setOnClickListener(v -> dismissEndingTakeover());
        // Only an ending may be dismissed. Story choices and perk offers must still be answered.
        takeoverView.setOnClickListener(v -> dismissEndingTakeover());
    }

    /**
     * In confirm mode the tap only marks the option; committing is the button's job. Otherwise the
     * tap is the commitment, as on the ordinary panel.
     */
    private void onTakeoverOptionTapped(ChoiceOption option) {
        if (takeoverRequiresConfirmation) {
            setTakeoverArmed(true);
        } else {
            performChoice(option);
        }
    }

    /**
     * Whether the commit button will do anything if pressed, said in two ways at once.
     *
     * <p>The button was disabled before an option was chosen but did not look it, so the surface
     * invited a tap it would then ignore. The hint moves with it: before a choice it says what to
     * do, after one it says the tap is now live.</p>
     */
    private void setTakeoverArmed(boolean armed) {
        takeoverConfirmView.setEnabled(armed);
        takeoverHintView.setText(getString(armed
                ? R.string.dilemma_confirm_ready : R.string.dilemma_confirm_hint));
    }

    private void renderTakeover(TakeoverState state) {
        if (state == null) {
            takeoverRequiresConfirmation = false;
            takeoverDismissible = false;
            if (takeoverView != null) {
                takeoverView.setVisibility(View.GONE);
                takeoverAdapter.clearSelection();
            }
            return;
        }
        ensureTakeoverInflated();

        takeoverRequiresConfirmation = state.requiresConfirmation();
        takeoverDismissible = state.getMood() == TakeoverState.Mood.TRIUMPH
                || state.getMood() == TakeoverState.Mood.DISASTER;

        Integer art = state.getArtRes();
        if (art == null) {
            takeoverArtView.setVisibility(View.GONE);
        } else {
            takeoverArtView.setVisibility(View.VISIBLE);
            takeoverArtView.setImageResource(art);
        }

        Integer icon = state.getIconRes();
        if (icon == null) {
            takeoverIconView.setVisibility(View.GONE);
        } else {
            takeoverIconView.setVisibility(View.VISIBLE);
            takeoverIconView.setImageResource(icon);
        }

        setOptionalText(takeoverKickerView, TextRef.resolveOrNull(this, state.getKicker()));
        takeoverTitleView.setText(state.getTitle().resolve(this));
        takeoverTitleView.setTextColor(ContextCompat.getColor(this, moodColor(state.getMood())));
        setOptionalText(takeoverBodyView, TextRef.resolveOrNull(this, state.getBody()));

        takeoverAdapter.setSelectionMode(takeoverRequiresConfirmation);
        takeoverAdapter.submitList(state.getOptions());

        takeoverConfirmView.setVisibility(
                takeoverRequiresConfirmation ? View.VISIBLE : View.GONE);
        takeoverConfirmView.setText(getString(R.string.dilemma_confirm));
        setOptionalText(takeoverHintView, takeoverRequiresConfirmation
                ? getString(R.string.dilemma_confirm_hint) : null);
        if (takeoverRequiresConfirmation) {
            setTakeoverArmed(takeoverAdapter.getSelected() != null);
        }

        takeoverView.setVisibility(View.VISIBLE);
    }

    /** The level badge is also a compact character sheet for permanent specializations. */
    private void showSpecializations() {
        GameState state = viewModel.getGameState().getValue();
        if (state == null) {
            return;
        }
        StringBuilder body = new StringBuilder();
        for (Perk perk : state.getAdvisor().getPerks()) {
            if (body.length() > 0) {
                body.append("\n\n");
            }
            body.append(getString(resourceId(perk.getNameKey())))
                    .append("\n")
                    .append(getString(resourceId(perk.getDescriptionKey())));
        }
        if (body.length() == 0) {
            body.append(getString(R.string.specializations_empty));
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.specializations_title,
                        state.getAdvisor().getLevel()))
                .setMessage(body)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void dismissEndingTakeover() {
        if (takeoverDismissible) {
            takeoverView.setVisibility(View.GONE);
        }
    }

    private int resourceId(String name) {
        return getResources().getIdentifier(name, "string", getPackageName());
    }

    private static void setOptionalText(TextView view, String text) {
        if (text == null || text.isEmpty()) {
            view.setVisibility(View.GONE);
        } else {
            view.setVisibility(View.VISIBLE);
            view.setText(text);
        }
    }

    @ColorRes
    private static int moodColor(TakeoverState.Mood mood) {
        switch (mood) {
            case REWARD:
            case TRIUMPH:
                return R.color.metric_stability;
            case DISASTER:
                return R.color.log_negative;
            case DILEMMA:
            default:
                return R.color.pal_gold;
        }
    }

    private void renderChoices(ChoicePanelState panel) {
        if (panel == null) {
            return;
        }
        String title = TextRef.resolveOrNull(this, panel.getTitle());
        if (onTitleScreen) {
            // The panel's own title is the setup question — "Who were you before the crisis?".
            // Suppressed on the home step, where it is the app's name and the hero already says it.
            boolean home = viewModel.getChoicePanel().getValue()
                    == GameViewModel.ChoicePanel.SETUP_HOME;
            setOptionalText(titleStepView, home ? null : title);
            titleChoiceAdapter.submitList(panel.getOptions());
            return;
        }
        if (title == null) {
            choicesTitleView.setVisibility(View.GONE);
        } else {
            choicesTitleView.setVisibility(View.VISIBLE);
            choicesTitleView.setText(title);
        }
        choiceAdapter.submitList(panel.getOptions());
    }

    /**
     * Swaps between the start screen and the campaign, and rebinds the panel onto whichever won.
     *
     * <p>The rebind matters: the choices LiveData does not re-emit on a surface change, so leaving
     * it out would show the newly revealed list one state behind — most visibly as an empty start
     * screen after abandoning a campaign.</p>
     */
    private void renderTitleScreen(Boolean onTitle) {
        boolean next = !Boolean.FALSE.equals(onTitle);
        onTitleScreen = next;
        titleSurface.setVisibility(next ? View.VISIBLE : View.GONE);
        campaignSurface.setVisibility(next ? View.GONE : View.VISIBLE);
        renderChoices(viewModel.getChoices().getValue());
    }

    private void setUpJournal() {
        logAdapter = new LogAdapter();
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(true);
        journalView.setLayoutManager(layoutManager);
        journalView.setAdapter(logAdapter);
        journalView.setItemAnimator(null);
    }

    private void setUpRegionCards() {
        cardAdapter = new RegionCardAdapter(regionId -> viewModel.pickOrderRegion(regionId));
        regionCardsView.setLayoutManager(
                new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        regionCardsView.setAdapter(cardAdapter);
        regionCardsView.setItemAnimator(null);
        toggleRegionsButton.setOnClickListener(v -> viewModel.toggleRegions());
        regionModeButton.setOnClickListener(v -> viewModel.toggleRegionMode());
        // Tapping a region on the map does exactly what tapping its card does.
        regionMapView.setOnRegionTapped(regionId -> viewModel.pickOrderRegion(regionId));
    }

    /**
     * Collapses the region strip to give the journal the room.
     *
     * <p>The strip is reference material the player consults; the journal is what they read. When
     * the choice panel is showing eight orders there is not room for both, and the journal is the
     * one that should win.</p>
     */
    private void renderRegionsExpanded(Boolean expanded) {
        applyRegionVisibility();
    }

    private void renderRegionMapMode(Boolean mapMode) {
        regionModeButton.setText(getString(Boolean.TRUE.equals(mapMode)
                ? R.string.regions_show_cards : R.string.regions_show_map));
        applyRegionVisibility();
    }

    /**
     * Two independent switches — collapsed or not, cards or map — decide one slot between them.
     *
     * <p>Resolved in one place so the pair cannot disagree and leave both views showing, or
     * neither.</p>
     */
    private void applyRegionVisibility() {
        boolean expanded = !Boolean.FALSE.equals(viewModel.getRegionsExpanded().getValue());
        boolean mapMode = Boolean.TRUE.equals(viewModel.getRegionMapMode().getValue());

        regionCardsView.setVisibility(expanded && !mapMode ? View.VISIBLE : View.GONE);
        regionMapView.setVisibility(expanded && mapMode ? View.VISIBLE : View.GONE);
        // The legend explains the map and nothing else, so it follows the map exactly.
        mapLegendView.setVisibility(expanded && mapMode ? View.VISIBLE : View.GONE);
        regionModeButton.setVisibility(expanded ? View.VISIBLE : View.GONE);
        toggleRegionsButton.setText(getString(
                expanded ? R.string.regions_collapse : R.string.regions_expand));
        renderVisibleRegions();
    }

    // ------------------------------------------------------------------
    // Rendering (main thread; inputs are immutable snapshots)
    // ------------------------------------------------------------------

    private void renderJournal(List<LogEntry> entries) {
        playSoundForNewEntries(entries);
        LinearLayoutManager layout = (LinearLayoutManager) journalView.getLayoutManager();
        int previousCount = logAdapter.getItemCount();
        boolean followTail = previousCount == 0 || layout == null
                || layout.findLastVisibleItemPosition() >= previousCount - 2;
        logAdapter.submitList(entries, () -> {
            if (followTail && !entries.isEmpty()) {
                journalView.scrollToPosition(entries.size() - 1);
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
                || kind == LogEntry.Kind.DEFEAT_INSURGENCY || kind == LogEntry.Kind.DEFEAT_OBJECTIVE) {
            return SoundManager.Sfx.DEFEAT;
        }
        if (kind == LogEntry.Kind.VICTORY_MILITARY || kind == LogEntry.Kind.VICTORY_POLITICAL
                || kind == LogEntry.Kind.VICTORY_ECONOMIC
                || kind == LogEntry.Kind.VICTORY_DIPLOMATIC) {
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

    /**
     * Carries the Settings toggle through to the player, with no control of its own.
     *
     * <p>The observer stays after the HUD button was removed: it is what actually mutes the
     * SoundManager, and the preference is restored on launch through the same path.</p>
     */
    /**
     * The pressure line: which axis is closing, and in how long.
     *
     * <p>Hidden rather than emptied when nothing is closing in, so the HUD does not carry a blank
     * row — and so a player learns that seeing this line at all means something is wrong.</p>
     */
    private void renderPressure(Pressure pressure) {
        if (pressure == null || !pressure.isPressing()) {
            pressureView.setVisibility(View.GONE);
            return;
        }
        String axis = RegionNames.resolve(this, pressure.getAxis().getNameKey());
        pressureView.setVisibility(View.VISIBLE);
        // Every axis reports days now, partition included, so one template covers them all.
        setTextIfChanged(pressureView, pressure.getDaysLeft() <= 0
                ? getString(R.string.pressure_breached, axis)
                : getString(R.string.pressure_days, axis, pressure.getDaysLeft()));
        int colour = ContextCompat.getColor(this,
                pressure.isCritical() ? R.color.log_negative : R.color.pal_ember);
        if (pressureView.getCurrentTextColor() != colour) {
            pressureView.setTextColor(colour);
        }
    }

    private void renderSoundToggle(Boolean enabled) {
        soundManager.setEnabled(enabled == null || enabled);
    }

    private void renderState(GameState state) {
        if (state == null) {
            // Setup intentionally clears the finished campaign snapshot so its ending takeover
            // cannot cover the new-campaign flow. There is no HUD to render in that short gap.
            return;
        }
        latestState = state;
        Advisor advisor = state.getAdvisor();
        int treasury = (int) Math.round(state.getTreasury());
        int stability = state.getNationalStabilityPercent();

        // Day 0 is the briefing, before any day has been advanced. Labelling it "Day 0" read as
        // "nothing has started" on a screen where orders had already been issued.
        setTextIfChanged(dayView, state.getDay() <= 0
                ? getString(R.string.metric_day_prologue)
                : getString(R.string.metric_day, state.getDay()));
        renderPressure(state.getPressure());
        setDescriptionIfChanged(dayView, getString(R.string.cd_day, state.getDay()));

        setTextIfChanged(treasuryView, String.valueOf(treasury));
        setDescriptionIfChanged(treasuryView, getString(R.string.cd_treasury, treasury));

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

        int capital = (int) Math.floor(state.getPoliticalCapital());
        setTextIfChanged(capitalView, String.valueOf(capital));
        setDescriptionIfChanged(capitalView, getString(R.string.cd_capital, capital));

        // Shown only when there is debt: a permanent zero would be noise, and its appearance is
        // itself the signal that the state has started borrowing to function.
        int debt = (int) Math.round(state.getDebt());
        if (debt > 0) {
            debtView.setVisibility(View.VISIBLE);
            setTextIfChanged(debtView, getString(R.string.hud_debt, debt));
            setDescriptionIfChanged(debtView, getString(R.string.cd_debt, debt));
        } else {
            debtView.setVisibility(View.GONE);
        }

        setTextIfChanged(ordersView, String.valueOf(state.getActionPointsLeft()));
        setDescriptionIfChanged(ordersView,
                getString(R.string.cd_orders_badge, state.getActionPointsLeft()));
        setTextIfChanged(levelView, getString(R.string.metric_level, advisor.getLevel()));
        setDescriptionIfChanged(levelView, getString(R.string.cd_level,
                advisor.getLevel(), advisor.getXpToNextLevel()));

        renderVisibleRegions();
        // The choice panel is not refreshed from here any more: it observes its own derived
        // LiveData, which already has GameState as one of its sources.
    }

    /** Keeps work proportional to what is on screen; hidden region views retain their old data. */
    private void renderVisibleRegions() {
        if (latestState == null
                || Boolean.FALSE.equals(viewModel.getRegionsExpanded().getValue())) {
            return;
        }
        if (Boolean.TRUE.equals(viewModel.getRegionMapMode().getValue())) {
            regionMapView.setRegions(latestState.getRegions());
            regionMapView.setSelectedRegionId(viewModel.getOrderRegionId());
        } else {
            cardAdapter.submitList(latestState.getRegions());
        }
    }

    private void bindStat(View group, TextView figure, LinearProgressIndicator bar,
                          int percent, String spoken) {
        setTextIfChanged(figure, String.valueOf(percent));
        if (bar.getProgress() != percent) {
            bar.setProgress(percent);
        }
        setDescriptionIfChanged(group, spoken);
    }

    private static void setTextIfChanged(TextView view, CharSequence value) {
        if (!android.text.TextUtils.equals(view.getText(), value)) {
            view.setText(value);
        }
    }

    private static void setDescriptionIfChanged(View view, CharSequence value) {
        if (!android.text.TextUtils.equals(view.getContentDescription(), value)) {
            view.setContentDescription(value);
        }
    }

}
