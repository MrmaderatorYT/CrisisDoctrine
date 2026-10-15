# Crisis Doctrine — Architecture

A turn-based **text RPG** for Android: you play the Emergency Advisor of a republic coming apart,
reading a narrative journal and governing through choices. Hearts-of-Iron-style national management
crossed with counter-insurgency, told in prose. Java + XML views, MVVM, the simulation fully
decoupled from the UI.

> **This document is checked against the code.** The previous version described a generator script
> for the pixel art that no longer existed, which cost real time to discover. If something here
> disagrees with the source, the source is right and this file is a bug.

Java and XML views, with English and Ukrainian resources. The `tools/` validators check
all string files in each locale, including the republic feature's separate `republic.xml`.

---

## 1. Module map

```
com.ccs.crisisdoctrine
├── model/       Pure data. Zero Android imports.
├── engine/      The simulation. Zero Android imports → runs on a plain JVM.
├── viewmodel/   GameViewModel: owns the engine, derives everything the UI shows.
└── ui/          Rendering only. No game logic.
    └── model/   UI-facing value types (ChoiceOption, TextRef, TakeoverState…)
```

The dependency rule points one way: `ui → viewmodel → engine → model`. Nothing in `model/` or
`engine/` knows Android exists, which is what lets whole campaigns run headlessly.

### engine/

| | |
|---|---|
| `GameEngine` | The turn pipeline, orders, and the single simulation thread |
| `SimulationRules` | Region-level formulas, as pure static functions |
| `CampaignCodec` | Save format v5: line-based, named subfields, migrating |
| `RepublicDirector` | Branching crises, promises, figures, faction settlements, recovery and scenario objectives |
| `Rng` | Seeded randomness that counts its draws so a save can restore the stream |
| `WorldFactory` | The hand-authored six-region scenario (Veridia) |
| `WorldGenerator` · `NameForge` | Generated republics: positions, terrain, connected graph, invented names |
| `SupplyNetwork` | BFS from supply hubs; an unsupplied garrison projects a quarter strength |
| `DoctrineCatalog` · `DoctrineRules` | 25 doctrines across 5 branches, with prerequisites and exclusions |
| `DilemmaCatalog` · `EffectInterpreter` | 13 dilemmas as data; one interpreter applies their effects |
| `FactionForge` · `FactionPhase` | Named insurgencies with ideology, and their daily turn |
| `AgreementCatalog` · `DiplomacyPhase` | Four foreign powers, twelve agreements, covert sponsorship |
| `OrderRules` | The single authority on whether an order is allowed, and why not |

### The dependency rule has one deliberate exception

`ui/model/ChoiceFactory` imports from `engine/` (the catalogues and rules) and from `R`. It is the
translation layer between the two, and putting it in `ui/` keeps `engine/` free of resource ids.

---

## 2. The turn

One turn = one in-game day. Orders resolve immediately during planning; then:

```java
day++;
processDelayedConsequences(events);  // choices made days ago land now
runEconomyPhase(events);             // income − expenses − debt interest
runTimelinePhase(events);            // recurring chapter beats, escalating
maybeRunRandomEvent(events);
runMapEventPhase(events);
runSupplyPhase();                    // BFS from hubs; age cut routes
runDiplomacyPhase(events);           // attitudes drift, sponsorship, agreements lapse
runFactionPhase(events);             // each insurgency takes one action
runInsurgencyPhase(events);          // recruitment, combat, presence, spread
runStabilityPhase();
narrateCrossingsAndDriftAdvisor(...);
republicDirector.onDay(republicWorld); // delayed branches, deadlines, politics and recovery
evaluateEnding(events);              // crisis states, not endings — see §6
maybeSpawnDilemma(events);
maybeOfferPerk(events);
publishSnapshot(events);
```

`trackRepublicPhase` measures authority, trust, average stability/support, treasury and debt
before and after each phase. Planning orders and republic actions are measured separately.
The UI displays these measured deltas as the causes of indicator changes. Snapshots carry a
deep copy of `RepublicState`; its chronicle is capped at 160 entries and metric history at 120 days.

Ordering is load-bearing in two places: supply runs before the faction phase so a road cut
yesterday is already throttling today, and diplomacy runs before factions so sponsorship money is
in hand the same day it is sent.

---

## 3. Thread-safety (single-writer)

All mutable world state is touched **only** by the single-threaded `simulationExecutor`. Public
`request*` methods post work and return immediately. Outbound, the engine publishes immutable
deep-copy `GameState` snapshots; the ViewModel bridges to the main thread with `postValue`.

**Two hazards that have actually bitten, both worth knowing before editing:**

1. **`copy()` must copy collections, not share them.** `Region`, `Faction` and `DiplomacyState` all
   hold maps or sets. A shared reference lets the UI thread read a table the simulation is
   mid-edit. `InsurgentCell.copy()` silently dropped a field once.
2. **Anonymous callback implementations recurse.** `FactionPhase.World` and
   `EffectInterpreter.World` declare methods with the same names as `GameEngine`'s. An unqualified
   call inside them resolves to the override, not the engine method — `StackOverflowError`. This
   has happened three times. **Always write `GameEngine.this.method(...)`.**

`runOnSimulationThread` catches `Throwable`, latches a fault flag and notifies the listener, so a
dead step surfaces as a message rather than a frozen button. That guard caught both recursions.

---

## 4. The modifier bag

`ModifierKey` names 22 quantities; `ModifierBag` composes contributions from **sources**, keyed by
id. MULT keys multiply and are clamped at zero; FLAT keys add.

Everything that changes the simulation is a source: perks, doctrines, budget posture, foreign
agreements, chapter pressure, the emergency, the default, veteran merits. That is what lets an
agreement expire with a single `removeSource`.

