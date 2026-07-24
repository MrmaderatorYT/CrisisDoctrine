package com.ccs.crisisdoctrine.model;

import java.util.Objects;

/**
 * A level-up reward waiting for the player: pick one of two perks. Like a
 * {@link PendingDilemma}, an unanswered offer blocks orders and day advancement.
 * Immutable and shared safely across threads inside {@link GameState}.
 */
public final class PendingPerkOffer {

    private final Perk optionA;
    private final Perk optionB;
    private final int level;

    public PendingPerkOffer(Perk optionA, Perk optionB, int level) {
        this.optionA = Objects.requireNonNull(optionA, "optionA");
        this.optionB = Objects.requireNonNull(optionB, "optionB");
        this.level = level;
    }

    public Perk getOption(int index) {
        return index == 0 ? optionA : optionB;
    }

    public int getLevel() {
        return level;
    }

    @Override
    public String toString() {
        return "PendingPerkOffer{L" + level + ": " + optionA + " / " + optionB + '}';
    }
}
