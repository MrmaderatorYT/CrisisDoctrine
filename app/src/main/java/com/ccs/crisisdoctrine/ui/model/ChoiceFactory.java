package com.ccs.crisisdoctrine.ui.model;

import androidx.annotation.Nullable;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.engine.DoctrineCatalog;
import com.ccs.crisisdoctrine.engine.DoctrineRules;
import com.ccs.crisisdoctrine.engine.OrderRules;
import com.ccs.crisisdoctrine.engine.WorldGenerator;
import com.ccs.crisisdoctrine.model.AdvisorArchetype;
import com.ccs.crisisdoctrine.model.Difficulty;
import com.ccs.crisisdoctrine.model.DilemmaType;
import com.ccs.crisisdoctrine.model.DoctrineBranch;
import com.ccs.crisisdoctrine.model.DoctrineNode;
import com.ccs.crisisdoctrine.model.DoctrineState;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.GameStatus;
import com.ccs.crisisdoctrine.model.PendingDilemma;
import com.ccs.crisisdoctrine.model.PendingPerkOffer;
import com.ccs.crisisdoctrine.model.Perk;
import com.ccs.crisisdoctrine.model.PolicyDecision;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.ui.RegionArt;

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

    /**
     * The last setup step. Veridia is kept as an explicit option, not a legacy fallback: it is the
     * tuned opening scenario, and a generated republic is a rougher, different experience.
     */
    public static ChoicePanelState setupWorld() {
        List<ChoiceOption> options = new ArrayList<>();
        options.add(ChoiceOption.of(ChoiceOption.Action.CHOOSE_WORLD,
                        TextRef.res(R.string.world_veridia))
                .operand("0")
                .subtitle(TextRef.res(R.string.world_veridia_desc))
                .icon(R.drawable.region_verhava)
                .accent(ChoiceOption.Accent.PRIMARY)
                .build());
        for (Integer size : WorldGenerator.offeredSizes()) {
            options.add(ChoiceOption.of(ChoiceOption.Action.CHOOSE_WORLD,
                            TextRef.res(R.string.world_generated, size))
                    .operand(String.valueOf(size))
                    .subtitle(TextRef.res(R.string.world_generated_desc))
                    .icon(R.drawable.px_scroll)
                    .build());
        }
        options.add(ChoiceOption.of(ChoiceOption.Action.BEGIN_NEW_CAMPAIGN,
                        TextRef.res(R.string.choice_back))
                .build());
        return new ChoicePanelState(TextRef.res(R.string.setup_world_title), options);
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
                        ChoiceOption.Action.OPEN_DOCTRINES,
                        TextRef.res(R.string.choice_doctrines))
                .icon(R.drawable.px_star)
                .build());
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.REGION_REPORT,
                        TextRef.res(R.string.choice_region_report))
                .icon(R.drawable.px_scroll)
                .build());
        // A way out of a running campaign. Its absence meant the only exit was killing the app.
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.LEAVE_CAMPAIGN,
                        TextRef.res(R.string.choice_leave_campaign))
                .subtitle(TextRef.res(R.string.choice_leave_campaign_desc))
                .icon(R.drawable.px_retreat)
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
     * The story decision, as a full-attention surface.
     *
     * <p>Unaffordable options stay listed and state their price: knowing what you cannot afford is
     * part of the decision. Each option carries the consequence it actually produces, taken from
     * the engine's effects, including whether it schedules something days away — for half of these
     * "this may come back" is the most important thing to know.</p>
     */
    public static TakeoverState dilemma(GameState state, PendingDilemma dilemma) {
        List<ChoiceOption> options = new ArrayList<>();
        DilemmaType type = dilemma.getType();
        for (int index = 0; index < DilemmaType.OPTION_COUNT; index++) {
            int cost = (int) type.getOptionCost(index);
            ChoiceOption.Builder builder = ChoiceOption.of(
                            ChoiceOption.Action.RESOLVE_DILEMMA,
                            TextRef.res(dilemmaOptionLabel(type, index)))
                    .index(index)
                    .subtitle(TextRef.res(dilemmaOptionEffect(type, index)))
                    .accent(dilemmaOptionAccent(type, index));
            if (cost > 0) {
                builder.cost(cost);
                if (state.getTreasury() < cost) {
                    builder.disabled(TextRef.res(R.string.reason_too_expensive));
                }
            }
            options.add(builder.build());
        }
        return TakeoverState.of(TakeoverState.Mood.DILEMMA,
                        TextRef.nameKey(dilemma.getRegionNameKey()), options)
                .kicker(TextRef.res(R.string.dilemma_kicker))
                .body(TextRef.res(dilemmaPrompt(type), dilemma.getRegionNameKey()))
                .art(dilemmaArt(state, dilemma))
                .icon(dilemmaIcon(type))
                .requireConfirmation()
                .build();
    }

    public static TakeoverState perkOffer(PendingPerkOffer offer) {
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
        // No confirmation step: a perk is a reward, every option is an improvement, and there is
        // nothing here to fire by accident and regret.
        return TakeoverState.of(TakeoverState.Mood.REWARD,
                        TextRef.res(R.string.perk_title, offer.getLevel()), options)
                .kicker(TextRef.res(R.string.perk_kicker))
                .icon(R.drawable.px_star)
                .build();
    }

    /**
     * The doctrine tree, grouped by branch.
     *
     * <p>Rendered as a grouped list rather than a pannable graph of icons. On a phone the graph
     * loses to the list on legibility every time, and the information that actually matters — what
     * a doctrine does, what it costs, why it is unavailable — is text either way.</p>
     *
     * <p>Nothing is hidden. A locked-out doctrine stays listed as given up, because seeing the road
     * not taken is what makes the choice feel committed to; an unmet prerequisite stays listed
     * because it tells the player what to buy next.</p>
     */
    public static ChoicePanelState doctrines(GameState state) {
        List<ChoiceOption> options = new ArrayList<>();
        DoctrineState owned = state.getDoctrines();
        double capital = state.getPoliticalCapital();

        DoctrineBranch heading = null;
        for (DoctrineNode node : DoctrineCatalog.all()) {
            if (node.getBranch() != heading) {
                heading = node.getBranch();
                // An inert row acts as the branch heading: it keeps the list one flat adapter
                // instead of introducing a second view type for four labels.
                options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                                TextRef.nameKey(heading.getNameKey()))
                        .accent(ChoiceOption.Accent.NEUTRAL)
                        .build());
            }

            DoctrineRules.Refusal refusal = DoctrineRules.evaluate(owned, node, capital);
            ChoiceOption.Builder builder = ChoiceOption.of(
                            ChoiceOption.Action.ADOPT_DOCTRINE,
                            TextRef.nameKey(node.getNameKey()))
                    .operand(node.getId())
                    .subtitle(TextRef.nameKey(node.getDescriptionKey()))
                    .cost(node.getPoliticalCapitalCost(),
                            ChoiceOption.CostKind.POLITICAL_CAPITAL)
                    .accent(doctrineAccent(refusal));
            if (refusal != DoctrineRules.Refusal.NONE) {
                builder.disabled(doctrineRefusalText(refusal, node));
            }
            options.add(builder.build());
        }

        options.add(back(ChoiceOption.Action.BACK_TO_MAIN));
        return new ChoicePanelState(TextRef.res(R.string.doctrine_title), options);
    }

    private static ChoiceOption.Accent doctrineAccent(DoctrineRules.Refusal refusal) {
        switch (refusal) {
            case NONE:
                return ChoiceOption.Accent.PRIMARY;
            case ALREADY_OWNED:
                return ChoiceOption.Accent.POSITIVE;
            default:
                return ChoiceOption.Accent.NEUTRAL;
        }
    }

    private static TextRef doctrineRefusalText(DoctrineRules.Refusal refusal, DoctrineNode node) {
        switch (refusal) {
            case ALREADY_OWNED:
                return TextRef.res(R.string.reason_doctrine_owned);
            case LOCKED_OUT:
                return TextRef.res(R.string.reason_doctrine_locked);
            case MISSING_PREREQUISITE:
                return TextRef.res(R.string.reason_doctrine_prerequisite);
            case NOT_ENOUGH_CAPITAL:
            default:
                return TextRef.res(R.string.reason_doctrine_capital,
                        node.getPoliticalCapitalCost());
        }
    }

    /** The campaign is over: what happened, and the way to start again. */
    public static TakeoverState ending(GameState state) {
        boolean won = state.getStatus() == GameStatus.VICTORY;
        List<ChoiceOption> options = new ArrayList<>();
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.BEGIN_NEW_CAMPAIGN,
                        TextRef.res(R.string.choice_new_game))
                .accent(ChoiceOption.Accent.PRIMARY)
                .icon(R.drawable.px_sunrise)
                .build());
        return TakeoverState.of(
                        won ? TakeoverState.Mood.TRIUMPH : TakeoverState.Mood.DISASTER,
                        TextRef.res(won ? R.string.ending_victory_title
                                : R.string.ending_defeat_title),
                        options)
                .kicker(TextRef.res(R.string.ending_kicker, String.valueOf(state.getDay())))
                .body(TextRef.res(endingBody(state.getStatus())))
                .icon(won ? R.drawable.px_trophy : R.drawable.px_ruins)
                .build();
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
                        (int) decision.getRequiredAuthority());
            case NEEDS_TRUST:
                return TextRef.res(R.string.reason_needs_trust,
                        (int) decision.getRequiredTrust());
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

    private static Integer dilemmaArt(GameState state, PendingDilemma dilemma) {
        Region region = state.findRegion(dilemma.getRegionId());
        return region == null
                ? RegionArt.resolve(dilemma.getRegionId())
                : RegionArt.resolveByTerrain(region.getId(), region.getTerrain());
    }

    private static int dilemmaPrompt(DilemmaType type) {
        switch (type) {
            case TRUCE_OFFER:
                return R.string.log_dilemma_truce_prompt;
            case HOSTAGE_CRISIS:
                return R.string.log_dilemma_hostage_prompt;
            case FOREIGN_AID:
                return R.string.log_dilemma_aid_prompt;
            case REFUGEE_WAVE:
            default:
                return R.string.log_dilemma_refugee_prompt;
        }
    }

    private static int dilemmaIcon(DilemmaType type) {
        switch (type) {
            case TRUCE_OFFER:
                return R.drawable.px_whiteflag;
            case HOSTAGE_CRISIS:
                return R.drawable.px_cuffs;
            case FOREIGN_AID:
                return R.drawable.px_briefcase;
            case REFUGEE_WAVE:
            default:
                return R.drawable.px_retreat;
        }
    }

    /** Consequence text, written from the effects {@code applyDilemmaChoice} actually applies. */
    private static int dilemmaOptionEffect(DilemmaType type, int index) {
        switch (type) {
            case TRUCE_OFFER:
                return index == 0
                        ? R.string.dilemma_truce_accept_effect
                        : R.string.dilemma_truce_refuse_effect;
            case HOSTAGE_CRISIS:
                return index == 0
                        ? R.string.dilemma_hostage_storm_effect
                        : R.string.dilemma_hostage_pay_effect;
            case FOREIGN_AID:
                return index == 0
                        ? R.string.dilemma_aid_accept_effect
                        : R.string.dilemma_aid_decline_effect;
            case REFUGEE_WAVE:
            default:
                return index == 0
                        ? R.string.dilemma_refugee_shelter_effect
                        : R.string.dilemma_refugee_close_effect;
        }
    }

    /**
     * Accent by what the option costs the population, not by which is "correct". Both options of a
     * dilemma are meant to hurt somewhere; the colour says where.
     */
    private static ChoiceOption.Accent dilemmaOptionAccent(DilemmaType type, int index) {
        switch (type) {
            case TRUCE_OFFER:
                return index == 0 ? ChoiceOption.Accent.WARNING : ChoiceOption.Accent.NEGATIVE;
            case HOSTAGE_CRISIS:
                return index == 0 ? ChoiceOption.Accent.NEGATIVE : ChoiceOption.Accent.WARNING;
            case FOREIGN_AID:
                return index == 0 ? ChoiceOption.Accent.WARNING : ChoiceOption.Accent.NEUTRAL;
            case REFUGEE_WAVE:
            default:
                return index == 0 ? ChoiceOption.Accent.POSITIVE : ChoiceOption.Accent.NEGATIVE;
        }
    }

    private static int endingBody(GameStatus status) {
        switch (status) {
            case VICTORY:
                return R.string.log_victory;
            case DEFEAT_AUTHORITY:
                return R.string.log_defeat_authority;
            case DEFEAT_INSURGENCY:
                return R.string.log_defeat_insurgency;
            case DEFEAT_STABILITY:
            default:
                return R.string.log_defeat_stability;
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
