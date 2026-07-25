package com.ccs.crisisdoctrine.model;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Which doctrines a campaign has taken, and which it can no longer take.
 *
 * <p>Locked-out ids are stored rather than derived, because a lockout has to outlive its cause: if
 * exclusions were recomputed from the owned set, the reason a node is unavailable would disappear
 * the moment the tree changed shape, and a save from an older catalogue could silently unlock a
 * choice the player had already given up.</p>
 *
 * <p>Ids only — no node references. The catalogue is the authority on what a node does, so state
 * stays valid across a catalogue that grows.</p>
 */
public final class DoctrineState {

    private final Set<String> ownedIds = new LinkedHashSet<>();
    private final Set<String> lockedOutIds = new LinkedHashSet<>();

    public DoctrineState() {
    }

    public DoctrineState(DoctrineState other) {
        ownedIds.addAll(other.ownedIds);
        lockedOutIds.addAll(other.lockedOutIds);
    }

    public boolean isOwned(String id) {
        return ownedIds.contains(id);
    }

    public boolean isLockedOut(String id) {
        return lockedOutIds.contains(id);
    }

    public Set<String> getOwnedIds() {
        return Collections.unmodifiableSet(ownedIds);
    }

    public Set<String> getLockedOutIds() {
        return Collections.unmodifiableSet(lockedOutIds);
    }

    public int getOwnedCount() {
        return ownedIds.size();
    }

    /** Records a node as taken and locks out everything it excludes. */
    public void take(DoctrineNode node) {
        ownedIds.add(node.getId());
        lockedOutIds.addAll(node.getExcludedIds());
    }

    /** Used by the save codec, which restores both sets verbatim. */
    public void restore(Set<String> owned, Set<String> lockedOut) {
        ownedIds.clear();
        ownedIds.addAll(owned);
        lockedOutIds.clear();
        lockedOutIds.addAll(lockedOut);
    }
}
