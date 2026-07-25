package com.ccs.crisisdoctrine.model;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A deal on offer from a foreign power: a bundle of modifiers with a price and a term.
 *
 * <p>Deliberately reuses the modifier bag rather than inventing a diplomacy-specific effect system.
 * That is the payoff of building the bag as a general mechanism in P6: an agreement is just another
 * source, so it composes with doctrines and postures automatically, and expiring one is
 * {@code removeSource}.</p>
 *
 * <p>Every agreement has a cost in political capital, a term in days, and at least one thing the
 * republic gives up. A deal with no downside is not a decision.</p>
 */
public final class Agreement {

    /** One modifier the agreement contributes while it is in force. */
    public static final class Clause {
        private final ModifierKey key;
        private final double value;

        Clause(ModifierKey key, double value) {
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

    private final String id;
    private final ForeignPower power;
    private final int capitalCost;
    private final int termDays;

    /** Minimum attitude before the power will even discuss it. */
    private final int requiredAttitude;

    private final List<Clause> clauses;

    public Agreement(String id, ForeignPower power, int capitalCost, int termDays,
                     int requiredAttitude, List<Clause> clauses) {
        this.id = id;
        this.power = power;
        this.capitalCost = capitalCost;
        this.termDays = termDays;
        this.requiredAttitude = requiredAttitude;
        this.clauses = Collections.unmodifiableList(clauses);
    }

    public String getId() {
        return id;
    }

    public ForeignPower getPower() {
        return power;
    }

    public int getCapitalCost() {
        return capitalCost;
    }

    /** Days the agreement runs before lapsing. */
    public int getTermDays() {
        return termDays;
    }

    public int getRequiredAttitude() {
        return requiredAttitude;
    }

    public List<Clause> getClauses() {
        return clauses;
    }

    public String getNameKey() {
        return "agreement_" + id;
    }

    public String getDescriptionKey() {
        return "agreement_" + id + "_desc";
    }

    /** Source id in the modifier bag. Unique per agreement, so expiry removes exactly this one. */
    public String getModifierSourceId() {
        return "agreement:" + id;
    }

    public static List<Clause> clauses(Object... keyValuePairs) {
        Clause[] parsed = new Clause[keyValuePairs.length / 2];
        for (int i = 0; i < parsed.length; i++) {
            parsed[i] = new Clause((ModifierKey) keyValuePairs[i * 2],
                    ((Number) keyValuePairs[i * 2 + 1]).doubleValue());
        }
        return Collections.unmodifiableList(Arrays.asList(parsed));
    }
}
