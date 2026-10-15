package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Agreement;
import com.ccs.crisisdoctrine.model.DiplomacyState;
import com.ccs.crisisdoctrine.model.Faction;
import com.ccs.crisisdoctrine.model.ForeignPower;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.model.NarrativeRecipe;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.Tone;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What the outside world does each day.
 *
 * <p>Foreign influence used to be a single constant: {@code +2.0} funding per day from nobody in
 * particular, switched on at day 50. Powers now watch what the republic is doing, warm or cool
 * accordingly, and act on it.</p>
 *
 * <h2>Attitude is earned domestically</h2>
 *
 * <p>Each power reads the same national numbers the player is already managing, filtered by what it
 * wants. So the diplomacy screen is where relationships are <em>spent</em>, not where they are
 * built — they are built by how the country is run, which keeps diplomacy from becoming a separate
 * game played with separate buttons.</p>
 *
 * <h2>Sponsorship is the sharp end</h2>
 *
 * <p>A hostile power funds an insurgency. The money arrives whether or not the player can prove who
 * sent it; what intelligence buys is the ability to name it. That gives the Intelligence branch a
 * second payoff and makes a hostile relationship something that can be confronted rather than only
 * endured.</p>
 */
final class DiplomacyPhase {

    /** How fast attitude converges on what a power thinks of the current situation. */
    private static final double ATTITUDE_DRIFT = 0.06;

    /** Attitude below which a power looks for an insurgency to fund. */
    private static final int SPONSOR_ATTITUDE = DiplomacyState.HOSTILE_THRESHOLD;

    /** Intel level on the sponsored faction needed before the paymaster can be named. */
    private static final int EXPOSURE_INTEL = Faction.INTEL_IDENTIFIED;

    /** Extra funding per day a sponsored faction receives. */
    private static final double SPONSOR_FUNDING = 6.0;

    private DiplomacyPhase() {
        // Static utility class.
    }

    interface World {
        List<Region> regions();

        Map<String, Faction> factions();

        DiplomacyState diplomacy();

        Rng rng();

        long day();

        int nationalStability();

        int nationalSupport();

        int nationalCorruption();

        double treasury();

        /** Called when an agreement lapses so the engine can drop its modifiers. */
        void onAgreementExpired(Agreement agreement);

        /** Negotiated withdrawal of sponsorship excludes this faction from future funding. */
        default boolean canSponsor(String factionId) { return true; }
    }

    static void run(World world, List<LogEntry> events) {
        DiplomacyState diplomacy = world.diplomacy();

        expireAgreements(world, diplomacy, events);
        driftAttitudes(world, diplomacy);
        applyInternationalConsequences(world, diplomacy, events);
        updateSponsorship(world, diplomacy, events);
        applySponsorship(world, diplomacy);
    }

    // ------------------------------------------------------------------

    private static void expireAgreements(World world, DiplomacyState diplomacy,
                                         List<LogEntry> events) {
        List<String> lapsed = new ArrayList<>();
        for (Map.Entry<String, Long> entry : diplomacy.getActiveAgreements().entrySet()) {
            if (world.day() >= entry.getValue()) {
                lapsed.add(entry.getKey());
            }
        }
        for (String id : lapsed) {
            diplomacy.endAgreement(id);
            Agreement agreement = AgreementCatalog.byId(id);
            if (agreement != null) {
                world.onAgreementExpired(agreement);
                events.add(narrate("agreement_lapsed", Tone.NEUTRAL, world,
                        agreement.getNameKey()));
            }
        }
    }

    /**
     * Each power's opinion converges on what it makes of the current republic.
     *
     * <p>Drift rather than a jump, so a single bad day does not flip a relationship, and so the
     * player can feel a trend building before it becomes a problem.</p>
     */
    private static void driftAttitudes(World world, DiplomacyState diplomacy) {
        for (ForeignPower power : ForeignPower.values()) {
            double target = targetAttitude(power, world);
            double current = diplomacy.getAttitude(power);
            diplomacy.changeAttitude(power, (target - current) * ATTITUDE_DRIFT);
        }
    }

    /** Relations now create concrete strategic conditions, not only a number beside a flag. */
    private static void applyInternationalConsequences(World world, DiplomacyState diplomacy,
                                                       List<LogEntry> events) {
        if (diplomacy.getAttitude(ForeignPower.TRADER) < -55
                && diplomacy.getMarketBlockedDays() == 0) {
            diplomacy.blockMarkets(8);
            events.add(narrate("diplo_market_blocked", Tone.GRIM, world,
                    ForeignPower.TRADER.getNameKey()));
        }
        if (diplomacy.getAttitude(ForeignPower.BLOC) < -45
                && diplomacy.getAidSuspendedDays() == 0) {
            diplomacy.suspendAid(7);
            diplomacy.changeInternationalPressure(12);
            events.add(narrate("diplo_aid_suspended", Tone.TENSE, world,
                    ForeignPower.BLOC.getNameKey()));
        }
        if (diplomacy.getAttitude(ForeignPower.HEGEMON) > 55
                && diplomacy.getSecurityGuaranteeDays() == 0) {
            diplomacy.grantSecurityGuarantee(10);
            events.add(narrate("diplo_security_guarantee", Tone.HOPEFUL, world,
                    ForeignPower.HEGEMON.getNameKey()));
        }
        if (diplomacy.getAttitude(ForeignPower.RIVAL) < -45
                && diplomacy.getEspionageNetworkDays() == 0) {
            diplomacy.establishEspionageNetwork(9);
            events.add(narrate("diplo_espionage_network", Tone.TENSE, world,
                    ForeignPower.RIVAL.getNameKey()));
        }
    }

