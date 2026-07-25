package com.ccs.crisisdoctrine.model;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * One doctrine: a permanent commitment bought with political capital.
 *
 * <p>Data, not an enum constant. That is the whole point — a tree of this shape cannot be an enum,
 * because {@link Perk} showed what that costs: four constants, no numeric data, and every effect
 * hardcoded at a call site. Nodes here declare prerequisites, exclusions and effects, so the tree
 * can grow (or be generated per era) without touching the engine.</p>
 *
 * <p>Exclusions are what make a doctrine a doctrine rather than a checklist. Taking "Martial Law"
 * locks "Civil Compact" for the rest of the campaign, so no run ever owns everything and two
 * campaigns down different branches genuinely differ.</p>
 *
 * <p>Ids are persisted, so they may be added but not renamed.</p>
 */
public final class DoctrineNode {

    /** One declared effect, in the same delta convention as {@link ModifierBag#add}. */
    public static final class Effect {
        private final ModifierKey key;
        private final double value;

        public Effect(ModifierKey key, double value) {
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
    private final DoctrineBranch branch;
    private final int tier;
    private final int politicalCapitalCost;
    private final List<String> prerequisiteIds;
    private final List<String> excludedIds;
    private final List<Effect> effects;

    public DoctrineNode(String id, DoctrineBranch branch, int tier, int politicalCapitalCost,
                        List<String> prerequisiteIds, List<String> excludedIds,
                        List<Effect> effects) {
        this.id = id;
        this.branch = branch;
        this.tier = tier;
        this.politicalCapitalCost = politicalCapitalCost;
        this.prerequisiteIds = Collections.unmodifiableList(prerequisiteIds);
        this.excludedIds = Collections.unmodifiableList(excludedIds);
        this.effects = Collections.unmodifiableList(effects);
    }

    public String getId() {
        return id;
    }

    public DoctrineBranch getBranch() {
        return branch;
    }

    public int getTier() {
        return tier;
    }

    public int getPoliticalCapitalCost() {
        return politicalCapitalCost;
    }

    /** All of these must be owned before this node can be taken. */
    public List<String> getPrerequisiteIds() {
        return prerequisiteIds;
    }

    /** Taking this node locks these out permanently. The relation is declared on both sides. */
    public List<String> getExcludedIds() {
        return excludedIds;
    }

    public List<Effect> getEffects() {
        return effects;
    }

    /** Localization keys are derived from the id, so a new node needs no extra wiring. */
    public String getNameKey() {
        return "doctrine_" + id;
    }

    public String getDescriptionKey() {
        return "doctrine_" + id + "_desc";
    }

    /** The id this node uses when contributing to a {@link ModifierBag}. */
    public String getModifierSourceId() {
        return "doctrine:" + id;
    }

    // ------------------------------------------------------------------
    // Builder helpers, to keep the catalogue readable
    // ------------------------------------------------------------------

    public static List<String> ids(String... values) {
        return values.length == 0
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(Arrays.asList(values));
    }

    public static List<Effect> effects(Object... keyValuePairs) {
        if (keyValuePairs.length % 2 != 0) {
            throw new IllegalArgumentException("effects() takes key, value pairs");
        }
        List<Effect> list = new java.util.ArrayList<>(keyValuePairs.length / 2);
        for (int i = 0; i < keyValuePairs.length; i += 2) {
            list.add(new Effect((ModifierKey) keyValuePairs[i],
                    ((Number) keyValuePairs[i + 1]).doubleValue()));
        }
        return Collections.unmodifiableList(list);
    }
}