The bag is **rebuilt wholesale** from its sources whenever a source set changes. It is derived
state, and an incremental path accumulates stale effects. Sources built *outside* `rebuildModifiers`
— chapter pressure, the emergency, the default — must be re-applied in `fromSave`, or a reloaded
campaign silently gets easier.

> A key that nothing reads is a doctrine making a promise it does not keep. Four such keys have
> shipped and been caught. `tools/` has a check for it.

---

## 5. Narrative: recipes, not prose

The engine never writes sentences. It emits a `NarrativeRecipe`: a template family, a **variant
seed**, and slots. The UI holds one array of interchangeable phrasings per family per language.

The variant is a seed, not an index, and that is the whole design: each locale resolves
`seed mod its own array length`, so English and Ukrainian can carry different numbers of phrasings.
An index would make the tenth English variant an out-of-bounds crash in a language with eight.

This is also why prose is not generated in Java. A composer written in code would be English-shaped
— word order, agreement, prepositions — and would leave Ukrainian broken in ways no engine work
could fix. Ukrainian pools use `у регіоні %1$s` rather than `у %1$s`, because `RegionNames` yields
the nominative; that constraint lives with the translator, in the resource.

Generated proper nouns travel as literal text and are **transliterated** at render time for
Cyrillic locales, controlled by a `bool` resource rather than a hardcoded language list.

Faction names are the one composite case. The engine holds a form (`faction_prefix_free`) and an
invented root (`Lumsen`) separately and emits them joined as `prefix:root`; `RegionNames` splits on
the colon, resolves the form from resources and transliterates only the root. So the form
translates — `Вільний` — while the invented word is merely respelled, which is the correct
treatment for each half.

---

## 6. Endless structure

Standard campaigns end when authority reaches zero. QUICK campaigns also evaluate stability,
overrun regions and their selected scenario objective on day 40.

- Collapsing stability → a **state of emergency** with hysteresis between entry and exit, so a
  metric drifting across one line cannot declare and lift it on alternating days.
- Overrun regions → reported and escalating, not fatal.
- Securing the republic → an **accolade** and recovery programs. Play continues; QUICK still
  evaluates its final outcome on day 40.

Chapter beats recur on a 15-day cycle with rising pressure, replacing three one-shot dates after
which nothing scripted ever happened again.

---

## 7. Save format

Line-based `key=value`, format version 5. Compound records use **named** subfields
(`region=id=verhava|stab=78.0|…`), so fields can be added, reordered or dropped. Format 1's
positional records are still readable, and are migrated on load.

Versioning is forward-only: only a save from the *future* is refused. Format 1 demanded exact
equality, so every schema change destroyed in-progress campaigns.

Writes stage to `.tmp` and rename. An unreadable save is renamed `.corrupt`, never deleted.

Persisted: world geometry (so a generated republic reloads as itself), RNG seed and draw count,
doctrines and lockouts, factions with intel level, diplomacy, debt, posture, chapter, supply hubs
and cut routes. Version 5 also persists the scenario, story branches, promises, figures,
settlements, recovery, chronicle and chart history. Arbitrary names and narrative slots use
UTF-8 Base64. Cell faction ownership is stored explicitly; legacy ownership is reconnected on load.

`GameViewModel` keeps an ongoing `campaign.save` and a separate `completed_campaign.save`.
The latter is read through an independent engine snapshot so inspecting the last chronicle
does not replace an active campaign.

---

## 8. Tooling

```bash
python3 tools/gen_assets.py verify   # PNGs still match their text grids
python3 tools/l10n_check.py          # locales agree; no unescaped apostrophes
python3 tools/strings_check.py       # code agrees with the resources
```

`tools/gen_assets.py` is the source of truth for every sprite; `tools/grids/*.txt` are editable
character grids. `tools/README.md` explains the pipeline and why it exists.

---

## 9. What is not done

Stated plainly, because a document that only describes what works is how the last one went wrong.

- **Republic UI has device coverage.** The new hub and archived chronicle were also visually
  inspected on a Pixel 7a. Other inherited screens still need a broader visual review.
- **The sound generator is lost.** `res/raw/sfx_*.wav` are seven orphaned binaries with no source.
- **Generated regions have no localized descriptor** — `Вергав`, not `Столичний округ Вергава`.
- **Content is thin for the machinery**: 13 dilemmas, 25 doctrines, 23 narrative families. All
  three scale by adding data, not code.
- **Balance is unverified, and a previous claim here was wrong.** An earlier version of this
  section reported that campaigns reached day 200 with debt scaling by map size. That measurement
  was invalid: the harness advanced days by calling `requestNextDay()` in a loop, and `advanceDay()`
  returns early while a dilemma or perk offer is open, so every campaign it measured had actually
  frozen around day 6. Answering the modals — cheapest affordable option, no orders issued at all —
  gives a very different picture over 12 campaigns per size: **no campaign survives to day 200**,
  every one ends in game over, and the average last day is 92 at six regions, 57 at nine and 33 at
  twelve. A passive advisor *should* lose, so this is a floor rather than a verdict; what it does
  establish is that map size shortens a campaign steeply. Judging real balance needs a harness that
  issues orders, which does not exist yet.
- **Balance still needs playtesting.** The committed republic tests simulate 100 days on
  6-, 9- and 12-region maps, issue paid orders, answer modals and repeatedly save/reload.
  These healthy fixture worlds use a large treasury to check system longevity, not normal-start
  difficulty. Gradle JVM/Robolectric tests cover engine rules, persistence and localized UI;
  `RepublicDeviceTest` checks rendered navigation, recovery, resume and the archive on Android.
