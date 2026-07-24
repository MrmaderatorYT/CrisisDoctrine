# Crisis Doctrine — Architecture

A turn-based **text RPG** for Android: you play the Emergency Advisor of the fictional republic of Veridia, reading a narrative campaign journal and issuing orders through choice buttons — Hearts-of-Iron-style national management crossed with Rebel-Inc-style counter-insurgency, told entirely in prose. Java + XML views, MVVM, with the simulation fully decoupled from the UI.

## 1. Module map

```
com.ccs.crisisdoctrine
├── model/                     Pure data. Zero Android imports.
│   ├── Region.java            Stability, insurgent presence, infrastructure, resources,
│   │                          corruption, support, budget, garrison, adjacency.
│   ├── Army.java              Government garrison: units, experience, suppression, upkeep.
│   ├── InsurgentCell.java     Fighters + funding → recruitment power per region.
│   ├── Advisor.java           The player character: Authority, Trust, Resolve.
│   ├── PolicyDecision.java    Orders: cost, effects, stat gates and stat consequences.
│   ├── GameCommand.java       Immutable (decision, targetRegionId) pair.
│   ├── LogEntry.java          Language-neutral narrative event: Kind + args.
│   ├── DilemmaType.java       Story dilemmas: two options each, with treasury costs.
│   ├── PendingDilemma.java    An unanswered dilemma (type + target region).
│   ├── Perk.java              Advisor specializations (income, suppression, reform, outreach).
│   ├── PendingPerkOffer.java  A level-up reward: pick one of two perks.
│   ├── AdvisorArchetype.java  Campaign-start persona: General / Technocrat / Populist.
│   ├── Difficulty.java        Cadet / Advisor / Marshal: treasury + insurgency factor.
│   ├── GameStatus.java        RUNNING / VICTORY / three flavours of DEFEAT.
│   └── GameState.java         Immutable snapshot: regions, advisor, action points,
│                              status, pending dilemma/perk offer, step's LogEntries.
├── engine/                    The simulation. Zero Android imports → JVM-testable.
│   ├── SimulationRules.java   Every balance formula, as pure static functions.
│   ├── GameEngine.java        Turn pipeline, orders, random events, dilemmas with
│   │                          delayed consequences, timeline beats, progression,
│   │                          character quotes, win/loss, autosave hook.
│   ├── CampaignCodec.java     Line-based save format: encode / decode / apply.
│   └── WorldFactory.java      Opening scenario (6 regions of Veridia).
├── viewmodel/
│   └── GameViewModel.java     Owns the engine; accumulates the journal; drives the
│                              choice-panel state machine; LiveData everywhere.
└── ui/                        Rendering only. No game logic.
    ├── LogAdapter.java        RecyclerView adapter: LogEntry -> icon + localized prose.
    ├── RegionCardAdapter.java Horizontal dashboard of pixel-art region cards.
    ├── RegionArt.java         region id → landscape thumbnail drawable.
    ├── RegionNames.java       name keys (regions, perks) → localized strings.
    └── SoundManager.java      SoundPool wrapper over generated chiptune WAVs.
MainActivity.java              Pure View: status strip, dashboard, journal, choices, sfx.
```

The dependency rule points one way only: `ui → viewmodel → engine → model`. Nothing in `model/` or `engine/` knows Android exists, which is what lets whole campaigns run headlessly under JUnit (`GameEngineSmokeTest`) and in tuning scripts.

## 2. Class diagram and object interactions

