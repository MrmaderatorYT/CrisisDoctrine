package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.DilemmaTemplate;
import com.ccs.crisisdoctrine.model.Effect;
import com.ccs.crisisdoctrine.model.LogEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.ccs.crisisdoctrine.model.DilemmaTemplate.effects;
import static com.ccs.crisisdoctrine.model.DilemmaTemplate.followUps;

/**
 * Every story decision in the game.
 *
 * <p>The first four are the original {@code DilemmaType} entries, ported with their exact numbers so
 * this phase changed how dilemmas are declared and not how they play. The rest are new, and cost one
 * row plus a handful of strings each — which is the point.</p>
 */
public final class DilemmaCatalog {

    private static final Map<String, DilemmaTemplate> BY_ID = new LinkedHashMap<>();
    private static final List<DilemmaTemplate> ORDERED = new ArrayList<>();

    static {
        // ---------------- Ported from DilemmaType, numbers unchanged ----------------

        add(new DilemmaTemplate("truce", DilemmaTemplate.Subject.HOTTEST,
                "log_dilemma_truce_prompt", "whiteflag", 40.0,
                options(
                        option("dilemma_truce_opt_accept", "dilemma_truce_accept_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.INSURGENT_PRESENCE, -20.0),
                                        Effect.scaleRegion(Effect.Metric.INSURGENT_FIGHTERS, 0.7),
                                        Effect.advisor(Effect.Metric.TRUST, 5.0),
                                        Effect.advisor(Effect.Metric.AUTHORITY, -5.0)),
                                // Either it collapses under its own cover, or it visibly holds.
                                followUps(
                                        follow(LogEntry.Kind.TRUCE_BROKEN, 5, 5, 0.35),
                                        follow(LogEntry.Kind.TRUCE_HELD, 7, 3, 0.65))),
                        option("dilemma_truce_opt_refuse", "dilemma_truce_refuse_effect", 0.0,
                                effects(
                                        Effect.advisor(Effect.Metric.AUTHORITY, 3.0),
                                        Effect.advisor(Effect.Metric.RESOLVE, 2.0),
                                        Effect.region(Effect.Metric.INSURGENT_PRESENCE, 5.0)),
                                followUps()))));

