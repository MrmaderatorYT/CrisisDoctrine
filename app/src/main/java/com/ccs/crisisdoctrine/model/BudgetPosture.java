package com.ccs.crisisdoctrine.model;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * How the state is spending: one national setting with real trade-offs.
 *
 * <p>This is the economy's decision. Without it the treasury was a number that only ever went up or
 * down as a side effect of orders — there was nothing to <em>decide</em> about it, and the debt
 * mechanic could not fire because there was no way to deliberately overspend. War footing is that
 * way: it buys military capacity with income, political capital and popular goodwill.</p>
 *
 * <p>Changing posture costs no action points, by the same reasoning as doctrines: the 1-3 daily
 * points belong to regional orders. It has a cooldown instead, so it is a stance rather than a dial
 * to flip every day.</p>
 */
public enum BudgetPosture {

    /** Cheap and slow. Rebuilds the treasury at the cost of everything else. */
    AUSTERITY("posture_austerity", "posture_austerity_desc",
            mods(ModifierKey.EXPENSES_MULT, -0.30,
                    ModifierKey.SUPPRESSION_MULT, -0.15,
                    ModifierKey.DEVELOPMENT_EFFECT_MULT, -0.25)),

    /** The default. No bonuses, no penalties. */
    BALANCED("posture_balanced", "posture_balanced_desc",
            Collections.<Effect>emptyList()),

    /** Buys long-term capacity with short-term money. */
    DEVELOPMENT("posture_development", "posture_development_desc",
            mods(ModifierKey.DEVELOPMENT_EFFECT_MULT, 0.35,
                    ModifierKey.INCOME_MULT, -0.10,
                    ModifierKey.EXPENSES_MULT, 0.15)),

    /**
     * Buys military capacity with everything else.
     *
     * <p>The only posture that can bankrupt a solvent state, which is the point: debt has to be
     * reachable by choice or it is a mechanic that never fires.</p>
     */
    WAR_FOOTING("posture_war", "posture_war_desc",
            mods(ModifierKey.SUPPRESSION_MULT, 0.30,
                    ModifierKey.SUPPLY_RANGE_FLAT, 1.0,
                    ModifierKey.INCOME_MULT, -0.25,
                    ModifierKey.EXPENSES_MULT, 0.35,
                    ModifierKey.POLITICAL_CAPITAL_MULT, -0.30));

    /** One declared modifier contribution, in the delta convention of {@link ModifierBag#add}. */
    public static final class Effect {
        private final ModifierKey key;
        private final double value;

        Effect(ModifierKey key, double value) {
            this.key = key;
            this.value = value;
        }

        public ModifierKey getKey() {
            return key;
        }

        public double getValue() {
            return value;
        }
    }

    /** Days before the posture can change again. A stance, not a dial. */
    public static final long COOLDOWN_DAYS = 7;

    private final String nameKey;
    private final String descriptionKey;
    private final List<Effect> effects;

    BudgetPosture(String nameKey, String descriptionKey, List<Effect> effects) {
        this.nameKey = nameKey;
        this.descriptionKey = descriptionKey;
        this.effects = effects;
    }

    public String getNameKey() {
        return nameKey;
    }

    public String getDescriptionKey() {
        return descriptionKey;
    }

    public List<Effect> getEffects() {
        return effects;
    }

    /** Modifier source id. Constant across postures, so switching replaces rather than stacks. */
    public static String modifierSourceId() {
        return "posture";
    }

    private static List<Effect> mods(Object... keyValuePairs) {
        Effect[] effects = new Effect[keyValuePairs.length / 2];
        for (int i = 0; i < effects.length; i++) {
            effects[i] = new Effect((ModifierKey) keyValuePairs[i * 2],
                    ((Number) keyValuePairs[i * 2 + 1]).doubleValue());
        }
        return Collections.unmodifiableList(Arrays.asList(effects));
    }
}