```mermaid
classDiagram
    direction LR

    class MainActivity {
        +renderState(GameState)
        +renderJournal(List~LogEntry~)
        +renderChoices()
    }
    class LogAdapter {
        +resolveText(Context, LogEntry)$ String
    }
    class GameViewModel {
        -GameEngine engine
        -List~LogEntry~ journalEntries
        +LiveData~GameState~ gameState
        +LiveData~List~LogEntry~~ journal
        +LiveData~ChoicePanel~ choicePanel
        +issueOrder(PolicyDecision)
        +nextDay()
        +startNewCampaign()
    }
    class GameEngine {
        -ExecutorService simulationExecutor
        -Map~String,Region~ regions
        -Advisor advisor
        -int actionPointsLeft
        +requestOrder(GameCommand)
        +requestNextDay()
        -advanceDay()
    }
    class SimulationRules {
        +nextStability()$ double
        +nextInsurgentPresence()$ double
        +regionIncome()$ double
    }
    class Region
    class Army
    class InsurgentCell
    class Advisor {
        +getOrdersPerDay() int
    }
    class PolicyDecision {
        <<enumeration>>
        +isUnlockedFor(Advisor) boolean
    }
    class LogEntry {
        <<immutable>>
        +Kind kind
        +String[] args
    }
    class GameState {
        <<immutable>>
        +getEvents() List~LogEntry~
    }

    MainActivity --> GameViewModel : observes LiveData
    MainActivity --> LogAdapter : submits journal
    GameViewModel --> GameEngine : requestOrder / requestNextDay
    GameEngine --> SimulationRules : applies formulas
    GameEngine --> Region : owns live world state
    GameEngine --> Advisor : owns player stats
    GameEngine ..> LogEntry : narrates steps
    GameEngine ..> GameState : publishes per step
    GameState o-- Region : deep copies
    GameState o-- LogEntry : step events
    Region o-- Army : garrison 0..1
    Region o-- InsurgentCell : always 1
    GameViewModel ..> GameCommand : creates
    GameCommand --> PolicyDecision
    PolicyDecision ..> Advisor : stat gates
```

