package com.ccs.crisisdoctrine.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Sim-thread DTO. A snapshot must use the deep-copy constructor, including nested entries. */
public final class RepublicState {
    public CampaignScenario scenario = CampaignScenario.STANDARD;
    public boolean initialized;
    public Story story;
    public long nextStoryDay = 2;
    public int storySequence;
    public final List<Promise> promises = new ArrayList<>();
    public final Map<String, FigureStats> figures = new LinkedHashMap<>();
    public final Map<String, Settlement> settlements = new LinkedHashMap<>();
    public boolean recoveryActive;
    public double recoveryProgress;
    /** Each recovery action can be completed once in each region. */
    public final Set<String> recoveryActions = new LinkedHashSet<>();
    public int completedStories;
    public int keptPromises;
    public int brokenPromises;
    public boolean objectiveCompleted;
    public double objectiveProgress;
    public final List<ChronicleEntry> chronicle = new ArrayList<>();
    public final List<HistoryPoint> history = new ArrayList<>();
    public final List<BriefingItem> briefing = new ArrayList<>();
    public final List<BriefingItem> changes = new ArrayList<>();

    public RepublicState() { }
    public RepublicState(CampaignScenario scenario) {
        this.scenario = scenario == null ? CampaignScenario.STANDARD : scenario;
    }
    public RepublicState(RepublicState source) {
        if (source == null) return;
        scenario = source.scenario;
        initialized = source.initialized;
        story = source.story == null ? null : new Story(source.story);
        nextStoryDay = source.nextStoryDay;
        storySequence = source.storySequence;
        recoveryActive = source.recoveryActive;
        recoveryProgress = source.recoveryProgress;
        recoveryActions.addAll(source.recoveryActions);
        completedStories = source.completedStories;
        keptPromises = source.keptPromises;
        brokenPromises = source.brokenPromises;
        objectiveCompleted = source.objectiveCompleted;
        objectiveProgress = source.objectiveProgress;
        for (Promise p : source.promises) promises.add(new Promise(p));
        for (Map.Entry<String, FigureStats> e : source.figures.entrySet()) {
            figures.put(e.getKey(), new FigureStats(e.getValue()));
        }
        for (Map.Entry<String, Settlement> e : source.settlements.entrySet()) {
            settlements.put(e.getKey(), new Settlement(e.getValue()));
        }
        for (ChronicleEntry e : source.chronicle) chronicle.add(new ChronicleEntry(e));
        for (HistoryPoint h : source.history) history.add(new HistoryPoint(h));
        for (BriefingItem b : source.briefing) briefing.add(new BriefingItem(b));
        for (BriefingItem b : source.changes) changes.add(new BriefingItem(b));
    }

    public String getLegacyKey() {
        HistoryPoint last = history.isEmpty() ? null : history.get(history.size() - 1);
        if (recoveryProgress >= 100) return "republic_legacy_rebuilt";
        if (last != null && last.authority >= 75 && brokenPromises > keptPromises) {
            return "republic_legacy_iron_order";
        }
        if (brokenPromises > keptPromises || (last != null && last.debt > 1000)) {
            return "republic_legacy_fragile_peace";
        }
        for (Settlement s : settlements.values()) {
            if (s.autonomous) return "republic_legacy_compromise";
        }
        if (keptPromises >= 2) return "republic_legacy_consensus";
        return "republic_legacy_survival";
    }

    public static final class Story {
        /** Stable ids: strike, corruption, border. */
        public String id;
        public String regionId;
        public int stage;
        public long dueDay;
        public String branch = "";
        public boolean awaitingChoice = true;
        /** Production held by the strike and restored when the chain ends. */
        public double lostOutput;
        public Story() { }
        public Story(Story s) {
            id = s.id; regionId = s.regionId; stage = s.stage; dueDay = s.dueDay;
            branch = s.branch; awaitingChoice = s.awaitingChoice; lostOutput = s.lostOutput;
        }
        public String getTitleKey() { return "republic_story_" + id; }
        public String getDescriptionKey() {
            return getTitleKey() + "_" + stage + (stage > 0 && !branch.isEmpty() ? "_" + branch : "");
        }
        public String getBranchKey() {
            return branch.isEmpty() ? "republic_branch_pending" : "republic_branch_" + branch;
        }
    }

    public enum PromiseStatus { PENDING, KEPT, BROKEN }
    public static final class Promise {
        public String id;
        public String regionId;
        public long deadline;
        public PromiseStatus status = PromiseStatus.PENDING;
        /** Localized resource key, also the objective type used by the director. */
        public String objective;
        public double targetProgress;
        public double progress;
        public Promise() { }
        public Promise(Promise p) {
            id = p.id; regionId = p.regionId; deadline = p.deadline; status = p.status;
            objective = p.objective; targetProgress = p.targetProgress; progress = p.progress;
        }
    }

    public static final class FigureStats {
        public double loyalty;
        public double competence;
        public double ambition;
        public long lastActionDay = -1;
        public int replacements;
        public FigureStats() { }
        public FigureStats(FigureStats f) {
            loyalty = f.loyalty; competence = f.competence; ambition = f.ambition;
            lastActionDay = f.lastActionDay; replacements = f.replacements;
        }
    }

    public static final class Settlement {
        public long ceasefireUntil;
        public boolean autonomous;
        public boolean amnesty;
        public boolean sponsorCut;
        public long agreementDay;
        public Settlement() { }
        public Settlement(Settlement s) {
            ceasefireUntil = s.ceasefireUntil; autonomous = s.autonomous;
            amnesty = s.amnesty; sponsorCut = s.sponsorCut; agreementDay = s.agreementDay;
        }
    }

    public static class BriefingItem {
        public String key;
        public String[] args = new String[0];
        public BriefingItem() { }
        public BriefingItem(String key, String... args) {
            this.key = key; this.args = args == null ? new String[0] : args.clone();
        }
        public BriefingItem(BriefingItem b) { this(b.key, b.args); }
    }
    public static final class ChronicleEntry extends BriefingItem {
        public long day;
        public ChronicleEntry() { }
        public ChronicleEntry(long day, String key, String... args) {
            super(key, args); this.day = day;
        }
        public ChronicleEntry(ChronicleEntry e) { this(e.day, e.key, e.args); }
    }
    public static final class HistoryPoint {
        public long day;
        public double authority;
        public double stability;
        public double treasury;
        public double debt;
        public HistoryPoint() { }
        public HistoryPoint(long day, double authority, double stability, double treasury, double debt) {
            this.day = day; this.authority = authority; this.stability = stability;
            this.treasury = treasury; this.debt = debt;
        }
        public HistoryPoint(HistoryPoint h) { this(h.day, h.authority, h.stability, h.treasury, h.debt); }
    }
}
