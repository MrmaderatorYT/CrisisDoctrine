package com.ccs.crisisdoctrine.model;

import java.util.Locale;

/** Explicit player decisions in the political republic layer. Engine also charges one order. */
public enum RepublicAction {
    STORY_NEGOTIATE(90), STORY_FORCE(120), STORY_AID(180),
    SUPPORT_FIGURE(100), INVESTIGATE_FIGURE(140), REPLACE_FIGURE(100),
    CEASEFIRE(160), AMNESTY(200), AUTONOMY(280), CUT_SPONSOR(240),
    RETURN_REFUGEES(200), DEMOBILIZE(120), RESTORE_INSTITUTIONS(250), LIFT_EMERGENCY(80);

    private final double cost;
    RepublicAction(double cost) { this.cost = cost; }
    public double getCost() { return cost; }
    public String getNameKey() { return "republic_action_" + name().toLowerCase(Locale.ROOT); }
    public String getDescriptionKey() { return getNameKey() + "_desc"; }
    public boolean isStory() { return ordinal() <= STORY_AID.ordinal(); }
    public boolean isFigure() {
        return ordinal() >= SUPPORT_FIGURE.ordinal() && ordinal() <= REPLACE_FIGURE.ordinal();
    }
    public boolean isNegotiation() {
        return ordinal() >= CEASEFIRE.ordinal() && ordinal() <= CUT_SPONSOR.ordinal();
    }
    public boolean isRecovery() { return ordinal() >= RETURN_REFUGEES.ordinal(); }
}
