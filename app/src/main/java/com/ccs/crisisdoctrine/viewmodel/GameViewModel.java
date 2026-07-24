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
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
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
        SETUP_HOME, SETUP_ARCHETYPE, SETUP_DIFFICULTY, MAIN, PICK_ORDER, GAME_OVER
    }

    private static final Logger LOG = Logger.getLogger(GameViewModel.class.getName());
    private static final String SAVE_FILE = "campaign.save";
    private static final String JOURNAL_FILE = "journal.save";
    private static final int JOURNAL_PERSIST_LIMIT = 300;

    /** ASCII unit separator: cannot appear in prose or in a resource key, so needs no escaping. */
    private static final String ARG_SEPARATOR = "\u001F";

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

    /** Newest encoded campaign awaiting a write; see {@link #persistWorld}. */
    private final AtomicReference<String> pendingSave = new AtomicReference<>();

    private String orderRegionId;
    private AdvisorArchetype pendingArchetype;

    public GameViewModel(@NonNull Application application) {
        super(application);
        // Seeded off the main thread: the setup panel renders correctly with no save, and the
        // "Continue campaign" button appears as soon as the check comes back.
        saveAvailable.setValue(false);
        ioExecutor.execute(() -> saveAvailable.postValue(saveFile().exists()));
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

    /**
     * Save-sink callback; arrives on the simulation thread after every snapshot.
     *
     * <p>Snapshots are published per <em>order</em>, not per day, so a player spending three
     * action points triggers three full campaign encodes and three whole-file writes. Only the
     * newest matters: it is parked here and a single flush is queued, which writes whatever is
     * latest by the time it runs. A burst therefore costs one write, and no state is dropped
     * because the flush always takes the most recent value.</p>
     */
    private void persistWorld(String encodedCampaign) {
        if (pendingSave.getAndSet(encodedCampaign) != null) {
            return; // A flush is already queued and will pick this up.
        }
        ioExecutor.execute(() -> {
            String data = pendingSave.getAndSet(null);
            if (data == null) {
                return;
            }
            if (writeAtomically(saveFile(), data)) {
                saveAvailable.postValue(true);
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
