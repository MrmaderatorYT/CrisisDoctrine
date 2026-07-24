package com.ccs.crisisdoctrine.model;

import java.util.Objects;

/**
 * An unanswered dilemma, carried inside {@link GameState}. While one is pending, the
 * engine refuses orders and day advancement — the story waits for the player.
 * Immutable, so snapshots can share the instance freely across threads.
 */
public final class PendingDilemma {

    private final DilemmaType type;
    private final String regionId;
    private final String regionNameKey;

    public PendingDilemma(DilemmaType type, String regionId, String regionNameKey) {
        this.type = Objects.requireNonNull(type, "type");
        this.regionId = Objects.requireNonNull(regionId, "regionId");
        this.regionNameKey = Objects.requireNonNull(regionNameKey, "regionNameKey");
    }

    public DilemmaType getType() {
        return type;
    }

    public String getRegionId() {
        return regionId;
    }

    public String getRegionNameKey() {
        return regionNameKey;
    }

    @Override
    public String toString() {
        return "PendingDilemma{" + type + " @ " + regionId + '}';
    }
}