Three flows tie these objects together. The **command flow**: a choice button → `GameViewModel.issueOrder()` → immutable `GameCommand` → `GameEngine.requestOrder()` resolves it immediately on the simulation thread (validating treasury, action points and the advisor's stat gates), emits an `ORDER_*` log entry and publishes a snapshot — the player reads the consequence of their choice at once, RPG-style. The **turn flow**: "Next day" → `advanceDay()` runs the day pipeline (§3) and publishes one snapshot carrying all of that day's narration. The **journal flow**: the ViewModel appends each snapshot's `events` to its accumulated list and posts it; `LogAdapter` turns language-neutral entries into localized prose at render time.

Armies and insurgents interact only indirectly, through region metrics: a garrison's `suppressionPower` raises stability and cuts insurgent presence and fighters each day; an `InsurgentCell`'s `recruitmentPower` — fed by discontent, corruption and funding — pushes presence up, which drags stability down and, above the spread threshold, seeds cells in adjacent regions. The advisor sits on top: `PolicyDecision` gates check Authority/Trust, and outcomes (stabilized regions, collapses, scandals, ambushes) feed back into Authority, Trust and Resolve — which in turn sets tomorrow's action points.

## 3. The turn

One turn = one in-game day. Orders resolve during the planning phase; then:

```java
private void advanceDay() {
    day++;                                   // DAY_HEADER entry
    runEconomyPhase(events);                 // income − budgets − upkeep; ECONOMY entry
    runTimelinePhase(events);                // scripted beats: days 10 / 25 / 50
    maybeRunRandomEvent(events);             // 40%: scandal / aid / ambush / funding / defection
    runInsurgencyPhase(events);              // recruitment, combat, presence, spread (SPREAD entries)
    runStabilityPhase();                     // stability, support drift, corruption creep
    narrateCrossingsAndDriftAdvisor(...);    // threshold narration + advisor consequences
    advisor.addExperience(XP_PER_DAY);       // survival XP
    evaluateEnding(events);                  // VICTORY / DEFEAT_* checks
    maybeSpawnDilemma(events);               // 30% (3-day cooldown): a story dilemma
    maybeOfferPerk(events);                  // banked level-ups become a two-perk offer
    actionPointsLeft = advisor.getOrdersPerDay();
    publishSnapshot(events);
}
```

The timeline phase gives the systemic sim a tension curve: day 10 a **coordinated offensive** reinforces the two hottest insurgencies; day 25 **parliamentary elections** convert national stability into Authority (won or lost); day 50 **war of attrition** — foreign money starts dripping into every active cell, a soft timer that punishes turtling. Progression rides the same loop: orders, dilemmas, broken insurgencies and stabilized regions grant XP; crossing a level threshold banks a perk point that `maybeOfferPerk` converts into a modal two-perk choice (Logistician +15% income, Field Commander +25% suppression, Reformer +50% development orders, Orator +50% trust gains). Perk effects are applied at four well-defined points in the engine (`policyEffectScale`, `effectiveSuppression`, income multiplier, `changeAdvisorTrust`), so adding a perk is one enum row plus one hook.

Dilemmas are the interactive-fiction layer: context-picked two-option story events (a truce offer from the hottest insurgency, a hostage crisis in a garrisoned region, a foreign aid package, a refugee column at the weakest region). A pending dilemma is **modal** — the engine refuses orders and day advancement until `resolveDilemma(option)` answers it — and every option trades across the axes the player already manages: treasury, insurgent strength, support, Authority, Trust, Resolve. Adding a new dilemma is one `DilemmaType` row, three `LogEntry.Kind`s, one effects branch and five strings per language.

Choices also **echo**: resolving a dilemma may schedule a `DelayedEvent` (an accepted truce later collapses 35% of the time or visibly holds; a paid ransom breeds a kidnapping wave; accepted foreign aid calls in its favours a week later; a turned-away refugee column fuels recruiters). `processDelayedConsequences` fires due events at dawn, so the journal reads as cause and effect days apart. Four named characters (defence and finance ministers, a colonel, the press secretary) comment on key beats via `QUOTE` entries — speaker key plus quote key, rendered with pixel portraits.

Campaign setup is data, not scenery: the chosen `AdvisorArchetype` sets starting Authority/Trust/Resolve (and the Technocrat's treasury bonus), and `Difficulty` sets the starting treasury plus a global multiplier on insurgent recruitment, applied at the two recruitment sites in the insurgency phase.

**Persistence** is engine-native: after every snapshot the engine feeds `CampaignCodec.encode(...)` into a save sink (the ViewModel writes it to `filesDir`, on an I/O executor). The codec is a line-based `key=value` format — every value is a number, an enum name or a region id, so no JSON dependency and no escaping; region lines carry only mutable state, and `fromSave` rebuilds the canonical world via `WorldFactory` before applying them. The ViewModel mirrors the recent journal to a second file; "Continue" restores both, and a finished campaign deletes its save.

Narration is threshold-based rather than a value dump: the engine remembers each region's morning values and emits an entry only when a line is crossed (insurgency above 60 / below 30, stability below 25 / above 70) — the journal reads like dispatches, not telemetry. Cross-region spread is collected first and applied after the loop, so region iteration order never decides which neighbour gets infected; a newly seeded region generates a SPREAD headline.

Endings: victory when every region's insurgent presence ≤ 5 and average stability ≥ 60 (after day 5); defeat when average stability < 15, when the advisor's authority hits 0, or when insurgents overrun 3+ regions at ≥ 90 presence.

## 4. Thread-safety model (single-writer principle)

All mutable world state — regions, treasury, advisor, action points — is touched only by the single-threaded `simulationExecutor`. Public `requestOrder`/`requestNextDay` post work to it and return immediately, so a heavy turn can never freeze the UI; the executor's FIFO queue serializes concurrent requests without a single lock. Inbound data crosses the boundary as immutable `GameCommand`s captured by the posted closures; outbound, the engine publishes immutable deep-copy `GameState` snapshots (regions, advisor and events all detached), and the ViewModel bridges them to the main thread with `LiveData.postValue()` — the one LiveData mutator that is legal off the main thread.

The one shared mutable structure outside the engine is the ViewModel's accumulated journal, appended from the simulation thread (engine events) and the main thread (on-demand situation reports); a small `synchronized` block guards it and each append posts a fresh copy of the list. Rotation is covered for free: the ViewModel (and the engine it owns) survives configuration changes, and the new Activity immediately receives the latest snapshot, the full journal and the current choice panel. `onCleared()` shuts the executor down; every posted task runs inside a catch-all with logging so one bad step cannot kill the queue.

## 5. Balance formulas and the RPG layer

All world tuning lives in `SimulationRules`, one constant per lever; values clamp to `[0, 100]`.

| Quantity | Formula (per day) |
|---|---|
| Stability | `S' = S + Budget·0.05 − Corruption·0.10 − Insurgency·0.08 + Suppression·0.06` |
| Insurgent presence | `I' = I + [Recruit·(0.5 + Discontent) + Corruption·0.03]·(1 − I/100) − Suppression·0.35 − Infra·0.02` |
| Region income | `Res · (0.2 + 0.8·Infra/100) · (1 − Corruption·0.004)` |
| Popular support | drifts 5%/day toward `30 + Stability·0.5 − Corruption·0.2` |
| Corruption | `C' = C + Budget·0.002 − 0.10` |
| Spread | presence > 60 adds 0.5/day to each neighbour and seeds a 5-fighter cell |
| Suppression | `units · 1.2 · (0.5 + experience)` |

The stability line is the design-spec core formula `S' = S + Budget×0.05 − Corruption×0.1`, extended with the terms that link the layers; insurgency growth is logistic (`×(1 − I/100)`) so hotspots accelerate while small, saturate near 100, and stay beatable.

The RPG layer sits in `Advisor` and `PolicyDecision`: sweeps need Authority 45 and cost Trust 8; anti-corruption needs Authority 30 and pays Authority 3; hearts-and-minds needs Trust 20 and pays Trust 5; withdrawing troops costs Authority 2. Stabilizing a region grants Authority +3 / Resolve +3, a collapse costs Authority 4 / Resolve 3, Trust drifts 10%/day toward national support, and Resolve sets the daily action points (1 / 2 / 3 below 30, below 70, above).

The arc was validated headlessly (seeded RNG, scripted players): a passive advisor loses on day ~34 (DEFEAT_STABILITY); competent play — garrisons, sweeps, anti-corruption — holds the republic indefinitely; and adding a mop-up doctrine (redeploying idle garrisons onto residual cells) wins on day ~29. Losing is easy, surviving is work, winning takes doctrine — and residual cells (a handful of fighters kept alive by corruption) make victory a deliberate final act, not a passive drift.

## 6. UI structure

The screen is a vertical `LinearLayout`: a status strip (day, treasury, national stability, Authority/Trust/Resolve, level, orders left, sound toggle — every value with a live contentDescription), the **region dashboard**, the campaign journal, and the choice panel. The dashboard is a horizontal strip of pixel-art region cards — procedurally generated 32×20 landscapes (`region_*.png`), name, stability/insurgency mini-bars, a tank badge for garrisons and a fist badge past 60% insurgency — and tapping a card opens the order panel for that region directly, replacing the old menu-driven region picker. Sound is a thin `SoundPool` layer over seven generated square-wave WAVs (`res/raw/sfx_*.wav`); each journal update plays the single most dramatic new entry's cue (defeat > victory > alert > setback > progress > new day > order blip), and the toggle lives in the status strip with its state in the ViewModel. The journal is a `RecyclerView` + `ListAdapter`; since the list is append-only and entries immutable, DiffUtil compares by reference and a new day re-binds nothing that already exists. Day headers are a second view type; entry color encodes category (setback red, progress green, own orders blue, dilemma prompts amber).

Every journal entry carries a 16×16 **pixel-art icon** (23 sprites in `drawable-nodpi/px_*.png`, authored as character grids and generated by script at ×8 scale, so the source of truth is editable text). Icons are chosen per `Kind` in `LogAdapter` — a tank for deployments, a burning ruin for collapses, a white flag for defections, an alert diamond for dilemmas — and are marked `importantForAccessibility="no"`: they are redundant with the prose, so TalkBack reads clean sentences, not icon noise. When a dilemma is pending, `MainActivity` replaces whatever choice panel is open with the two dilemma options (unaffordable ones disabled, costs from `DilemmaType`), which makes the modality visible as well as enforced.

`LogEntry` is the localization pivot: the engine never produces prose, only `Kind + args`; `LogAdapter.resolveText()` picks the `log_*` template for the current locale and runs every argument through `RegionNames`, which maps region name keys to localized names and passes numbers through untouched. Switching language re-renders the entire journal correctly — including entries generated before the switch.

The choice panel is a small state machine in the ViewModel (`MAIN → PICK_REGION → PICK_ORDER`, plus `GAME_OVER`): MainActivity renders it as dynamically created full-width `MaterialButton`s. Order buttons show cost inline, and a stat-locked order stays visible but disabled with the requirement in its label ("… — requires authority 45") — locked options that show their unlock condition are half the RPG.

## 7. Accessibility and localization

Choice buttons are real buttons — TalkBack gets label, disabled state and the cost via contentDescription for free. Status-strip values re-set their descriptions on every render ("Advisor authority 52 of 100"), the journal is ordinary focusable text, and locked orders read their requirement aloud as part of the label. Localization is complete for English (`values/strings.xml`) and Ukrainian (`values-uk/strings.xml`) — 68 strings each, placeholder-parity checked by script; all templates use positional placeholders so translations reorder freely.

## 8. Extension roadmap

Natural next modules, in rough order of value: save/load by serializing world + journal to JSON in `filesDir` from the simulation thread; a proper event deck (multi-stage narrative events with choices — the LogEntry/choice-panel machinery already supports it); advisor creation (starting stat trade-offs) and difficulty presets; more order types (negotiations, intelligence, curfews) as new `PolicyDecision` rows; achievements keyed on `GameStatus` and campaign length; and Room persistence + Hilt DI once the object graph grows past hand-wiring.
