package com.ccs.crisisdoctrine.model;

/**
 * One change to the world, described as data rather than as a line of engine code.
 *
 * <p>Dilemma outcomes used to live in a {@code switch (type)} inside {@code applyDilemmaChoice},
 * eight branches deep. That is why there were only four dilemmas: adding one meant an enum constant,
 * three {@code LogEntry.Kind}s, a branch in that switch, a branch in the prompt switch, a branch in
 * the label switch, and a save-format token. Naming the effects instead means a dilemma is a row of
 * data, and the interpreter that applies it is written once.</p>
 *
 * <p>Kept deliberately small. This is not a scripting language: it covers the quantities the
 * existing dilemmas actually move, and nothing speculative.</p>
 */
public final class Effect {

    /** What the effect acts on. */
    public enum Target {
        /** The region the dilemma is about. */
        SUBJECT_REGION,
        /** Whichever region currently has the highest insurgent presence. */
        HOTTEST_REGION,
        /** The nation as a whole: treasury. */
        NATION,
        /** The player character. */
        ADVISOR
    }

    /** Which quantity moves. Not every metric is valid for every target; the interpreter ignores
     *  combinations that make no sense rather than throwing, since a catalogue typo should cost one
     *  effect and not a campaign. */
    public enum Metric {
        STABILITY,
        INSURGENT_PRESENCE,
        POPULATION_SUPPORT,
        CORRUPTION,
        INFRASTRUCTURE,
        INSURGENT_FIGHTERS,
        INSURGENT_FUNDING,
        TREASURY,
        AUTHORITY,
        TRUST,
        RESOLVE
    }

    /** How the value is applied. */
    public enum Mode {
        /** Add the value. Negative subtracts. */
        ADD,
        /** Multiply by the value: 0.7 keeps 70%. Only meaningful for counted quantities. */
        SCALE
    }

    private final Target target;
    private final Metric metric;
    private final Mode mode;
    private final double value;

    public Effect(Target target, Metric metric, Mode mode, double value) {
        this.target = target;
        this.metric = metric;
        this.mode = mode;
        this.value = value;
    }

    /** The common case: add to a metric of the region the dilemma is about. */
    public static Effect region(Metric metric, double value) {
        return new Effect(Target.SUBJECT_REGION, metric, Mode.ADD, value);
    }

    public static Effect advisor(Metric metric, double value) {
        return new Effect(Target.ADVISOR, metric, Mode.ADD, value);
    }

    public static Effect nation(Metric metric, double value) {
        return new Effect(Target.NATION, metric, Mode.ADD, value);
    }

    public static Effect scaleRegion(Metric metric, double factor) {
        return new Effect(Target.SUBJECT_REGION, metric, Mode.SCALE, factor);
    }

    public Target getTarget() {
        return target;
    }

    public Metric getMetric() {
        return metric;
    }

    public Mode getMode() {
        return mode;
    }

    public double getValue() {
        return value;
    }
}
