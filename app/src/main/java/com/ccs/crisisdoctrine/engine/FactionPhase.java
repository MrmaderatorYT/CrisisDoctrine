package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Faction;
import com.ccs.crisisdoctrine.model.InsurgentCell;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.model.ModifierKey;
import com.ccs.crisisdoctrine.model.NarrativeRecipe;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.Tone;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What the insurgencies do each day.
 *
 * <p>Previously nothing: the insurgency was a growth formula, so the player was fighting weather.
 * A faction now takes one action a day, chosen by what its ideology wants and what the world
 * currently offers, and every action produces a journal line.</p>
 *
 * <h2>Choice is deterministic</h2>
 *
 * <p>Actions are scored and the best is taken; the dice are only in the flavour. A player who has
 * learned that a cartel extorts when it is short of money can act on that, which is what makes
 * intelligence worth buying. Random behaviour would make the same knowledge worthless.</p>
 *
 * <h2>Intel gates narration, not mechanics</h2>
 *
 * <p>The same attack is "a bomb in the market, nobody has claimed it" at intel 0 and "the Free
 * Azarem struck the market" at intel 1+. Identical engine event, different sentence — which is the
 * cheapest possible way to make fog of war feel like information rather than a stat.</p>
 */
final class FactionPhase {

    /** Below this, a faction is too disorganised to do anything but consolidate. */
    private static final double ORGANIZATION_TO_ACT = 25.0;

    private static final double INTEL_PER_GARRISON = 1.6;
    private static final double INTEL_PER_DAY_BASE = 0.4;
    private static final double[] INTEL_THRESHOLDS = {0.0, 25.0, 60.0, 95.0};

    private FactionPhase() {
        // Static utility class.
    }

    /** Everything a faction needs from the engine, so this stays testable and Android-free. */
    interface World {
        List<Region> regions();

        Region regionById(String id);

        Rng rng();

        long day();

        void changeAdvisorAuthority(double delta);

        void changeAdvisorTrust(double delta);

        /** Read-only view of the modifier bag; the phase never writes to it. */
        double modifier(ModifierKey key);

        /** Settlements suspend hostile actions while retaining passive intelligence gathering. */
        default boolean hasSettlement(String factionId) { return false; }
    }

    static void run(Map<String, Faction> factions, World world, List<LogEntry> events) {
        if (factions.isEmpty()) {
            return;
        }
        List<Region> regions = world.regions();

        for (Faction faction : factions.values()) {
            if (faction.isDefunct()) {
                continue;
            }
            List<Region> held = regionsOf(faction, regions);
            if (held.isEmpty()) {
                // Nothing left anywhere: the group is finished, and says so once.
                faction.setDefunct(true);
                if (faction.isNamed()) {
                    events.add(narrate("faction_destroyed", Tone.HOPEFUL, world,
                            faction.getNameKey()));
                }
                continue;
            }

            accrueIncome(faction, held);
            advanceIntel(faction, held, world, events);
            if (world.hasSettlement(faction.getId())) {
                continue;
            }
            driftOrganization(faction, held);

            if (faction.getOrganization() < ORGANIZATION_TO_ACT) {
                consolidate(faction);
                continue;
            }
            act(faction, held, world, events);
        }
    }

    // ------------------------------------------------------------------

    private static List<Region> regionsOf(Faction faction, List<Region> regions) {
        List<Region> held = new ArrayList<>();
        for (Region region : regions) {
            InsurgentCell cell = region.getInsurgentCell();
            if (cell.getFighters() > 0 && faction.getId().equals(cell.getFactionId())) {
                held.add(region);
            }
        }
        return held;
    }

    private static void accrueIncome(Faction faction, List<Region> held) {
        double income = 0.0;
        for (Region region : held) {
            // Money comes from the ground it holds and how little the state is trusted there.
            income += region.getPopulation() * 0.004
                    * (1.0 - region.getPopulationSupport() / 150.0);
        }
        faction.setTreasury(faction.getTreasury() + income);
    }

