package com.ccs.crisisdoctrine.model;

import java.util.Collections;
import java.util.List;

/**
 * Advisor specializations, offered on level-up (pick one of two random unowned perks).
 *
 * <p>Each perk now <em>declares</em> its effects as {@link ModifierKey} contributions instead of
 * being hardcoded at a call site in the engine. Previously the numbers lived in four
 * {@code GameEngine} constants and the decision to apply them in four {@code hasPerk(...)} checks,
 * which meant the enum carried no data at all and its documented magnitudes could drift from the
 * code that implemented them — nothing tied "+15% income" in this file to the constant that
 * actually did it.</p>
 *
 * <p>MULT values are deltas: {@code 0.15} is "15% more". See {@link ModifierBag#add}.</p>
 */
public enum Perk {

    /** +15% treasury income from all regions. */
    LOGISTICIAN("perk_logistician", "perk_logistician_desc",
            mods(ModifierKey.INCOME_MULT, 0.15)),

    /** Garrisons suppress insurgents 25% harder. */
    FIELD_COMMANDER("perk_commander", "perk_commander_desc",
            mods(ModifierKey.SUPPRESSION_MULT, 0.25)),

    /** Anti-corruption and infrastructure orders are 50% stronger. */
    REFORMER("perk_reformer", "perk_reformer_desc",
            mods(ModifierKey.DEVELOPMENT_EFFECT_MULT, 0.5)),

    /** Trust gains and hearts-and-minds effects are 50% stronger. */
    ORATOR("perk_orator", "perk_orator_desc",
            mods(ModifierKey.TRUST_GAIN_MULT, 0.5, ModifierKey.OUTREACH_EFFECT_MULT, 0.5));

    /** One declared effect of a perk. */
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

    private final String nameKey;
    private final String descriptionKey;
    private final List<Effect> effects;

    Perk(String nameKey, String descriptionKey, List<Effect> effects) {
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

    /** The id this perk uses when contributing to a {@link ModifierBag}. */
    public String getModifierSourceId() {
        return "perk:" + name();
    }

    private static List<Effect> mods(ModifierKey key, double value) {
        return Collections.singletonList(new Effect(key, value));
    }

    private static List<Effect> mods(ModifierKey firstKey, double firstValue,
                                     ModifierKey secondKey, double secondValue) {
        List<Effect> list = new java.util.ArrayList<>(2);
        list.add(new Effect(firstKey, firstValue));
        list.add(new Effect(secondKey, secondValue));
        return Collections.unmodifiableList(list);
    }
}
