package com.ccs.crisisdoctrine.viewmodel;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.ccs.crisisdoctrine.engine.GameEngine;
import com.ccs.crisisdoctrine.engine.WorldFactory;
import com.ccs.crisisdoctrine.model.AdvisorArchetype;
import com.ccs.crisisdoctrine.model.Difficulty;
import com.ccs.crisisdoctrine.model.GameCommand;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.model.PolicyDecision;
import com.ccs.crisisdoctrine.model.Region;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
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
        SETUP_HOME, SETUP_ARCHETYPE, SETUP_DIFFICULTY, MAIN, PICK_ORDER, GAME_OVER
    }

    private static final Logger LOG = Logger.getLogger(GameViewModel.class.getName());
    private static final String SAVE_FILE = "campaign.save";
    private static final String JOURNAL_FILE = "journal.save";
    private static final int JOURNAL_PERSIST_LIMIT = 300;

    private GameEngine engine;

    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "crisis-io");
        thread.setDaemon(true);
        return thread;
    });

    private final MutableLiveData<GameState> gameState = new MutableLiveData<>();
    private final MutableLiveData<List<LogEntry>> journal = new MutableLiveData<>();
    private final MutableLiveData<ChoicePanel> choicePanel =
            new MutableLiveData<>(ChoicePanel.SETUP_HOME);
    private final MutableLiveData<Boolean> soundEnabled = new MutableLiveData<>(true);
    private final MutableLiveData<Boolean> saveAvailable = new MutableLiveData<>();
    private final MutableLiveData<Boolean> engineFaulted = new MutableLiveData<>(false);

    private final List<LogEntry> journalEntries = new ArrayList<>();

    private String orderRegionId;
    private AdvisorArchetype pendingArchetype;

    public GameViewModel(@NonNull Application application) {
        super(application);
        saveAvailable.setValue(saveFile().exists());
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

    public LiveData<Boolean> getSoundEnabled() {
        return soundEnabled;
    }

    public LiveData<Boolean> getSaveAvailable() {
        return saveAvailable;
    }

    /** True once a simulation step has died; the campaign cannot be continued from here. */
    public LiveData<Boolean> getEngineFaulted() {
        return engineFaulted;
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
        pendingArchetype = null;
        engineFaulted.setValue(false);
        choicePanel.setValue(ChoicePanel.SETUP_ARCHETYPE);
    }

    public void chooseArchetype(AdvisorArchetype archetype) {
        pendingArchetype = archetype;
        choicePanel.setValue(ChoicePanel.SETUP_DIFFICULTY);
    }

    public void chooseDifficulty(Difficulty difficulty) {
        AdvisorArchetype archetype =
                pendingArchetype == null ? AdvisorArchetype.TECHNOCRAT : pendingArchetype;
        launchNewCampaign(archetype, difficulty);
    }

    public void backToSetupHome() {
        pendingArchetype = null;
        choicePanel.setValue(ChoicePanel.SETUP_HOME);
    }

    private void launchNewCampaign(AdvisorArchetype archetype, Difficulty difficulty) {
        resetJournal();
        engine = new GameEngine(WorldFactory.createInitialWorld(),
                System.nanoTime(), archetype, difficulty);
        wireEngine();
        engine.start();
        choicePanel.setValue(ChoicePanel.MAIN);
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
                }
                journal.postValue(new ArrayList<>(restoredJournal));

                engine = restoredEngine;
                wireEngine();
                engine.startRestored();
                choicePanel.postValue(ChoicePanel.MAIN);
            } catch (IOException | RuntimeException e) {
                LOG.log(Level.WARNING, "Failed to restore campaign; starting setup", e);
                deleteSaves();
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

    /** Region cards call this directly: tap a card, get its order panel. */
    public void pickOrderRegion(String regionId) {
        if (engine == null) {
            return;
        }
        orderRegionId = regionId;
        choicePanel.setValue(ChoicePanel.PICK_ORDER);
    }

    public void backToMain() {
        orderRegionId = null;
        choicePanel.setValue(ChoicePanel.MAIN);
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

    public void toggleSound() {
        Boolean current = soundEnabled.getValue();
        soundEnabled.setValue(current == null || !current);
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
            snapshot = new ArrayList<>(journalEntries);
        }
        journal.postValue(snapshot);
        persistJournal(snapshot);
    }

    private void resetJournal() {
        synchronized (journalEntries) {
            journalEntries.clear();
        }
        journal.postValue(Collections.emptyList());
    }

    // ------------------------------------------------------------------
    // Persistence (io thread)
    // ------------------------------------------------------------------

    private File saveFile() {
        return new File(getApplication().getFilesDir(), SAVE_FILE);
    }

    private File journalFile() {
        return new File(getApplication().getFilesDir(), JOURNAL_FILE);
    }

    /** Save-sink callback; arrives on the simulation thread after every snapshot. */
    private void persistWorld(String encodedCampaign) {
        ioExecutor.execute(() -> {
            try {
                Files.write(saveFile().toPath(),
                        encodedCampaign.getBytes(StandardCharsets.UTF_8));
                saveAvailable.postValue(true);
            } catch (IOException e) {
                LOG.log(Level.WARNING, "Autosave failed", e);
            }
        });
    }

    /** Journal lines are `KIND|day|arg1,arg2` — args are controlled tokens, no escaping. */
    private void persistJournal(List<LogEntry> entries) {
        List<LogEntry> tail = entries.size() > JOURNAL_PERSIST_LIMIT
                ? new ArrayList<>(entries.subList(entries.size() - JOURNAL_PERSIST_LIMIT, entries.size()))
                : new ArrayList<>(entries);
        ioExecutor.execute(() -> {
            StringBuilder out = new StringBuilder(tail.size() * 32);
            for (LogEntry entry : tail) {
                out.append(entry.getKind().name()).append('|').append(entry.getDay()).append('|')
                        .append(String.join(",", entry.getArgs())).append('\n');
            }
            try {
                Files.write(journalFile().toPath(),
                        out.toString().getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) {
                LOG.log(Level.WARNING, "Journal save failed", e);
            }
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
                String[] args = parts[2].isEmpty() ? new String[0] : parts[2].split(",");
                entries.add(new LogEntry(LogEntry.Kind.valueOf(parts[0]),
                        Long.parseLong(parts[1]), args));
            } catch (RuntimeException e) {
                LOG.log(Level.FINE, "Skipping malformed journal line", e);
            }
        }
        return entries;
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
