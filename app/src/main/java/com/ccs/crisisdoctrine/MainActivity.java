package com.ccs.crisisdoctrine;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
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
import com.ccs.crisisdoctrine.model.AdvisorArchetype;
import com.ccs.crisisdoctrine.model.Difficulty;
import com.ccs.crisisdoctrine.model.DilemmaType;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.model.PendingDilemma;
import com.ccs.crisisdoctrine.model.PendingPerkOffer;
import com.ccs.crisisdoctrine.model.Perk;
import com.ccs.crisisdoctrine.model.PolicyDecision;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.ui.LogAdapter;
import com.ccs.crisisdoctrine.ui.RegionCardAdapter;
import com.ccs.crisisdoctrine.ui.RegionNames;
import com.ccs.crisisdoctrine.ui.SoundManager;
import com.ccs.crisisdoctrine.viewmodel.GameViewModel;
import com.google.android.material.button.MaterialButton;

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
    private SoundManager soundManager;

    private GameState latestState;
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
    private LinearLayout choicesContainer;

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

        viewModel = new ViewModelProvider(this).get(GameViewModel.class);
        viewModel.getGameState().observe(this, this::renderState);
        viewModel.getJournal().observe(this, this::renderJournal);
        viewModel.getChoicePanel().observe(this, panel -> renderChoices());
        viewModel.getSoundEnabled().observe(this, this::renderSoundToggle);
        viewModel.getSaveAvailable().observe(this, available -> renderChoices());
        viewModel.getEngineFaulted().observe(this, faulted -> renderChoices());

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
        choicesContainer = findViewById(R.id.choices_container);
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

    /** One sound per journal update: the most dramatic new entry wins. */
    private void playSoundForNewEntries(List<LogEntry> entries) {
        SoundManager.Sfx best = null;
        for (int i = soundedJournalSize; i < entries.size(); i++) {
            SoundManager.Sfx candidate = sfxFor(entries.get(i).getKind());
            if (candidate != null && (best == null || candidate.ordinal() > best.ordinal())) {
                best = candidate;
            }
        }
        soundedJournalSize = entries.size();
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
        latestState = state;
        Advisor advisor = state.getAdvisor();
        int treasury = (int) Math.round(state.getTreasury());

        dayView.setText(getString(R.string.metric_day, state.getDay()));
        dayView.setContentDescription(getString(R.string.cd_day, state.getDay()));
        treasuryView.setText(getString(R.string.metric_treasury, treasury));
        treasuryView.setContentDescription(getString(R.string.cd_treasury, treasury));
        nationalStabilityView.setText(
                getString(R.string.metric_stability, state.getNationalStabilityPercent()));
        nationalStabilityView.setContentDescription(
                getString(R.string.cd_stability_national, state.getNationalStabilityPercent()));
        authorityView.setText(getString(R.string.metric_authority, advisor.getAuthorityPercent()));
        authorityView.setContentDescription(
                getString(R.string.cd_authority, advisor.getAuthorityPercent()));
        trustView.setText(getString(R.string.metric_trust, advisor.getTrustPercent()));
        trustView.setContentDescription(getString(R.string.cd_trust, advisor.getTrustPercent()));
        resolveView.setText(getString(R.string.metric_resolve, advisor.getResolvePercent()));
        resolveView.setContentDescription(
                getString(R.string.cd_resolve, advisor.getResolvePercent()));
        ordersView.setText(getString(R.string.metric_orders, state.getActionPointsLeft()));
        ordersView.setContentDescription(
                getString(R.string.cd_orders, state.getActionPointsLeft()));
        levelView.setText(getString(R.string.metric_level, advisor.getLevel()));
        levelView.setContentDescription(getString(R.string.cd_level,
                advisor.getLevel(), advisor.getXpToNextLevel()));

        cardAdapter.submitList(state.getRegions());
        renderChoices();
    }

    private void renderChoices() {
        GameViewModel.ChoicePanel panel = viewModel.getChoicePanel().getValue();
        if (panel == null) {
            return;
        }
        choicesContainer.removeAllViews();
        choicesTitleView.setVisibility(View.GONE);

        // Setup panels work before any game state exists.
        switch (panel) {
            case SETUP_HOME:
                renderSetupHome();
                return;
            case SETUP_ARCHETYPE:
                renderSetupArchetype();
                return;
            case SETUP_DIFFICULTY:
                renderSetupDifficulty();
                return;
            default:
                break;
        }

        // A dead simulation outranks every in-game panel: the only way forward is a new campaign.
        if (Boolean.TRUE.equals(viewModel.getEngineFaulted().getValue())) {
            renderFaulted();
            return;
        }
        if (latestState == null) {
            return;
        }

        // Modal choices replace every other panel: dilemma first, then perk offer.
        if (!latestState.getStatus().isGameOver()) {
            if (latestState.getPendingDilemma() != null) {
                renderDilemmaChoices(latestState.getPendingDilemma());
                return;
            }
            if (latestState.getPendingPerkOffer() != null) {
                renderPerkChoices(latestState.getPendingPerkOffer());
                return;
            }
        }

        switch (panel) {
            case GAME_OVER:
                addChoice(getString(R.string.choice_new_game), true, null,
                        v -> viewModel.beginNewCampaignSetup());
                break;
            case PICK_ORDER:
                renderOrderChoices();
                break;
            case MAIN:
            default:
                renderMainChoices();
                break;
        }
    }

    private void renderFaulted() {
        choicesTitleView.setVisibility(View.VISIBLE);
        choicesTitleView.setText(getString(R.string.faulted_title));
        addChoice(getString(R.string.faulted_body), false, null, null);
        addChoice(getString(R.string.choice_new_game), true, null,
                v -> viewModel.beginNewCampaignSetup());
    }

    private void renderSetupHome() {
        choicesTitleView.setVisibility(View.VISIBLE);
        choicesTitleView.setText(getString(R.string.app_name));
        if (Boolean.TRUE.equals(viewModel.getSaveAvailable().getValue())) {
            addChoice(getString(R.string.choice_continue), true, null,
                    v -> viewModel.continueCampaign());
        }
        addChoice(getString(R.string.choice_new_game), true, null,
                v -> viewModel.beginNewCampaignSetup());
    }

    private void renderSetupArchetype() {
        choicesTitleView.setVisibility(View.VISIBLE);
        choicesTitleView.setText(getString(R.string.setup_archetype_title));
        for (AdvisorArchetype archetype : AdvisorArchetype.values()) {
            String label = getString(R.string.perk_option_format,
                    RegionNames.resolve(this, archetype.getNameKey()),
                    RegionNames.resolve(this, archetype.getDescriptionKey()));
            addChoice(label, true, null, v -> viewModel.chooseArchetype(archetype));
        }
        addChoice(getString(R.string.choice_back), true, null,
                v -> viewModel.backToSetupHome());
    }

    private void renderSetupDifficulty() {
        choicesTitleView.setVisibility(View.VISIBLE);
        choicesTitleView.setText(getString(R.string.setup_difficulty_title));
        for (Difficulty difficulty : Difficulty.values()) {
            String label = getString(R.string.perk_option_format,
                    RegionNames.resolve(this, difficulty.getNameKey()),
                    RegionNames.resolve(this, difficulty.getDescriptionKey()));
            addChoice(label, true, null, v -> viewModel.chooseDifficulty(difficulty));
        }
        addChoice(getString(R.string.choice_back), true, null,
                v -> viewModel.beginNewCampaignSetup());
    }

    private void renderMainChoices() {
        addChoice(getString(R.string.choice_region_report), true, null,
                v -> viewModel.appendRegionReport());
        addChoice(getString(R.string.choice_next_day), true, null,
                v -> viewModel.nextDay());
    }

    private void renderDilemmaChoices(PendingDilemma dilemma) {
        choicesTitleView.setVisibility(View.VISIBLE);
        choicesTitleView.setText(getString(R.string.dilemma_title,
                RegionNames.resolve(this, dilemma.getRegionNameKey())));

        for (int option = 0; option < DilemmaType.OPTION_COUNT; option++) {
            String label = getString(dilemmaOptionLabelRes(dilemma.getType(), option));
            int cost = (int) dilemma.getType().getOptionCost(option);
            if (cost > 0) {
                label = getString(R.string.op_with_cost, label, cost);
            }
            boolean affordable = latestState.getTreasury() >= cost;
            final int optionIndex = option;
            addChoice(label, affordable, null, v -> viewModel.chooseDilemmaOption(optionIndex));
        }
    }

    private void renderPerkChoices(PendingPerkOffer offer) {
        choicesTitleView.setVisibility(View.VISIBLE);
        choicesTitleView.setText(getString(R.string.perk_title, offer.getLevel()));

        for (int option = 0; option < 2; option++) {
            Perk perk = offer.getOption(option);
            String label = getString(R.string.perk_option_format,
                    RegionNames.resolve(this, perk.getNameKey()),
                    RegionNames.resolve(this, perk.getDescriptionKey()));
            final int optionIndex = option;
            addChoice(label, true, null, v -> viewModel.choosePerkOption(optionIndex));
        }
    }

    private int dilemmaOptionLabelRes(DilemmaType type, int optionIndex) {
        switch (type) {
            case TRUCE_OFFER:
                return optionIndex == 0
                        ? R.string.dilemma_truce_opt_accept : R.string.dilemma_truce_opt_refuse;
            case HOSTAGE_CRISIS:
                return optionIndex == 0
                        ? R.string.dilemma_hostage_opt_storm : R.string.dilemma_hostage_opt_pay;
            case FOREIGN_AID:
                return optionIndex == 0
                        ? R.string.dilemma_aid_opt_accept : R.string.dilemma_aid_opt_decline;
            case REFUGEE_WAVE:
            default:
                return optionIndex == 0
                        ? R.string.dilemma_refugee_opt_shelter : R.string.dilemma_refugee_opt_close;
        }
    }

    private void renderOrderChoices() {
        Region region = viewModel.getOrderRegion();
        if (region == null) {
            viewModel.backToMain();
            return;
        }
        choicesTitleView.setVisibility(View.VISIBLE);
        choicesTitleView.setText(getString(R.string.choice_order_title,
                RegionNames.resolve(this, region.getNameKey())));

        for (PolicyDecision decision : PolicyDecision.values()) {
            addOrderChoice(decision, region);
        }
        addChoice(getString(R.string.choice_back), true, null, v -> viewModel.backToMain());
    }

    private void addOrderChoice(PolicyDecision decision, Region region) {
        Advisor advisor = latestState.getAdvisor();
        String baseLabel = getString(orderLabelRes(decision));
        int cost = (int) decision.getTreasuryCost();

        String label = getString(R.string.op_with_cost, baseLabel, cost);
        boolean enabled = latestState.getActionPointsLeft() > 0
                && latestState.getTreasury() >= decision.getTreasuryCost();

        if (advisor.getAuthority() < decision.getRequiredAuthority()) {
            label = getString(R.string.op_locked_authority,
                    baseLabel, (int) decision.getRequiredAuthority());
            enabled = false;
        } else if (advisor.getTrust() < decision.getRequiredTrust()) {
            label = getString(R.string.op_locked_trust,
                    baseLabel, (int) decision.getRequiredTrust());
            enabled = false;
        }
        if (decision == PolicyDecision.DEPLOY_ARMY
                && (latestState.getArmiesInReserve() <= 0 || region.hasGarrison())) {
            enabled = false;
        }
        if (decision == PolicyDecision.WITHDRAW_ARMY && !region.hasGarrison()) {
            enabled = false;
        }

        addChoice(label, enabled, getString(R.string.cd_op_cost, baseLabel, cost),
                v -> viewModel.issueOrder(decision));
    }

    private int orderLabelRes(PolicyDecision decision) {
        switch (decision) {
            case DEPLOY_ARMY:
                return R.string.op_deploy_army;
            case WITHDRAW_ARMY:
                return R.string.op_withdraw_army;
            case COUNTER_INSURGENCY_SWEEP:
                return R.string.op_sweep;
            case FUND_INFRASTRUCTURE:
                return R.string.op_fund_infrastructure;
            case ANTI_CORRUPTION_CAMPAIGN:
                return R.string.op_anti_corruption;
            case HEARTS_AND_MINDS:
            default:
                return R.string.op_hearts_minds;
        }
    }

    /** Adds one full-width choice button; contentDescription may be null to reuse the label. */
    private void addChoice(String label, boolean enabled, String contentDescription,
                           View.OnClickListener onClick) {
        MaterialButton button = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        button.setText(label);
        button.setEnabled(enabled);
        if (contentDescription != null) {
            button.setContentDescription(contentDescription);
        }
        button.setOnClickListener(onClick);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = getResources().getDimensionPixelSize(R.dimen.choice_button_spacing);
        choicesContainer.addView(button, params);
    }
}
