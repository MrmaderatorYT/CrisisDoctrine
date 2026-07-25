package com.ccs.crisisdoctrine.ui.model;

import androidx.annotation.Nullable;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.engine.OrderRules;
import com.ccs.crisisdoctrine.model.AdvisorArchetype;
import com.ccs.crisisdoctrine.model.Difficulty;
import com.ccs.crisisdoctrine.model.DilemmaType;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.PendingDilemma;
import com.ccs.crisisdoctrine.model.PendingPerkOffer;
import com.ccs.crisisdoctrine.model.Perk;
import com.ccs.crisisdoctrine.model.PolicyDecision;
import com.ccs.crisisdoctrine.model.Region;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns game state into the panel of choices the player sees.
 *
 * <p>This is the logic that used to live across eight {@code render*} methods in
 * {@code MainActivity}, interleaved with view construction — which is why the View ended up owning
 * game rules (whether an order was affordable, whether a region had a garrison) and why the panel's
 * modality was inferred by re-reading {@code GameState} inside a render pass.</p>
 *
 * <p>Nothing here touches a {@code Context}: text is described with {@link TextRef} and resolved at
 * bind time, so a locale change re-renders correctly without regenerating state.</p>
 */
public final class ChoiceFactory {

    private ChoiceFactory() {
        // Static factory.
    }

    // ------------------------------------------------------------------
    // Setup
    // ------------------------------------------------------------------

