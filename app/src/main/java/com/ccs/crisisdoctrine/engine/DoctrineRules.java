package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.DoctrineNode;
import com.ccs.crisisdoctrine.model.DoctrineState;

/**
 * Whether a doctrine can be taken, and why not.
 *
 * <p>Separate from the engine for the same reason {@link OrderRules} is: the UI needs to render the
 * answer and the engine needs to enforce it, and when those are two implementations they disagree —
 * which the order panel already demonstrated by producing buttons that consumed a tap and did
 * nothing. One implementation, asked by both.</p>
 */
public final class DoctrineRules {

    /** Why a doctrine is unavailable. {@link #NONE} means it can be taken. */
    public enum Refusal {
        NONE,
        /** Already taken. */
        ALREADY_OWNED,
        /** Given up permanently by taking its opposite. */
        LOCKED_OUT,
        /** An earlier doctrine in the branch is missing. */
        MISSING_PREREQUISITE,
        /** Not enough political capital yet. */
        NOT_ENOUGH_CAPITAL
    }

    private DoctrineRules() {
        // Static utility class.
    }

    public static Refusal evaluate(DoctrineState state, DoctrineNode node,
                                   double politicalCapital) {
        if (state.isOwned(node.getId())) {
            return Refusal.ALREADY_OWNED;
        }
        if (state.isLockedOut(node.getId())) {
            return Refusal.LOCKED_OUT;
        }
        for (String prerequisite : node.getPrerequisiteIds()) {
            if (!state.isOwned(prerequisite)) {
                return Refusal.MISSING_PREREQUISITE;
            }
        }
        // Capital last: it is the only refusal that resolves on its own, so reporting it while a
        // prerequisite is also missing would send the player off to wait for nothing.
        if (politicalCapital < node.getPoliticalCapitalCost()) {
            return Refusal.NOT_ENOUGH_CAPITAL;
        }
        return Refusal.NONE;
    }

    public static boolean isAvailable(DoctrineState state, DoctrineNode node,
                                      double politicalCapital) {
        return evaluate(state, node, politicalCapital) == Refusal.NONE;
    }

    // Note: every node is listed, always. A locked-out doctrine stays on screen because seeing the
    // road not taken is part of what makes the choice feel committed to, and an unmet prerequisite
    // is the thing that tells the player what to buy next. So there is no visibility rule here.
}
