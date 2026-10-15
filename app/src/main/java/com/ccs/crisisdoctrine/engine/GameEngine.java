package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.CheatState;
import com.ccs.crisisdoctrine.model.Agreement;
import com.ccs.crisisdoctrine.model.DiplomacyState;
import com.ccs.crisisdoctrine.model.AdvisorArchetype;
import com.ccs.crisisdoctrine.model.Army;
import com.ccs.crisisdoctrine.model.BudgetPosture;
import com.ccs.crisisdoctrine.model.CampaignMode;
import com.ccs.crisisdoctrine.model.CampaignScenario;
import com.ccs.crisisdoctrine.model.RepublicAction;
import com.ccs.crisisdoctrine.model.RepublicState;
import com.ccs.crisisdoctrine.model.Difficulty;
import com.ccs.crisisdoctrine.model.Faction;
import com.ccs.crisisdoctrine.model.ForeignPower;
import com.ccs.crisisdoctrine.model.DilemmaTemplate;
import com.ccs.crisisdoctrine.model.DoctrineNode;
import com.ccs.crisisdoctrine.model.DoctrineState;
import com.ccs.crisisdoctrine.model.GameCommand;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.GameStatus;
import com.ccs.crisisdoctrine.model.InsurgentCell;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.model.LeaderTrait;
import com.ccs.crisisdoctrine.model.ModifierBag;
import com.ccs.crisisdoctrine.model.ModifierKey;
import com.ccs.crisisdoctrine.model.NarrativeRecipe;
import com.ccs.crisisdoctrine.model.PendingDilemma;
import com.ccs.crisisdoctrine.model.PendingPerkOffer;
import com.ccs.crisisdoctrine.model.Perk;
import com.ccs.crisisdoctrine.model.Pressure;
import com.ccs.crisisdoctrine.model.PolicyDecision;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.Tone;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The turn-based simulation core of the text RPG.
 *
 * <p>One turn = one in-game day. Between days the player spends the advisor's action
 * points on orders, which resolve immediately ({@link #requestOrder}); then
 * {@link #requestNextDay()} advances the world: economy, a possible random event,
 * insurgency dynamics, stability, advisor drift, and win/loss evaluation. Every step
 * emits {@link LogEntry} narrative events, published inside the {@link GameState}
 * snapshot that follows it.</p>
 *
 * <h2>Thread-safety model (single-writer principle)</h2>
 * <ul>
 *   <li>All mutable world state is touched <b>only</b> by the single-threaded
 *       {@link #simulationExecutor}. Public {@code request*} methods post work to it
 *       and return immediately, so heavy turns can never freeze the UI thread; the
 *       executor's queue serializes the orders.</li>
 *   <li>Inbound data crosses the boundary as immutable {@link GameCommand}s captured
 *       by the posted closures.</li>
 *   <li>Outbound, the engine publishes immutable deep-copy {@link GameState}
 *       snapshots via {@link Listener#onGameStateUpdated}, always on the simulation
 *       thread; the ViewModel bridges to the main thread with
 *       {@code LiveData.postValue()}.</li>
 * </ul>
 *
 * <p>Zero Android imports — the whole campaign can be played headlessly from JUnit
 * (pass a fixed seed for deterministic random events).</p>
 */
public final class GameEngine {

    /** Receives one immutable snapshot per step, on the simulation thread. */
    public interface Listener {
        void onGameStateUpdated(GameState state);

        /**
         * A simulation step died and the engine has stopped accepting work. Default no-op so
         * this stays a functional interface and existing method-reference listeners still bind.
         */
        default void onSimulationFaulted() {
        }
    }

    /**
     * Detached autosave input captured on the simulation thread and encoded by the I/O thread.
     * The mutable engine is never touched after capture, so moving String construction off the
     * simulation/UI hand-off does not weaken the single-writer model.
     */
    public static final class SaveData {
        private final CampaignCodec.CampaignSave save;
        private final List<Region> regions;
        private final List<Faction> factions;

        private SaveData(CampaignCodec.CampaignSave save, List<Region> regions,
                         List<Faction> factions) {
            this.save = save;
            this.regions = new ArrayList<>(regions);
            this.factions = new ArrayList<>(factions);
        }

        public String encode() {
            return CampaignCodec.encode(save, regions, factions);
        }

        public GameStatus getStatus() { return save.status; }
    }

    /** One scheduled consequence of an earlier choice; fires when its day arrives. */
    public static final class DelayedEvent {
        private final long dueDay;
        private final LogEntry.Kind kind;
        private final String regionId;

        public DelayedEvent(long dueDay, LogEntry.Kind kind, String regionId) {
            this.dueDay = dueDay;
            this.kind = kind;
            this.regionId = regionId;
        }

        public long getDueDay() {
            return dueDay;
        }

        public LogEntry.Kind getKind() {
            return kind;
        }

        public String getRegionId() {
            return regionId;
        }
    }

    private static final Logger LOG = Logger.getLogger(GameEngine.class.getName());

    private static final int STARTING_RESERVE_ARMIES = 2;
    private static final double STARTING_ADVISOR_STAT = 50.0;

    // --- Delayed consequences of dilemma choices ---
    private static final double TRUCE_BREAK_CHANCE = 0.35;
    private static final double KIDNAP_REPEAT_CHANCE = 0.5;
    private static final double REFUGEE_BACKLASH_CHANCE = 0.6;

    private static final double SWEEP_FIGHTER_KILL_RATIO = 0.4;
    private static final double INFRASTRUCTURE_BUDGET_BONUS = 15.0;
    private static final double ARMY_XP_GAIN_PER_COMBAT_TICK = 0.01;
    private static final double INSURGENT_FUNDING_DECAY = 1.5;
    private static final double INSURGENT_FUNDING_PER_PRESENCE = 0.3;

    // --- Narration thresholds ---
    private static final double INSURGENCY_RISE_THRESHOLD = 60.0;
    private static final double INSURGENCY_FALL_THRESHOLD = 30.0;
    private static final double STABILITY_COLLAPSE_THRESHOLD = 25.0;
    private static final double STABILITY_RECOVERED_THRESHOLD = 70.0;

    // --- Advisor dynamics ---
    private static final double AUTHORITY_PER_STABILIZED_REGION = 3.0;
    private static final double AUTHORITY_PER_COLLAPSED_REGION = -4.0;
    private static final double RESOLVE_PER_STABILIZED_REGION = 3.0;
    private static final double RESOLVE_PER_COLLAPSED_REGION = -3.0;
    private static final double TRUST_DRIFT_RATE = 0.1;

    // --- Dilemmas ---
    private static final double DAILY_DILEMMA_CHANCE = 0.3;
    private static final long DILEMMA_COOLDOWN_DAYS = 3;
    private static final double TRUCE_MIN_PRESENCE = 40.0;
    private static final double TRUCE_PRESENCE_CUT = -20.0;
    private static final double TRUCE_FIGHTER_KEEP_RATIO = 0.7;
    private static final int HOSTAGE_FIGHTERS_KILLED = 20;
    private static final double FOREIGN_AID_MONEY = 250.0;
    private static final double FOREIGN_AID_CORRUPTION = 8.0;
    private static final double REFUGEE_SUPPORT_BONUS = 8.0;
    private static final double REFUGEE_SUPPORT_PENALTY = -6.0;

    // --- Advisor progression (XP awards) ---
    private static final int XP_PER_DAY = 3;
    private static final int XP_PER_ORDER = 2;
    private static final int XP_PER_DILEMMA = 15;
    private static final int XP_REGION_STABILIZED = 40;
    private static final int XP_INSURGENCY_BROKEN = 25;
    private static final int XP_PER_DOCTRINE = 20;

    /** Modifier source id for experience earned past the perk pool. */
    private static final String VETERAN_SOURCE = "veteran";
    private static final double VETERAN_BONUS_PER_MERIT = 0.02;

    // --- Political capital: what doctrines are bought with ---
    /**
     * Deliberately not action points. There are only 1-3 of those a day and they belong to
     * regional orders; making a doctrine compete with a sweep would mean the strategic layer ate
     * the tactical one. Capital accrues on its own, so doctrine is a decision about time.
     */
    private static final double POLITICAL_CAPITAL_PER_DAY = 2.0;
    private static final double POLITICAL_CAPITAL_PER_AUTHORITY = 1.0 / 50.0;

    /**
     * Starting capital, so the first doctrine is a few days away rather than eleven.
     *
     * <p>Capital began at zero and accrues around 3/day, so a tier-1 node at 30 was unreachable
     * until day ~11. That meant a player opening the doctrine screen early found every single entry
     * locked — which reads as a broken feature, not as a cost to save toward.</p>
     */
    private static final double STARTING_POLITICAL_CAPITAL = 18.0;

    // --- Debt ---
    private static final double DEBT_INTEREST_RATE = 0.012;
    /** Borrowing under duress costs more than borrowing by choice. */
    private static final double DEBT_PENALTY_RATE = 0.15;
    private static final double DEBT_REPAY_SHARE = 0.25;
    private static final double DEFAULT_THRESHOLD = 2500.0;
    private static final double DEFAULT_AUTHORITY_HIT = -15.0;
    private static final String DEFAULT_SOURCE = "default";


    // --- Campaign timeline ---
    private static final long OFFENSIVE_DAY = 10;
    private static final double OFFENSIVE_PRESENCE_SPIKE = 15.0;
    private static final int OFFENSIVE_FIGHTER_REINFORCEMENTS = 30;
    private static final long ELECTIONS_DAY = 25;
    private static final int ELECTIONS_STABILITY_BAR = 55;
    /**
     * How often a chapter turns over. Fixed length, rising pressure: a variable length would make
     * the rhythm unlearnable, and the rhythm is what lets a player prepare.
     */
    private static final long CHAPTER_LENGTH_DAYS = 15;
    private static final String CHAPTER_PRESSURE_SOURCE = "chapter-pressure";
    private static final double CHAPTER_PRESSURE_PER_CHAPTER = 0.06;
    private static final double CHAPTER_PRESSURE_CAP = 1.0;

    // --- Crisis states: recoverable, not terminal ---
    private static final String EMERGENCY_SOURCE = "emergency";

    /** The debug switches. One source, so turning them off is one removeSource. */
    private static final String CHEAT_SOURCE = "cheat";

    /**
     * What "infinite" money actually is.
     *
     * <p>Large enough that nothing in the game can price itself above it, small enough to stay far
     * from any overflow and to still render as a number. Topping the treasury up to a floor is
     * simpler and safer than teaching every {@code treasury -=} site about a cheat flag, and it
     * makes debt unreachable for free: the economy phase only borrows when the balance goes
     * negative.</p>
     */
    private static final double CHEAT_TREASURY_FLOOR = 1_000_000.0;

    /** Doctrines and diplomacy spend political capital, not money, so it needs its own floor. */
    private static final double CHEAT_CAPITAL_FLOOR = 5_000.0;

    /** Enough action points that the per-day limit stops being the thing shaping a turn. */
    private static final double CHEAT_EXTRA_ACTIONS = 8.0;
    /**
     * Entry and exit thresholds differ on purpose. With one line, a metric drifting across it would
     * declare and lift the emergency on alternating days and fill the journal with noise.
     */
    private static final double EMERGENCY_ENTER_STABILITY = 15.0;
    private static final double EMERGENCY_EXIT_STABILITY = 25.0;
    private static final int LEGACY_PER_SECURED_CHAPTER = 100;
    private static final double SECURED_CAPITAL_REWARD = 40.0;
    private static final double ATTRITION_FUNDING_PER_DAY = 2.0;

    // --- Random events ---
    private static final double DAILY_EVENT_CHANCE = 0.4;
    private static final double SCANDAL_CORRUPTION = 6.0;
    private static final double SCANDAL_AUTHORITY = -2.0;
    private static final double AID_SUPPORT = 6.0;
    private static final double AMBUSH_RESOLVE = -2.0;
    private static final double EVENT_FUNDING_BOOST = 30.0;
    private static final int DEFECTION_FIGHTERS = 15;
    private static final double DEFECTION_RESOLVE = 2.0;

    // --- Win / loss ---
    private static final double VICTORY_MAX_INSURGENCY = 5.0;
    private static final double VICTORY_MIN_AVG_STABILITY = 60.0;
    private static final long VICTORY_MIN_DAY = 5;
    /**
     * How much of yesterday's trend carries into today's estimate.
     *
     * <p>A raw day-over-day delta is useless as a projection here: a single order swings stability
     * by ten and would read as "collapse in two days" or "saved forever" depending on which day the
     * player looked. Smoothing makes the number describe the campaign rather than the last tap.</p>
     */
    private static final double TREND_SMOOTHING = 0.7;

    private static final int DEFEAT_OVERRUN_REGIONS = 3;
    private static final double DEFEAT_OVERRUN_PRESENCE = 90.0;

    private final ExecutorService simulationExecutor =
            Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "crisis-simulation");
                thread.setDaemon(true);
                return thread;
            });

    /** World state below: simulation thread only. LinkedHashMap keeps a stable region order. */
    private final Map<String, Region> regions = new LinkedHashMap<>();
    private final Advisor advisor;
    private final AdvisorArchetype archetype;
    private final Difficulty difficulty;
    private final CampaignMode campaignMode;
    private RepublicState republic = new RepublicState();
    private RepublicDirector republicDirector = new RepublicDirector(republic);
    private RepublicState.ChronicleEntry lastPublishedChronicle;

    /** The director shares the engine's single writer and never holds an Android dependency. */
    private final RepublicDirector.World republicWorld = new RepublicDirector.World() {
        @Override public List<Region> regions() {
            return new ArrayList<>(GameEngine.this.regions.values());
        }
        @Override public List<Faction> factions() {
            return new ArrayList<>(GameEngine.this.factions.values());
        }
        @Override public Advisor advisor() { return GameEngine.this.advisor; }
        @Override public long day() { return GameEngine.this.day; }
        @Override public double treasury() { return GameEngine.this.treasury; }
        @Override public double debt() { return GameEngine.this.debt; }
        @Override public boolean spend(double amount) {
            if (!Double.isFinite(amount) || amount < 0 || GameEngine.this.treasury < amount) {
                return false;
            }
            GameEngine.this.treasury -= amount;
            return true;
        }
        @Override public void addTreasury(double amount) {
            GameEngine.this.treasury = Math.max(0, GameEngine.this.treasury + amount);
        }
        @Override public void addDebt(double amount) {
            GameEngine.this.debt = Math.max(0, GameEngine.this.debt + amount);
        }
        @Override public DiplomacyState diplomacy() { return GameEngine.this.diplomacy; }
    };
    private final Rng random;
    private final List<DelayedEvent> delayedEvents = new ArrayList<>();

    /**
     * Everything currently modifying the simulation. Rebuilt from its sources rather than mutated
     * incrementally wherever a source set changes, so it cannot drift out of step with them.
     */
    private final ModifierBag modifiers = new ModifierBag();

    /** Named insurgencies. Insertion-ordered so a day's narration is reproducible. */
    private final Map<String, Faction> factions = new LinkedHashMap<>();

    /** Standing with the four foreign powers, plus any agreements in force. */
    private final DiplomacyState diplomacy = new DiplomacyState();

    /** Doctrines taken and given up. Contributes to {@link #modifiers}. */
    private final DoctrineState doctrines = new DoctrineState();

    private double politicalCapital;

    private long day = 0L;
    private double treasury;
    private int armiesInReserve = STARTING_RESERVE_ARMIES;
    private int nextArmyOrdinal = 1;
    private int actionPointsLeft;
    private GameStatus status = GameStatus.RUNNING;
    private PendingDilemma pendingDilemma;
    private long lastDilemmaDay = -DILEMMA_COOLDOWN_DAYS;
    private PendingPerkOffer pendingPerkOffer;
    private boolean attritionActive;

    /** Chapters completed. Drives which beat fires and how hard the world pushes back. */
    private int chapter;

    /** Accumulated unpayable expenses. Compounds, and past a threshold triggers a default. */
    private double debt;
    private boolean inDefault;

    /**
     * Active debug switches. Never null; {@link CheatState#OFF} is the real game.
     *
     * <p>Simulation-thread state like everything else here, published inside the snapshot so the
     * settings screen renders what the engine actually has rather than what the UI last sent.</p>
     */
    private CheatState cheats = CheatState.OFF;

    /**
     * Latched the first time any cheat is switched on, and never cleared.
     *
     * <p>Persisted with the campaign. Turning the switches back off should not let a run present
     * itself as clean afterwards — the point is that the ending can say so, not that the player is
     * punished.</p>
     */
    private boolean cheatsUsed;

    private BudgetPosture posture = BudgetPosture.BALANCED;
    private long postureChangedDay = Long.MIN_VALUE;

    private boolean emergencyActive;
    private boolean partitionWarned;

    /** Smoothed per-day change in each axis, and the previous reading it was measured against. */
    private double authorityTrend;
    private double stabilityTrend;
    private double debtTrend;
    private double partitionTrend;
    private double lastAuthority = Double.NaN;
    private double lastAvgStability = Double.NaN;
    private double lastDebt = Double.NaN;
    private double lastOverrun = Double.NaN;

    /** What the campaign is currently losing to, republished every day. */
    private Pressure pressure = Pressure.NONE;

    /**
     * Which axes have already had their far and near warnings.
     *
     * <p>Latched per axis and per step, so an axis hovering either side of a threshold cannot
     * narrate the same warning every day — the failure the emergency's hysteresis exists to
     * prevent, in a different place.</p>
     */
    private final java.util.Set<Pressure.Axis> farWarned =
            java.util.EnumSet.noneOf(Pressure.Axis.class);
    private final java.util.Set<Pressure.Axis> nearWarned =
            java.util.EnumSet.noneOf(Pressure.Axis.class);
    private boolean securedThisChapter;

    /** Accumulated score across an endless campaign; the thing to be proud of at day 300. */
    private int legacyScore;
    private boolean deployQuoteTold;
    private boolean treasuryQuoteTold;

    private volatile Listener listener;

    /** Set once a simulation step dies; every later request is refused rather than run blind. */
    private final AtomicBoolean faulted = new AtomicBoolean(false);

    /** Autosave hook: receives detached data after every snapshot, on the simulation thread. */
    private volatile Consumer<SaveData> saveSink;

    public GameEngine(List<Region> initialRegions) {
        this(initialRegions, System.nanoTime());
    }

    /** Seeded constructor for deterministic tests; balanced stats, normal difficulty. */
    public GameEngine(List<Region> initialRegions, long randomSeed) {
        this(initialRegions, randomSeed,
                new Advisor(STARTING_ADVISOR_STAT, STARTING_ADVISOR_STAT, STARTING_ADVISOR_STAT),
                null, Difficulty.ADVISOR, Difficulty.ADVISOR.getStartingTreasury());
    }

    /**
     * New-campaign constructor: archetype stats, difficulty treasury and pressure.
     *
     * <p>Nothing here scales with the size of the map. A wide republic is handled where its
     * difficulty actually comes from — starting corruption and the number of opening insurgencies
     * in {@link WorldGenerator} — rather than by handing the advisor a bigger opening purse, which
     * would make a twelve-region campaign the easy one.</p>
     */
    public GameEngine(List<Region> initialRegions, long randomSeed,
                      AdvisorArchetype archetype, Difficulty difficulty) {
        this(initialRegions, randomSeed, archetype, difficulty, CampaignMode.STANDARD);
    }

    public GameEngine(List<Region> initialRegions, long randomSeed,
                      AdvisorArchetype archetype, Difficulty difficulty, CampaignMode campaignMode) {
        this(initialRegions, new Rng(randomSeed),
                new Advisor(archetype.getAuthority(), archetype.getTrust(), archetype.getResolve()),
                archetype, difficulty,
                difficulty.getStartingTreasury() + archetype.getTreasuryBonus(), campaignMode);
    }

    public GameEngine(List<Region> initialRegions, long randomSeed,
                      AdvisorArchetype archetype, Difficulty difficulty, CampaignMode campaignMode,
                      CampaignScenario scenario) {
        this(initialRegions, randomSeed, archetype, difficulty, campaignMode);
        republic.scenario = scenario == null ? CampaignScenario.STANDARD : scenario;
        republicDirector.initialize(republicWorld);
    }

    private GameEngine(List<Region> initialRegions, long randomSeed, Advisor advisor,
                       AdvisorArchetype archetype, Difficulty difficulty, double treasury) {
        this(initialRegions, new Rng(randomSeed), advisor, archetype, difficulty, treasury,
                CampaignMode.STANDARD);
    }

    private GameEngine(List<Region> initialRegions, Rng rng, Advisor advisor,
                       AdvisorArchetype archetype, Difficulty difficulty, double treasury) {
        this(initialRegions, rng, advisor, archetype, difficulty, treasury, CampaignMode.STANDARD);
    }

    private GameEngine(List<Region> initialRegions, Rng rng, Advisor advisor,
                       AdvisorArchetype archetype, Difficulty difficulty, double treasury,
                       CampaignMode campaignMode) {
        for (Region region : initialRegions) {
            regions.put(region.getId(), region);
        }
        this.random = rng;
        this.advisor = advisor;
        this.archetype = archetype;
        this.difficulty = difficulty;
        this.campaignMode = campaignMode == null ? CampaignMode.STANDARD : campaignMode;
        this.treasury = treasury;
        this.politicalCapital = STARTING_POLITICAL_CAPITAL;
        // Before action points are read: a modifier can grant extra orders per day, and a restored
        // campaign already owns perks at this point.
        rebuildModifiers();
        this.actionPointsLeft = ordersPerDay();
        // Factions are derived from wherever the world already has fighters, so this works for the
        // authored scenario and a generated one alike.
        factions.putAll(FactionForge.createFor(new ArrayList<>(regions.values()), random));
    }

    /**
     * Rebuilds the modifier bag from every source that currently exists.
     *
     * <p>Rebuilding wholesale rather than adding and removing incrementally is deliberate: the bag
     * is derived state, and an incremental path has to be correct at every mutation site or it
     * silently accumulates stale effects. Called whenever a source set changes.</p>
     */
    private void rebuildModifiers() {
        modifiers.clear();
        for (Perk perk : advisor.getPerks()) {
            for (Perk.Effect effect : perk.getEffects()) {
                modifiers.add(perk.getModifierSourceId(), effect.getKey(), effect.getValue());
            }
        }
        for (String id : doctrines.getOwnedIds()) {
            DoctrineNode node = DoctrineCatalog.byId(id);
            if (node == null) {
                // A save may name a doctrine this build no longer has. Skipping keeps the
                // campaign playable instead of refusing to load it.
                LOG.warning("Save references unknown doctrine: " + id);
                continue;
            }
            for (DoctrineNode.Effect effect : node.getEffects()) {
                modifiers.add(node.getModifierSourceId(), effect.getKey(), effect.getValue());
            }
        }
        // One source id for every posture, so switching replaces the previous stance instead of
        // stacking with it.
        for (BudgetPosture.Effect effect : posture.getEffects()) {
            modifiers.add(BudgetPosture.modifierSourceId(), effect.getKey(), effect.getValue());
        }
        for (String agreementId : diplomacy.getActiveAgreements().keySet()) {
            Agreement agreement = AgreementCatalog.byId(agreementId);
            if (agreement == null) {
                LOG.warning("Save references unknown agreement: " + agreementId);
                continue;
            }
            for (Agreement.Clause clause : agreement.getClauses()) {
                modifiers.add(agreement.getModifierSourceId(), clause.getKey(), clause.getValue());
            }
        }
        int merits = advisor.getVeteranMerits();
        if (merits > 0) {
            // Small, broad and stacking: experience past the perk pool should still be worth
            // something, without competing with the specialisations for interest.
            modifiers.add(VETERAN_SOURCE, ModifierKey.INCOME_MULT,
                    VETERAN_BONUS_PER_MERIT * merits);
            modifiers.add(VETERAN_SOURCE, ModifierKey.SUPPRESSION_MULT,
                    VETERAN_BONUS_PER_MERIT * merits);
            modifiers.add(VETERAN_SOURCE, ModifierKey.EXPERIENCE_MULT,
                    VETERAN_BONUS_PER_MERIT * merits);
        }
        applyCheatModifiers();
    }

    /**
     * Expresses the debug switches as ordinary modifiers.
     *
     * <p>Called from {@link #rebuildModifiers()}, which is the only place the bag is assembled, so
     * cheats survive every other source change — adopting a doctrine or signing an agreement
     * rebuilds the bag from scratch and would otherwise drop them.</p>
     *
     * <p>The scale dial deliberately moves the effect keys and not income or suppression: it is a
     * "does my decision matter" dial, so it belongs on the levers the player pulls, not on the
     * background economy.</p>
     */
    private void applyCheatModifiers() {
        int scale = cheats.getEffectScalePercent();
        if (scale != 100) {
            double bonus = scale / 100.0 - 1.0;
            modifiers.add(CHEAT_SOURCE, ModifierKey.DEVELOPMENT_EFFECT_MULT, bonus);
            modifiers.add(CHEAT_SOURCE, ModifierKey.OUTREACH_EFFECT_MULT, bonus);
            modifiers.add(CHEAT_SOURCE, ModifierKey.SWEEP_EFFECT_MULT, bonus);
            modifiers.add(CHEAT_SOURCE, ModifierKey.TARGETED_SWEEP_MULT, bonus);
            modifiers.add(CHEAT_SOURCE, ModifierKey.TRUST_GAIN_MULT, bonus);
            modifiers.add(CHEAT_SOURCE, ModifierKey.AUTHORITY_GAIN_MULT, bonus);
        }
        if (cheats.isFreeOrders()) {
            // Both halves of what makes an order expensive: the points and the money.
            modifiers.add(CHEAT_SOURCE, ModifierKey.ACTION_POINTS_FLAT, CHEAT_EXTRA_ACTIONS);
            modifiers.add(CHEAT_SOURCE, ModifierKey.ORDER_COST_MULT, -1.0);
        }
        if (cheats.isCalmInsurgents()) {
            // MULT keys clamp at zero, so -1.0 is "none of it", not a negative recruitment.
            modifiers.add(CHEAT_SOURCE, ModifierKey.INSURGENT_RECRUITMENT_MULT, -1.0);
            modifiers.add(CHEAT_SOURCE, ModifierKey.INSURGENT_FUNDING_MULT, -1.0);
        }
        if (cheats.isInfiniteTreasury()) {
            modifiers.add(CHEAT_SOURCE, ModifierKey.POLITICAL_CAPITAL_MULT, 4.0);
        }
    }

    /**
     * Replaces the active debug switches.
     *
     * <p>Applied on the simulation thread like any other order, because it writes world state:
     * the treasury floor and the intel reveal are not modifiers.</p>
     */
    public void requestCheats(CheatState next) {
        runOnSimulationThread(() -> applyCheats(next));
    }

    private void applyCheats(CheatState next) {
        cheats = next == null ? CheatState.OFF : next;
        if (cheats.isAnyActive()) {
            cheatsUsed = true;
        }
        rebuildModifiers();
        enforceCheats();
        publishSnapshot(new ArrayList<LogEntry>());
    }

    /**
     * The two cheats the modifier bag cannot express.
     *
     * <p>Run after applying a change and again every day, because both are states rather than
     * events: money is spent during the day, and a faction's intel level climbs on its own.</p>
     */
    private void enforceCheats() {
        if (cheats.isInfiniteTreasury()) {
            debt = 0.0;
            inDefault = false;
            modifiers.removeSource(DEFAULT_SOURCE);
            if (treasury < CHEAT_TREASURY_FLOOR) {
                treasury = CHEAT_TREASURY_FLOOR;
            }
            politicalCapital = Math.max(politicalCapital, CHEAT_CAPITAL_FLOOR);
        }
        if (cheats.isRevealIntel()) {
            for (Faction faction : factions.values()) {
                faction.setKnownLevel(Faction.INTEL_PENETRATED);
            }
        }
    }

    /**
     * Grants experience through the modifier bag, so anything claiming to speed progression
     * actually does. Rounds up from a fractional result, so a small bonus is never lost to
     * truncation on a 2 XP award.
     */
    private void awardExperience(int amount) {
        double scaled = modifiers.scale(ModifierKey.EXPERIENCE_MULT,
                amount * campaignMode.getPaceMultiplier());
        advisor.addExperience((int) Math.round(scaled));
    }

    /** The advisor's daily action points, after modifiers. Never below one. */
    private int ordersPerDay() {
        double withModifiers = advisor.getOrdersPerDay()
                + modifiers.get(ModifierKey.ACTION_POINTS_FLAT);
        return Math.max(1, (int) Math.round(withModifiers));
    }

    /** Rebuilds an engine from an autosave produced by the save sink. */
    public static GameEngine fromSave(String saveData) {
        CampaignCodec.CampaignSave saved = CampaignCodec.decode(saveData);
        // A v1 save carries no seed; such a campaign simply gets a fresh random stream, which
        // only affects rolls the player has not seen yet.
        Rng rng = saved.hasSeed
                ? Rng.restore(saved.randomSeed, saved.rngDraws)
                : new Rng(System.nanoTime());
        // Geometry from the save when it has any; the hand-authored scenario otherwise. Without
        // this a generated campaign reloaded as Veridia and every metric was applied to region ids
        // that did not exist, so the world came back untouched and the campaign was gone.
        List<Region> world = CampaignCodec.rebuildWorld(saved);
        if (world == null) {
            world = WorldFactory.createInitialWorld();
        }
        GameEngine engine = new GameEngine(world, rng,
                saved.advisor, saved.archetype, saved.difficulty, saved.treasury, saved.campaignMode);
        engine.day = saved.day;
        engine.armiesInReserve = saved.armiesInReserve;
        engine.nextArmyOrdinal = saved.nextArmyOrdinal;
        engine.actionPointsLeft = saved.actionPointsLeft;
        engine.status = saved.status;
        engine.lastDilemmaDay = saved.lastDilemmaDay;
        engine.attritionActive = saved.attritionActive;
        engine.deployQuoteTold = saved.deployQuoteTold;
        engine.treasuryQuoteTold = saved.treasuryQuoteTold;
        engine.delayedEvents.addAll(saved.delayedEvents);
        engine.politicalCapital = saved.politicalCapital;
        engine.chapter = saved.chapter;
        engine.emergencyActive = saved.emergencyActive;
        engine.legacyScore = saved.legacyScore;
        engine.debt = saved.debt;
        engine.inDefault = saved.inDefault;
        if (saved.posture != null) {
            try {
                engine.posture = BudgetPosture.valueOf(saved.posture);
            } catch (RuntimeException e) {
                engine.posture = BudgetPosture.BALANCED;
            }
        }
        engine.postureChangedDay = saved.postureChangedDay;
        engine.diplomacy.restore(
                CampaignCodec.powerDoubles(saved.attitudes),
                saved.agreements,
                CampaignCodec.powerStrings(saved.sponsorships),
                CampaignCodec.powerFlags(saved.exposedSponsors));
        engine.diplomacy.restoreConsequences(saved.internationalPressure,
                saved.marketBlockedDays, saved.aidSuspendedDays, saved.securityGuaranteeDays,
                saved.espionageNetworkDays);
        engine.doctrines.restore(saved.ownedDoctrineIds, saved.lockedOutDoctrineIds);
        // Before rebuildModifiers below: the cheat contributions are assembled in there, so a
        // reloaded campaign would otherwise come back with the switches shown on and doing nothing.
        engine.cheats = CampaignCodec.decodeCheats(saved.cheats);
        engine.cheatsUsed = saved.cheatsUsed || engine.cheats.isAnyActive();
        Map<String, Faction> restoredFactions = CampaignCodec.rebuildFactions(saved);
        if (!restoredFactions.isEmpty()) {
            // The constructor already generated a set from the world; replace it, or a reloaded
            // campaign would face different enemies from the ones it was fighting.
            engine.factions.clear();
            engine.factions.putAll(restoredFactions);
        }
        // The bag was built in the constructor, before the doctrine set existed. Rebuild now, or
        // a restored campaign would silently lose every doctrine effect it had paid for.
        engine.rebuildModifiers();
        // Chapter pressure and the emergency are modifier sources built outside rebuildModifiers,
        // so a restored campaign must reapply them or the world silently becomes easier than the
        // one the player saved.
        engine.applyChapterPressure();
        if (engine.inDefault) {
            // Like the emergency, the default's penalties live in the bag and must be reapplied,
            // or a reloaded campaign silently escapes the consequences it had earned.
            engine.modifiers.add(DEFAULT_SOURCE, ModifierKey.ORDER_COST_MULT, 0.30);
            engine.modifiers.add(DEFAULT_SOURCE, ModifierKey.INCOME_MULT, -0.15);
        }
        if (engine.emergencyActive) {
            engine.modifiers.add(EMERGENCY_SOURCE, ModifierKey.ORDER_COST_MULT, -0.25);
            engine.modifiers.add(EMERGENCY_SOURCE, ModifierKey.TRUST_GAIN_MULT, -0.30);
        }
        CampaignCodec.applyRegionStates(saved, engine.regions);
        engine.reconnectLegacyCells(saved);
        engine.enforceCheats();
        if (saved.pendingDilemmaId != null) {
            Region region = engine.regions.get(saved.pendingDilemmaRegionId);
            if (region != null) {
                engine.pendingDilemma = new PendingDilemma(
                        saved.pendingDilemmaId, region.getId(), region.getNameKey());
            }
        }
        engine.pendingPerkOffer = saved.pendingPerkOffer;
        engine.republic = new RepublicState(saved.republic);
        engine.republicDirector = new RepublicDirector(engine.republic);
        engine.republicDirector.initialize(engine.republicWorld);
        if (!engine.republic.chronicle.isEmpty()) {
            engine.lastPublishedChronicle = engine.republic.chronicle.get(engine.republic.chronicle.size() - 1);
        }
        return engine;
    }

    /** Version 4 did not save cell ownership. Reconnect legacy cells without consuming RNG. */
    private void reconnectLegacyCells(CampaignCodec.CampaignSave saved) {
        for (Region region : regions.values()) {
            Map<String, String> fields = saved.regionStates.get(region.getId());
            if (fields != null && fields.containsKey("cellFaction64")) continue;
            Faction nearest = null;
            long bestDistance = Long.MAX_VALUE;
            for (Faction faction : factions.values()) {
                Region home = regions.get(faction.getHomeRegionId());
                if (home == null) continue;
                long dx = home.getMapX() - region.getMapX();
                long dy = home.getMapY() - region.getMapY();
                long distance = dx * dx + dy * dy;
                if (distance < bestDistance) { nearest = faction; bestDistance = distance; }
            }
            if (nearest != null && (region.getInsurgentCell().isActive()
                    || region.getId().equals(nearest.getHomeRegionId()))) {
                region.getInsurgentCell().setFactionId(nearest.getId());
            }
        }
    }

    /** Publishes a "campaign resumed" entry plus the restored snapshot. */
    public void startRestored() {
        runOnSimulationThread(() -> {
            List<LogEntry> events = new ArrayList<>();
            events.add(entry(LogEntry.Kind.CAMPAIGN_RESUMED, String.valueOf(day)));
            publishSnapshot(events);
        });
    }

    public void setSaveSink(Consumer<SaveData> saveSink) {
        this.saveSink = saveSink;
    }

    // ------------------------------------------------------------------
    // Public API — callable from any thread; work happens on the sim thread
    // ------------------------------------------------------------------

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** Publishes the opening scene and the initial snapshot. */
    public void start() {
        runOnSimulationThread(() -> {
            republicDirector.initialize(republicWorld);
            List<LogEntry> events = new ArrayList<>();
            events.add(new LogEntry(LogEntry.Kind.INTRO_ARRIVAL, day));
            events.add(new LogEntry(LogEntry.Kind.INTRO_BRIEFING, day));
            publishSnapshot(events);
        });
    }

    /** Spends one action point to resolve the order immediately (RPG-style feedback). */
    public void requestOrder(GameCommand command) {
        runOnSimulationThread(() -> resolveOrder(command));
    }

    /** Ends the planning phase and advances the world by one day. */
    public void requestNextDay() {
        runOnSimulationThread(this::advanceDay);
    }

    /** Every republic decision is revalidated on the simulation thread before spending an order. */
    public void requestRepublicAction(RepublicAction action, String targetId) {
        runOnSimulationThread(() -> {
            if (action == null || status.isGameOver() || actionPointsLeft <= 0
                    || pendingDilemma != null || pendingPerkOffer != null) return;
            double[] before = republicMetrics();
            if (!republicDirector.act(republicWorld, action, targetId)) return;
            actionPointsLeft--;
            recordRepublicChanges("republic_phase_republic", before);
            awardExperience(XP_PER_ORDER);
            List<LogEntry> events = new ArrayList<>();
            evaluateEnding(events);
            publishSnapshot(events);
        });
    }

    /** Answers the pending story dilemma with option 0 or 1. */
    public void resolveDilemma(int optionIndex) {
        runOnSimulationThread(() -> applyDilemmaChoice(optionIndex));
    }

    /**
     * Commits political capital to a doctrine. Costs no action points by design — see
     * {@link #POLITICAL_CAPITAL_PER_DAY}.
     */
    public void requestDoctrine(String nodeId) {
        runOnSimulationThread(() -> adoptDoctrine(nodeId));
    }

    private void adoptDoctrine(String nodeId) {
        if (status.isGameOver() || pendingDilemma != null || pendingPerkOffer != null) {
            return;
        }
        DoctrineNode node = DoctrineCatalog.byId(nodeId);
        if (node == null) {
            return;
        }
        // Re-validated here even though the UI greys out unavailable nodes: the panel is built from
        // a snapshot, and a day can advance between rendering it and tapping it.
        if (DoctrineRules.evaluate(doctrines, node, politicalCapital)
                != DoctrineRules.Refusal.NONE) {
            return;
        }
        politicalCapital -= node.getPoliticalCapitalCost();
        doctrines.take(node);
        rebuildModifiers();

        List<LogEntry> events = new ArrayList<>(1);
        events.add(entry(LogEntry.Kind.DOCTRINE_ADOPTED, node.getNameKey()));
        awardExperience(XP_PER_DOCTRINE);
        publishSnapshot(events);
    }

    /** Changes the national budget stance. Costs no action points; has a cooldown instead. */
    public void requestPosture(String postureName) {
        runOnSimulationThread(() -> {
            if (status.isGameOver() || pendingDilemma != null || pendingPerkOffer != null) {
                return;
            }
            BudgetPosture next;
            try {
                next = BudgetPosture.valueOf(postureName);
            } catch (RuntimeException e) {
                return;
            }
            if (next == posture || !canChangePosture()) {
                return;
            }
            posture = next;
            postureChangedDay = day;
            rebuildModifiers();
            List<LogEntry> events = new ArrayList<>(1);
            events.add(entry(LogEntry.Kind.POSTURE_CHANGED, next.getNameKey()));
            publishSnapshot(events);
        });
    }

    private boolean canChangePosture() {
        return postureChangedDay == Long.MIN_VALUE
                || day - postureChangedDay >= BudgetPosture.COOLDOWN_DAYS;
    }

    /** Claims the pending level-up reward: picks perk option 0 or 1. */
    public void resolvePerkChoice(int optionIndex) {
        runOnSimulationThread(() -> applyPerkChoice(optionIndex));
    }

    /** Stops the simulation thread permanently. Called from ViewModel.onCleared(). */
    public void shutdown() {
        simulationExecutor.shutdownNow();
    }

    /**
     * Whether a simulation step has died. Once set, the world may be half-advanced and no
     * further step is trusted; the UI surfaces this instead of leaving the player tapping a
     * button that silently does nothing.
     */
    public boolean isFaulted() {
        return faulted.get();
    }

    private void runOnSimulationThread(Runnable task) {
        if (simulationExecutor.isShutdown() || faulted.get()) {
            return;
        }
        simulationExecutor.execute(() -> {
            try {
                task.run();
            } catch (Throwable t) {
                // Catching Throwable, not RuntimeException: an Error here would otherwise kill the
                // worker thread while isShutdown() still reports false, so every later request
                // would be dropped without a trace.
                faulted.set(true);
                LOG.log(Level.SEVERE, "Simulation step failed", t);
                Listener currentListener = listener;
                if (currentListener != null) {
                    currentListener.onSimulationFaulted();
                }
            }
        });
    }

    // ------------------------------------------------------------------
    // Orders — simulation thread only
    // ------------------------------------------------------------------

    private void resolveOrder(GameCommand command) {
        if (status.isGameOver() || actionPointsLeft <= 0
                || pendingDilemma != null || pendingPerkOffer != null) {
            return; // The story waits for an answer before taking new orders.
        }
        Region region = regions.get(command.getTargetRegionId());
        PolicyDecision decision = command.getDecision();
        if (region == null || !isOrderValid(decision, region)) {
            LOG.info("Rejected order " + command);
            return;
        }

        List<LogEntry> events = new ArrayList<>(2);
        double[] beforeOrder = republicMetrics();
        double stabilityBefore = region.getStability();
        double insurgencyBefore = region.getInsurgentPresence();
        double infrastructureBefore = region.getInfrastructure();
        double corruptionBefore = region.getCorruption();
        double supportBefore = region.getPopulationSupport();
        switch (decision) {
            case DEPLOY_ARMY:
                armiesInReserve--;
                region.setGarrison(new Army("army-" + nextArmyOrdinal++, Army.DEFAULT_UNIT_COUNT, 0.0));
                events.add(entry(LogEntry.Kind.ORDER_DEPLOY, region.getNameKey()));
                if (!deployQuoteTold) {
                    deployQuoteTold = true;
                    events.add(entry(LogEntry.Kind.QUOTE, "speaker_cmd", "quote_cmd_deploy"));
                }
                break;
            case WITHDRAW_ARMY:
                region.setGarrison(null);
                armiesInReserve++;
                events.add(entry(LogEntry.Kind.ORDER_WITHDRAW, region.getNameKey()));
                break;
            case COUNTER_INSURGENCY_SWEEP:
                InsurgentCell cell = region.getInsurgentCell();
                // Scaled by the same region-aware factor, capped so a stack of doctrines cannot
                // wipe a cell outright — a sweep is meant to hurt an insurgency, not delete it.
                double killRatio = Math.min(0.85,
                        SWEEP_FIGHTER_KILL_RATIO * sweepScaleFor(region));
                int killed = (int) Math.round(cell.getFighters() * killRatio);
                cell.setFighters(cell.getFighters() - killed);
                events.add(entry(LogEntry.Kind.ORDER_SWEEP, region.getNameKey(), String.valueOf(killed)));
                maybeDecapitateFaction(region, killed, events);
                break;
            case FUND_INFRASTRUCTURE:
                region.setBudgetPerTick(region.getBudgetPerTick() + INFRASTRUCTURE_BUDGET_BONUS);
                events.add(entry(LogEntry.Kind.ORDER_INFRA, region.getNameKey()));
                break;
            case ANTI_CORRUPTION_CAMPAIGN:
                events.add(entry(LogEntry.Kind.ORDER_ANTICORR, region.getNameKey()));
                break;
            case BUILD_SUPPLY_DEPOT:
                region.setSupplyHub(true);
                events.add(entry(LogEntry.Kind.ORDER_DEPOT, region.getNameKey()));
                break;
            case REPAIR_TRANSPORT:
                repairTransport(region);
                events.add(entry(LogEntry.Kind.ORDER_REPAIR, region.getNameKey()));
                break;
            case PROTECT_CONVOYS:
                region.protectConvoys(6);
                events.add(entry(LogEntry.Kind.ORDER_CONVOY_GUARD, region.getNameKey(), "6"));
                break;
            case HEARTS_AND_MINDS:
            default:
                events.add(entry(LogEntry.Kind.ORDER_HEARTS, region.getNameKey()));
                break;
        }

        treasury -= effectiveOrderCost(decision);
        actionPointsLeft--;
        applyImmediateEffects(decision, region);
        if (decision != PolicyDecision.DEPLOY_ARMY && decision != PolicyDecision.WITHDRAW_ARMY) {
            events.add(entry(LogEntry.Kind.ORDER_RESULT, region.getNameKey(),
                    signedDelta(region.getStability() - stabilityBefore),
                    signedDelta(region.getInsurgentPresence() - insurgencyBefore),
                    signedDelta(region.getInfrastructure() - infrastructureBefore),
                    signedDelta(region.getCorruption() - corruptionBefore),
                    signedDelta(region.getPopulationSupport() - supportBefore)));
        }
        changeAdvisorAuthority(decision.getAuthorityDelta());
        changeAdvisorTrust(decision.getTrustDelta());
        republicDirector.onOrder(republicWorld, decision, region.getId());
        recordRepublicChanges("republic_phase_order", beforeOrder);
        awardExperience(XP_PER_ORDER);
        publishSnapshot(events);
    }

    /** Converts political capital into reliable, immediate information about one named enemy. */
    public void requestIntelOperation(String factionId) {
        runOnSimulationThread(() -> {
            Faction faction = factions.get(factionId);
            if (faction == null || faction.isDefunct()
                    || faction.getKnownLevel() >= Faction.INTEL_PENETRATED || politicalCapital < 25) {
                return;
            }
            politicalCapital -= 25;
            faction.setKnownLevel(faction.getKnownLevel() + 1);
            faction.setIntelProgress(faction.getIntelProgress() + 35.0);
            publishSnapshot(java.util.Collections.singletonList(entry(LogEntry.Kind.INTEL_OPERATION,
                    faction.getNameKey(), String.valueOf(faction.getKnownLevel()))));
        });
    }

    /** Compatibility entry point; negotiations now create an enforced settlement. */
    public void requestFactionNegotiation(String factionId) {
        requestRepublicAction(RepublicAction.CEASEFIRE, factionId);
    }

    private static String signedDelta(double value) {
        return String.format(java.util.Locale.US, "%+.0f", value);
    }

    /** All advisor trust changes route through here so the Orator perk can amplify gains. */
    /**
     * Authority changes, with gains scaled by the modifier bag.
     *
     * <p>Mirrors {@link #changeAdvisorTrust}: gains only, so a modifier cannot soften a loss and
     * make authority one-way. Added because AUTHORITY_GAIN_MULT was declared, contributed to by two
     * doctrines, and read by nothing — both of them silently did less than they claimed.</p>
     */
    private void changeAdvisorAuthority(double delta) {
        if (delta > 0) {
            delta = modifiers.scale(ModifierKey.AUTHORITY_GAIN_MULT, delta);
        }
        advisor.changeAuthority(delta);
    }

    private void changeAdvisorTrust(double delta) {
        // Gains only: a modifier that also softened losses would make trust one-way, and the
        // sign check is what keeps "trust gains are 50% stronger" honest.
        if (delta > 0) {
            delta = modifiers.scale(ModifierKey.TRUST_GAIN_MULT, delta);
        }
        advisor.changeTrust(delta);
    }

    /** Reformer strengthens development orders; Orator strengthens outreach. */
    /**
     * Sweep strength in one region, including the targeting bonus.
     *
     * <p>Separate from {@link #policyEffectScale} because the bonus is conditional on the region:
     * a targeting cell is worth nothing against an enemy nobody has identified, which is what ties
     * the Intelligence branch to the Security one instead of leaving it a standalone stat.</p>
     */
    private double sweepScaleFor(Region region) {
        double scale = policyEffectScale(PolicyDecision.COUNTER_INSURGENCY_SWEEP);
        String factionId = region.getInsurgentCell().getFactionId();
        Faction faction = factionId == null ? null : factions.get(factionId);
        if (faction != null && faction.getKnownLevel() >= Faction.INTEL_IDENTIFIED) {
            scale *= modifiers.get(ModifierKey.TARGETED_SWEEP_MULT);
        }
        return scale;
    }

    private double policyEffectScale(PolicyDecision decision) {
        switch (decision) {
            case ANTI_CORRUPTION_CAMPAIGN:
            case FUND_INFRASTRUCTURE:
                return modifiers.get(ModifierKey.DEVELOPMENT_EFFECT_MULT);
            case HEARTS_AND_MINDS:
                return modifiers.get(ModifierKey.OUTREACH_EFFECT_MULT);
            case COUNTER_INSURGENCY_SWEEP:
                return modifiers.get(ModifierKey.SWEEP_EFFECT_MULT);
            // TARGETED_SWEEP_MULT is not applied here: it depends on the region, which this method
            // does not have. See sweepScaleFor.

            default:
                return 1.0;
        }
    }

    private double effectiveSuppression(Region region) {
        if (!region.hasGarrison()) {
            return 0.0;
        }
        // Terrain is the point of the map layer: mountains at 0.65 mean a garrison there projects
        // barely two thirds of its strength, so some regions genuinely cannot be held by force and
        // have to be negotiated with instead.
        // Supply is the third factor, and the one with teeth: an unsupplied garrison projects a
        // quarter of its strength, so where force is applied now matters as much as how much.
        double suppression = modifiers.scale(ModifierKey.SUPPRESSION_MULT,
                region.getGarrison().getSuppressionPower()
                        * region.getTerrain().getSuppressionFactor()
                        * SupplyNetwork.suppressionFactor(region));
        if (republic.recoveryActions.contains(RepublicAction.LIFT_EMERGENCY.name() + ":" + region.getId())) {
            suppression *= 0.9;
        }
        return region.getRegionalFigure() != null
                && region.getRegionalFigure().getRole()
                == com.ccs.crisisdoctrine.model.RegionalFigure.Role.COMMANDER
                ? suppression * 1.15 : suppression;
    }

    /** Mirrors the checks the UI uses to enable buttons; the engine stays authoritative. */
    private boolean isOrderValid(PolicyDecision decision, Region region) {
        if (treasury < effectiveOrderCost(decision) || !decision.isUnlockedFor(advisor)) {
            return false;
        }
        if (decision == PolicyDecision.DEPLOY_ARMY) {
            return armiesInReserve > 0 && !region.hasGarrison();
        }
        if (decision == PolicyDecision.WITHDRAW_ARMY) {
            return region.hasGarrison();
        }
        if (decision == PolicyDecision.REPAIR_TRANSPORT) {
            return region.isPortClosed() || hasClosedRoute(region);
        }
        if (decision == PolicyDecision.PROTECT_CONVOYS) {
            return !region.hasConvoyEscort();
        }
        return true;
    }

    private boolean hasClosedRoute(Region region) {
        for (String neighbourId : region.getAdjacentRegionIds()) {
            if (!region.isRouteOpen(neighbourId)) return true;
        }
        return false;
    }

    private void repairTransport(Region region) {
        region.repairRoutes();
        for (String neighbourId : region.getAdjacentRegionIds()) {
            Region neighbour = regions.get(neighbourId);
            if (neighbour != null) neighbour.repairRoute(region.getId());
        }
        region.reopenPort();
    }

    /** One source of truth for affordability, display and the eventual treasury deduction. */
    private double effectiveOrderCost(PolicyDecision decision) {
        return modifiers.scale(ModifierKey.ORDER_COST_MULT, decision.getTreasuryCost());
    }

    private void applyImmediateEffects(PolicyDecision decision, Region region) {
        double scale = decision == PolicyDecision.COUNTER_INSURGENCY_SWEEP
                ? sweepScaleFor(region)
                : policyEffectScale(decision);
        if (decision == PolicyDecision.FUND_INFRASTRUCTURE && region.getRegionalFigure() != null
                && region.getRegionalFigure().getRole()
                == com.ccs.crisisdoctrine.model.RegionalFigure.Role.GOVERNOR) {
            scale *= 1.25;
        }
        region.setStability(region.getStability() + decision.getStabilityDelta() * scale);
        region.setInsurgentPresence(
                region.getInsurgentPresence() + decision.getInsurgencyDelta() * scale);
        region.setInfrastructure(
                region.getInfrastructure() + decision.getInfrastructureDelta() * scale);
        region.setCorruption(region.getCorruption() + decision.getCorruptionDelta() * scale);
        region.setPopulationSupport(
                region.getPopulationSupport() + decision.getSupportDelta() * scale);
    }

    // ------------------------------------------------------------------
    // Day pipeline — simulation thread only
    // ------------------------------------------------------------------

    private void advanceDay() {
        if (status.isGameOver() || pendingDilemma != null || pendingPerkOffer != null) {
            return; // A modal choice blocks the day until answered.
        }
        day++;
        List<LogEntry> events = new ArrayList<>();
        events.add(entry(LogEntry.Kind.DAY_HEADER, String.valueOf(day)));

        // Remember morning values to narrate threshold crossings in the evening.
        Map<String, double[]> morning = new HashMap<>();
        for (Region region : regions.values()) {
            morning.put(region.getId(),
                    new double[] {region.getStability(), region.getInsurgentPresence()});
        }

        republic.changes.clear();
        trackRepublicPhase("republic_phase_events", () -> processDelayedConsequences(events));
        trackRepublicPhase("republic_phase_economy", () -> runEconomyPhase(events));
        trackRepublicPhase("republic_phase_timeline", () -> runTimelinePhase(events));
        trackRepublicPhase("republic_phase_events", () -> maybeRunRandomEvent(events));
        trackRepublicPhase("republic_phase_map", () -> runMapEventPhase(events));
        trackRepublicPhase("republic_phase_supply", this::runSupplyPhase);
        trackRepublicPhase("republic_phase_diplomacy", () -> runDiplomacyPhase(events));
        trackRepublicPhase("republic_phase_factions", () -> runFactionPhase(events));
        trackRepublicPhase("republic_phase_insurgency", () -> runInsurgencyPhase(events));
        trackRepublicPhase("republic_phase_stability", this::runStabilityPhase);
        trackRepublicPhase("republic_phase_advisor", () -> narrateCrossingsAndDriftAdvisor(morning, events));
        trackRepublicPhase("republic_phase_republic", () -> republicDirector.onDay(republicWorld));
        awardExperience(XP_PER_DAY);
        updatePressure(events);
        relaxWarnings();
        evaluateEnding(events);
        maybeSpawnDilemma(events);
        maybeOfferPerk(events);

        actionPointsLeft = ordersPerDay();
        // After every phase has run: the day is what spends money and grows intel, so the floors
        // have to be re-applied or "infinite" would only mean "infinite until tomorrow".
        enforceCheats();
        publishSnapshot(events);
    }

    private double[] republicMetrics() {
        return new double[] {advisor.getAuthority(), advisor.getTrust(), averageStability(),
                regions.values().stream().mapToDouble(Region::getPopulationSupport).average().orElse(0),
                treasury, debt};
    }

    private void trackRepublicPhase(String phase, Runnable step) {
        double[] before = republicMetrics();
        step.run();
        recordRepublicChanges(phase, before);
    }

    private void recordRepublicChanges(String phase, double[] before) {
        double[] after = republicMetrics();
        boolean changed = false;
        String[] args = new String[7];
        args[0] = phase;
        for (int i = 0; i < before.length; i++) {
            double delta = after[i] - before[i];
            changed |= Math.abs(delta) >= 0.05;
            args[i + 1] = String.format(java.util.Locale.US, "%+.1f", delta);
        }
        if (changed) {
            republic.changes.add(new RepublicState.BriefingItem("republic_change_phase", args));
            while (republic.changes.size() > 60) republic.changes.remove(0);
        }
    }

    /** Fires the delayed consequences of earlier dilemma choices whose day has come. */
    private void processDelayedConsequences(List<LogEntry> events) {
        for (int i = delayedEvents.size() - 1; i >= 0; i--) {
            DelayedEvent delayed = delayedEvents.get(i);
            if (delayed.getDueDay() > day) {
                continue;
            }
            delayedEvents.remove(i);
            Region region = regions.get(delayed.getRegionId());
            if (region == null) {
                continue;
            }
            switch (delayed.getKind()) {
                case TRUCE_BROKEN:
                    region.setInsurgentPresence(region.getInsurgentPresence() + 15.0);
                    region.getInsurgentCell().setFighters(
                            region.getInsurgentCell().getFighters() + 40);
                    changeAdvisorAuthority(-3.0);
                    break;
                case TRUCE_HELD:
                    region.setInsurgentPresence(region.getInsurgentPresence() - 5.0);
                    changeAdvisorTrust(4.0);
                    break;
                case KIDNAP_WAVE:
                    changeAdvisorTrust(-4.0);
                    region.getInsurgentCell().setFunding(
                            region.getInsurgentCell().getFunding() + 15.0);
                    break;
                case AID_STRINGS:
                    region.setCorruption(region.getCorruption() + 5.0);
                    changeAdvisorAuthority(-3.0);
                    break;
                case REFUGEE_BACKLASH:
                    region.setPopulationSupport(region.getPopulationSupport() - 5.0);
                    region.setInsurgentPresence(region.getInsurgentPresence() + 3.0);
                    break;
                case REFUGEE_GRATITUDE:
                default:
                    region.setPopulationSupport(region.getPopulationSupport() + 5.0);
                    changeAdvisorTrust(3.0);
                    break;
            }
            events.add(entry(delayed.getKind(), region.getNameKey()));
        }
    }

    private void scheduleDelayed(LogEntry.Kind kind, String regionId, int minDays, int extraDays) {
        long dueDay = day + minDays + (extraDays > 0 ? random.nextInt(extraDays) : 0);
        delayedEvents.add(new DelayedEvent(dueDay, kind, regionId));
    }

    /** Scripted campaign beats: a tension curve on top of the systemic simulation. */
    /**
     * The campaign's tension curve, as a recurring cycle instead of three one-shot dates.
     *
     * <p>It used to be {@code day == 10}, {@code day == 25}, {@code day == 50} — each firing once,
     * ever. After day 50 nothing scripted happened again for the rest of the campaign, which is the
     * single largest reason a long game went flat: the only thing left was the random-event roll.</p>
     *
     * <p>Now the same beats recur on a cycle whose length is fixed but whose <em>pressure</em> rises
     * with the chapter, so day 300 is materially harder than day 30 without needing 300 days of
     * authored content. Escalation is applied through the modifier bag, as one source that is
     * replaced each chapter rather than accumulated.</p>
     */
    private void runTimelinePhase(List<LogEntry> events) {
        if (day <= 0 || day % CHAPTER_LENGTH_DAYS != 0) {
            return;
        }
        chapter++;
        applyChapterPressure();

        // Which beat this chapter brings. Rotating rather than random keeps the campaign legible:
        // a player learns the rhythm and can prepare for it, which is what makes preparation a
        // decision rather than a guess.
        switch ((chapter - 1) % 3) {
            case 0:
                runOffensiveBeat(events);
                break;
            case 1:
                runElectionsBeat(events);
                break;
            case 2:
            default:
                runAttritionBeat(events);
                break;
        }
    }

    /**
     * Rising background pressure, one modifier source replaced each chapter.
     *
     * <p>Replaced, not added: contributions are per-source, so re-adding under the same id would
     * stack every chapter's escalation forever and the curve would go vertical.</p>
     */
    private void applyChapterPressure() {
        modifiers.removeSource(CHAPTER_PRESSURE_SOURCE);
        double pressure = Math.min(CHAPTER_PRESSURE_CAP,
                CHAPTER_PRESSURE_PER_CHAPTER * (chapter - 1));
        if (pressure > 0.0) {
            modifiers.add(CHAPTER_PRESSURE_SOURCE,
                    ModifierKey.INSURGENT_RECRUITMENT_MULT, pressure);
            modifiers.add(CHAPTER_PRESSURE_SOURCE,
                    ModifierKey.INSURGENT_FUNDING_MULT, pressure);
        }
    }

    private void runOffensiveBeat(List<LogEntry> events) {
        List<Region> combatRegions = new ArrayList<>();
        for (Region region : regions.values()) {
            if (!republicDirector.isCeasefireActive(region.getInsurgentCell().getFactionId(), day)) {
                combatRegions.add(region);
            }
        }
        if (combatRegions.isEmpty()) return;
        Region first = pickMostInsurgentRegion(combatRegions);
        Region second = null;
        for (Region region : combatRegions) {
            if (region == first) {
                continue;
            }
            if (second == null || region.getInsurgentPresence() > second.getInsurgentPresence()) {
                second = region;
            }
        }
        List<Region> targets = second == null
                ? Arrays.asList(first) : Arrays.asList(first, second);
        // Each offensive is worse than the last.
        double spike = OFFENSIVE_PRESENCE_SPIKE * (1.0 + 0.2 * (chapter - 1));
        int reinforcements =
                (int) Math.round(OFFENSIVE_FIGHTER_REINFORCEMENTS * (1.0 + 0.2 * (chapter - 1)));
        for (Region target : targets) {
            target.setInsurgentPresence(target.getInsurgentPresence() + spike);
            InsurgentCell cell = target.getInsurgentCell();
            cell.setFighters(cell.getFighters() + reinforcements);
        }
        events.add(entry(LogEntry.Kind.SCRIPT_OFFENSIVE,
                first.getNameKey(), second == null ? first.getNameKey() : second.getNameKey()));
        events.add(entry(LogEntry.Kind.QUOTE, "speaker_def", "quote_def_offensive"));
    }

    private void runElectionsBeat(List<LogEntry> events) {
        double stabilitySum = 0.0;
        for (Region region : regions.values()) {
            stabilitySum += region.getStability();
        }
        int nationalStability = (int) Math.round(stabilitySum / Math.max(1, regions.size()));
        if (nationalStability >= ELECTIONS_STABILITY_BAR) {
            changeAdvisorAuthority(10.0);
            changeAdvisorTrust(5.0);
            events.add(entry(LogEntry.Kind.SCRIPT_ELECTIONS_WON));
            events.add(entry(LogEntry.Kind.QUOTE, "speaker_press", "quote_press_won"));
        } else {
            changeAdvisorAuthority(-10.0);
            changeAdvisorTrust(-3.0);
            events.add(entry(LogEntry.Kind.SCRIPT_ELECTIONS_LOST));
            events.add(entry(LogEntry.Kind.QUOTE, "speaker_press", "quote_press_lost"));
        }
    }

    private void runAttritionBeat(List<LogEntry> events) {
        if (!attritionActive) {
            attritionActive = true;
            events.add(entry(LogEntry.Kind.SCRIPT_ATTRITION));
        } else {
            // Already a war of attrition; the beat is the money getting worse, not the news.
            events.add(entry(LogEntry.Kind.SCRIPT_ATTRITION));
        }
    }

    /** Converts banked level-ups into a two-perk offer (one per day, never over a dilemma). */
    private void maybeOfferPerk(List<LogEntry> events) {
        if (status.isGameOver() || pendingDilemma != null || pendingPerkOffer != null
                || advisor.getPendingPerkPoints() <= 0) {
            return;
        }
        List<Perk> unowned = new ArrayList<>();
        for (Perk perk : Perk.values()) {
            if (!advisor.hasPerk(perk)) {
                unowned.add(perk);
            }
        }
        if (unowned.isEmpty()) {
            // The pool is exhausted but levels are not. Spend the point on standing service
            // credit rather than leaving it banked forever, which is what used to happen every
            // level past the fifth.
            advisor.consumePerkPoint();
            rebuildModifiers();
            events.add(entry(LogEntry.Kind.VETERAN_MERIT,
                    String.valueOf(advisor.getLevel()),
                    String.valueOf(advisor.getVeteranMerits())));
            return;
        }
        if (unowned.size() == 1) {
            advisor.grantPerk(unowned.get(0));
            advisor.consumePerkPoint();
            rebuildModifiers();
            events.add(entry(LogEntry.Kind.PERK_GAINED, unowned.get(0).getNameKey()));
            return;
        }
        Perk first = unowned.remove(random.nextInt(unowned.size()));
        Perk second = unowned.remove(random.nextInt(unowned.size()));
        pendingPerkOffer = new PendingPerkOffer(first, second, advisor.getLevel());
        events.add(entry(LogEntry.Kind.LEVEL_UP, String.valueOf(advisor.getLevel())));
    }

    private void applyPerkChoice(int optionIndex) {
        if (pendingPerkOffer == null || status.isGameOver()
                || optionIndex < 0 || optionIndex > 1) {
            return;
        }
        Perk chosen = pendingPerkOffer.getOption(optionIndex);
        advisor.grantPerk(chosen);
        advisor.consumePerkPoint();
        // The bag is derived from the owned perks, so it has to be rebuilt the moment one lands —
        // otherwise the perk the player just chose has no effect until the next campaign load.
        rebuildModifiers();
        pendingPerkOffer = null;

        List<LogEntry> events = new ArrayList<>(1);
        events.add(entry(LogEntry.Kind.PERK_GAINED, chosen.getNameKey()));
        publishSnapshot(events);
    }

    // ------------------------------------------------------------------
    // Dilemmas — simulation thread only
    // ------------------------------------------------------------------

    /**
     * Offers a dilemma, chosen from the catalogue by what the world can currently support.
     *
     * <p>Eligibility is declared on each template rather than written here. The old version listed
     * its four candidates inline, including a literal region id — {@code "verhava"} — so the
     * foreign-aid dilemma only made sense in the hand-authored scenario and silently targeted
     * whatever happened to be first in a generated world.</p>
     */
    private void maybeSpawnDilemma(List<LogEntry> events) {
        if (status.isGameOver() || pendingDilemma != null || pendingPerkOffer != null
                || day - lastDilemmaDay < DILEMMA_COOLDOWN_DAYS
                || random.nextDouble() >= DAILY_DILEMMA_CHANCE * campaignMode.getPaceMultiplier()) {
            return;
        }
        List<Region> all = new ArrayList<>(regions.values());
        if (all.isEmpty()) {
            return;
        }

        List<DilemmaTemplate> eligible = new ArrayList<>();
        List<Region> subjects = new ArrayList<>();
        for (DilemmaTemplate template : DilemmaCatalog.all()) {
            Region subject = pickSubject(template, all);
            if (subject == null
                    || subject.getInsurgentPresence() < template.getMinimumPresence()) {
                continue;
            }
            eligible.add(template);
            subjects.add(subject);
        }
        if (eligible.isEmpty()) {
            return;
        }

        int pick = random.nextInt(eligible.size());
        DilemmaTemplate template = eligible.get(pick);
        Region subject = subjects.get(pick);
        pendingDilemma = new PendingDilemma(
                template.getId(), subject.getId(), subject.getNameKey());
        lastDilemmaDay = day;
        // The prompt goes through the narrative pipeline, so a dilemma needs no Kind of its own.
        events.add(new LogEntry(LogEntry.Kind.NARRATIVE_TENSE, day,
                template.getPromptKey(), "0", subject.getNameKey()));
    }

    /** Which region a template is about, or null when the world offers no valid subject. */
    private Region pickSubject(DilemmaTemplate template, List<Region> all) {
        switch (template.getSubject()) {
            case HOTTEST:
                return pickMostInsurgentRegion(all);
            case GARRISONED:
                return pickGarrisonedRegion(all);
            case WEAKEST: {
                Region weakest = null;
                for (Region region : all) {
                    if (weakest == null || region.getStability() < weakest.getStability()) {
                        weakest = region;
                    }
                }
                return weakest;
            }
            case LARGEST: {
                Region largest = null;
                for (Region region : all) {
                    if (largest == null || region.getPopulation() > largest.getPopulation()) {
                        largest = region;
                    }
                }
                return largest;
            }
            case ANY:
            default:
                return all.get(random.nextInt(all.size()));
        }
    }

    /**
     * Answers the pending dilemma by running its option's declared effects.
     *
     * <p>This was a switch with eight branches, one per (dilemma, option) pair, and it is the reason
     * there were only ever four dilemmas. It is now the same code for every dilemma in the catalogue
     * and every one added later.</p>
     */
    private void applyDilemmaChoice(int optionIndex) {
        if (pendingDilemma == null || status.isGameOver()) {
            return;
        }
        DilemmaTemplate template = DilemmaCatalog.byId(pendingDilemma.getTemplateId());
        if (template == null) {
            // A save naming a dilemma this build no longer has. Clear it rather than deadlock the
            // campaign: a pending dilemma blocks both orders and day advancement.
            LOG.warning("Unknown dilemma template: " + pendingDilemma.getTemplateId());
            pendingDilemma = null;
            publishSnapshot(new ArrayList<LogEntry>());
            return;
        }
        if (optionIndex < 0 || optionIndex >= template.getOptionCount()) {
            return;
        }
        DilemmaTemplate.Option option = template.getOptions().get(optionIndex);
        if (treasury < option.getTreasuryCost()) {
            return; // The UI disables unaffordable options; the engine stays authoritative.
        }
        final Region subject = regions.get(pendingDilemma.getRegionId());
        if (subject == null) {
            pendingDilemma = null;
            return;
        }
        treasury -= option.getTreasuryCost();

        final List<Region> all = new ArrayList<>(regions.values());
        EffectInterpreter.apply(option.getEffects(), new EffectInterpreter.World() {
            @Override
            public Region subjectRegion() {
                return subject;
            }

            @Override
            public Region hottestRegion() {
                return pickMostInsurgentRegion(all);
            }

            @Override
            public Advisor advisor() {
                return advisor;
            }

            @Override
            public void changeTreasury(double delta) {
                treasury = Math.max(0.0, treasury + delta);
            }

            @Override
            public void changeTrust(double delta) {
                // GameEngine.this is required: inside this anonymous class an unqualified
                // changeAdvisorTrust would resolve to nothing but itself.
                GameEngine.this.changeAdvisorTrust(delta);
            }

            @Override
            public void changeAuthority(double delta) {
                GameEngine.this.changeAdvisorAuthority(delta);
            }
        });

        for (DilemmaTemplate.FollowUp followUp : option.getFollowUps()) {
            if (followUp.getChance() >= 1.0 || random.nextDouble() < followUp.getChance()) {
                scheduleDelayed(followUp.getKind(), subject.getId(),
                        followUp.getMinDays(), followUp.getExtraDays());
            }
        }

        List<LogEntry> events = new ArrayList<>(1);
        events.add(new LogEntry(LogEntry.Kind.NARRATIVE_NEUTRAL, day,
                option.getEffectKey(), "0", subject.getNameKey()));
        awardExperience(XP_PER_DILEMMA);
        pendingDilemma = null;
        publishSnapshot(events);
    }

    /**
     * The insurgencies take their turn.
     *
     * <p>Placed before the insurgency phase so a faction's recruitment and attacks are part of the
     * same day the growth formula then resolves, rather than landing a day late.</p>
     */
    /**
     * Recomputes supply, then ages the cut routes.
     *
     * <p>Runs before the faction and insurgency phases so a route cut yesterday is already
     * throttling suppression today, rather than a day late.</p>
     */
    private void runSupplyPhase() {
        List<Region> all = new ArrayList<>(regions.values());
        SupplyNetwork.recompute(all, modifiers.get(ModifierKey.SUPPLY_RANGE_FLAT));
        for (Region region : all) {
            region.ageRoutes();
        }
    }

    /** Events that alter roads, ports and infrastructure make geography a live constraint. */
    private void runMapEventPhase(List<LogEntry> events) {
        if (random.nextDouble() >= 0.18 * campaignMode.getPaceMultiplier()) {
            return;
        }
        List<Region> all = new ArrayList<>(regions.values());
        Region target = all.get(random.nextInt(all.size()));
        int event = random.nextInt(4);
        if (event == 0 && !target.getAdjacentRegionIds().isEmpty()) {
            String neighbourId = target.getAdjacentRegionIds().get(
                    random.nextInt(target.getAdjacentRegionIds().size()));
            Region neighbour = regions.get(neighbourId);
            int days = 4 + random.nextInt(4);
            target.cutRoute(neighbourId, days);
            if (neighbour != null) neighbour.cutRoute(target.getId(), days);
            events.add(new NarrativeRecipe("map_bridge_destroyed", Tone.GRIM,
                    random.nextInt(1_000_000), target.getNameKey()).toLogEntry(day));
        } else if (event == 1) {
            target.setInfrastructure(target.getInfrastructure() + 8.0);
            events.add(new NarrativeRecipe("map_road_restored", Tone.HOPEFUL,
                    random.nextInt(1_000_000), target.getNameKey()).toLogEntry(day));
        } else if (event == 2 && target.getTerrain()
                == com.ccs.crisisdoctrine.model.Terrain.COAST) {
            target.closePort(5 + random.nextInt(5));
            events.add(new NarrativeRecipe("map_port_closed", Tone.TENSE,
                    random.nextInt(1_000_000), target.getNameKey()).toLogEntry(day));
        } else {
            target.setInfrastructure(target.getInfrastructure() - 6.0);
            events.add(new NarrativeRecipe("map_infrastructure_hit", Tone.GRIM,
                    random.nextInt(1_000_000), target.getNameKey()).toLogEntry(day));
        }
    }

    private void maybeDecapitateFaction(Region region, int killed, List<LogEntry> events) {
        String factionId = region.getInsurgentCell().getFactionId();
        Faction faction = factionId == null ? null : factions.get(factionId);
        if (faction == null || !faction.isLeaderAlive()
                || faction.getKnownLevel() < Faction.INTEL_IDENTIFIED || killed < 8
                || random.nextDouble() >= 0.22) {
            return;
        }
        LeaderTrait successor = LeaderTrait.values()[random.nextInt(LeaderTrait.values().length)];
        faction.replaceLeader(successor);
        faction.setHostility(faction.getHostility()
                + (successor == LeaderTrait.AGGRESSIVE ? 18.0 : 6.0));
        faction.setOrganization(faction.getOrganization() - 12.0);
        events.add(new NarrativeRecipe("leader_removed", Tone.TENSE, random.nextInt(1_000_000),
                faction.getNameKey(), faction.getLeaderName(), successor.name()).toLogEntry(day));
    }

    /**
     * The outside world's turn.
     *
     * <p>Runs before the faction phase so a sponsored insurgency has the money in hand on the same
     * day it is sent, rather than a day late.</p>
     */
    private void runDiplomacyPhase(List<LogEntry> events) {
        diplomacy.ageConsequences();
        DiplomacyPhase.run(new DiplomacyPhase.World() {
            @Override
            public List<Region> regions() {
                return new ArrayList<>(GameEngine.this.regions.values());
            }

            @Override
            public Map<String, Faction> factions() {
                return GameEngine.this.factions;
            }

            @Override
            public DiplomacyState diplomacy() {
                return GameEngine.this.diplomacy;
            }

            @Override
            public Rng rng() {
                return random;
            }

            @Override
            public long day() {
                return day;
            }

            @Override
            public int nationalStability() {
                return averagePercent(MetricAxis.STABILITY);
            }

            @Override
            public int nationalSupport() {
                return averagePercent(MetricAxis.SUPPORT);
            }

            @Override
            public int nationalCorruption() {
                return averagePercent(MetricAxis.CORRUPTION);
            }

            @Override
            public double treasury() {
                return treasury;
            }

            @Override
            public void onAgreementExpired(Agreement agreement) {
                // Removing the source is the whole cleanup: this is what the bag's per-source
                // tracking was built for.
                modifiers.removeSource(agreement.getModifierSourceId());
            }

            @Override public boolean canSponsor(String factionId) {
                return !republicDirector.isSponsorCut(factionId)
                        && !republicDirector.isAutonomous(factionId);
            }
        }, events);
    }

    /** Which national average a caller wants; avoids three nearly identical loops. */
    private enum MetricAxis { STABILITY, SUPPORT, CORRUPTION }

    private int averagePercent(MetricAxis axis) {
        if (regions.isEmpty()) {
            return 0;
        }
        double sum = 0.0;
        for (Region region : regions.values()) {
            switch (axis) {
                case STABILITY:
                    sum += region.getStability();
                    break;
                case SUPPORT:
                    sum += region.getPopulationSupport();
                    break;
                case CORRUPTION:
                default:
                    sum += region.getCorruption();
                    break;
            }
        }
        return (int) Math.round(sum / regions.size());
    }

    /** Signs a foreign agreement. Costs political capital, never action points. */
    public void requestAgreement(String agreementId) {
        runOnSimulationThread(() -> {
            if (status.isGameOver() || pendingDilemma != null || pendingPerkOffer != null) {
                return;
            }
            Agreement agreement = AgreementCatalog.byId(agreementId);
            if (agreement == null || diplomacy.hasAgreement(agreementId)) {
                return;
            }
            // Re-validated here: the panel was built from a snapshot and a day may have passed.
            if (politicalCapital < agreement.getCapitalCost()
                    || diplomacy.getAttitude(agreement.getPower())
                        < agreement.getRequiredAttitude()) {
                return;
            }
            politicalCapital -= agreement.getCapitalCost();
            diplomacy.signAgreement(agreementId, day + agreement.getTermDays());
            // Signing pleases the signatory and is noticed by its rivals.
            diplomacy.changeAttitude(agreement.getPower(), 12.0);
            for (ForeignPower other : ForeignPower.values()) {
                if (other != agreement.getPower()) {
                    diplomacy.changeAttitude(other, -4.0);
                }
            }
            rebuildModifiers();

            List<LogEntry> events = new ArrayList<>(1);
            events.add(entry(LogEntry.Kind.AGREEMENT_SIGNED, agreement.getNameKey()));
            awardExperience(XP_PER_DOCTRINE);
            publishSnapshot(events);
        });
    }

    private void runFactionPhase(List<LogEntry> events) {
        // Spread seeds unowned cells in neighbouring regions; without adoption a campaign would
        // slowly refill with anonymous insurgents, which is what factions replaced.
        FactionForge.adoptOrphanCells(new ArrayList<>(regions.values()), factions);

        FactionPhase.run(factions, new FactionPhase.World() {
            @Override
            public List<Region> regions() {
                return new ArrayList<>(GameEngine.this.regions.values());
            }

            @Override
            public Region regionById(String id) {
                return GameEngine.this.regions.get(id);
            }

            @Override
            public Rng rng() {
                return random;
            }

            @Override
            public long day() {
                return day;
            }

            @Override
            public void changeAdvisorAuthority(double delta) {
                // Qualified for the same reason as trust: unqualified, this calls itself.
                GameEngine.this.changeAdvisorAuthority(delta);
            }

            @Override
            public void changeAdvisorTrust(double delta) {
                // Must be qualified: the interface method has the same name as the engine's, so an
                // unqualified call here recurses into this override until the stack dies.
                GameEngine.this.changeAdvisorTrust(delta);
            }

            @Override
            public double modifier(ModifierKey key) {
                return modifiers.get(key);
            }

            @Override public boolean hasSettlement(String factionId) {
                return republicDirector.isCeasefireActive(factionId, day);
            }
        }, events);
    }

    private void runEconomyPhase(List<LogEntry> events) {
        double income = 0.0;
        double expenses = 0.0;
        for (Region region : regions.values()) {
            // Terrain scales income too: a port is worth more than a marsh at the same
            // infrastructure, which is what gives the map economic geography and not just
            // military geography.
            income += SimulationRules.regionIncome(
                    region.getResourceOutput(), region.getInfrastructure(), region.getCorruption())
                    * region.getTerrain().getIncomeFactor()
                    * (region.isPortClosed() ? 0.45 : 1.0);
            expenses += region.getBudgetPerTick();
            if (region.hasGarrison()) {
                expenses += modifiers.scale(ModifierKey.UPKEEP_MULT,
                        region.getGarrison().getUpkeepPerTick());
            }
        }
        if (diplomacy.getMarketBlockedDays() > 0) {
            income *= 0.65;
        }
        if (diplomacy.getAidSuspendedDays() > 0) {
            expenses += 18.0;
        }
        income = modifiers.scale(ModifierKey.INCOME_MULT,
                modifiers.offset(ModifierKey.INCOME_FLAT, income));
        expenses = modifiers.scale(ModifierKey.EXPENSES_MULT, expenses);
        // Servicing what is already owed is an expense like any other.
        expenses += debt * DEBT_INTEREST_RATE;

        double balance = treasury + income - expenses;
        if (balance >= 0.0) {
            treasury = balance;
            // Spare money pays down the debt rather than piling up, so recovery is automatic once
            // the books balance.
            double repayment = Math.min(debt, balance * DEBT_REPAY_SHARE);
            treasury -= repayment;
            debt -= repayment;
        } else {
            // Previously: treasury = max(0, ...), which silently forgave anything unpayable. The
            // state could run an army it could not fund, indefinitely, with no consequence at all.
            treasury = 0.0;
            debt += -balance * (1.0 + DEBT_PENALTY_RATE);
            if (!inDefault && debt > DEFAULT_THRESHOLD) {
                inDefault = true;
                changeAdvisorAuthority(DEFAULT_AUTHORITY_HIT);
                modifiers.add(DEFAULT_SOURCE, ModifierKey.ORDER_COST_MULT, 0.30);
                modifiers.add(DEFAULT_SOURCE, ModifierKey.INCOME_MULT, -0.15);
                events.add(entry(LogEntry.Kind.TREASURY_DEFAULT,
                        String.valueOf(Math.round(debt))));
            }
        }
        if (inDefault && debt < DEFAULT_THRESHOLD * 0.5) {
            inDefault = false;
            modifiers.removeSource(DEFAULT_SOURCE);
            events.add(entry(LogEntry.Kind.TREASURY_RECOVERED));
        }

        double capitalGain = modifiers.scale(ModifierKey.POLITICAL_CAPITAL_MULT,
                modifiers.offset(ModifierKey.POLITICAL_CAPITAL_FLAT,
                        POLITICAL_CAPITAL_PER_DAY * campaignMode.getPaceMultiplier()
                                * (campaignMode == CampaignMode.IRONMAN ? 1.3 : 1.0)
                                + advisor.getAuthority() * POLITICAL_CAPITAL_PER_AUTHORITY));
        politicalCapital = Math.max(0.0, politicalCapital + capitalGain);
        events.add(entry(LogEntry.Kind.ECONOMY,
                String.valueOf(Math.round(income)),
                String.valueOf(Math.round(expenses)),
                String.valueOf(Math.round(treasury))));
        if (treasury <= 0.0) {
            events.add(entry(LogEntry.Kind.TREASURY_EMPTY));
            advisor.changeResolve(-2.0);
            if (!treasuryQuoteTold) {
                treasuryQuoteTold = true;
                events.add(entry(LogEntry.Kind.QUOTE, "speaker_fin", "quote_fin_empty"));
            }
        }
    }

    /**
     * The daily random event, now narrated by a generated recipe rather than a fixed sentence.
     *
     * <p>Each outcome names a template family and supplies a variant seed; the phrasing is chosen
     * per locale at render time. So the same scandal reads differently on different days, and adding
     * more phrasings is a resource change with no code behind it.</p>
     *
     * <p>Also fixes a silent hole: the ambush and defection branches could apply nothing at all (no
     * garrison anywhere; too few fighters to lose), and the 40% roll then produced a completely
     * empty day with no journal line — indistinguishable from the roll having failed. Both now fall
     * back to an outcome that always applies.</p>
     */
    private void maybeRunRandomEvent(List<LogEntry> events) {
        if (random.nextDouble() >= DAILY_EVENT_CHANCE * campaignMode.getPaceMultiplier()) {
            return;
        }
        List<Region> all = new ArrayList<>(regions.values());
        Region region = all.get(random.nextInt(all.size()));
        long variant = random.nextInt(1_000_000);

        switch (random.nextInt(5)) {
            case 0:
                region.setCorruption(region.getCorruption() + SCANDAL_CORRUPTION);
                changeAdvisorAuthority(SCANDAL_AUTHORITY);
                events.add(narrate("scandal", Tone.GRIM, variant, region));
                break;
            case 1:
                region.setPopulationSupport(region.getPopulationSupport() + AID_SUPPORT);
                events.add(narrate("aid", Tone.HOPEFUL, variant, region));
                break;
            case 2: {
                List<Region> hostile = new ArrayList<>();
                for (Region candidate : all) {
                    if (!republicDirector.isCeasefireActive(candidate.getInsurgentCell().getFactionId(), day)) {
                        hostile.add(candidate);
                    }
                }
                Region garrisoned = pickGarrisonedRegion(hostile);
                if (garrisoned == null) {
                    // Nothing to ambush. Fall through to funding, which always applies.
                    fundInsurgents(all, variant, events);
                    break;
                }
                Army army = garrisoned.getGarrison();
                army.setUnitCount(Math.max(1, army.getUnitCount() - 1));
                advisor.changeResolve(AMBUSH_RESOLVE);
                events.add(narrate("ambush", Tone.GRIM, variant, garrisoned));
                break;
            }
            case 3:
                fundInsurgents(all, variant, events);
                break;
            case 4:
            default: {
                Region contested = pickMostInsurgentRegion(all);
                if (contested.getInsurgentCell().getFighters() <= DEFECTION_FIGHTERS) {
                    // Too few fighters for anyone to defect. Fall through rather than go silent.
                    fundInsurgents(all, variant, events);
                    break;
                }
                contested.getInsurgentCell().setFighters(
                        contested.getInsurgentCell().getFighters() - DEFECTION_FIGHTERS);
                advisor.changeResolve(DEFECTION_RESOLVE);
                events.add(narrate("defection", Tone.HOPEFUL, variant, contested));
                break;
            }
        }
    }

    private void fundInsurgents(List<Region> all, long variant, List<LogEntry> events) {
        List<Region> hostile = new ArrayList<>();
        for (Region candidate : all) {
            if (!republicDirector.isCeasefireActive(candidate.getInsurgentCell().getFactionId(), day)
                    && !republicDirector.isSponsorCut(candidate.getInsurgentCell().getFactionId())) {
                hostile.add(candidate);
            }
        }
        if (hostile.isEmpty()) return;
        Region hottest = pickMostInsurgentRegion(hostile);
        InsurgentCell cell = hottest.getInsurgentCell();
        cell.setFunding(modifiers.scale(ModifierKey.INSURGENT_FUNDING_MULT,
                cell.getFunding() + EVENT_FUNDING_BOOST));
        events.add(narrate("funding", Tone.TENSE, variant, hottest));
    }

    /** Builds a generated dispatch about one region. */
    private LogEntry narrate(String templateId, Tone tone, long variant, Region region) {
        return new NarrativeRecipe(templateId, tone, variant, region.getNameKey())
                .toLogEntry(day);
    }

    private Region pickGarrisonedRegion(List<Region> all) {
        List<Region> garrisoned = new ArrayList<>();
        for (Region region : all) {
            if (region.hasGarrison()) {
                garrisoned.add(region);
            }
        }
        return garrisoned.isEmpty() ? null : garrisoned.get(random.nextInt(garrisoned.size()));
    }

    private Region pickMostInsurgentRegion(List<Region> all) {
        Region hottest = all.get(0);
        for (Region region : all) {
            if (region.getInsurgentPresence() > hottest.getInsurgentPresence()) {
                hottest = region;
            }
        }
        return hottest;
    }

    private void runInsurgencyPhase(List<LogEntry> events) {
        // Collect cross-region spread first, apply after the loop: update order must not
        // decide which neighbour gets infected today.
        Map<String, Double> spreadDeltas = new HashMap<>();
        Map<String, String> spreadSources = new HashMap<>();

        for (Region region : regions.values()) {
            InsurgentCell cell = region.getInsurgentCell();
            // A signed settlement suspends combat and spread, including ambient recruitment.
            if (republicDirector.isCeasefireActive(cell.getFactionId(), day)) continue;
            double suppression = effectiveSuppression(region);

            // Insurgent logistics: presence generates funding, funding decays. After the
            // attrition beat, foreign backers add a steady drip to every active cell.
            double foreignDrip = attritionActive && cell.isActive()
                    && !republicDirector.isSponsorCut(cell.getFactionId()) ? ATTRITION_FUNDING_PER_DAY : 0.0;
            cell.setFunding(cell.getFunding()
                    + region.getInsurgentPresence() * INSURGENT_FUNDING_PER_PRESENCE
                    + foreignDrip
                    - INSURGENT_FUNDING_DECAY);

            // Recruitment feeds on discontent, saturates as the region fills up;
            // suppression causes casualties. Difficulty scales insurgent recruitment.
            // Terrain and the modifier bag both scale recruitment. Cover is worth fighters, which
            // is what stops rugged terrain from being merely poor; INSURGENT_RECRUITMENT_MULT is
            // where chapter pressure and the Security/Foreign doctrines actually land.
            double recruitmentPower = modifiers.scale(ModifierKey.INSURGENT_RECRUITMENT_MULT,
                    cell.getRecruitmentPower()
                            * difficulty.getInsurgencyFactor()
                            * (1.0 + region.getTerrain().getInsurgentDefenceBonus()));
            double discontent = 1.0 - region.getPopulationSupport() / 100.0;
            double headroom = 1.0 - region.getInsurgentPresence() / 100.0;
            int recruits = (int) Math.round(recruitmentPower * discontent * 2.0 * headroom);
            int casualties = (int) Math.round(suppression * 0.5);
            cell.setFighters(cell.getFighters() + recruits - casualties);

            if (region.hasGarrison() && casualties > 0) {
                region.getGarrison().gainExperience(ARMY_XP_GAIN_PER_COMBAT_TICK);
            }

            region.setInsurgentPresence(SimulationRules.nextInsurgentPresence(
                    region.getInsurgentPresence(),
                    recruitmentPower,
                    region.getCorruption(),
                    region.getPopulationSupport(),
                    suppression,
                    region.getInfrastructure()));

            if (SimulationRules.spreadsToNeighbours(region.getInsurgentPresence())) {
                for (String neighbourId : region.getAdjacentRegionIds()) {
                    spreadDeltas.merge(neighbourId, SimulationRules.SPREAD_PER_TICK, Double::sum);
                    spreadSources.put(neighbourId, region.getNameKey());
                }
            }
        }

        for (Map.Entry<String, Double> spread : spreadDeltas.entrySet()) {
            Region neighbour = regions.get(spread.getKey());
            if (neighbour == null) {
                continue;
            }
            if (republicDirector.isCeasefireActive(neighbour.getInsurgentCell().getFactionId(), day)) continue;
            neighbour.setInsurgentPresence(neighbour.getInsurgentPresence() + spread.getValue());
            InsurgentCell cell = neighbour.getInsurgentCell();
            if (!cell.isActive()) {
                cell.setFighters(5); // A seed cell takes root — worth a headline.
                events.add(entry(LogEntry.Kind.SPREAD,
                        spreadSources.get(spread.getKey()), neighbour.getNameKey()));
            }
        }
    }

    private void runStabilityPhase() {
        for (Region region : regions.values()) {
            double suppression = effectiveSuppression(region);
            region.setStability(SimulationRules.nextStability(
                    region.getStability(),
                    region.getBudgetPerTick(),
                    region.getCorruption(),
                    region.getInsurgentPresence(),
                    suppression));
            region.setPopulationSupport(SimulationRules.nextPopulationSupport(
                    region.getPopulationSupport(), region.getStability(), region.getCorruption()));
            region.setCorruption(SimulationRules.nextCorruption(
                    region.getCorruption(), region.getBudgetPerTick()));
            if (region.getRegionalFigure() != null && region.getRegionalFigure().getRole()
                    == com.ccs.crisisdoctrine.model.RegionalFigure.Role.BROKER) {
                region.setCorruption(region.getCorruption() + 0.35);
            }
        }
    }

    /** Narrates morning-to-evening threshold crossings and applies advisor consequences. */
    private void narrateCrossingsAndDriftAdvisor(Map<String, double[]> morning, List<LogEntry> events) {
        double supportSum = 0.0;
        for (Region region : regions.values()) {
            double[] before = morning.get(region.getId());
            double stabilityBefore = before[0];
            double insurgencyBefore = before[1];

            if (insurgencyBefore < INSURGENCY_RISE_THRESHOLD
                    && region.getInsurgentPresence() >= INSURGENCY_RISE_THRESHOLD) {
                events.add(entry(LogEntry.Kind.INSURGENCY_RISE, region.getNameKey(),
                        String.valueOf(region.getInsurgentPresencePercent())));
            }
            if (insurgencyBefore > INSURGENCY_FALL_THRESHOLD
                    && region.getInsurgentPresence() <= INSURGENCY_FALL_THRESHOLD) {
                events.add(entry(LogEntry.Kind.INSURGENCY_FALL, region.getNameKey(),
                        String.valueOf(region.getInsurgentPresencePercent())));
                awardExperience(XP_INSURGENCY_BROKEN);
            }
            if (stabilityBefore > STABILITY_COLLAPSE_THRESHOLD
                    && region.getStability() <= STABILITY_COLLAPSE_THRESHOLD) {
                events.add(entry(LogEntry.Kind.REGION_COLLAPSE, region.getNameKey(),
                        String.valueOf(region.getStabilityPercent())));
                changeAdvisorAuthority(AUTHORITY_PER_COLLAPSED_REGION);
                advisor.changeResolve(RESOLVE_PER_COLLAPSED_REGION);
            }
            if (stabilityBefore < STABILITY_RECOVERED_THRESHOLD
                    && region.getStability() >= STABILITY_RECOVERED_THRESHOLD) {
                events.add(entry(LogEntry.Kind.REGION_STABILIZED, region.getNameKey(),
                        String.valueOf(region.getStabilityPercent())));
                changeAdvisorAuthority(AUTHORITY_PER_STABILIZED_REGION);
                advisor.changeResolve(RESOLVE_PER_STABILIZED_REGION);
                awardExperience(XP_REGION_STABILIZED);
            }
            supportSum += region.getPopulationSupport();
        }
        double nationalSupport = supportSum / Math.max(1, regions.size());
        advisor.changeTrust((nationalSupport - advisor.getTrust()) * TRUST_DRIFT_RATE);
    }

    /**
     * Evaluates how close the republic is to the edge — and only ends the campaign for one reason.
     *
     * <p>All three defeats used to be terminal and instant: cross a line for a single day and
     * {@code status.isGameOver()} froze the whole engine. Two of those lines are recoverable
     * situations rather than endings, so they are crisis states now:</p>
     *
     * <ul>
     *   <li><b>Collapsing stability</b> — emergency powers, not a game over. The state pushes back
     *       harder while it lasts and the journal says so. Recovering above the exit threshold ends
     *       it. Hysteresis between entry and exit is deliberate: a metric that oscillates around one
     *       line would otherwise fire the beat every other day.</li>
     *   <li><b>Overrun regions</b> — the insurgency holds ground, which is terrible and survivable.
     *       It escalates rather than terminating.</li>
     *   <li><b>Authority at zero</b> — the one true ending. The cabinet dismisses you; there is no
     *       campaign left to play because the player character is gone.</li>
     * </ul>
     *
     * <p>Victory is likewise no longer a full stop: securing the republic is an accolade, the
     * chapter turns over, and the campaign continues. A game that ends when you win cannot be
     * endless.</p>
     */
    /**
     * Works out what this campaign is losing to, and warns twice before it happens.
     *
     * <p>Run once a day, after every phase has moved the world. The order matters: the trend has to
     * be measured against yesterday's published numbers, so this sits after the phases and before
     * the snapshot that carries its result.</p>
     *
     * <h2>Why two warnings</h2>
     *
     * <p>A single warning at the threshold is decoration — by the time average stability is at the
     * emergency line there is nothing a one-action day can do about it. The far warning fires with a
     * fortnight of projected room, which is enough time to change a posture, adopt a doctrine or
     * garrison a region; the near warning fires when the remaining choice is which loss to take.</p>
     */
    private void updatePressure(List<LogEntry> events) {
        double avgStability = averageStability();
        double authority = advisor.getAuthority();

        authorityTrend = smoothTrend(authorityTrend, lastAuthority, authority);
        stabilityTrend = smoothTrend(stabilityTrend, lastAvgStability, avgStability);
        debtTrend = smoothTrend(debtTrend, lastDebt, debt);
        lastAuthority = authority;
        lastAvgStability = avgStability;
        lastDebt = debt;

        Pressure worst = Pressure.NONE;
        // Authority is the only terminal condition, so it is measured against zero itself.
        worst = closer(worst, project(Pressure.Axis.AUTHORITY, authority, 0.0, authorityTrend));
        // Stability is measured against the emergency line rather than against zero: that is the
        // point where the state stops being able to govern, and it is a real wired consequence.
        worst = closer(worst, project(Pressure.Axis.STABILITY, avgStability,
                EMERGENCY_ENTER_STABILITY, stabilityTrend));
        // Debt climbs, so the sign is inverted: the distance shrinks as the figure grows.
        worst = closer(worst, project(Pressure.Axis.DEBT, DEFAULT_THRESHOLD - debt, 0.0,
                -debtTrend));

        // Partition is projected on a trend like the others rather than reported as "two regions
        // left". Mixing units broke this: a raw region count landed in the same field as a day
        // count, so one lost region read as "two days" in the journal and outranked every genuine
        // trend, latching the critical warning on day 13 of every campaign.
        double overrun = overrunRegions();
        partitionTrend = smoothTrend(partitionTrend, lastOverrun, overrun);
        lastOverrun = overrun;
        worst = closer(worst, project(Pressure.Axis.PARTITION,
                DEFEAT_OVERRUN_REGIONS - overrun, 0.0, -partitionTrend));

        pressure = worst;
        narrateWarnings(worst, events);
    }

    private double smoothTrend(double current, double previous, double now) {
        if (Double.isNaN(previous)) {
            return 0.0; // First day: no trend exists yet, and inventing one warns about nothing.
        }
        return current * TREND_SMOOTHING + (now - previous) * (1.0 - TREND_SMOOTHING);
    }

    /**
     * Days until {@code value} reaches {@code floor}, or a non-pressing result.
     *
     * <p>Returns {@link Pressure#NONE} when the trend is flat or improving. An axis that is not
     * getting worse is not pressure, however bad its absolute reading — a republic sitting at
     * stability 20 and climbing does not need to be told it is dying.</p>
     */
    private static Pressure project(Pressure.Axis axis, double value, double floor, double trend) {
        double distance = value - floor;
        if (distance <= 0.0) {
            return new Pressure(axis, 0, value);
        }
        if (trend >= -0.01) {
            return Pressure.NONE;
        }
        int days = (int) Math.ceil(distance / -trend);
        if (days > Pressure.HORIZON_DAYS) {
            return Pressure.NONE;
        }
        return new Pressure(axis, days, value);
    }

    private static Pressure closer(Pressure a, Pressure b) {
        if (!b.isPressing()) {
            return a;
        }
        if (!a.isPressing()) {
            return b;
        }
        return b.getDaysLeft() < a.getDaysLeft() ? b : a;
    }

    private void narrateWarnings(Pressure now, List<LogEntry> events) {
        if (!now.isPressing()) {
            return;
        }
        Pressure.Axis axis = now.getAxis();
        if (now.getDaysLeft() <= 0) {
            // Already at or past the line. "About 0 days from ending this" is both awkward and
            // untrue; what is true is that the threshold has been crossed.
            if (nearWarned.add(axis)) {
                events.add(entry(LogEntry.Kind.PRESSURE_BREACHED, axis.getNameKey(),
                        String.valueOf(Math.round(now.getValue()))));
            }
            return;
        }
        if (now.getDaysLeft() <= Pressure.WARN_NEAR_DAYS) {
            if (nearWarned.add(axis)) {
                events.add(entry(LogEntry.Kind.PRESSURE_CRITICAL, axis.getNameKey(),
                        String.valueOf(now.getDaysLeft()),
                        String.valueOf(Math.round(now.getValue()))));
            }
            return;
        }
        if (now.getDaysLeft() <= Pressure.WARN_FAR_DAYS && farWarned.add(axis)) {
            events.add(entry(LogEntry.Kind.PRESSURE_WARNING, axis.getNameKey(),
                    String.valueOf(now.getDaysLeft()),
                    String.valueOf(Math.round(now.getValue()))));
        }
    }

    /**
     * Clears a warning latch once an axis has genuinely recovered.
     *
     * <p>Without this the warnings fire once per campaign: a player who pulls stability back from
     * the brink and later slides again would get no second warning, which is the run where one is
     * most useful.</p>
     */
    private void relaxWarnings() {
        if (!pressure.isPressing()) {
            farWarned.clear();
            nearWarned.clear();
            return;
        }
        if (pressure.getDaysLeft() > Pressure.WARN_NEAR_DAYS) {
            nearWarned.remove(pressure.getAxis());
        }
        if (pressure.getDaysLeft() > Pressure.WARN_FAR_DAYS) {
            farWarned.remove(pressure.getAxis());
        }
    }

    private double averageStability() {
        double sum = 0.0;
        for (Region region : regions.values()) {
            sum += region.getStability();
        }
        return sum / Math.max(1, regions.size());
    }

    private int overrunRegions() {
        int overrun = 0;
        for (Region region : regions.values()) {
            if (region.getInsurgentPresence() >= DEFEAT_OVERRUN_PRESENCE) {
                overrun++;
            }
        }
        return overrun;
    }

    private void evaluateEnding(List<LogEntry> events) {
        double stabilitySum = 0.0;
        int overrun = 0;
        boolean anyInsurgency = false;
        for (Region region : regions.values()) {
            stabilitySum += region.getStability();
            if (region.getInsurgentPresence() >= DEFEAT_OVERRUN_PRESENCE) {
                overrun++;
            }
            if (region.getInsurgentPresence() > VICTORY_MAX_INSURGENCY) {
                anyInsurgency = true;
            }
        }
        double avgStability = stabilitySum / Math.max(1, regions.size());

        // The only terminal condition: no advisor, no campaign.
        if (advisor.getAuthority() <= 0.0) {
            status = GameStatus.DEFEAT_AUTHORITY;
            events.add(entry(LogEntry.Kind.DEFEAT_AUTHORITY));
            // The defeat line said the campaign was over and nothing about why. A losing run should
            // be able to answer that from its own journal, with the figures that decided it.
            events.add(entry(LogEntry.Kind.DEFEAT_POST_MORTEM,
                    String.valueOf(day),
                    String.valueOf(Math.round(averageStability())),
                    String.valueOf(overrunRegions()),
                    String.valueOf(Math.round(debt))));
            return;
        }

        if (!emergencyActive && avgStability < EMERGENCY_ENTER_STABILITY) {
            emergencyActive = true;
            modifiers.add(EMERGENCY_SOURCE, ModifierKey.ORDER_COST_MULT, -0.25);
            modifiers.add(EMERGENCY_SOURCE, ModifierKey.TRUST_GAIN_MULT, -0.30);
            events.add(entry(LogEntry.Kind.EMERGENCY_DECLARED));
        } else if (emergencyActive && avgStability >= EMERGENCY_EXIT_STABILITY) {
            emergencyActive = false;
            modifiers.removeSource(EMERGENCY_SOURCE);
            events.add(entry(LogEntry.Kind.EMERGENCY_LIFTED));
        }

        if (overrun >= DEFEAT_OVERRUN_REGIONS && !partitionWarned) {
            partitionWarned = true;
            events.add(entry(LogEntry.Kind.REGIONS_OVERRUN, String.valueOf(overrun)));
        } else if (overrun < DEFEAT_OVERRUN_REGIONS) {
            partitionWarned = false;
        }

        if (day >= VICTORY_MIN_DAY && !anyInsurgency
                && avgStability >= VICTORY_MIN_AVG_STABILITY && !securedThisChapter) {
            // An accolade, not a full stop.
            securedThisChapter = true;
            legacyScore += LEGACY_PER_SECURED_CHAPTER;
            politicalCapital += SECURED_CAPITAL_REWARD;
            // Securing a full campaign opens reconstruction while play continues.
            republicDirector.startRecovery(republicWorld);
            events.add(entry(LogEntry.Kind.REPUBLIC_SECURED, String.valueOf(legacyScore)));
        } else if (anyInsurgency) {
            securedThisChapter = false;
        }

        // A quick session always resolves at its announced deadline. It uses a lower bar than a
        // full pacification because the point is testing a strategy under pressure, not playing a
        // shortened campaign that demands the same total cleanup.
        if (campaignMode == CampaignMode.QUICK && day >= campaignMode.getTargetDays()
                && !status.isGameOver()) {
            if (republic.scenario != CampaignScenario.STANDARD && !republic.objectiveCompleted) {
                status = GameStatus.DEFEAT_OBJECTIVE;
                events.add(entry(LogEntry.Kind.DEFEAT_OBJECTIVE, republic.scenario.getObjectiveKey()));
            } else if (avgStability >= 45.0 && overrun < DEFEAT_OVERRUN_REGIONS) {
                status = chooseVictoryStatus(avgStability);
                events.add(entry(victoryKind(status), String.valueOf(legacyScore)));
            } else {
                status = GameStatus.DEFEAT_STABILITY;
                events.add(entry(LogEntry.Kind.DEFEAT_STABILITY));
            }
        }
    }

    private GameStatus chooseVictoryStatus(double avgStability) {
        double armyPressure = 0.0;
        for (Region region : regions.values()) {
            armyPressure += region.hasGarrison() ? 1.0 : 0.0;
        }
        double averageArmyCoverage = armyPressure / Math.max(1, regions.size());

        double diplomacyAverage = 0.0;
        for (ForeignPower power : ForeignPower.values()) {
            diplomacyAverage += diplomacy.getAttitude(power);
        }
        diplomacyAverage /= Math.max(1, ForeignPower.values().length);

        double treasuryHealth = treasury - debt;

        if (averageArmyCoverage >= 0.75 && avgStability >= 80.0) {
            return GameStatus.VICTORY_MILITARY;
        }
        if (diplomacyAverage >= 35.0) {
            return GameStatus.VICTORY_DIPLOMATIC;
        }
        if (treasuryHealth >= 2500.0 && debt <= 0.0) {
            return GameStatus.VICTORY_ECONOMIC;
        }
        return GameStatus.VICTORY_POLITICAL;
    }

    private LogEntry.Kind victoryKind(GameStatus status) {
        switch (status) {
            case VICTORY_MILITARY:
                return LogEntry.Kind.VICTORY_MILITARY;
            case VICTORY_ECONOMIC:
                return LogEntry.Kind.VICTORY_ECONOMIC;
            case VICTORY_DIPLOMATIC:
                return LogEntry.Kind.VICTORY_DIPLOMATIC;
            case VICTORY_POLITICAL:
            default:
                return LogEntry.Kind.VICTORY_POLITICAL;
        }
    }

    // ------------------------------------------------------------------
    // Publishing
    // ------------------------------------------------------------------

    private LogEntry entry(LogEntry.Kind kind, String... args) {
        return new LogEntry(kind, day, args);
    }

    private void publishSnapshot(List<LogEntry> events) {
        if (status.isGameOver() && republic.chronicle.stream()
                .noneMatch(item -> "republic_chronicle_ending".equals(item.key))) {
            republic.chronicle.add(new RepublicState.ChronicleEntry(day, "republic_chronicle_ending",
                    "republic_outcome_" + status.name().toLowerCase(java.util.Locale.ROOT),
                    String.valueOf(day), String.valueOf(Math.round(averageStability())),
                    String.valueOf(Math.round(debt))));
            while (republic.chronicle.size() > 160) republic.chronicle.remove(0);
        }
        republicDirector.updateBriefing(republicWorld);
        republicDirector.recordHistory(republicWorld);
        List<LogEntry> publishedEvents = new ArrayList<>(events);
        int first = lastPublishedChronicle == null ? 0
                : republic.chronicle.indexOf(lastPublishedChronicle) + 1;
        for (int i = first; i < republic.chronicle.size(); i++) {
            RepublicState.ChronicleEntry item = republic.chronicle.get(i);
            String[] args = new String[item.args.length + 1];
            args[0] = item.key;
            System.arraycopy(item.args, 0, args, 1, item.args.length);
            publishedEvents.add(new LogEntry(LogEntry.Kind.REPUBLIC_EVENT, item.day, args));
        }
        if (!republic.chronicle.isEmpty()) {
            lastPublishedChronicle = republic.chronicle.get(republic.chronicle.size() - 1);
        }
        List<Region> copies = new ArrayList<>(regions.size());
        for (Region region : regions.values()) {
            copies.add(region.copy());
        }
        GameState snapshot = new GameState(day, treasury, armiesInReserve, copies,
                new ArrayList<>(factions.values()),
                advisor.copy(), actionPointsLeft, status, pendingDilemma, pendingPerkOffer,
                politicalCapital, doctrines, debt, posture, canChangePosture(), diplomacy,
                modifiers.get(ModifierKey.ORDER_COST_MULT), cheats, cheatsUsed, pressure, republic, publishedEvents);
        Listener currentListener = listener;
        if (currentListener != null) {
            currentListener.onGameStateUpdated(snapshot);
        }
        Consumer<SaveData> sink = saveSink;
        if (sink != null) {
            sink.accept(captureSave(snapshot.getRegions(), snapshot.getFactions()));
        }
    }

    /** Captures mutable save fields on the simulation thread; encoding happens on I/O. */
    private SaveData captureSave(List<Region> regionCopies, List<Faction> factionCopies) {
        CampaignCodec.CampaignSave save = new CampaignCodec.CampaignSave();
        save.day = day;
        save.treasury = treasury;
        save.armiesInReserve = armiesInReserve;
        save.nextArmyOrdinal = nextArmyOrdinal;
        save.actionPointsLeft = actionPointsLeft;
        save.status = status;
        save.attritionActive = attritionActive;
        save.lastDilemmaDay = lastDilemmaDay;
        save.deployQuoteTold = deployQuoteTold;
        save.treasuryQuoteTold = treasuryQuoteTold;
        save.archetype = archetype;
        save.difficulty = difficulty;
        save.campaignMode = campaignMode;
        save.republic = new RepublicState(republic);
        save.advisor = advisor.copy();
        save.hasSeed = true;
        save.randomSeed = random.getSeed();
        save.rngDraws = random.getDraws();
        save.politicalCapital = politicalCapital;
        save.chapter = chapter;
        save.emergencyActive = emergencyActive;
        save.legacyScore = legacyScore;
        save.debt = debt;
        save.inDefault = inDefault;
        save.cheats = CampaignCodec.encodeCheats(cheats);
        save.cheatsUsed = cheatsUsed;
        save.posture = posture.name();
        for (ForeignPower power : ForeignPower.values()) {
            save.attitudes.put(power.name(), diplomacy.getAttitude(power));
            String sponsored = diplomacy.getSponsoredFaction(power);
            if (sponsored != null) {
                save.sponsorships.put(power.name(), sponsored);
            }
            if (diplomacy.isSponsorshipExposed(power)) {
                save.exposedSponsors.add(power.name());
            }
        }
        save.agreements.putAll(diplomacy.getActiveAgreements());
        save.internationalPressure = diplomacy.getInternationalPressure();
        save.marketBlockedDays = diplomacy.getMarketBlockedDays();
        save.aidSuspendedDays = diplomacy.getAidSuspendedDays();
        save.securityGuaranteeDays = diplomacy.getSecurityGuaranteeDays();
        save.espionageNetworkDays = diplomacy.getEspionageNetworkDays();
        save.postureChangedDay = postureChangedDay;
        save.ownedDoctrineIds.addAll(doctrines.getOwnedIds());
        save.lockedOutDoctrineIds.addAll(doctrines.getLockedOutIds());
        if (pendingDilemma != null) {
            save.pendingDilemmaId = pendingDilemma.getTemplateId();
            save.pendingDilemmaRegionId = pendingDilemma.getRegionId();
        }
        save.pendingPerkOffer = pendingPerkOffer;
        save.delayedEvents.addAll(delayedEvents);
        return new SaveData(save, regionCopies, factionCopies);
    }
}
