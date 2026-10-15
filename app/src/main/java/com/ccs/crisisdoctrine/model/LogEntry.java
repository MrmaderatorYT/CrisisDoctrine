package com.ccs.crisisdoctrine.model;

import java.util.Arrays;
import java.util.Objects;

/**
 * One line of the game's narrative journal.
 *
 * <p>Entries are language-neutral: a {@link Kind} identifies the string template and
 * {@link #getArgs()} carries the values. The UI resolves the template from
 * {@code strings.xml} (so the log localizes correctly) and passes every argument
 * through {@code RegionNames}, which turns region name keys into localized names and
 * leaves plain values untouched.</p>
 *
 * <p>Immutable; instances are shared freely between the simulation thread, the
 * ViewModel's accumulated log and the RecyclerView.</p>
 */
public final class LogEntry {

    /** Template identifiers; each maps to one {@code log_*} string resource. */
    public enum Kind {
        // Opening scene
        INTRO_ARRIVAL, INTRO_BRIEFING,
        // Structure
        DAY_HEADER,
        // Daily report
        ECONOMY, TREASURY_EMPTY,
        INSURGENCY_RISE, INSURGENCY_FALL,
        REGION_COLLAPSE, REGION_STABILIZED,
        SPREAD,
        // Random events
        EVENT_SCANDAL, EVENT_AID, EVENT_AMBUSH, EVENT_FUNDING, EVENT_DEFECTION,
        // Dilemmas: prompts and outcomes
        DILEMMA_TRUCE_PROMPT, DILEMMA_TRUCE_ACCEPTED, DILEMMA_TRUCE_REFUSED,
        DILEMMA_HOSTAGE_PROMPT, DILEMMA_HOSTAGE_STORMED, DILEMMA_HOSTAGE_PAID,
        DILEMMA_AID_PROMPT, DILEMMA_AID_ACCEPTED, DILEMMA_AID_DECLINED,
        DILEMMA_REFUGEE_PROMPT, DILEMMA_REFUGEE_SHELTERED, DILEMMA_REFUGEE_CLOSED,
        // Delayed consequences of dilemma choices
        TRUCE_BROKEN, TRUCE_HELD, KIDNAP_WAVE, AID_STRINGS,
        REFUGEE_BACKLASH, REFUGEE_GRATITUDE,
        // Characters speaking (args: speaker key, quote key)
        QUOTE,
        // Persistence
        CAMPAIGN_RESUMED,
        /** Localized republic chronicle event: resource key followed by substitution slots. */
        REPUBLIC_EVENT,
        // Order results
        ORDER_DEPLOY, ORDER_WITHDRAW, ORDER_SWEEP, ORDER_INFRA, ORDER_ANTICORR, ORDER_HEARTS,
        ORDER_DEPOT,
        ORDER_REPAIR, ORDER_CONVOY_GUARD,
        /** Actual metric deltas after an order, including doctrines and local characters. */
        ORDER_RESULT,
        INTEL_OPERATION, FACTION_NEGOTIATED,
        // On-demand region report
        REPORT_REGION, REPORT_GARRISON,
        // Campaign timeline beats
        SCRIPT_OFFENSIVE, SCRIPT_ELECTIONS_WON, SCRIPT_ELECTIONS_LOST, SCRIPT_ATTRITION,
        // Advisor progression
        LEVEL_UP, PERK_GAINED, VETERAN_MERIT, DOCTRINE_ADOPTED,
        // Generated dispatches. The Kind carries only tone; the sentence comes from a template
        // family named in args[0]. See NarrativeRecipe.
        NARRATIVE_GRIM, NARRATIVE_HOPEFUL, NARRATIVE_NEUTRAL, NARRATIVE_TENSE,
        // Crisis states and accolades. Recoverable situations, not endings.
        EMERGENCY_DECLARED, EMERGENCY_LIFTED, REGIONS_OVERRUN, REPUBLIC_SECURED,
        TREASURY_DEFAULT, TREASURY_RECOVERED,
        POSTURE_CHANGED,
        AGREEMENT_SIGNED,
        // Endings
        VICTORY_MILITARY, VICTORY_POLITICAL, VICTORY_ECONOMIC, VICTORY_DIPLOMATIC,
        DEFEAT_STABILITY, DEFEAT_AUTHORITY, DEFEAT_INSURGENCY, DEFEAT_OBJECTIVE,
        /** Two-step pressure warnings, and the line that explains a loss after it happens. */
        PRESSURE_WARNING, PRESSURE_CRITICAL, PRESSURE_BREACHED, DEFEAT_POST_MORTEM
    }

    private final Kind kind;
    private final long day;
    private final String[] args;

    public LogEntry(Kind kind, long day, String... args) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.day = day;
        this.args = args.clone();
    }

    public Kind getKind() {
        return kind;
    }

    public long getDay() {
        return day;
    }

    public String[] getArgs() {
        return args.clone();
    }

    @Override
    public String toString() {
        return "LogEntry{day " + day + ", " + kind + " " + Arrays.toString(args) + '}';
    }
}
