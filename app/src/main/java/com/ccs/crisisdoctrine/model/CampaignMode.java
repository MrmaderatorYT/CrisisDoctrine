package com.ccs.crisisdoctrine.model;

/** Campaign pacing selected before a new game starts. */
public enum CampaignMode {
    STANDARD(90, 1.0),
    QUICK(40, 1.45),
    /** One autosave campaign with faster escalation and stronger political rewards. */
    IRONMAN(90, 1.25);

    private final int targetDays;
    private final double paceMultiplier;

    CampaignMode(int targetDays, double paceMultiplier) {
        this.targetDays = targetDays;
        this.paceMultiplier = paceMultiplier;
    }

    public int getTargetDays() { return targetDays; }
    public double getPaceMultiplier() { return paceMultiplier; }
}
