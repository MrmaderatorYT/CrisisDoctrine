package com.ccs.crisisdoctrine.model;

/**
 * The five arms of state a doctrine can belong to.
 *
 * <p>Branches exist so the tree reads as a set of competing priorities rather than a shopping
 * list: political capital accrues slowly, so investing in one branch is visibly not investing in
 * another. That is the decision the tree is for.</p>
 *
 * <p>{@code INTELLIGENCE} is declared but has no nodes yet — its effects depend on the intel and
 * fog-of-war model, which does not exist. Declaring it now keeps the branch order stable in the UI
 * so adding those nodes later does not reshuffle the screen.</p>
 */
public enum DoctrineBranch {

    /** Garrisons, sweeps, suppression. */
    SECURITY("doctrine_branch_security"),

    /** Infrastructure, income, the machinery of administration. */
    DEVELOPMENT("doctrine_branch_development"),

    /** Authority, trust, the advisor's standing. */
    POLITICS("doctrine_branch_politics"),

    /** Foreign money, foreign pressure, foreign favours. */
    FOREIGN("doctrine_branch_foreign"),

    /** Reserved: needs the intel model. */
    INTELLIGENCE("doctrine_branch_intelligence");

    private final String nameKey;

    DoctrineBranch(String nameKey) {
        this.nameKey = nameKey;
    }

    public String getNameKey() {
        return nameKey;
    }
}
