package com.ccs.crisisdoctrine.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Everything currently modifying the simulation, and where each modifier came from.
 *
 * <p>Sources are tracked by id so a source can be removed again — a diplomatic agreement expires, a
 * doctrine is superseded, a faction is destroyed. Without that, "remove the effects of X" would mean
 * recomputing every modifier in the game from scratch, and the bag would only ever be able to
 * accumulate.</p>
 *
 * <p>Composition is folded eagerly into a per-key total, because the totals are read on every
 * region on every day and the source list is read only when something changes. MULT keys multiply,
 * FLAT keys add, and an absent key returns its neutral value — so a call site can always ask for a
 * key without checking whether anything contributes to it.</p>
 *
 * <p>Sim-thread only, like the rest of the mutable world.</p>
 */
public final class ModifierBag {

    /** One contribution: a source, a key, a value. */
    public static final class Entry {
        private final String sourceId;
        private final ModifierKey key;
        private final double value;

        public Entry(String sourceId, ModifierKey key, double value) {
            this.sourceId = sourceId;
            this.key = key;
            this.value = value;
        }

        public String getSourceId() {
            return sourceId;
        }

        public ModifierKey getKey() {
            return key;
        }

        public double getValue() {
            return value;
        }
    }

    private final List<Entry> entries = new ArrayList<>();
    private final Map<ModifierKey, Double> totals = new EnumMap<>(ModifierKey.class);

    public ModifierBag() {
    }

    public ModifierBag(ModifierBag other) {
        entries.addAll(other.entries);
        totals.putAll(other.totals);
    }

    /**
     * Adds a contribution.
     *
     * <p>For a MULT key the value is the <em>delta</em>, not the factor: {@code 0.15} means "15%
     * more". Sources describe themselves in the terms a designer thinks in, and the sign then reads
     * correctly for both directions — {@code -0.25} is a quarter less. The bag turns that into a
     * factor when folding.</p>
     */
    public void add(String sourceId, ModifierKey key, double value) {
        entries.add(new Entry(sourceId, key, value));
        recompute(key);
    }

    /** Drops every contribution from one source. */
    public void removeSource(String sourceId) {
        boolean changed = false;
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).getSourceId().equals(sourceId)) {
                entries.remove(i);
                changed = true;
            }
        }
        if (changed) {
            recomputeAll();
        }
    }

    public boolean hasSource(String sourceId) {
        for (Entry entry : entries) {
            if (entry.getSourceId().equals(sourceId)) {
                return true;
            }
        }
        return false;
    }

    /** The composed value of a key, or its neutral value when nothing contributes. */
    public double get(ModifierKey key) {
        Double total = totals.get(key);
        return total == null ? key.neutral() : total;
    }

    /** Convenience for the common shape: apply a multiplier to a base value. */
    public double scale(ModifierKey key, double base) {
        return base * get(key);
    }

    /** Convenience for the common shape: add a flat bonus to a base value. */
    public double offset(ModifierKey key, double base) {
        return base + get(key);
    }

    public List<Entry> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    public void clear() {
        entries.clear();
        totals.clear();
    }

    private void recomputeAll() {
        totals.clear();
        for (ModifierKey key : ModifierKey.values()) {
            recompute(key);
        }
    }

    private void recompute(ModifierKey key) {
        boolean any = false;
        double accumulated = key.neutral();
        for (Entry entry : entries) {
            if (entry.getKey() != key) {
                continue;
            }
            any = true;
            if (key.getKind() == ModifierKey.Kind.MULT) {
                accumulated *= 1.0 + entry.getValue();
            } else {
                accumulated += entry.getValue();
            }
        }
        if (any) {
            // A multiplier is clamped at zero: stacked penalties should be able to reduce a
            // quantity to nothing, never invert its sign, which would turn income into a drain
            // and suppression into assistance.
            totals.put(key, key.getKind() == ModifierKey.Kind.MULT
                    ? Math.max(0.0, accumulated) : accumulated);
        } else {
            totals.remove(key);
        }
    }
}
