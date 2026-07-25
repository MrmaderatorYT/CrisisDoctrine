package com.ccs.crisisdoctrine.model;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A story decision, as data.
 *
 * <p>Replaces {@code DilemmaType}, an enum whose entire payload was two doubles — every other part
 * of a dilemma (its prompt, its option labels, all of its effects, its follow-ups) was code
 * scattered across four switch statements and a save token. There were four dilemmas because a
 * fifth cost that much work.</p>
 *
 * <p>Options are a list, not a pair. {@code DilemmaType.OPTION_COUNT = 2} was enforced in the engine
 * and drove the UI loop, so a three-way decision was not expressible.</p>
 */
public final class DilemmaTemplate {

    /** How the engine picks which region a dilemma is about. */
    public enum Subject {
        /** Highest insurgent presence. */
        HOTTEST,
        /** Lowest stability. */
        WEAKEST,
        /** Any region with a garrison; the dilemma is skipped if none has one. */
        GARRISONED,
        /** The most populous region — the capital, in practice. */
        LARGEST,
        /** Any region at all. */
        ANY
    }

    /** One answer to a dilemma. */
    public static final class Option {
        private final String labelKey;
        private final String effectKey;
        private final double treasuryCost;
        private final List<Effect> effects;
        private final List<FollowUp> followUps;

        public Option(String labelKey, String effectKey, double treasuryCost,
                      List<Effect> effects, List<FollowUp> followUps) {
            this.labelKey = labelKey;
            this.effectKey = effectKey;
            this.treasuryCost = treasuryCost;
            this.effects = Collections.unmodifiableList(effects);
            this.followUps = Collections.unmodifiableList(followUps);
        }

        /** Short label on the option card. */
        public String getLabelKey() {
            return labelKey;
        }

        /** Description of what it does, shown under the label so the choice is informed. */
        public String getEffectKey() {
            return effectKey;
        }

        public double getTreasuryCost() {
            return treasuryCost;
        }

        public List<Effect> getEffects() {
            return effects;
        }

        public List<FollowUp> getFollowUps() {
            return followUps;
        }
    }

    /**
     * A consequence scheduled for later.
     *
     * <p>This is what makes choices echo: an accepted truce that either holds or collapses days
     * later, a ransom that teaches the kidnappers to ask again. The payload is still a
     * {@link LogEntry.Kind}, matching the existing delayed-event queue, so this phase changes how
     * dilemmas are declared without also rewriting the scheduler underneath them.</p>
     */
    public static final class FollowUp {
        private final LogEntry.Kind kind;
        private final int minDays;
        private final int extraDays;
        private final double chance;

        public FollowUp(LogEntry.Kind kind, int minDays, int extraDays, double chance) {
            this.kind = kind;
            this.minDays = minDays;
            this.extraDays = extraDays;
            this.chance = chance;
        }

        public LogEntry.Kind getKind() {
            return kind;
        }

        public int getMinDays() {
            return minDays;
        }

        public int getExtraDays() {
            return extraDays;
        }

        /** Probability in [0,1]. A value of 1 always fires. */
        public double getChance() {
            return chance;
        }
    }

    private final String id;
    private final Subject subject;
    private final String promptKey;
    private final String iconKey;
    private final List<Option> options;
    private final double minimumPresence;

    public DilemmaTemplate(String id, Subject subject, String promptKey, String iconKey,
                           double minimumPresence, List<Option> options) {
        this.id = id;
        this.subject = subject;
        this.promptKey = promptKey;
        this.iconKey = iconKey;
        this.minimumPresence = minimumPresence;
        this.options = Collections.unmodifiableList(options);
    }

    public String getId() {
        return id;
    }

    public Subject getSubject() {
        return subject;
    }

    public String getPromptKey() {
        return promptKey;
    }

    /** Icon name, resolved by the UI. A name rather than a resource id keeps the model Android-free. */
    public String getIconKey() {
        return iconKey;
    }

    /**
     * Minimum insurgent presence in the subject region for this dilemma to be offered.
     *
     * <p>A truce offer from a region with no insurgents reads as nonsense, so eligibility is part of
     * the template rather than a condition buried in the spawn code.</p>
     */
    public double getMinimumPresence() {
        return minimumPresence;
    }

    public List<Option> getOptions() {
        return options;
    }

    public int getOptionCount() {
        return options.size();
    }

    // ------------------------------------------------------------------
    // Authoring helpers
    // ------------------------------------------------------------------

    public static List<Effect> effects(Effect... values) {
        return values.length == 0
                ? Collections.<Effect>emptyList()
                : Collections.unmodifiableList(Arrays.asList(values));
    }

    public static List<FollowUp> followUps(FollowUp... values) {
        return values.length == 0
                ? Collections.<FollowUp>emptyList()
                : Collections.unmodifiableList(Arrays.asList(values));
    }
}