    /**
     * Intel grows where the state is present and trusted.
     *
     * <p>Garrisons and popular support are what produce informants, so investing in a region is
     * also investing in knowing who you are fighting there.</p>
     */
    private static void advanceIntel(Faction faction, List<Region> held, World world,
                                     List<LogEntry> events) {
        if (faction.getKnownLevel() >= Faction.INTEL_PENETRATED) {
            return;
        }
        double gain = INTEL_PER_DAY_BASE;
        for (Region region : held) {
            gain += region.getPopulationSupport() / 100.0;
            if (region.hasGarrison()) {
                gain += INTEL_PER_GARRISON;
            }
        }
        // The Intelligence branch lands here. INTEL_RATE_FLAT is added before the multiplier so a
        // listening post is worth something even in a region the state has no presence in — which
        // is the whole point of a station over an informant network.
        gain = (gain + world.modifier(ModifierKey.INTEL_RATE_FLAT))
                * world.modifier(ModifierKey.INTEL_RATE_MULT);
        faction.setIntelProgress(faction.getIntelProgress() + gain);

        int level = faction.getKnownLevel();
        while (level + 1 < INTEL_THRESHOLDS.length
                && faction.getIntelProgress() >= INTEL_THRESHOLDS[level + 1]) {
            level++;
        }
        if (level > faction.getKnownLevel()) {
            faction.setKnownLevel(level);
            // Learning who the enemy is deserves a line; it is one of the few unambiguously good
            // things that happens without the player spending an action point.
            events.add(narrate(level == Faction.INTEL_RUMOURED
                            ? "intel_named" : "intel_deepened", Tone.HOPEFUL, world,
                    faction.getNameKey()));
        }
    }

    private static void driftOrganization(Faction faction, List<Region> held) {
        // Holding many regions strains a group; money and legitimacy hold it together.
        double target = 45.0 + faction.getLegitimacy() * 0.3
                + Math.min(20.0, faction.getTreasury() * 0.05)
                - 6.0 * (held.size() - 1);
        faction.setOrganization(
                faction.getOrganization() + (target - faction.getOrganization()) * 0.08);
    }

    private static void consolidate(Faction faction) {
        faction.setOrganization(faction.getOrganization() + 4.0);
    }

    // ------------------------------------------------------------------
    // Actions
    // ------------------------------------------------------------------

    private static void act(Faction faction, List<Region> held, World world,
                            List<LogEntry> events) {
        Region target = held.get(0);
        for (Region region : held) {
            if (region.getInsurgentPresence() > target.getInsurgentPresence()) {
                target = region;
            }
        }

        double violence = faction.getIdeology().getViolenceBias()
                * (faction.getHostility() / 100.0)
                * (target.hasGarrison() ? 1.3 : 0.7);
        double extortion = faction.getIdeology().getExtortionBias()
                * (faction.getTreasury() < 60.0 ? 1.6 : 0.6);
        double entrench = faction.getIdeology().getEntrenchBias()
                * (faction.getOrganization() < 55.0 ? 1.4 : 0.8);
        double recruit = faction.getTreasury() > 80.0 ? 1.5 : 0.4;

        // Cutting a road is worth most when the target has a garrison worth starving.
        double ambush = faction.getIdeology().getViolenceBias() * 0.9
                * (target.hasGarrison() && target.getSupplyRatio() > 0.4 ? 1.8 : 0.2);

        switch (faction.getLeaderTrait()) {
            case AGGRESSIVE:
                violence *= 1.45;
                ambush *= 1.25;
                break;
            case CUNNING:
                ambush *= 1.65;
                extortion *= 1.25;
                break;
            case POPULIST:
                recruit *= 1.60;
                entrench *= 1.20;
                break;
            case ORGANIZER:
            default:
                entrench *= 1.45;
                extortion *= 1.15;
                break;
        }

        double best = Math.max(Math.max(violence, extortion),
                Math.max(Math.max(entrench, recruit), ambush));
        if (best == ambush) {
            ambushConvoy(faction, target, world, events);
        } else if (best == violence) {
            attack(faction, target, world, events);
        } else if (best == extortion) {
            extort(faction, target, world, events);
        } else if (best == recruit) {
            recruit(faction, target, world, events);
        } else {
            entrench(faction, target, world, events);
        }
    }

    /**
     * Cuts a road into the target for a few days.
     *
     * <p>The point is not the damage, it is the isolation: a garrison whose supply route is cut
     * drops toward a quarter effectiveness, so an ambush can achieve what an assault cannot.</p>
     */
    private static void ambushConvoy(Faction faction, Region target, World world,
                                     List<LogEntry> events) {
        if (target.hasConvoyEscort() && world.rng().nextInt(100) < 65) {
            faction.setOrganization(faction.getOrganization() - 3.0);
            events.add(attributed(faction, "faction_ambush_repulsed", "unattributed_ambush_repulsed",
                    Tone.HOPEFUL, world, target));
            return;
        }
        List<String> neighbours = target.getAdjacentRegionIds();
        if (neighbours.isEmpty()) {
            attack(faction, target, world, events);
            return;
        }
        String neighbourId = neighbours.get(world.rng().nextInt(neighbours.size()));
        int days = 2 + world.rng().nextInt(3);
        target.cutRoute(neighbourId, days);
        Region neighbour = world.regionById(neighbourId);
        if (neighbour != null) {
            // Cut on both sides: the supply walk checks the road from whichever end it reaches.
            neighbour.cutRoute(target.getId(), days);
        }
        events.add(attributed(faction, "faction_ambush_convoy", "unattributed_ambush_convoy",
                Tone.GRIM, world, target));
    }

