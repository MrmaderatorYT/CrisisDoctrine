package com.ccs.crisisdoctrine.ui.model;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.engine.RepublicDirector;
import com.ccs.crisisdoctrine.model.Faction;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.RegionalFigure;
import com.ccs.crisisdoctrine.model.RepublicAction;
import com.ccs.crisisdoctrine.model.RepublicState;

import java.util.ArrayList;
import java.util.List;

/** Republic presentation routes. The director decides every cost and eligibility rule. */
public final class RepublicChoiceFactory {
    private RepublicChoiceFactory() { }

    public static ChoicePanelState create(GameState state, String route, String target) {
        RepublicState republic = state.getRepublic();
        List<ChoiceOption> rows = new ArrayList<>();
        int title = R.string.republic_hub_title;
        switch (route) {
            case "briefing":
                title = R.string.republic_briefing_title;
                for (RepublicState.BriefingItem item : republic.briefing) addItem(rows, item);
                if (republic.briefing.isEmpty()) info(rows, R.string.republic_briefing_empty);
                for (RepublicState.Promise p : republic.promises) {
                    if (p.status == RepublicState.PromiseStatus.PENDING) promise(rows, state, p);
                }
                if (republic.story != null && republic.story.awaitingChoice) {
                    link(rows, "stories", R.string.republic_story_choice_due,
                            R.string.republic_story_choice_due_desc, R.drawable.px_alert);
                }
                link(rows, "changes", R.string.republic_changes_title,
                        R.string.republic_changes_desc, R.drawable.px_scroll);
                rows.add(ChoiceOption.of(ChoiceOption.Action.NEXT_DAY,
                                TextRef.res(R.string.choice_next_day))
                        .accent(ChoiceOption.Accent.PRIMARY).icon(R.drawable.px_sunrise).build());
                break;
            case "changes":
                title = R.string.republic_changes_title;
                info(rows, R.string.republic_changes_desc);
                for (RepublicState.BriefingItem item : republic.changes) addItem(rows, item);
                if (republic.changes.isEmpty()) info(rows, R.string.republic_changes_empty);
                break;
            case "stories":
                title = R.string.republic_stories_title;
                RepublicState.Story story = republic.story;
                if (story == null) {
                    info(rows, R.string.republic_stories_wait, republic.completedStories,
                            republic.nextStoryDay);
                } else {
                    rows.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                                    TextRef.nameKey(story.getTitleKey()))
                            .subtitle(TextRef.nameKey(story.getDescriptionKey(),
                                    regionName(state, story.regionId)))
                            .icon(R.drawable.px_alert).build());
                    rows.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                                    TextRef.nameKey(story.getBranchKey()))
                            .subtitle(TextRef.res(story.awaitingChoice
                                            ? R.string.republic_story_ready : R.string.republic_story_followup,
                                    story.dueDay)).build());
                    for (RepublicAction a : RepublicAction.values()) {
                        if (a.isStory()) action(rows, state, a, story.regionId);
                    }
                }
                break;
            case "promises":
                title = R.string.republic_promises_title;
                info(rows, R.string.republic_promises_summary,
                        republic.keptPromises, republic.brokenPromises);
                if (republic.promises.isEmpty()) info(rows, R.string.republic_promises_empty);
                for (RepublicState.Promise p : republic.promises) promise(rows, state, p);
                break;
            case "figures":
                title = R.string.republic_figures_title;
                info(rows, R.string.republic_figures_desc);
                for (Region region : state.getRegions()) {
                    RepublicState.FigureStats stats = republic.figures.get(region.getId());
                    if (stats == null || region.getRegionalFigure() == null) continue;
                    rows.add(ChoiceOption.of(ChoiceOption.Action.SELECT_FIGURE,
                                    TextRef.nameKey(region.getNameKey()))
                            .operand(region.getId())
                            .subtitle(TextRef.res(R.string.republic_figure_stats,
                                    Math.round(stats.loyalty), Math.round(stats.competence),
                                    Math.round(stats.ambition)))
                            .icon(R.drawable.px_briefcase).build());
                }
                break;
            case "figure":
                title = R.string.republic_figures_title;
                Region figureRegion = state.findRegion(target);
                RepublicState.FigureStats stats = republic.figures.get(target);
                if (figureRegion != null && stats != null) {
                    RegionalFigure figure = figureRegion.getRegionalFigure();
                    rows.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                                    TextRef.nameKey(figureRegion.getNameKey()))
                            .subtitle(TextRef.res(R.string.republic_figure_person,
                                    figure == null ? "" : figure.getName(),
                                    figure == null ? "" : figure.getRole().getNameKey()))
                            .icon(R.drawable.px_briefcase).build());
                    info(rows, R.string.republic_figure_stats, Math.round(stats.loyalty),
                            Math.round(stats.competence), Math.round(stats.ambition));
                    if (stats.replacements > 0) info(rows, R.string.republic_figure_replaced,
                            stats.replacements);
                    for (RepublicAction a : RepublicAction.values()) {
                        if (a.isFigure()) action(rows, state, a, target);
                    }
                }
                break;
            case "negotiations":
                title = R.string.republic_negotiations_title;
                info(rows, R.string.republic_negotiations_desc);
                for (Faction faction : state.getFactions()) {
                    if (faction.isDefunct() && !republic.settlements.containsKey(faction.getId())) continue;
                    rows.add(ChoiceOption.of(ChoiceOption.Action.SELECT_NEGOTIATION,
                                    TextRef.nameKey(faction.getKnownLevel() >= Faction.INTEL_RUMOURED
                                            ? faction.getNameKey() : "intel_unknown_faction"))
                            .operand(faction.getId())
                            .subtitle(TextRef.nameKey(faction.getKnownLevel() >= Faction.INTEL_IDENTIFIED
                                    ? faction.getIdeology().getNameKey() : "republic_faction_identify"))
                            .icon(R.drawable.px_whiteflag).build());
                }
                if (rows.size() == 1) info(rows, R.string.republic_negotiations_empty);
                break;
            case "negotiation":
                title = R.string.republic_negotiations_title;
                Faction faction = state.findFaction(target);
                if (faction != null) {
                    rows.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                                    TextRef.nameKey(faction.getKnownLevel() >= Faction.INTEL_RUMOURED
                                            ? faction.getNameKey() : "intel_unknown_faction"))
                            .subtitle(TextRef.res(R.string.republic_faction_profile,
                                    faction.getKnownLevel() >= Faction.INTEL_IDENTIFIED
                                            ? faction.getIdeology().getNameKey() : "republic_faction_identify",
                                    faction.getKnownLevel() >= Faction.INTEL_IDENTIFIED
                                            ? "leader_trait_" + faction.getLeaderTrait().name()
                                                    .toLowerCase(java.util.Locale.ROOT)
                                            : "republic_faction_identify"))
                            .icon(R.drawable.px_whiteflag).build());
                    RepublicState.Settlement deal = republic.settlements.get(target);
                    if (deal == null) info(rows, R.string.republic_settlement_none);
                    else {
                        info(rows, R.string.republic_settlement_since, deal.agreementDay);
                        if (deal.ceasefireUntil >= state.getDay() && deal.ceasefireUntil > 0) info(rows,
                                R.string.republic_settlement_ceasefire, deal.ceasefireUntil);
                        if (deal.amnesty) info(rows, R.string.republic_settlement_amnesty);
                        if (deal.autonomous) info(rows, R.string.republic_settlement_autonomy);
                        if (deal.sponsorCut) info(rows, R.string.republic_settlement_sponsor);
                    }
                    for (RepublicAction a : RepublicAction.values()) {
                        if (a.isNegotiation()) action(rows, state, a, target);
                    }
                }
                break;
            case "recovery":
                title = R.string.republic_recovery_title;
                info(rows, republic.recoveryActive ? R.string.republic_recovery_progress
                        : R.string.republic_recovery_locked, Math.round(republic.recoveryProgress));
                for (Region region : state.getRegions()) {
                    rows.add(ChoiceOption.of(ChoiceOption.Action.SELECT_RECOVERY,
                                    TextRef.nameKey(region.getNameKey()))
                            .operand(region.getId()).icon(R.drawable.px_tools).build());
                }
                break;
            case "recovery_region":
                title = R.string.republic_recovery_title;
                rows.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                        TextRef.nameKey(regionName(state, target))).build());
                info(rows, R.string.republic_recovery_progress,
                        Math.round(republic.recoveryProgress));
                for (RepublicAction a : RepublicAction.values()) {
                    if (a.isRecovery()) action(rows, state, a, target);
                }
                break;
            default:
                rows.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                                TextRef.nameKey(republic.scenario.getNameKey()))
                        .subtitle(TextRef.nameKey(republic.scenario.getObjectiveKey()))
                        .icon(R.drawable.px_trophy).build());
                info(rows, republic.objectiveCompleted ? R.string.republic_objective_complete
                        : R.string.republic_objective_progress, Math.round(republic.objectiveProgress));
                link(rows, "briefing", R.string.republic_briefing_title,
                        R.string.republic_briefing_desc, R.drawable.px_sunrise);
                link(rows, "stories", R.string.republic_stories_title,
                        R.string.republic_stories_desc, R.drawable.px_alert);
                link(rows, "promises", R.string.republic_promises_title,
                        R.string.republic_promises_desc, R.drawable.px_scroll);
                link(rows, "figures", R.string.republic_figures_title,
                        R.string.republic_figures_desc, R.drawable.px_briefcase);
                link(rows, "negotiations", R.string.republic_negotiations_title,
                        R.string.republic_negotiations_desc, R.drawable.px_whiteflag);
                link(rows, "recovery", R.string.republic_recovery_title,
                        R.string.republic_recovery_desc, R.drawable.px_tools);
                rows.add(ChoiceOption.of(ChoiceOption.Action.SHOW_CHRONICLE,
                                TextRef.res(R.string.republic_chronicle_title))
                        .subtitle(TextRef.res(R.string.republic_chronicle_desc))
                        .icon(R.drawable.px_trophy).build());
                break;
        }
        rows.add(ChoiceOption.of("hub".equals(route) ? ChoiceOption.Action.BACK_TO_MAIN
                        : ChoiceOption.Action.OPEN_REPUBLIC,
                TextRef.res(R.string.choice_back)).build());
        return new ChoicePanelState(TextRef.res(title), rows);
    }

    private static void promise(List<ChoiceOption> rows, GameState state, RepublicState.Promise p) {
        rows.add(ChoiceOption.of(ChoiceOption.Action.SELECT_REGION,
                        TextRef.nameKey(p.objective))
                .operand(p.regionId)
                .subtitle(TextRef.res(R.string.republic_promise_details,
                        regionName(state, p.regionId), p.deadline,
                        Math.round(p.progress), Math.round(p.targetProgress),
                        "republic_promise_status_" + p.status.name().toLowerCase(java.util.Locale.ROOT)))
                .accent(p.status == RepublicState.PromiseStatus.BROKEN ? ChoiceOption.Accent.NEGATIVE
                        : p.status == RepublicState.PromiseStatus.KEPT ? ChoiceOption.Accent.POSITIVE
                        : ChoiceOption.Accent.WARNING)
                .icon(R.drawable.px_scroll).build());
    }

    private static void action(List<ChoiceOption> rows, GameState state,
                               RepublicAction action, String target) {
        ChoiceOption.Builder row = ChoiceOption.of(ChoiceOption.Action.RUN_REPUBLIC_ACTION,
                        TextRef.nameKey(action.getNameKey()))
                .operand(action.name() + "|" + target)
                .subtitle(TextRef.nameKey(action.getDescriptionKey()))
                .cost((int) Math.round(action.getCost()))
                .icon(action.isNegotiation() ? R.drawable.px_whiteflag : R.drawable.px_tools);
        String reason = RepublicDirector.unavailableReason(state, action, target);
        if (state.getStatus().isGameOver()) row.disabled(TextRef.res(R.string.republic_unavailable_finished));
        else if (state.hasBlockingChoice()) row.disabled(TextRef.res(R.string.reason_pending_choice));
        else if (state.getActionPointsLeft() <= 0 && !state.getCheats().isFreeOrders()) {
            row.disabled(TextRef.res(R.string.reason_no_action_points));
        } else if (reason != null) row.disabled(TextRef.nameKey(reason));
        rows.add(row.build());
    }

    private static String regionName(GameState state, String id) {
        Region region = state.findRegion(id);
        return region == null ? id : region.getNameKey();
    }
    private static void info(List<ChoiceOption> rows, int key, Object... args) {
        rows.add(ChoiceOption.of(ChoiceOption.Action.NONE, TextRef.res(key, args)).build());
    }
    private static void addItem(List<ChoiceOption> rows, RepublicState.BriefingItem item) {
        rows.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                TextRef.nameKey(item.key, (Object[]) item.args)).build());
    }
    private static void link(List<ChoiceOption> rows, String route, int title, int subtitle, int icon) {
        rows.add(ChoiceOption.of(ChoiceOption.Action.OPEN_REPUBLIC_PANEL, TextRef.res(title))
                .operand(route).subtitle(TextRef.res(subtitle)).icon(icon).build());
    }
}
