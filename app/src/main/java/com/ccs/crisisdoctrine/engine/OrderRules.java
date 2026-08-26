package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.PolicyDecision;
import com.ccs.crisisdoctrine.model.Region;

/**
 * The single authority on whether an order can be issued, and on why not.
 *
 * <p>These rules used to exist twice. {@code MainActivity.addOrderChoice} decided whether to
 * enable a button, and {@code GameEngine.resolveOrder} independently re-validated and silently
 * dropped anything it disagreed with — so a disagreement between them showed up as a button that
 * consumed a tap and did nothing, with no message. Worse, {@link PolicyDecision#isUnlockedFor} had
 * existed all along and neither of them called it.</p>
 *
 * <p>Everything lives here now, in the engine package: the View asks what is possible, the engine
 * asks the same question before applying, and both get the same answer. The class is pure and
 * Android-free, so it stays testable and usable from either side.</p>
 *
 * <p>Refusals are returned as a {@link Refusal} enum rather than a boolean, because "you cannot do
 * this" is useless to a player and "you need Authority 45" is a goal. The UI turns the enum into
 * localized prose; the reason itself is not the UI's business to derive.</p>
 */
public final class OrderRules {

    /** Why an order is unavailable. {@link #NONE} means it can be issued. */
    public enum Refusal {
        NONE,
        /** The campaign is over; nothing can be ordered. */
        GAME_OVER,
        /** A dilemma or a level-up reward is waiting and blocks all other action. */
        BLOCKED_BY_PENDING_CHOICE,
        /** No action points left today. */
        NO_ACTION_POINTS,
        /** The treasury cannot cover the cost. */
        TOO_EXPENSIVE,
        /** The advisor's authority is below the order's requirement. */
        NEEDS_AUTHORITY,
        /** The advisor's trust is below the order's requirement. */
        NEEDS_TRUST,
        /** Deployment with an empty strategic reserve. */
        NO_ARMY_IN_RESERVE,
        /** Deployment into a region that already has a garrison. */
        REGION_ALREADY_GARRISONED,
        /** Withdrawal from a region that has no garrison. */
        NO_GARRISON_TO_WITHDRAW,
        /** The region already supplies itself. */
        ALREADY_A_DEPOT,
        /** There is no damaged route or closed port to repair. */
        NOTHING_TO_REPAIR,
        /** A convoy escort is already active in this region. */
        CONVOY_ALREADY_PROTECTED
    }

    private OrderRules() {
        // Static utility class.
    }

    /**
     * Evaluates one order against one region.
     *
     * <p>Order matters: campaign-wide blockers come first, then affordability, then the RPG stat
     * gates, then the order's own preconditions. That ordering is what the player reads, so it
     * should surface the most fundamental obstacle rather than an incidental one — being told
     * "needs Authority 45" is misleading when the real problem is that the day is spent.</p>
     */
    public static Refusal evaluate(GameState state, Region region, PolicyDecision decision) {
        if (state == null || region == null || decision == null) {
            return Refusal.GAME_OVER;
        }
        if (state.getStatus().isGameOver()) {
            return Refusal.GAME_OVER;
        }
        if (state.hasBlockingChoice()) {
            return Refusal.BLOCKED_BY_PENDING_CHOICE;
        }
        if (state.getActionPointsLeft() <= 0) {
            return Refusal.NO_ACTION_POINTS;
        }
        if (state.getTreasury() < effectiveOrderCost(state, decision)) {
            return Refusal.TOO_EXPENSIVE;
        }

        Advisor advisor = state.getAdvisor();
        if (advisor.getAuthority() < decision.getRequiredAuthority()) {
            return Refusal.NEEDS_AUTHORITY;
        }
        if (advisor.getTrust() < decision.getRequiredTrust()) {
            return Refusal.NEEDS_TRUST;
        }

        switch (decision) {
            case DEPLOY_ARMY:
                if (state.getArmiesInReserve() <= 0) {
                    return Refusal.NO_ARMY_IN_RESERVE;
                }
                if (region.hasGarrison()) {
                    return Refusal.REGION_ALREADY_GARRISONED;
                }
                break;
            case WITHDRAW_ARMY:
                if (!region.hasGarrison()) {
                    return Refusal.NO_GARRISON_TO_WITHDRAW;
                }
                break;
            case BUILD_SUPPLY_DEPOT:
                if (region.isSupplyHub()) {
                    return Refusal.ALREADY_A_DEPOT;
                }
                break;
            case REPAIR_TRANSPORT:
                if (!region.isPortClosed() && !hasClosedRoute(region)) {
                    return Refusal.NOTHING_TO_REPAIR;
                }
                break;
            case PROTECT_CONVOYS:
                if (region.hasConvoyEscort()) {
                    return Refusal.CONVOY_ALREADY_PROTECTED;
                }
                break;
            default:
                break;
        }
        return Refusal.NONE;
    }

    private static boolean hasClosedRoute(Region region) {
        for (Integer daysClosed : region.getRouteStatus().values()) {
            if (daysClosed != null && daysClosed > 0) {
                return true;
            }
        }
        return false;
    }

    public static boolean isAllowed(GameState state, Region region, PolicyDecision decision) {
        return evaluate(state, region, decision) == Refusal.NONE;
    }

    /** Mirrors the engine's order-cost formula for UI affordability and display. */
    public static int effectiveOrderCost(GameState state, PolicyDecision decision) {
        if (state == null || decision == null) {
            return 0;
        }
        return (int) Math.round(decision.getTreasuryCost() * state.getOrderCostMultiplier());
    }

    /**
     * Whether the refusal is about this specific order rather than about the turn as a whole.
     *
     * <p>A turn-wide refusal (the day is spent, a dilemma is pending) applies to every order
     * equally, so repeating it on all six buttons is noise. An order-specific refusal is the
     * opposite: it is the one piece of information that tells the player what to change.</p>
     */
    public static boolean isOrderSpecific(Refusal refusal) {
        switch (refusal) {
            case GAME_OVER:
            case BLOCKED_BY_PENDING_CHOICE:
            case NO_ACTION_POINTS:
                return false;
            default:
                return true;
        }
    }
}
