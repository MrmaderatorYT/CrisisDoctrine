package com.ccs.crisisdoctrine.model;

import java.util.Objects;

/**
 * An immutable player order: one {@link PolicyDecision} aimed at one region.
 *
 * <p>Commands are created on the UI thread, placed on the {@code GameEngine}'s
 * concurrent queue, and consumed on the simulation thread at the start of the next
 * tick. Immutability makes that hand-off safe by construction.</p>
 */
public final class GameCommand {

    private final PolicyDecision decision;
    private final String targetRegionId;

    public GameCommand(PolicyDecision decision, String targetRegionId) {
        this.decision = Objects.requireNonNull(decision, "decision");
        this.targetRegionId = Objects.requireNonNull(targetRegionId, "targetRegionId");
    }

    public PolicyDecision getDecision() {
        return decision;
    }

    public String getTargetRegionId() {
        return targetRegionId;
    }

    @Override
    public String toString() {
        return "GameCommand{" + decision + " -> " + targetRegionId + '}';
    }
}