    private static double targetAttitude(ForeignPower power, World world) {
        switch (power.getInterest()) {
            case STABILITY:
                // Likes a governable country: stability above 50 is approval, below is concern.
                return (world.nationalStability() - 50) * 1.6;
            case WEAKNESS:
                // The mirror image. A strong republic is exactly what it does not want.
                return (50 - world.nationalStability()) * 1.6;
            case COMMERCE:
                // Cares about money moving, and dislikes the corruption that eats its margins.
                return (world.nationalStability() - 40) * 1.0
                        - (world.nationalCorruption() - 40) * 0.8;
            case LEGITIMACY:
            default:
                return (world.nationalSupport() - 45) * 1.5
                        - (world.nationalCorruption() - 35) * 0.9;
        }
    }

    /**
     * A hostile power picks an insurgency to fund, and drops it if it warms up again.
     */
    private static void updateSponsorship(World world, DiplomacyState diplomacy,
                                          List<LogEntry> events) {
        for (ForeignPower power : ForeignPower.values()) {
            String sponsored = diplomacy.getSponsoredFaction(power);

            if (!diplomacy.isHostile(power)) {
                if (sponsored != null) {
                    diplomacy.setSponsoredFaction(power, null);
                    events.add(narrate("sponsorship_ended", Tone.HOPEFUL, world,
                            power.getNameKey()));
                }
                continue;
            }
            if (sponsored != null) {
                Faction faction = world.factions().get(sponsored);
                if (faction == null || faction.isDefunct() || !world.canSponsor(sponsored)) {
                    diplomacy.setSponsoredFaction(power, null);
                }
                maybeExpose(world, diplomacy, power, events);
                continue;
            }

            Faction target = strongestLivingFaction(world);
            if (target == null) {
                continue;
            }
            diplomacy.setSponsoredFaction(power, target.getId());
            // Unattributed on purpose: money appearing is visible, its source is not.
            events.add(narrate("sponsorship_suspected", Tone.TENSE, world));
        }
    }

    /**
     * Turns suspicion into proof, once intelligence on the funded group is good enough.
     *
     * <p>Gated on intel about the FACTION rather than about the power: you find the paymaster by
     * getting inside the organisation being paid, which is the only lever the player actually
     * has.</p>
     */
    private static void maybeExpose(World world, DiplomacyState diplomacy, ForeignPower power,
                                    List<LogEntry> events) {
        if (diplomacy.isSponsorshipExposed(power)) {
            return;
        }
        Faction faction = world.factions().get(diplomacy.getSponsoredFaction(power));
        if (faction == null || faction.getKnownLevel() < EXPOSURE_INTEL) {
            return;
        }
        diplomacy.exposeSponsorship(power);
        events.add(narrate("sponsorship_exposed", Tone.GRIM, world,
                power.getNameKey(), faction.getNameKey()));
    }

    private static void applySponsorship(World world, DiplomacyState diplomacy) {
        for (Map.Entry<ForeignPower, String> entry : diplomacy.getSponsorships().entrySet()) {
            Faction faction = world.factions().get(entry.getValue());
            if (faction == null || faction.isDefunct() || !world.canSponsor(faction.getId())) {
                continue;
            }
            double amount = SPONSOR_FUNDING * entry.getKey().getSubversion();
            if (diplomacy.getSecurityGuaranteeDays() > 0) {
                amount *= 0.55;
            }
            if (diplomacy.getEspionageNetworkDays() > 0) {
                amount *= 1.35;
            }
            faction.setTreasury(faction.getTreasury() + amount);
            faction.setHostility(faction.getHostility() + 0.3);
        }
    }

    private static Faction strongestLivingFaction(World world) {
        Faction best = null;
        for (Faction faction : world.factions().values()) {
            if (faction.isDefunct() || !world.canSponsor(faction.getId())) {
                continue;
            }
            if (best == null || faction.getOrganization() > best.getOrganization()) {
                best = faction;
            }
        }
        return best;
    }

    private static LogEntry narrate(String templateId, Tone tone, World world, String... slots) {
        long variant = world.rng().nextInt(1_000_000);
        return new NarrativeRecipe(templateId, tone, variant, slots).toLogEntry(world.day());
    }
}
