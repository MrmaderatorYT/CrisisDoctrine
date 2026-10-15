package com.ccs.crisisdoctrine.viewmodel;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Process;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;

import com.ccs.crisisdoctrine.engine.GameEngine;
import com.ccs.crisisdoctrine.engine.WorldFactory;
import com.ccs.crisisdoctrine.engine.WorldGenerator;
import com.ccs.crisisdoctrine.model.AdvisorArchetype;
import com.ccs.crisisdoctrine.model.CampaignMode;
import com.ccs.crisisdoctrine.model.CampaignScenario;
import com.ccs.crisisdoctrine.model.RepublicAction;
import com.ccs.crisisdoctrine.model.Difficulty;
import com.ccs.crisisdoctrine.model.GameCommand;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.model.PolicyDecision;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.ui.model.ChoiceFactory;
import com.ccs.crisisdoctrine.ui.model.ChoiceOption;
import com.ccs.crisisdoctrine.model.CheatState;
import com.ccs.crisisdoctrine.ui.model.ChoicePanelState;
import com.ccs.crisisdoctrine.ui.model.RepublicChoiceFactory;
import com.ccs.crisisdoctrine.ui.model.TakeoverState;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * MVVM bridge of the text RPG.
 *
 * <p>Owns the {@link GameEngine} (created by the setup flow, surviving rotation),
 * accumulates the narrative journal, drives the choice-panel state machine
 * ({@code SETUP_HOME → SETUP_ARCHETYPE → SETUP_DIFFICULTY → MAIN ↔ PICK_ORDER}), and
 * persists the campaign: the engine autosaves the world after every snapshot via its
 * save sink, the ViewModel mirrors the recent journal to a second file, and
 * "Continue" rebuilds both. All file I/O runs on a dedicated executor (world saves
 * arrive on the simulation thread, journal writes are triggered from the main
 * thread); finished campaigns delete their save.</p>
 */
public class GameViewModel extends AndroidViewModel {

    /** Which set of choices the bottom panel is showing. */
    public enum ChoicePanel {
        SETUP_HOME, SETUP_ARCHETYPE, SETUP_DIFFICULTY, SETUP_SCENARIO, SETUP_WORLD,
        HOW_TO_PLAY,
        /** Ordinary play. Which options appear is decided by {@link ChoiceSegment}. */
        IN_GAME,
        /** Language and sound. Reachable from the start screen and from the State tab. */
        SETTINGS,
        /** Sub-panels of the State segment; back returns to it. */
        POSTURES,
        DIPLOMACY,
        INTELLIGENCE,
        REPUBLIC,
        /** The debug switches. Reached from Settings, and only during a campaign. */
        CHEATS,
        GAME_OVER
    }

    /**
     * The three things a player does, as tabs rather than as a single scrolling list.
     *
     * <p>Previously MAIN, PICK_ORDER and DOCTRINES were separate panel states reached by tapping
     * through, so every category change meant a "Back" row and the list mixed unrelated actions.
     * Splitting them means each tab holds few enough options to see at once, and the structure is
     * visible instead of having to be remembered.</p>
     *
     * <p>{@link #STATE} is the default because it holds the action taken every single turn.</p>
     */
    public enum ChoiceSegment {
        STATE,
        ORDERS,
        DOCTRINE
    }

    private static final Logger LOG = Logger.getLogger(GameViewModel.class.getName());
    private static final String PREFS_FILE = "crisis_settings";
    private static final String PREF_SOUND_ENABLED = "sound_enabled";
    private static final String PREF_THEME_MODE = "theme_mode";
    private static final String PREF_REGIONS_EXPANDED = "regions_expanded";
    private static final String PREF_REGION_MAP = "region_map_mode";
    private static final String SAVE_FILE = "campaign.save";
    private static final String COMPLETED_FILE = "completed_campaign.save";
    private static final String JOURNAL_FILE = "journal.save";
    private static final int JOURNAL_PERSIST_LIMIT = 300;

    /** ASCII unit separator: cannot appear in prose or in a resource key, so needs no escaping. */
    private static final String ARG_SEPARATOR = "\u001F";