        add(new DilemmaTemplate("hostage", DilemmaTemplate.Subject.GARRISONED,
                "log_dilemma_hostage_prompt", "cuffs", 0.0,
                options(
                        option("dilemma_hostage_opt_storm", "dilemma_hostage_storm_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.INSURGENT_FIGHTERS, -20.0),
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, -8.0),
                                        Effect.advisor(Effect.Metric.TRUST, -5.0),
                                        Effect.advisor(Effect.Metric.AUTHORITY, 3.0)),
                                followUps()),
                        option("dilemma_hostage_opt_pay", "dilemma_hostage_pay_effect", 150.0,
                                effects(
                                        Effect.advisor(Effect.Metric.TRUST, 4.0),
                                        Effect.region(Effect.Metric.INSURGENT_FUNDING, 20.0)),
                                followUps(follow(LogEntry.Kind.KIDNAP_WAVE, 4, 5, 0.5))))));

        add(new DilemmaTemplate("aid", DilemmaTemplate.Subject.LARGEST,
                "log_dilemma_aid_prompt", "briefcase", 0.0,
                options(
                        option("dilemma_aid_opt_accept", "dilemma_aid_accept_effect", 0.0,
                                effects(
                                        Effect.nation(Effect.Metric.TREASURY, 250.0),
                                        Effect.region(Effect.Metric.CORRUPTION, 8.0)),
                                followUps(follow(LogEntry.Kind.AID_STRINGS, 7, 0, 1.0))),
                        option("dilemma_aid_opt_decline", "dilemma_aid_decline_effect", 0.0,
                                effects(
                                        Effect.advisor(Effect.Metric.AUTHORITY, 2.0),
                                        Effect.advisor(Effect.Metric.TRUST, 2.0)),
                                followUps()))));

        add(new DilemmaTemplate("refugee", DilemmaTemplate.Subject.WEAKEST,
                "log_dilemma_refugee_prompt", "retreat", 0.0,
                options(
                        option("dilemma_refugee_opt_shelter", "dilemma_refugee_shelter_effect",
                                120.0,
                                effects(
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, 8.0),
                                        Effect.advisor(Effect.Metric.TRUST, 4.0)),
                                followUps(follow(LogEntry.Kind.REFUGEE_GRATITUDE, 5, 3, 1.0))),
                        option("dilemma_refugee_opt_close", "dilemma_refugee_close_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, -6.0),
                                        Effect.region(Effect.Metric.INSURGENT_PRESENCE, 4.0),
                                        Effect.advisor(Effect.Metric.AUTHORITY, 1.0)),
                                followUps(follow(LogEntry.Kind.REFUGEE_BACKLASH, 3, 4, 0.6))))));

        // ---------------- New, each one row plus strings ----------------

        add(new DilemmaTemplate("strike", DilemmaTemplate.Subject.LARGEST,
                "dilemma_strike_prompt", "fist", 0.0,
                options(
                        option("dilemma_strike_opt_concede", "dilemma_strike_concede_effect", 200.0,
                                effects(
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, 10.0),
                                        Effect.advisor(Effect.Metric.TRUST, 5.0),
                                        Effect.advisor(Effect.Metric.AUTHORITY, -4.0)),
                                followUps()),
                        option("dilemma_strike_opt_break", "dilemma_strike_break_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, -12.0),
                                        Effect.region(Effect.Metric.INSURGENT_PRESENCE, 6.0),
                                        Effect.advisor(Effect.Metric.AUTHORITY, 4.0),
                                        Effect.advisor(Effect.Metric.TRUST, -6.0)),
                                followUps()),
                        // Three options — impossible under the old two-option enum.
                        option("dilemma_strike_opt_negotiate", "dilemma_strike_negotiate_effect",
                                80.0,
                                effects(
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, 4.0),
                                        Effect.advisor(Effect.Metric.TRUST, 2.0),
                                        Effect.region(Effect.Metric.CORRUPTION, 3.0)),
                                followUps()))));

        add(new DilemmaTemplate("informant", DilemmaTemplate.Subject.HOTTEST,
                "dilemma_informant_prompt", "crosshair", 25.0,
                options(
                        option("dilemma_informant_opt_pay", "dilemma_informant_pay_effect", 100.0,
                                effects(
                                        Effect.region(Effect.Metric.INSURGENT_FIGHTERS, -25.0),
                                        Effect.region(Effect.Metric.INSURGENT_PRESENCE, -6.0),
                                        Effect.region(Effect.Metric.CORRUPTION, 4.0)),
                                followUps()),
                        option("dilemma_informant_opt_refuse", "dilemma_informant_refuse_effect",
                                0.0,
                                effects(Effect.advisor(Effect.Metric.AUTHORITY, 2.0)),
                                followUps()))));

        add(new DilemmaTemplate("officer", DilemmaTemplate.Subject.GARRISONED,
                "dilemma_officer_prompt", "commander", 0.0,
                options(
                        option("dilemma_officer_opt_shield", "dilemma_officer_shield_effect", 0.0,
                                effects(
                                        Effect.advisor(Effect.Metric.AUTHORITY, 3.0),
                                        Effect.advisor(Effect.Metric.TRUST, -7.0),
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, -6.0)),
                                followUps()),
                        option("dilemma_officer_opt_prosecute", "dilemma_officer_prosecute_effect",
                                0.0,
                                effects(
                                        Effect.advisor(Effect.Metric.TRUST, 6.0),
                                        Effect.advisor(Effect.Metric.AUTHORITY, -4.0),
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, 5.0)),
                                followUps()))));

        add(new DilemmaTemplate("harvest", DilemmaTemplate.Subject.ANY,
                "dilemma_harvest_prompt", "moneybag", 0.0,
                options(
                        option("dilemma_harvest_opt_requisition",
                                "dilemma_harvest_requisition_effect", 0.0,
                                effects(
                                        Effect.nation(Effect.Metric.TREASURY, 220.0),
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, -10.0),
                                        Effect.region(Effect.Metric.INSURGENT_PRESENCE, 5.0)),
                                followUps()),
                        option("dilemma_harvest_opt_leave", "dilemma_harvest_leave_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, 6.0),
                                        Effect.region(Effect.Metric.STABILITY, 3.0)),
                                followUps()))));

        add(new DilemmaTemplate("smuggling", DilemmaTemplate.Subject.WEAKEST,
                "dilemma_smuggling_prompt", "moneybag", 0.0,
                options(
                        option("dilemma_smuggling_opt_crackdown", "dilemma_smuggling_crackdown_effect", 50.0,
                                effects(
                                        Effect.region(Effect.Metric.CORRUPTION, -8.0),
                                        Effect.advisor(Effect.Metric.TRUST, -4.0),
                                        Effect.advisor(Effect.Metric.AUTHORITY, 5.0)),
                                followUps()),
                        option("dilemma_smuggling_opt_ignore", "dilemma_smuggling_ignore_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.CORRUPTION, 6.0),
                                        Effect.nation(Effect.Metric.TREASURY, 150.0),
                                        Effect.advisor(Effect.Metric.TRUST, 3.0)),
                                followUps()))));

        add(new DilemmaTemplate("press", DilemmaTemplate.Subject.HOTTEST,
                "dilemma_press_prompt", "briefcase", 30.0,
                options(
                        option("dilemma_press_opt_censor", "dilemma_press_censor_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.STABILITY, 5.0),
                                        Effect.advisor(Effect.Metric.TRUST, -8.0),
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, -4.0)),
                                followUps()),
                        option("dilemma_press_opt_allow", "dilemma_press_allow_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.STABILITY, -8.0),
                                        Effect.advisor(Effect.Metric.TRUST, 6.0),
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, 3.0)),
                                followUps()))));

        add(new DilemmaTemplate("elections", DilemmaTemplate.Subject.ANY,
                "dilemma_elections_prompt", "briefcase", 0.0,
                options(
                        option("dilemma_elections_opt_hold", "dilemma_elections_hold_effect", 100.0,
                                effects(
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, 15.0),
                                        Effect.advisor(Effect.Metric.TRUST, 8.0),
                                        Effect.region(Effect.Metric.STABILITY, -5.0)),
                                followUps()),
                        option("dilemma_elections_opt_delay", "dilemma_elections_delay_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, -8.0),
                                        Effect.advisor(Effect.Metric.TRUST, -5.0),
                                        Effect.region(Effect.Metric.STABILITY, 5.0)),
                                followUps()))));

        add(new DilemmaTemplate("defector", DilemmaTemplate.Subject.HOTTEST,
                "dilemma_defector_prompt", "crosshair", 40.0,
                options(
                        option("dilemma_defector_opt_accept", "dilemma_defector_accept_effect", 150.0,
                                effects(
                                        Effect.region(Effect.Metric.INSURGENT_PRESENCE, -15.0),
                                        Effect.region(Effect.Metric.INSURGENT_FIGHTERS, -30.0),
                                        Effect.advisor(Effect.Metric.AUTHORITY, -3.0)),
                                followUps()),
                        option("dilemma_defector_opt_refuse", "dilemma_defector_refuse_effect", 0.0,
                                effects(
                                        Effect.advisor(Effect.Metric.AUTHORITY, 5.0),
                                        Effect.advisor(Effect.Metric.RESOLVE, 3.0)),
                                followUps()))));

        add(new DilemmaTemplate("sabotage", DilemmaTemplate.Subject.WEAKEST,
                "dilemma_sabotage_prompt", "warning", 0.0,
                options(
                        option("dilemma_sabotage_opt_rebuild", "dilemma_sabotage_rebuild_effect", 300.0,
                                effects(
                                        Effect.region(Effect.Metric.INFRASTRUCTURE, 15.0),
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, 5.0)),
                                followUps()),
                        option("dilemma_sabotage_opt_abandon", "dilemma_sabotage_abandon_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.INFRASTRUCTURE, -20.0),
                                        Effect.region(Effect.Metric.STABILITY, -10.0),
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, -5.0)),
                                followUps()))));

        add(new DilemmaTemplate("journalist", DilemmaTemplate.Subject.HOTTEST,
                "dilemma_journalist_prompt", "briefcase", 0.0,
                options(
                        option("dilemma_journalist_opt_expel", "dilemma_journalist_expel_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.STABILITY, 4.0),
                                        Effect.advisor(Effect.Metric.TRUST, -10.0)),
                                followUps()),
                        option("dilemma_journalist_opt_allow", "dilemma_journalist_allow_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.STABILITY, -8.0),
                                        Effect.advisor(Effect.Metric.TRUST, 5.0)),
                                followUps()))));

        add(new DilemmaTemplate("militia", DilemmaTemplate.Subject.HOTTEST,
                "dilemma_militia_prompt", "crosshair", 0.0,
                options(
                        option("dilemma_militia_opt_arm", "dilemma_militia_arm_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.INSURGENT_PRESENCE, -15.0),
                                        Effect.region(Effect.Metric.CORRUPTION, 5.0),
                                        Effect.advisor(Effect.Metric.AUTHORITY, -5.0)),
                                followUps()),
                        option("dilemma_militia_opt_disarm", "dilemma_militia_disarm_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, -10.0),
                                        Effect.advisor(Effect.Metric.TRUST, -5.0)),
                                followUps()),
                        option("dilemma_militia_opt_integrate", "dilemma_militia_integrate_effect", 150.0,
                                effects(
                                        Effect.region(Effect.Metric.STABILITY, 5.0)),
                                followUps()))));

        add(new DilemmaTemplate("oligarch", DilemmaTemplate.Subject.ANY,
                "dilemma_oligarch_prompt", "moneybag", 0.0,
                options(
                        option("dilemma_oligarch_opt_accept", "dilemma_oligarch_accept_effect", 0.0,
                                effects(
                                        Effect.nation(Effect.Metric.TREASURY, 300.0),
                                        Effect.region(Effect.Metric.CORRUPTION, 10.0),
                                        Effect.advisor(Effect.Metric.TRUST, -5.0)),
                                followUps()),
                        option("dilemma_oligarch_opt_refuse", "dilemma_oligarch_refuse_effect", 0.0,
                                effects(
                                        Effect.advisor(Effect.Metric.AUTHORITY, 5.0),
                                        Effect.region(Effect.Metric.CORRUPTION, -5.0)),
                                followUps()))));

        add(new DilemmaTemplate("curfew", DilemmaTemplate.Subject.GARRISONED,
                "dilemma_curfew_prompt", "warning", 0.0,
                options(
                        option("dilemma_curfew_opt_lift", "dilemma_curfew_lift_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, 10.0),
                                        Effect.region(Effect.Metric.INSURGENT_PRESENCE, 8.0)),
                                followUps()),
                        option("dilemma_curfew_opt_enforce", "dilemma_curfew_enforce_effect", 0.0,
                                effects(
                                        Effect.region(Effect.Metric.STABILITY, 5.0),
                                        Effect.region(Effect.Metric.POPULATION_SUPPORT, -10.0)),
                                followUps()))));

        validate();
    }

    private DilemmaCatalog() {
        // Static catalogue.
    }

    private static void add(DilemmaTemplate template) {
        BY_ID.put(template.getId(), template);
        ORDERED.add(template);
    }

    private static List<DilemmaTemplate.Option> options(DilemmaTemplate.Option... values) {
        return Collections.unmodifiableList(java.util.Arrays.asList(values));
    }

    private static DilemmaTemplate.Option option(String labelKey, String effectKey, double cost,
                                                 List<Effect> effects,
                                                 List<DilemmaTemplate.FollowUp> followUps) {
        return new DilemmaTemplate.Option(labelKey, effectKey, cost, effects, followUps);
    }

    private static DilemmaTemplate.FollowUp follow(LogEntry.Kind kind, int minDays, int extraDays,
                                                  double chance) {
        return new DilemmaTemplate.FollowUp(kind, minDays, extraDays, chance);
    }

    /**
     * Fails loudly at class load on authoring mistakes.
     *
     * <p>A dilemma with one option is a message pretending to be a decision, and an option with no
     * effects is a choice that does nothing — both look fine in code review and are obvious the
     * moment they appear on screen, which is too late.</p>
     */
    private static void validate() {
        for (DilemmaTemplate template : ORDERED) {
            if (template.getOptionCount() < 2) {
                throw new IllegalStateException(
                        template.getId() + " has fewer than two options");
            }
            boolean escapable = false;
            for (DilemmaTemplate.Option option : template.getOptions()) {
                if (option.getEffects().isEmpty()) {
                    throw new IllegalStateException(
                            template.getId() + " option " + option.getLabelKey()
                                    + " has no effects");
                }
                if (option.getTreasuryCost() <= 0.0) {
                    escapable = true;
                }
            }
            // Every dilemma needs one answer a broke state can give.
            //
            // A pending dilemma blocks both orders and day advancement, and the engine refuses an
            // unaffordable option without clearing it. So a template whose every option costs money
            // is a permanent softlock for a bankrupt campaign: no day can pass, no money can be
            // earned, and the only way out is deleting the save. All seventeen templates happen to
            // satisfy this today; nothing was stopping the eighteenth from not.
            if (!escapable) {
                throw new IllegalStateException(template.getId()
                        + " has no option a bankrupt campaign can afford, which would softlock it");
            }
        }
    }

    public static List<DilemmaTemplate> all() {
        return Collections.unmodifiableList(ORDERED);
    }

    public static DilemmaTemplate byId(String id) {
        return BY_ID.get(id);
    }

    /** Maps a format-2 save's {@code DilemmaType} name onto its ported template id. */
    public static String migrateLegacyType(String legacyName) {
        if (legacyName == null) {
            return null;
        }
        switch (legacyName) {
            case "TRUCE_OFFER":
                return "truce";
            case "HOSTAGE_CRISIS":
                return "hostage";
            case "FOREIGN_AID":
                return "aid";
            case "REFUGEE_WAVE":
                return "refugee";
            default:
                return null;
        }
    }
}