    public static ChoicePanelState setupHome(boolean saveAvailable) {
        List<ChoiceOption> options = new ArrayList<>();
        if (saveAvailable) {
            options.add(ChoiceOption.of(
                            ChoiceOption.Action.CONTINUE_CAMPAIGN,
                            TextRef.res(R.string.choice_continue))
                    .accent(ChoiceOption.Accent.PRIMARY)
                    .icon(R.drawable.px_scroll)
                    .build());
        }
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.BEGIN_NEW_CAMPAIGN,
                        TextRef.res(R.string.choice_new_game))
                .accent(saveAvailable ? ChoiceOption.Accent.NEUTRAL : ChoiceOption.Accent.PRIMARY)
                .icon(R.drawable.px_sunrise)
                .build());
        return new ChoicePanelState(TextRef.res(R.string.app_name), options);
    }

    public static ChoicePanelState setupArchetype() {
        List<ChoiceOption> options = new ArrayList<>();
        for (AdvisorArchetype archetype : AdvisorArchetype.values()) {
            options.add(ChoiceOption.of(
                            ChoiceOption.Action.CHOOSE_ARCHETYPE,
                            TextRef.nameKey(archetype.getNameKey()))
                    .operand(archetype.name())
                    .subtitle(TextRef.nameKey(archetype.getDescriptionKey()))
                    .icon(archetypeIcon(archetype))
                    .build());
        }
        options.add(back(ChoiceOption.Action.BACK_TO_SETUP_HOME));
        return new ChoicePanelState(TextRef.res(R.string.setup_archetype_title), options);
    }

    public static ChoicePanelState setupDifficulty() {
        List<ChoiceOption> options = new ArrayList<>();
        for (Difficulty difficulty : Difficulty.values()) {
            options.add(ChoiceOption.of(
                            ChoiceOption.Action.CHOOSE_DIFFICULTY,
                            TextRef.nameKey(difficulty.getNameKey()))
                    .operand(difficulty.name())
                    .subtitle(TextRef.nameKey(difficulty.getDescriptionKey()))
                    .icon(R.drawable.px_star)
                    .build());
        }
        // Back from difficulty returns to the archetype step, not to the home panel.
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.BEGIN_NEW_CAMPAIGN,
                        TextRef.res(R.string.choice_back))
                .build());
        return new ChoicePanelState(TextRef.res(R.string.setup_difficulty_title), options);
    }

    // ------------------------------------------------------------------
    // In-game
    // ------------------------------------------------------------------

    public static ChoicePanelState main() {
        List<ChoiceOption> options = new ArrayList<>();
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.NEXT_DAY,
                        TextRef.res(R.string.choice_next_day))
                .accent(ChoiceOption.Accent.PRIMARY)
                .icon(R.drawable.px_sunrise)
                .build());
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.REGION_REPORT,
                        TextRef.res(R.string.choice_region_report))
                .icon(R.drawable.px_scroll)
                .build());
        return new ChoicePanelState(null, options);
    }

    /** Orders available in one region, each carrying its cost, effect and any refusal. */
    public static ChoicePanelState orders(GameState state, Region region) {
        List<ChoiceOption> options = new ArrayList<>();
        for (PolicyDecision decision : PolicyDecision.values()) {
            OrderRules.Refusal refusal = OrderRules.evaluate(state, region, decision);
            ChoiceOption.Builder builder = ChoiceOption.of(
                            ChoiceOption.Action.ISSUE_ORDER,
                            TextRef.res(orderLabel(decision)))
                    .operand(decision.name())
                    .subtitle(TextRef.res(orderDescription(decision)))
                    .icon(orderIcon(decision))
                    .accent(orderAccent(decision));

            int cost = (int) decision.getTreasuryCost();
            if (cost > 0) {
                builder.cost(cost);
            }
            if (refusal != OrderRules.Refusal.NONE) {
                builder.disabled(refusalText(refusal, decision));
            }
            options.add(builder.build());
        }
        options.add(back(ChoiceOption.Action.BACK_TO_MAIN));
        return new ChoicePanelState(
                TextRef.res(R.string.choice_order_title, region.getNameKey()), options);
    }

    /**
     * The modal story choice. Unaffordable options stay listed and state their price, because
     * knowing what you cannot afford is part of the decision.
     */
    public static ChoicePanelState dilemma(GameState state, PendingDilemma dilemma) {
        List<ChoiceOption> options = new ArrayList<>();
        DilemmaType type = dilemma.getType();
        for (int index = 0; index < DilemmaType.OPTION_COUNT; index++) {
            int cost = (int) type.getOptionCost(index);
            ChoiceOption.Builder builder = ChoiceOption.of(
                            ChoiceOption.Action.RESOLVE_DILEMMA,
                            TextRef.res(dilemmaOptionLabel(type, index)))
                    .index(index)
                    .accent(index == 0
                            ? ChoiceOption.Accent.WARNING : ChoiceOption.Accent.NEUTRAL);
            if (cost > 0) {
                builder.cost(cost);
                if (state.getTreasury() < cost) {
                    builder.disabled(TextRef.res(R.string.reason_too_expensive));
                }
            }
            options.add(builder.build());
        }
        return new ChoicePanelState(
                TextRef.res(R.string.dilemma_title, dilemma.getRegionNameKey()), options);
    }

    public static ChoicePanelState perkOffer(PendingPerkOffer offer) {
        List<ChoiceOption> options = new ArrayList<>();
        for (int index = 0; index < 2; index++) {
            Perk perk = offer.getOption(index);
            options.add(ChoiceOption.of(
                            ChoiceOption.Action.CHOOSE_PERK,
                            TextRef.nameKey(perk.getNameKey()))
                    .index(index)
                    .subtitle(TextRef.nameKey(perk.getDescriptionKey()))
                    .icon(R.drawable.px_star)
                    .accent(ChoiceOption.Accent.POSITIVE)
                    .build());
        }
        return new ChoicePanelState(
                TextRef.res(R.string.perk_title, String.valueOf(offer.getLevel())), options);
    }

    public static ChoicePanelState gameOver() {
        List<ChoiceOption> options = new ArrayList<>();
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.BEGIN_NEW_CAMPAIGN,
                        TextRef.res(R.string.choice_new_game))
                .accent(ChoiceOption.Accent.PRIMARY)
                .icon(R.drawable.px_sunrise)
                .build());
        return new ChoicePanelState(null, options);
    }

    /** The simulation died. One inert explanation plus the only way out. */
    public static ChoicePanelState faulted() {
        List<ChoiceOption> options = new ArrayList<>();
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.NONE,
                        TextRef.res(R.string.faulted_body))
                .icon(R.drawable.px_alert)
                .build());
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.BEGIN_NEW_CAMPAIGN,
                        TextRef.res(R.string.choice_new_game))
                .accent(ChoiceOption.Accent.PRIMARY)
                .build());
        return new ChoicePanelState(TextRef.res(R.string.faulted_title), options);
    }

    // ------------------------------------------------------------------
    // Mapping tables
    // ------------------------------------------------------------------

    private static ChoiceOption back(ChoiceOption.Action action) {
        return ChoiceOption.of(action, TextRef.res(R.string.choice_back)).build();
    }

    private static TextRef refusalText(OrderRules.Refusal refusal, PolicyDecision decision) {
        switch (refusal) {
            case NO_ACTION_POINTS:
                return TextRef.res(R.string.reason_no_action_points);
            case TOO_EXPENSIVE:
                return TextRef.res(R.string.reason_too_expensive);
            case NEEDS_AUTHORITY:
                return TextRef.res(R.string.reason_needs_authority,
                        String.valueOf((int) decision.getRequiredAuthority()));
            case NEEDS_TRUST:
                return TextRef.res(R.string.reason_needs_trust,
                        String.valueOf((int) decision.getRequiredTrust()));
            case NO_ARMY_IN_RESERVE:
                return TextRef.res(R.string.reason_no_army_in_reserve);
            case REGION_ALREADY_GARRISONED:
                return TextRef.res(R.string.reason_region_garrisoned);
            case NO_GARRISON_TO_WITHDRAW:
                return TextRef.res(R.string.reason_no_garrison);
            case BLOCKED_BY_PENDING_CHOICE:
            case GAME_OVER:
            default:
                return TextRef.res(R.string.reason_pending_choice);
        }
    }

    private static int orderLabel(PolicyDecision decision) {
        switch (decision) {
            case DEPLOY_ARMY:
                return R.string.op_deploy_army;
            case WITHDRAW_ARMY:
                return R.string.op_withdraw_army;
            case COUNTER_INSURGENCY_SWEEP:
                return R.string.op_sweep;
            case FUND_INFRASTRUCTURE:
                return R.string.op_fund_infrastructure;
            case ANTI_CORRUPTION_CAMPAIGN:
                return R.string.op_anti_corruption;
            case HEARTS_AND_MINDS:
            default:
                return R.string.op_hearts_minds;
        }
    }

    private static int orderDescription(PolicyDecision decision) {
        switch (decision) {
            case DEPLOY_ARMY:
                return R.string.op_deploy_army_desc;
            case WITHDRAW_ARMY:
                return R.string.op_withdraw_army_desc;
            case COUNTER_INSURGENCY_SWEEP:
                return R.string.op_sweep_desc;
            case FUND_INFRASTRUCTURE:
                return R.string.op_fund_infrastructure_desc;
            case ANTI_CORRUPTION_CAMPAIGN:
                return R.string.op_anti_corruption_desc;
            case HEARTS_AND_MINDS:
            default:
                return R.string.op_hearts_minds_desc;
        }
    }

    private static int orderIcon(PolicyDecision decision) {
        switch (decision) {
            case DEPLOY_ARMY:
                return R.drawable.px_tank;
            case WITHDRAW_ARMY:
                return R.drawable.px_retreat;
            case COUNTER_INSURGENCY_SWEEP:
                return R.drawable.px_crosshair;
            case FUND_INFRASTRUCTURE:
                return R.drawable.px_tools;
            case ANTI_CORRUPTION_CAMPAIGN:
                return R.drawable.px_cuffs;
            case HEARTS_AND_MINDS:
            default:
                return R.drawable.px_heart;
        }
    }

    /** Colour by what the order costs the population, not by whether it is useful. */
    private static ChoiceOption.Accent orderAccent(PolicyDecision decision) {
        switch (decision) {
            case COUNTER_INSURGENCY_SWEEP:
                return ChoiceOption.Accent.NEGATIVE;
            case WITHDRAW_ARMY:
                return ChoiceOption.Accent.WARNING;
            case HEARTS_AND_MINDS:
            case FUND_INFRASTRUCTURE:
                return ChoiceOption.Accent.POSITIVE;
            default:
                return ChoiceOption.Accent.NEUTRAL;
        }
    }

    private static int archetypeIcon(AdvisorArchetype archetype) {
        switch (archetype) {
            case GENERAL:
                return R.drawable.px_commander;
            case TECHNOCRAT:
                return R.drawable.px_briefcase;
            case POPULIST:
            default:
                return R.drawable.px_press;
        }
    }

    private static int dilemmaOptionLabel(DilemmaType type, int index) {
        switch (type) {
            case TRUCE_OFFER:
                return index == 0
                        ? R.string.dilemma_truce_opt_accept : R.string.dilemma_truce_opt_refuse;
            case HOSTAGE_CRISIS:
                return index == 0
                        ? R.string.dilemma_hostage_opt_storm : R.string.dilemma_hostage_opt_pay;
            case FOREIGN_AID:
                return index == 0
                        ? R.string.dilemma_aid_opt_accept : R.string.dilemma_aid_opt_decline;
            case REFUGEE_WAVE:
            default:
                return index == 0
                        ? R.string.dilemma_refugee_opt_shelter : R.string.dilemma_refugee_opt_close;
        }
    }

    @Nullable
    public static PolicyDecision decisionOf(ChoiceOption option) {
        String operand = option.getOperand();
        if (operand == null) {
            return null;
        }
        try {
            return PolicyDecision.valueOf(operand);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