    private GameEngine engine;

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            runnable.run();
        }, "crisis-io");
        thread.setDaemon(true);
        return thread;
    });

    private final MutableLiveData<GameState> gameState = new MutableLiveData<>();
    private final MutableLiveData<List<LogEntry>> journal = new MutableLiveData<>();
    private final MutableLiveData<ChoicePanel> choicePanel =
            new MutableLiveData<>(ChoicePanel.SETUP_HOME);
    private final MutableLiveData<ChoiceSegment> segment =
            new MutableLiveData<>(ChoiceSegment.STATE);
    /**
     * Seeded from preferences, not hardcoded to true.
     *
     * <p>This was in-memory only, so turning sound off lasted exactly as long as the process: a
     * reinstall, or simply the app being evicted, brought it back. A setting the player has to keep
     * re-applying is not a setting.</p>
     */
    private final MutableLiveData<Boolean> soundEnabled;
    private final MutableLiveData<Integer> themeMode;
    private final MutableLiveData<Boolean> saveAvailable = new MutableLiveData<>();
    private final MutableLiveData<Boolean> engineFaulted = new MutableLiveData<>(false);

    /**
     * Whether the region strip is showing.
     *
     * <p>Persisted, because it is a reading preference rather than a per-session accident: a player
     * who wants the journal to have the screen wants that every time they open the app.</p>
     */
    private final MutableLiveData<Boolean> regionsExpanded;

    /**
     * Whether the region strip is showing the map instead of the cards.
     *
     * <p>Persisted alongside the collapse state: which view of the country a player prefers is a
     * standing preference, not a per-session accident.</p>
     */
    private final MutableLiveData<Boolean> regionMapMode;

    /** The rendered choice panel, derived from the four sources wired up in the constructor. */
    private final MediatorLiveData<ChoicePanelState> choices = new MediatorLiveData<>();

    /** The full-attention surface, or null when the campaign screen is free. */
    private final MediatorLiveData<TakeoverState> takeover = new MediatorLiveData<>();

    /** True while the start screen owns the window; see {@link #getOnTitleScreen()}. */
    private final MediatorLiveData<Boolean> onTitleScreen = new MediatorLiveData<>();

    private final List<LogEntry> journalEntries = new ArrayList<>();

    /** Newest detached campaign awaiting encoding and a write; see {@link #persistWorld}. */
    private final AtomicReference<GameEngine.SaveData> pendingSave = new AtomicReference<>();

    private String orderRegionId;
    private AdvisorArchetype pendingArchetype;
    private Difficulty pendingDifficulty;
    private CampaignMode pendingCampaignMode = CampaignMode.STANDARD;
    private CampaignScenario pendingScenario = CampaignScenario.STANDARD;
    private final MutableLiveData<Boolean> chronicleAvailable = new MutableLiveData<>(false);
    private final MutableLiveData<GameState> completedChronicle = new MutableLiveData<>();
    private String republicPanel = "hub";
    private String republicTarget;
    private int soundedJournalSize;

    public GameViewModel(@NonNull Application application) {
        super(application);
        soundEnabled = new MutableLiveData<>(
                prefs().getBoolean(PREF_SOUND_ENABLED, true));
        themeMode = new MutableLiveData<>(prefs().getInt(PREF_THEME_MODE,
                AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
        regionsExpanded = new MutableLiveData<>(
                prefs().getBoolean(PREF_REGIONS_EXPANDED, true));
        regionMapMode = new MutableLiveData<>(
                prefs().getBoolean(PREF_REGION_MAP, false));
        // Seeded off the main thread: the setup panel renders correctly with no save, and the
        // "Continue campaign" button appears as soon as the check comes back.
        saveAvailable.setValue(false);
        ioExecutor.execute(() -> {
            saveAvailable.postValue(saveFile().exists());
            chronicleAvailable.postValue(completedFile().exists());
        });

        // The panel is derived, not stored. Four inputs decide what the player can do, and every
        // one of them changes independently — which is why the old code re-read GameState from
        // inside a render pass and inferred modality there. Deriving it once, here, means the View
        // never has to ask a second question.
        choices.addSource(gameState, state -> recomputeChoices());
        choices.addSource(choicePanel, panel -> recomputeChoices());
        choices.addSource(saveAvailable, available -> recomputeChoices());
        choices.addSource(chronicleAvailable, available -> recomputeChoices());
        choices.addSource(engineFaulted, faulted -> recomputeChoices());
        choices.addSource(segment, value -> recomputeChoices());
        choices.addSource(soundEnabled, value -> recomputeChoices());
        choices.addSource(themeMode, value -> recomputeChoices());

        takeover.addSource(gameState, state -> recomputeTakeover());
        takeover.addSource(engineFaulted, faulted -> recomputeTakeover());

        // gameState is a source as well as choicePanel: an engine appearing is what turns the
        // Settings panel from a start-screen page into an in-campaign one.
        onTitleScreen.addSource(choicePanel, panel -> recomputeTitleScreen());
        onTitleScreen.addSource(gameState, state -> recomputeTitleScreen());
        recomputeTitleScreen();
        applyTheme(themeMode.getValue());
    }

    /**
     * Decides whether a full-attention surface is showing.
     *
     * <p>A fault suppresses it: the state behind a takeover is no longer trustworthy, and the
     * faulted panel is the only thing the player should be able to act on.</p>
     */
    private void recomputeTakeover() {
        GameState state = gameState.getValue();
        if (state == null || Boolean.TRUE.equals(engineFaulted.getValue())) {
            clearTakeover();
            return;
        }
        if (state.getStatus().isGameOver()) {
            takeover.setValue(ChoiceFactory.ending(state));
            return;
        }
        if (state.getPendingDilemma() != null) {
            takeover.setValue(ChoiceFactory.dilemma(state, state.getPendingDilemma()));
            return;
        }
        if (state.getPendingPerkOffer() != null) {
            takeover.setValue(ChoiceFactory.perkOffer(state.getPendingPerkOffer()));
            return;
        }
        clearTakeover();
    }

    private void clearTakeover() {
        if (takeover.getValue() != null) {
            takeover.setValue(null);
        }
    }

    /**
     * Rebuilds the choice panel from current state.
     *
     * <p>Precedence is deliberate and was previously spread across the Activity's dispatcher: setup
     * panels work before any engine exists; a dead simulation outranks everything in-game; a
     * pending dilemma or perk offer is modal and outranks the ordinary panels, matching the
     * engine, which also refuses orders and day advancement while one is open.</p>
     */
    private void recomputeChoices() {
        ChoicePanel panel = choicePanel.getValue();
        if (panel == null) {
            publishChoices(ChoicePanelState.empty());
            return;
        }

        if (panel == ChoicePanel.SETTINGS) {
            publishChoices(ChoiceFactory.settings(
                    getActiveLanguageTag(),
                    !Boolean.FALSE.equals(soundEnabled.getValue()),
                    engine != null,
                    getThemeMode()));
            return;
        }

        switch (panel) {
            case SETUP_HOME:
                publishChoices(ChoiceFactory.setupHome(
                        Boolean.TRUE.equals(saveAvailable.getValue()),
                        Boolean.TRUE.equals(chronicleAvailable.getValue())));
                return;
            case SETUP_ARCHETYPE:
                publishChoices(ChoiceFactory.setupArchetype());
                return;
            case SETUP_DIFFICULTY:
                publishChoices(ChoiceFactory.setupDifficulty());
                return;
            case SETUP_WORLD:
                publishChoices(ChoiceFactory.setupWorld());
                return;
            case SETUP_SCENARIO:
                publishChoices(ChoiceFactory.setupScenario());
                return;
            case CHEATS: {
                // Rendered from the snapshot, so the rows show what the engine actually applied
                // rather than what was last tapped. Without a snapshot there is nothing to cheat at.
                GameState current = gameState.getValue();
                if (current != null) {
                    publishChoices(ChoiceFactory.cheats(current));
                    return;
                }
                break;
            }
            case HOW_TO_PLAY:
                publishChoices(ChoiceFactory.howToPlay());
                return;
            default:
                break;
        }

        if (Boolean.TRUE.equals(engineFaulted.getValue())) {
            publishChoices(ChoiceFactory.faulted());
            return;
        }

        GameState state = gameState.getValue();
        if (state == null) {
            publishChoices(ChoicePanelState.empty());
            return;
        }

        // Dilemmas, level-up rewards and endings are takeovers now, not panel contents. The panel
        // keeps rendering the ordinary loop underneath so it is intact the moment the takeover is
        // answered — and so a modal moment never looks like "Next day" with different labels.
        if (panel == ChoicePanel.GAME_OVER) {
            publishChoices(ChoiceFactory.gameOver());
            return;
        }
        if (panel == ChoicePanel.POSTURES) {
            publishChoices(ChoiceFactory.postures(state));
            return;
        }
        if (panel == ChoicePanel.DIPLOMACY) {
            publishChoices(ChoiceFactory.diplomacy(state));
            return;
        }
        if (panel == ChoicePanel.INTELLIGENCE) {
            publishChoices(ChoiceFactory.intelligence(state));
            return;
        }
        if (panel == ChoicePanel.REPUBLIC) {
            publishChoices(RepublicChoiceFactory.create(state, republicPanel, republicTarget));
            return;
        }

        ChoiceSegment current = segment.getValue();
        if (current == null) {
            current = ChoiceSegment.STATE;
        }
        switch (current) {
            case ORDERS: {
                Region region = getOrderRegion();
                // No region chosen yet: say so rather than showing an empty tab. Setting the
                // panel state from inside a derivation would re-enter this method, which is the
                // re-entrancy the old render pass suffered from.
                publishChoices(region == null
                        ? ChoiceFactory.noRegionSelected()
                        : ChoiceFactory.orders(state, region));
                break;
            }
            case DOCTRINE:
                publishChoices(ChoiceFactory.doctrines(state));
                break;
            case STATE:
            default:
                publishChoices(ChoiceFactory.state(state));
                break;
        }
    }

    /** Avoids waking the Activity and running DiffUtil when a snapshot changes no visible choice. */
    private void publishChoices(ChoicePanelState next) {
        if (!Objects.equals(next, choices.getValue())) {
            choices.setValue(next);
        }
    }

    public LiveData<GameState> getGameState() {
        return gameState;
    }

    public LiveData<List<LogEntry>> getJournal() {
        return journal;
    }

    public LiveData<ChoicePanel> getChoicePanel() {
        return choicePanel;
    }

    /**
     * Whether the app is on the start screen rather than in a campaign.
     *
     * <p>Derived here because the answer depends on something only the ViewModel can see. The
     * setup panels are unambiguous, but Settings is reachable from both the start screen and the
     * State tab, and it belongs to whichever it was opened from — so the presence of an engine is
     * what decides it. The View asking that question itself is how it would end up re-deriving
     * game state inside a render pass.</p>
     */
    public LiveData<Boolean> getOnTitleScreen() {
        return onTitleScreen;
    }

    private void recomputeTitleScreen() {
        ChoicePanel panel = choicePanel.getValue();
        boolean title = panel == null
                || panel == ChoicePanel.SETUP_HOME
                || panel == ChoicePanel.SETUP_ARCHETYPE
                || panel == ChoicePanel.SETUP_DIFFICULTY
                || panel == ChoicePanel.SETUP_SCENARIO
                || panel == ChoicePanel.SETUP_WORLD
                || panel == ChoicePanel.HOW_TO_PLAY
                || (panel == ChoicePanel.SETTINGS && engine == null);
        // setValue, not post: every source here is already main-thread, and a posted value would
        // let one frame render the campaign surface for a campaign that does not exist.
        if (!Boolean.valueOf(title).equals(onTitleScreen.getValue())) {
            onTitleScreen.setValue(title);
        }
    }

    public LiveData<ChoiceSegment> getSegment() {
        return segment;
    }

    /**
     * Flips one debug switch and hands the whole set to the engine.
     *
     * <p>The engine owns the state; this only proposes the next value. The panel then re-renders
     * from the snapshot the engine publishes, so a switch that the engine declined — there being no
     * engine yet, say — cannot show as on.</p>
     */
    private void toggleCheat(String which) {
        GameState current = gameState.getValue();
        if (engine == null || current == null || which == null) {
            return;
        }
        CheatState now = current.getCheats();
        CheatState next;
        switch (which) {
            case "money":
                next = now.withInfiniteTreasury(!now.isInfiniteTreasury());
                break;
            case "orders":
                next = now.withFreeOrders(!now.isFreeOrders());
                break;
            case "calm":
                next = now.withCalmInsurgents(!now.isCalmInsurgents());
                break;
            case "intel":
                next = now.withRevealIntel(!now.isRevealIntel());
                break;
            case "scale":
                next = now.withNextScale();
                break;
            case "clear":
                next = now.cleared();
                break;
            default:
                LOG.warning("Unknown cheat switch: " + which);
                return;
        }
        engine.requestCheats(next);
    }

    /** Switching tab also leaves any sub-panel, so the control always reflects what is shown. */
    public void selectSegment(ChoiceSegment next) {
        if (next == null) {
            return;
        }
        ChoicePanel open = choicePanel.getValue();
        if (open == ChoicePanel.POSTURES || open == ChoicePanel.DIPLOMACY
                || open == ChoicePanel.INTELLIGENCE || open == ChoicePanel.REPUBLIC) {
            choicePanel.setValue(ChoicePanel.IN_GAME);
        }
        if (segment.getValue() != next) {
            segment.setValue(next);
        }
    }

    public LiveData<Boolean> getSoundEnabled() {
        return soundEnabled;
    }

    public LiveData<Boolean> getSaveAvailable() {
        return saveAvailable;
    }

    public LiveData<Boolean> getRegionsExpanded() {
        return regionsExpanded;
    }

    public LiveData<Boolean> getRegionMapMode() {
        return regionMapMode;
    }

    public void toggleRegionMode() {
        boolean next = !Boolean.TRUE.equals(regionMapMode.getValue());
        regionMapMode.setValue(next);
        prefs().edit().putBoolean(PREF_REGION_MAP, next).apply();
    }

    /** The region the order panel is pointed at, so the map can show which one is selected. */
    public String getOrderRegionId() {
        return orderRegionId;
    }

    public void toggleRegions() {
        boolean next = !Boolean.TRUE.equals(regionsExpanded.getValue());
        regionsExpanded.setValue(next);
        prefs().edit().putBoolean(PREF_REGIONS_EXPANDED, next).apply();
    }

    /** True once a simulation step has died; the campaign cannot be continued from here. */
    public LiveData<Boolean> getEngineFaulted() {
        return engineFaulted;
    }

    /** What the choice panel should show right now, heading included. */
    public LiveData<ChoicePanelState> getChoices() {
        return choices;
    }

    /** The full-attention surface, or null when the campaign screen is free. */
    public LiveData<TakeoverState> getTakeover() {
        return takeover;
    }

    public Region getOrderRegion() {
        GameState state = gameState.getValue();
        return state == null || orderRegionId == null ? null : state.findRegion(orderRegionId);
    }

    // ------------------------------------------------------------------
    // Setup flow (main thread)
    // ------------------------------------------------------------------

    public void beginNewCampaignSetup() {
        if (engine != null) {
            engine.shutdown();
            engine = null;
        }
        // An ending takeover is derived from the last snapshot. Clear it before showing setup or
        // it continues to cover the new-campaign controls until the player taps outside it.
        gameState.setValue(null);
        orderRegionId = null;
        pendingArchetype = null;
        pendingDifficulty = null;
        pendingCampaignMode = CampaignMode.STANDARD;
        pendingScenario = CampaignScenario.STANDARD;
        republicPanel = "hub";
        republicTarget = null;
        engineFaulted.setValue(false);
        choicePanel.setValue(ChoicePanel.SETUP_ARCHETYPE);
    }

    public void chooseArchetype(AdvisorArchetype archetype) {
        pendingArchetype = archetype;
        choicePanel.setValue(ChoicePanel.SETUP_DIFFICULTY);
    }

    public void chooseDifficulty(Difficulty difficulty) {
        pendingDifficulty = difficulty;
        choicePanel.setValue(ChoicePanel.SETUP_SCENARIO);
    }

    public void chooseScenario(CampaignScenario scenario) {
        pendingScenario = scenario;
        choicePanel.setValue(ChoicePanel.SETUP_WORLD);
    }

    /**
     * The last setup step: which world to play.
     *
     * <p>{@code 0} means the hand-authored Veridia; anything else is a generated republic of that
     * many regions. Keeping the authored scenario as an explicit choice matters — it is the tuned
     * opening, and a generated world is a different, rougher experience.</p>
     */
    public void chooseWorld(int regionCount) {
        AdvisorArchetype archetype =
                pendingArchetype == null ? AdvisorArchetype.TECHNOCRAT : pendingArchetype;
        Difficulty difficulty =
                pendingDifficulty == null ? Difficulty.ADVISOR : pendingDifficulty;
        launchNewCampaign(archetype, difficulty, regionCount, pendingCampaignMode);
    }

    public void backToSetupHome() {
        pendingArchetype = null;
        choicePanel.setValue(ChoicePanel.SETUP_HOME);
    }

    private void launchNewCampaign(AdvisorArchetype archetype, Difficulty difficulty,
                                   int regionCount, CampaignMode campaignMode) {
        resetJournal();
        long seed = System.nanoTime();
        List<Region> world = regionCount <= 0
                ? WorldFactory.createInitialWorld()
                : WorldGenerator.generate(seed, regionCount);
        engine = new GameEngine(world, seed, archetype, difficulty, campaignMode, pendingScenario);
        wireEngine();
        engine.start();
        choicePanel.setValue(ChoicePanel.IN_GAME);
    }

    /** Rebuilds the previous campaign from the autosave, off the main thread. */
    public void continueCampaign() {
        ioExecutor.execute(() -> {
            try {
                String worldData = new String(
                        Files.readAllBytes(saveFile().toPath()), StandardCharsets.UTF_8);
                GameEngine restoredEngine = GameEngine.fromSave(worldData);
                List<LogEntry> restoredJournal = readJournalFile();

                synchronized (journalEntries) {
                    journalEntries.clear();
                    journalEntries.addAll(restoredJournal);
                    // Restored history is already heard: without this, resuming a campaign opens
                    // with the loudest cue in the saved journal.
                    soundedJournalSize = restoredJournal.size();
                }
                journal.postValue(new ArrayList<>(restoredJournal));

                engine = restoredEngine;
                wireEngine();
                engine.startRestored();
                choicePanel.postValue(ChoicePanel.IN_GAME);
            } catch (IOException | RuntimeException e) {
                // Never delete the player's campaign because we failed to read it. A partial
                // write, a schema we mishandled, or a bug in the codec are all recoverable from
                // a file that still exists; they are not recoverable from one we erased. The
                // save is moved aside so a later version can salvage it and so the next start
                // does not loop on the same unreadable file.
                LOG.log(Level.WARNING, "Failed to restore campaign; preserving save", e);
                quarantineSaves();
                saveAvailable.postValue(false);
                choicePanel.postValue(ChoicePanel.SETUP_HOME);
            }
        });
    }

    private void wireEngine() {
        engine.setListener(new GameEngine.Listener() {
            @Override
            public void onGameStateUpdated(GameState state) {
                onEngineUpdate(state);
            }

            @Override
            public void onSimulationFaulted() {
                engineFaulted.postValue(true);
            }
        });
        engine.setSaveSink(this::persistWorld);
    }

    // ------------------------------------------------------------------
    // In-game actions (main thread)
    // ------------------------------------------------------------------

    /**
     * Interprets a chosen option. The View decides nothing: it hands back the option it rendered.
     *
     * <p>This is what replaced seven {@code render*Choices} methods in the Activity, each wiring a
     * lambda straight to a ViewModel call. Routing through one place means the set of things a
     * choice can do is enumerable, and adding a new panel does not mean adding new View code.</p>
     */
    public void perform(ChoiceOption option) {
        if (option == null || !option.isEnabled()) {
            return;
        }
        switch (option.getAction()) {
            case CONTINUE_CAMPAIGN:
                continueCampaign();
                break;
            case LOAD_LAST_CHRONICLE:
                loadLastChronicle();
                break;
            case BEGIN_NEW_CAMPAIGN:
                beginNewCampaignSetup();
                break;
            case CHOOSE_ARCHETYPE: {
                // Operands come from ChoiceFactory, but a malformed one must not crash the setup
                // screen — falling through to the default archetype is always playable.
                AdvisorArchetype archetype = parseEnum(
                        AdvisorArchetype.class, option.getOperand(), AdvisorArchetype.TECHNOCRAT);
                chooseArchetype(archetype);
                break;
            }
            case CHOOSE_DIFFICULTY: {
                Difficulty difficulty = parseEnum(
                        Difficulty.class, option.getOperand(), Difficulty.ADVISOR);
                chooseDifficulty(difficulty);
                break;
            }
            case CHOOSE_WORLD: {
                String raw = option.getOperand();
                pendingCampaignMode = raw != null && raw.startsWith("quick:")
                        ? CampaignMode.QUICK : raw != null && raw.startsWith("ironman:")
                                ? CampaignMode.IRONMAN : CampaignMode.STANDARD;
                int regions = 0;
                try {
                    regions = Integer.parseInt(raw == null ? "0"
                            : raw.replace("quick:", "").replace("ironman:", ""));
                } catch (RuntimeException e) {
                    LOG.warning("Unreadable world size: " + raw);
                }
                chooseWorld(regions);
                break;
            }
            case CHOOSE_SCENARIO:
                chooseScenario(parseEnum(CampaignScenario.class, option.getOperand(),
                        CampaignScenario.STANDARD));
                break;
            case BACK_TO_SCENARIO:
                choicePanel.setValue(ChoicePanel.SETUP_SCENARIO);
                break;
            case BACK_TO_SETUP_HOME:
                backToSetupHome();
                break;
            case SELECT_REGION:
                pickOrderRegion(option.getOperand());
                break;
            case ISSUE_ORDER:
                PolicyDecision decision = ChoiceFactory.decisionOf(option);
                if (decision != null) {
                    issueOrder(decision);
                }
                break;
            case NEXT_DAY:
                nextDay();
                break;
            case BACK_TO_MAIN:
                backToMain();
                break;
            case RESOLVE_DILEMMA:
                chooseDilemmaOption(option.getIndex());
                break;
            case CHOOSE_PERK:
                choosePerkOption(option.getIndex());
                break;
            case REGION_REPORT:
                appendRegionReport();
                break;
            case OPEN_DOCTRINES:
                selectSegment(ChoiceSegment.DOCTRINE);
                break;
            case OPEN_SETTINGS:
                choicePanel.setValue(ChoicePanel.SETTINGS);
                break;
            case OPEN_HOW_TO_PLAY:
                choicePanel.setValue(ChoicePanel.HOW_TO_PLAY);
                break;
            case OPEN_CHEATS:
                choicePanel.setValue(ChoicePanel.CHEATS);
                break;
            case TOGGLE_CHEAT:
                toggleCheat(option.getOperand());
                break;
            case CHOOSE_LANGUAGE:
                applyLanguage(option.getOperand());
                break;
            case CHOOSE_THEME:
                applyTheme(parseInt(option.getOperand(),
                        AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM));
                break;
            case TOGGLE_SOUND:
                toggleSound();
                break;
            case OPEN_DIPLOMACY:
                if (engine != null) {
                    choicePanel.setValue(ChoicePanel.DIPLOMACY);
                }
                break;
            case OPEN_INTELLIGENCE:
                if (engine != null) {
                    choicePanel.setValue(ChoicePanel.INTELLIGENCE);
                }
                break;
            case OPEN_REPUBLIC:
                openRepublicPanel("hub", null);
                break;
            case OPEN_REPUBLIC_PANEL:
                openRepublicPanel(option.getOperand(), null);
                break;
            case SELECT_FIGURE:
                openRepublicPanel("figure", option.getOperand());
                break;
            case SELECT_NEGOTIATION:
                openRepublicPanel("negotiation", option.getOperand());
                break;
            case SELECT_RECOVERY:
                openRepublicPanel("recovery_region", option.getOperand());
                break;
            case RUN_REPUBLIC_ACTION:
                if (engine != null && option.getOperand() != null) {
                    String[] parts = option.getOperand().split("\\|", 2);
                    RepublicAction action = parseEnum(RepublicAction.class, parts[0], null);
                    if (action != null && parts.length == 2) {
                        engine.requestRepublicAction(action, parts[1]);
                    }
                }
                break;
            case RUN_INTEL_OPERATION:
                if (engine != null && option.getOperand() != null) {
                    engine.requestIntelOperation(option.getOperand());
                }
                break;
            case NEGOTIATE_FACTION:
                if (engine != null && option.getOperand() != null) {
                    openRepublicPanel("negotiation", option.getOperand());
                }
                break;
            case SIGN_AGREEMENT:
                if (engine != null && option.getOperand() != null) {
                    engine.requestAgreement(option.getOperand());
                }
                break;
            case OPEN_POSTURES:
                if (engine != null) {
                    choicePanel.setValue(ChoicePanel.POSTURES);
                }
                break;
            case CHOOSE_POSTURE:
                if (engine != null && option.getOperand() != null) {
                    engine.requestPosture(option.getOperand());
                }
                break;
            case LEAVE_CAMPAIGN:
                leaveToStartScreen();
                break;
            case ADOPT_DOCTRINE:
                adoptDoctrine(option.getOperand());
                break;
            case NONE:
            default:
                break;
        }
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> type, String name, E fallback) {
        if (name == null) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            LOG.warning("Unknown " + type.getSimpleName() + ": " + name);
            return fallback;
        }
    }

    /**
     * Stays on the doctrine panel afterwards, unlike issuing an order. Doctrines are bought in
     * runs — a prerequisite then the node above it — so bouncing back to the main panel after each
     * one would make the tree tedious to climb.
     */
    public void adoptDoctrine(String nodeId) {
        if (engine != null && nodeId != null) {
            engine.requestDoctrine(nodeId);
        }
    }

    /** Region cards call this directly: tap a card, get its order panel. */
    public void pickOrderRegion(String regionId) {
        if (engine == null || regionId == null) {
            return;
        }
        orderRegionId = regionId;
        // Tapping a card jumps to its orders, which is the flow that already existed.
        choicePanel.setValue(ChoicePanel.IN_GAME);
        segment.setValue(ChoiceSegment.ORDERS);
    }

    /** Leaves a sub-panel. The segment itself is unchanged — tabs are the navigation now. */
    public void backToMain() {
        choicePanel.setValue(ChoicePanel.IN_GAME);
    }

    public void openRepublicPanel(String panel, String target) {
        if (engine == null) return;
        republicPanel = panel == null ? "hub" : panel;
        republicTarget = target;
        // Reopening a subsection uses the same enum value; recompute explicitly as the route
        // changes independently of LiveData's outer panel state.
        choicePanel.setValue(ChoicePanel.REPUBLIC);
        recomputeChoices();
    }

    public void backFromRepublic() {
        if ("hub".equals(republicPanel)) backToMain();
        else openRepublicPanel("hub", null);
    }

    public void issueOrder(PolicyDecision decision) {
        if (engine != null && orderRegionId != null) {
            engine.requestOrder(new GameCommand(decision, orderRegionId));
        }
        backToMain();
    }

    public void nextDay() {
        if (engine != null) {
            engine.requestNextDay();
            openRepublicPanel("briefing", null);
        }
    }

    /** Answers the pending story dilemma (option 0 or 1). */
    public void chooseDilemmaOption(int optionIndex) {
        if (engine != null) {
            engine.resolveDilemma(optionIndex);
        }
    }

    /** Claims the pending level-up perk (option 0 or 1). */
    public void choosePerkOption(int optionIndex) {
        if (engine != null) {
            engine.resolvePerkChoice(optionIndex);
        }
    }

    /**
     * How many journal entries have already had their sound cue played.
     *
     * <p>Lives here because it describes progress through a stream the ViewModel owns, and because
     * an Activity field is lost on rotation — which made the whole journal look new and replayed
     * the campaign's loudest cue.</p>
     */
    public int getSoundedJournalSize() {
        synchronized (journalEntries) {
            return soundedJournalSize;
        }
    }

    public void setSoundedJournalSize(int size) {
        synchronized (journalEntries) {
            soundedJournalSize = size;
        }
    }

    public int getThemeMode() {
        Integer current = themeMode.getValue();
        return current == null ? AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM : current;
    }

    public void toggleSound() {
        Boolean current = soundEnabled.getValue();
        boolean next = current == null || !current;
        soundEnabled.setValue(next);
        // Committed immediately rather than on some later lifecycle callback: the process can be
        // killed at any point after this tap, and losing the change is the bug being fixed.
        prefs().edit().putBoolean(PREF_SOUND_ENABLED, next).apply();
    }

    public void applyTheme(int mode) {
        themeMode.setValue(mode);
        prefs().edit().putInt(PREF_THEME_MODE, mode).apply();
        AppCompatDelegate.setDefaultNightMode(mode);
    }

    /**
     * Switches the app's language, independent of the device setting.
     *
     * <p>An empty tag means "follow the system". {@code AppCompatDelegate} is the right home for
     * this rather than a hand-rolled {@code Configuration} override: it persists the choice, feeds
     * the Android 13+ system per-app language screen, and recreates the Activity so every string
     * already on screen is re-read.</p>
     *
     * <p>The recreation is also why nothing else needs to know: the ViewModel survives it, the
     * campaign is untouched, and the journal re-renders from the same language-neutral entries in
     * the newly chosen language.</p>
     */
    public void applyLanguage(String languageTag) {
        LocaleListCompat locales = languageTag == null || languageTag.isEmpty()
                ? LocaleListCompat.getEmptyLocaleList()
                : LocaleListCompat.forLanguageTags(languageTag);
        AppCompatDelegate.setApplicationLocales(locales);
    }

    /** The language tag in force, or an empty string when following the system. */
    public String getActiveLanguageTag() {
        LocaleListCompat locales = AppCompatDelegate.getApplicationLocales();
        return locales.isEmpty() ? "" : locales.get(0).getLanguage();
    }

    private SharedPreferences prefs() {
        return getApplication().getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE);
    }

    private static int parseInt(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    /**
     * Leaves the campaign and returns to the start screen.
     *
     * <p>There was no way out of a running campaign at all: the only exit was killing the app from
     * the OS. The engine is shut down and the save is left alone, so "Continue campaign" picks the
     * campaign back up exactly where it was — abandoning the screen is not abandoning the run.</p>
     */
    public void leaveToStartScreen() {
        if (engine != null) {
            engine.shutdown();
            engine = null;
        }
        orderRegionId = null;
        pendingArchetype = null;
        pendingDifficulty = null;
        engineFaulted.setValue(false);
        segment.setValue(ChoiceSegment.STATE);
        resetJournal();
        gameState.setValue(null);
        // The save exists, so the start panel will offer to continue.
        ioExecutor.execute(() -> saveAvailable.postValue(saveFile().exists()));
        choicePanel.setValue(ChoicePanel.SETUP_HOME);
    }

    /** Appends a textual situation report for every region to the journal. */
    public void appendRegionReport() {
        GameState state = gameState.getValue();
        if (state == null) {
            return;
        }
        List<LogEntry> report = new ArrayList<>();
        for (Region region : state.getRegions()) {
            report.add(new LogEntry(LogEntry.Kind.REPORT_REGION, state.getDay(),
                    region.getNameKey(),
                    String.valueOf(region.getStabilityPercent()),
                    String.valueOf(region.getInsurgentPresencePercent()),
                    String.valueOf(region.getInfrastructurePercent()),
                    String.valueOf(region.getPopulationSupportPercent())));
            if (region.hasGarrison()) {
                report.add(new LogEntry(LogEntry.Kind.REPORT_GARRISON, state.getDay(),
                        region.getNameKey(),
                        String.valueOf(region.getGarrison().getUnitCount())));
            }
        }
        appendToJournal(report);
    }

    // ------------------------------------------------------------------
    // Engine callback (simulation thread)
    // ------------------------------------------------------------------

    private void onEngineUpdate(GameState state) {
        gameState.postValue(state);
        if (!state.getEvents().isEmpty()) {
            appendToJournal(state.getEvents());
        }
        if (state.getStatus().isGameOver()) {
            ioExecutor.execute(this::deleteSaves);
            saveAvailable.postValue(false);
            choicePanel.postValue(ChoicePanel.GAME_OVER);
        }
    }

    /** Thread-safe append: called from the simulation thread and the main thread. */
    private void appendToJournal(List<LogEntry> newEntries) {
        List<LogEntry> snapshot;
        synchronized (journalEntries) {
            journalEntries.addAll(newEntries);
            int overflow = journalEntries.size() - JOURNAL_PERSIST_LIMIT;
            if (overflow > 0) {
                journalEntries.subList(0, overflow).clear();
                soundedJournalSize = Math.max(0, soundedJournalSize - overflow);
            }
            snapshot = new ArrayList<>(journalEntries);
        }
        journal.postValue(snapshot);
        persistJournal(snapshot);
    }

    private void resetJournal() {
        synchronized (journalEntries) {
            journalEntries.clear();
            soundedJournalSize = 0;
        }
        journal.postValue(Collections.emptyList());
    }

    // ------------------------------------------------------------------
    // Persistence (io thread)
    // ------------------------------------------------------------------

    private File saveFile() {
        return new File(getApplication().getFilesDir(), SAVE_FILE);
    }

    private File completedFile() {
        return new File(getApplication().getFilesDir(), COMPLETED_FILE);
    }

    public LiveData<GameState> getCompletedChronicle() { return completedChronicle; }

    public void clearCompletedChronicle() { completedChronicle.setValue(null); }

    /** A detached read-only engine publishes the archive without replacing a running campaign. */
    private void loadLastChronicle() {
        ioExecutor.execute(() -> {
            try {
                String saved = new String(Files.readAllBytes(completedFile().toPath()),
                        StandardCharsets.UTF_8);
                GameEngine archived = GameEngine.fromSave(saved);
                archived.setListener(state -> {
                    completedChronicle.postValue(state);
                    archived.shutdown();
                });
                archived.startRestored();
            } catch (IOException | RuntimeException e) {
                LOG.log(Level.WARNING, "Could not read last campaign chronicle", e);
                chronicleAvailable.postValue(false);
            }
        });
    }

    private File journalFile() {
        return new File(getApplication().getFilesDir(), JOURNAL_FILE);
    }

    /**
     * Save-sink callback; arrives on the simulation thread after every snapshot.
     *
     * <p>Snapshots are published per <em>order</em>, not per day. Only the newest detached state
     * matters: it is parked here and a single low-priority flush encodes and writes whatever is
     * latest by the time it runs. A burst therefore avoids repeated serialization and file writes,
     * while the simulation thread remains free to publish the result to the UI.</p>
     */
    private void persistWorld(GameEngine.SaveData saveData) {
        if (pendingSave.getAndSet(saveData) != null) {
            return; // A flush is already queued and will pick this up.
        }
        ioExecutor.execute(() -> {
            GameEngine.SaveData data = pendingSave.getAndSet(null);
            if (data == null) {
                return;
            }
            String encodedCampaign;
            try {
                encodedCampaign = data.encode();
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "Could not encode campaign autosave", e);
                return;
            }
            boolean completed = data.getStatus().isGameOver();
            if (writeAtomically(completed ? completedFile() : saveFile(), encodedCampaign)) {
                if (completed) {
                    chronicleAvailable.postValue(true);
                    // An older running snapshot may have completed its I/O after the terminal
                    // listener cleared this flag. The archive commit is the final write.
                    saveAvailable.postValue(false);
                }
                else saveAvailable.postValue(true);
            }
        });
    }

    /**
     * Writes through a temporary file and renames it into place.
     *
     * <p>Writing directly means a process death mid-write leaves a truncated campaign — the
     * exact failure the restore path has to quarantine. A rename is atomic, so the save on disk
     * is always either the previous complete one or the new complete one.</p>
     */
    private boolean writeAtomically(File target, String contents) {
        File temp = new File(target.getParentFile(), target.getName() + ".tmp");
        try {
            Files.write(temp.toPath(), contents.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Could not stage " + target.getName(), e);
            return false;
        }
        try {
            Files.move(temp.toPath(), target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException | UnsupportedOperationException e) {
            // ATOMIC_MOVE is not guaranteed on every filesystem; a plain replace still beats
            // writing the target in place, because the staged file is already complete.
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                return true;
            } catch (IOException fallback) {
                LOG.log(Level.WARNING, "Could not commit " + target.getName(), fallback);
                return false;
            }
        }
    }

    /**
     * Journal lines are {@code KIND|day|arg1<US>arg2}, where {@code <US>} is the ASCII unit
     * separator.
     *
     * <p>Args used to be joined with a comma, which was safe only while every arg was a region
     * key or a number. Generated prose is neither: one comma in a sentence split it into two
     * args, and the entry came back from disk with the wrong shape for its template. A control
     * character cannot occur in prose or in a key, so it needs no escaping.</p>
     */
    private void persistJournal(List<LogEntry> entries) {
        List<LogEntry> tail = entries.size() > JOURNAL_PERSIST_LIMIT
                ? new ArrayList<>(entries.subList(entries.size() - JOURNAL_PERSIST_LIMIT, entries.size()))
                : new ArrayList<>(entries);
        ioExecutor.execute(() -> {
            StringBuilder out = new StringBuilder(tail.size() * 32);
            for (LogEntry entry : tail) {
                out.append(entry.getKind().name()).append('|').append(entry.getDay()).append('|')
                        .append(String.join(ARG_SEPARATOR, entry.getArgs())).append('\n');
            }
            writeAtomically(journalFile(), out.toString());
        });
    }

    private List<LogEntry> readJournalFile() throws IOException {
        List<LogEntry> entries = new ArrayList<>();
        if (!journalFile().exists()) {
            return entries;
        }
        for (String line : new String(Files.readAllBytes(journalFile().toPath()),
                StandardCharsets.UTF_8).split("\n")) {
            String[] parts = line.split("\\|", 3);
            if (parts.length < 3) {
                continue;
            }
            try {
                // Journals written before the separator changed used a comma; fall back to it so
                // an in-progress campaign keeps its history instead of opening on a blank page.
                String separator = parts[2].contains(ARG_SEPARATOR) ? ARG_SEPARATOR : ",";
                String[] args = parts[2].isEmpty()
                        ? new String[0] : parts[2].split(separator, -1);
                entries.add(new LogEntry(LogEntry.Kind.valueOf(parts[0]),
                        Long.parseLong(parts[1]), args));
            } catch (RuntimeException e) {
                LOG.log(Level.FINE, "Skipping malformed journal line", e);
            }
        }
        return entries;
    }

    /**
     * Moves an unreadable campaign aside instead of destroying it: {@code campaign.save} becomes
     * {@code campaign.save.corrupt}. Only one generation is kept — the point is to make the
     * failure diagnosable, not to accumulate rubble in the user's data directory.
     */
    private void quarantineSaves() {
        quarantine(saveFile());
        quarantine(journalFile());
    }

    private void quarantine(File file) {
        if (!file.exists()) {
            return;
        }
        File quarantined = new File(file.getParentFile(), file.getName() + ".corrupt");
        if (quarantined.exists() && !quarantined.delete()) {
            LOG.warning("Could not clear previous quarantine for " + file.getName());
        }
        if (!file.renameTo(quarantined)) {
            LOG.warning("Could not quarantine " + file.getName());
        }
    }

    private void deleteSaves() {
        if (saveFile().exists() && !saveFile().delete()) {
            LOG.warning("Could not delete campaign save");
        }
        if (journalFile().exists() && !journalFile().delete()) {
            LOG.warning("Could not delete journal save");
        }
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        if (engine != null) {
            engine.shutdown();
        }
        ioExecutor.shutdown();
    }
}
