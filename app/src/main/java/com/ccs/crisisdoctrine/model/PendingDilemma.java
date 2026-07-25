package com.ccs.crisisdoctrine.model;

import java.util.Objects;

/**
 * An unanswered dilemma, carried inside {@link GameState}. While one is pending, the engine refuses
 * orders and day advancement — the story waits for the player.
 *
 * <p>Carries a template <em>id</em> rather than an enum constant. That is what lets the set of
 * dilemmas grow without touching this class, the engine, or the save format: the catalogue is the
 * authority on what a dilemma says and does, and a save only needs to name which one is open.</p>
 *
 * <p>Immutable, so snapshots can share the instance freely across threads.</p>
 */
public final class PendingDilemma {

    private final String templateId;
    private final String regionId;
    private final String regionNameKey;

    public PendingDilemma(String templateId, String regionId, String regionNameKey) {
        this.templateId = Objects.requireNonNull(templateId, "templateId");
        this.regionId = Objects.requireNonNull(regionId, "regionId");
        this.regionNameKey = Objects.requireNonNull(regionNameKey, "regionNameKey");
    }

    public String getTemplateId() {
        return templateId;
    }

    public String getRegionId() {
        return regionId;
    }

    public String getRegionNameKey() {
        return regionNameKey;
    }

    @Override
    public String toString() {
        return "PendingDilemma{" + templateId + " @ " + regionId + '}';
    }
}