    private static void attack(Faction faction, Region target, World world,
                               List<LogEntry> events) {
        double power = faction.getOrganization() / 100.0
                * target.getInsurgentCell().getFighters() * 0.05;
        target.setStability(target.getStability() - 1.5 - power * 0.2);
        target.setPopulationSupport(target.getPopulationSupport() - 0.8);
        world.changeAdvisorTrust(-0.6);
        if (target.hasGarrison() && world.rng().nextInt(100) < 35) {
            target.getGarrison().setUnitCount(
                    Math.max(1, target.getGarrison().getUnitCount() - 1));
        }
        events.add(attributed(faction, "faction_attack", "unattributed_attack", Tone.GRIM,
                world, target));
    }

    private static void extort(Faction faction, Region target, World world,
                               List<LogEntry> events) {
        faction.setTreasury(faction.getTreasury() + 25.0);
        target.setCorruption(target.getCorruption() + 1.5);
        target.setPopulationSupport(target.getPopulationSupport() - 1.2);
        events.add(attributed(faction, "faction_extort", "unattributed_extort", Tone.TENSE,
                world, target));
    }

    /**
     * A faction spends money on fighters.
     *
     * <p>This was the one recruitment path the modifier bag did not reach. Border control, black
     * ops and the paramilitary doctrine all promise reduced insurgent recruitment, and they were
     * only ever throttling the ambient growth in {@code runInsurgencyPhase} — a faction taking a
     * deliberate recruit action ignored them completely. So the counter-recruitment branch of the
     * tree was half a feature, in the same way a modifier key that nothing reads is none.</p>
     *
     * <p>The floor is one recruit only when the multiplier leaves something to floor. At a fully
     * suppressed rate the action produces nobody and says nothing, rather than quietly delivering
     * one fighter a day forever.</p>
     */
    private static void recruit(Faction faction, Region target, World world,
                                List<LogEntry> events) {
        double rate = world.modifier(ModifierKey.INSURGENT_RECRUITMENT_MULT);
        double raw = Math.min(faction.getTreasury() * 0.25, target.getPopulation() * 0.02) * rate;
        int recruits = (int) Math.round(raw);
        if (rate > 0.0) {
            recruits = Math.max(1, recruits);
        }
        if (recruits <= 0) {
            // Nothing happened, so nothing is narrated. The faction still paid attention: it burns
            // its action for the day either way.
            return;
        }
        InsurgentCell cell = target.getInsurgentCell();
        cell.setFighters(cell.getFighters() + recruits);
        faction.setTreasury(faction.getTreasury() - recruits * 2.0);
        faction.setLegitimacy(faction.getLegitimacy() + 0.5);
        events.add(attributed(faction, "faction_recruit", "unattributed_recruit", Tone.TENSE,
                world, target));
    }

    private static void entrench(Faction faction, Region target, World world,
                                 List<LogEntry> events) {
        target.setInsurgentPresence(target.getInsurgentPresence() + 2.0);
        faction.setOrganization(faction.getOrganization() + 2.0);
        events.add(attributed(faction, "faction_entrench", "unattributed_entrench", Tone.TENSE,
                world, target));
    }

    /**
     * The same event, told two ways.
     *
     * <p>Below {@link Faction#INTEL_RUMOURED} the state does not know who did it, so the dispatch
     * names nobody. This is the entire fog-of-war payoff and it costs one branch.</p>
     */
    private static LogEntry attributed(Faction faction, String knownTemplate,
                                       String unknownTemplate, Tone tone, World world,
                                       Region region) {
        if (faction.isNamed()) {
            return narrate(knownTemplate, tone, world,
                    faction.getNameKey(), region.getNameKey());
        }
        return narrate(unknownTemplate, tone, world, region.getNameKey());
    }

    private static LogEntry narrate(String templateId, Tone tone, World world, String... slots) {
        long variant = world.rng().nextInt(1_000_000);
        return new NarrativeRecipe(templateId, tone, variant, slots).toLogEntry(world.day());
    }
}
