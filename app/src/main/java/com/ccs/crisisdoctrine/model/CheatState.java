package com.ccs.crisisdoctrine.model;

/**
 * The debug switches, and how strong the world's levers are.
 *
 * <p>Two audiences, both real. Playing with a doctrine tree, twelve foreign agreements and a supply
 * network means waiting days for a change to show up in the numbers; a scale dial turns "does this
 * order matter" from a twenty-minute question into a one-turn one. And a player who simply wants to
 * read the story without losing the republic on day 33 should be able to.</p>
 *
 * <h2>Why this is a modifier source and not a set of special cases</h2>
 *
 * <p>Almost everything here is expressed through {@link ModifierKey}, so cheats ride the same
 * machinery as doctrines, postures and foreign agreements — one {@code removeSource} turns the whole
 * set off, and no phase of the simulation needs to know cheats exist. Only the two things the bag
 * cannot express, a bottomless treasury and revealed intelligence, are handled directly.</p>
 *
 * <h2>Immutable</h2>
 *
 * <p>Unlike most of {@code model/}, this is a value type with {@code with*} methods rather than
 * setters. It crosses the thread boundary in both directions — the UI proposes a new set, the engine
 * applies it and publishes it back inside a snapshot — and a mutable object on that path is the
 * shared-collection hazard that {@code Region.copy()} exists to avoid.</p>
 */
public final class CheatState {

    /**
     * Offered scales, in percent. 100 is the real game.
     *
     * <p>Declared before {@link #OFF} and not after. Static fields initialise in source order, and
     * {@code OFF} runs the constructor, which reads this array to validate the scale — with the
     * order reversed the class fails to load with a NullPointerException inside its own
     * initialiser, taking every campaign with it.</p>
     */
    public static final int[] SCALE_STEPS = {100, 200, 500, 1000};

    /** Nothing on. The state every campaign starts in. */
    public static final CheatState OFF = new CheatState(false, false, false, false, 100);

    private final boolean infiniteTreasury;
    private final boolean freeOrders;
    private final boolean calmInsurgents;
    private final boolean revealIntel;

    /** How hard every order and policy hits, as a percentage of normal. */
    private final int effectScalePercent;

    public CheatState(boolean infiniteTreasury, boolean freeOrders, boolean calmInsurgents,
                      boolean revealIntel, int effectScalePercent) {
        this.infiniteTreasury = infiniteTreasury;
        this.freeOrders = freeOrders;
        this.calmInsurgents = calmInsurgents;
        this.revealIntel = revealIntel;
        this.effectScalePercent = clampScale(effectScalePercent);
    }

    public boolean isInfiniteTreasury() {
        return infiniteTreasury;
    }

    public boolean isFreeOrders() {
        return freeOrders;
    }

    public boolean isCalmInsurgents() {
        return calmInsurgents;
    }

    public boolean isRevealIntel() {
        return revealIntel;
    }

    public int getEffectScalePercent() {
        return effectScalePercent;
    }

    /** Whether anything at all is on. Used to mark a campaign as no longer a clean run. */
    public boolean isAnyActive() {
        return infiniteTreasury || freeOrders || calmInsurgents || revealIntel
                || effectScalePercent != 100;
    }

    public CheatState withInfiniteTreasury(boolean value) {
        return new CheatState(value, freeOrders, calmInsurgents, revealIntel, effectScalePercent);
    }

    public CheatState withFreeOrders(boolean value) {
        return new CheatState(infiniteTreasury, value, calmInsurgents, revealIntel,
                effectScalePercent);
    }

    public CheatState withCalmInsurgents(boolean value) {
        return new CheatState(infiniteTreasury, freeOrders, value, revealIntel, effectScalePercent);
    }

    public CheatState withRevealIntel(boolean value) {
        return new CheatState(infiniteTreasury, freeOrders, calmInsurgents, value,
                effectScalePercent);
    }

    /** Steps to the next offered scale, wrapping — so the dial needs one control, not two. */
    public CheatState withNextScale() {
        int index = 0;
        for (int i = 0; i < SCALE_STEPS.length; i++) {
            if (SCALE_STEPS[i] == effectScalePercent) {
                index = i;
                break;
            }
        }
        int next = SCALE_STEPS[(index + 1) % SCALE_STEPS.length];
        return new CheatState(infiniteTreasury, freeOrders, calmInsurgents, revealIntel, next);
    }

    /** Everything off, including the dial: one control to get back to the real game. */
    public CheatState cleared() {
        return OFF;
    }

    private static int clampScale(int value) {
        for (int step : SCALE_STEPS) {
            if (step == value) {
                return value;
            }
        }
        // An unknown value can only come from a save written by another build. Fall back to the
        // real game rather than to whatever number happened to be in the file.
        return 100;
    }

    @Override
    public String toString() {
        return "CheatState{money=" + infiniteTreasury + " orders=" + freeOrders
                + " calm=" + calmInsurgents + " intel=" + revealIntel
                + " scale=" + effectScalePercent + "%}";
    }
}
