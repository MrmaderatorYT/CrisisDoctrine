package com.ccs.crisisdoctrine.ui.model;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * One thing the player can choose, described fully enough to render without any game logic.
 *
 * <p>This replaces {@code MainActivity.addChoice(String label, boolean enabled, ...)}, where every
 * piece of information a choice carried had to be concatenated into a single label — so a sweep
 * read {@code "Counter-insurgency sweep (200)"} and a locked one read
 * {@code "Hearts and minds — requires authority 45"}. Cost, requirement and consequence were all
 * the same string, which meant none of them could be styled, aligned, or read by a screen reader as
 * distinct facts.</p>
 *
 * <p>An option is a value object with no behaviour: {@link Action} plus its operand says what to
 * do, and the ViewModel interprets it. Deliberately not a {@code Runnable} — a closure cannot be
 * compared, so a list of them cannot be diffed, and a captured lambda is an easy way to leak an
 * Activity into a ViewModel-held list.</p>
 */
public final class ChoiceOption {

    /** What choosing this option asks the ViewModel to do. */
    public enum Action {
        /** Inert row: explanatory text with no effect (a refusal notice, a heading). */
        NONE,
        CONTINUE_CAMPAIGN,
        LOAD_LAST_CHRONICLE,
        BEGIN_NEW_CAMPAIGN,
        CHOOSE_ARCHETYPE,
        CHOOSE_DIFFICULTY,
        CHOOSE_SCENARIO,
        BACK_TO_SCENARIO,
        CHOOSE_WORLD,
        BACK_TO_SETUP_HOME,
        SELECT_REGION,
        ISSUE_ORDER,
        NEXT_DAY,
        BACK_TO_MAIN,
        RESOLVE_DILEMMA,
        CHOOSE_PERK,
        REGION_REPORT,
        OPEN_DOCTRINES,
        OPEN_POSTURES,
        OPEN_SETTINGS,
        OPEN_HOW_TO_PLAY,
        OPEN_DIPLOMACY,
        OPEN_INTELLIGENCE,
        OPEN_REPUBLIC,
        OPEN_REPUBLIC_PANEL,
        SELECT_FIGURE,
        SELECT_NEGOTIATION,
        SELECT_RECOVERY,
        RUN_REPUBLIC_ACTION,
        SHOW_CHRONICLE,
        RUN_INTEL_OPERATION,
        NEGOTIATE_FACTION,
        SIGN_AGREEMENT,
        CHOOSE_LANGUAGE,
        CHOOSE_THEME,
        TOGGLE_SOUND,
        CHOOSE_POSTURE,
        LEAVE_CAMPAIGN,
        OPEN_CHEATS,
        /** Flips one switch, named by the operand. */
        TOGGLE_CHEAT,
        ADOPT_DOCTRINE
    }

    /**
     * How an option should read at a glance. Maps to a stroke/text colour in the item layout, so
     * the danger of a choice is visible before its text is parsed.
     */
    public enum Accent {
        /** Ordinary option. */
        NEUTRAL,
        /** The action that moves the campaign forward; at most one per panel. */
        PRIMARY,
        /** Helps the population or the state. */
        POSITIVE,
        /** Costs lives, trust or legitimacy. */
        NEGATIVE,
        /** Ambiguous or a gamble. */
        WARNING
    }

    private final Action action;

    /** Operand for the action: a region id, or an enum constant name. Null when unused. */
    private final String operand;

    /** Operand for index-addressed actions (dilemma and perk options). -1 when unused. */
    private final int index;

    private final TextRef title;
    private final TextRef subtitle;
    private final Integer iconRes;

    /** Which currency a displayed cost is in. Two currencies now exist and they are not alike. */
    public enum CostKind {
        TREASURY,
        POLITICAL_CAPITAL
    }

    /** Cost to display, or null when the option is free or cost is meaningless. */
    private final Integer cost;
    private final CostKind costKind;

    private final boolean enabled;

    /** Why the option is unavailable. Non-null only when {@link #enabled} is false. */
    private final TextRef disabledReason;

    private final Accent accent;

    private ChoiceOption(Builder builder) {
        this.action = builder.action;
        this.operand = builder.operand;
        this.index = builder.index;
        this.title = builder.title;
        this.subtitle = builder.subtitle;
        this.iconRes = builder.iconRes;
        this.cost = builder.cost;
        this.costKind = builder.costKind;
        this.enabled = builder.enabled;
        this.disabledReason = builder.disabledReason;
        this.accent = builder.accent;
    }

    public static Builder of(Action action, TextRef title) {
        return new Builder(action, title);
    }

    public Action getAction() {
        return action;
    }

    @Nullable
    public String getOperand() {
        return operand;
    }

    public int getIndex() {
        return index;
    }

    public TextRef getTitle() {
        return title;
    }

    @Nullable
    public TextRef getSubtitle() {
        return subtitle;
    }

    @Nullable
    @DrawableRes
    public Integer getIconRes() {
        return iconRes;
    }

    @Nullable
    public Integer getCost() {
        return cost;
    }

    public CostKind getCostKind() {
        return costKind;
    }

    public boolean isEnabled() {
        return enabled;
    }

    @Nullable
    public TextRef getDisabledReason() {
        return disabledReason;
    }

    public Accent getAccent() {
        return accent;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ChoiceOption)) {
            return false;
        }
        ChoiceOption that = (ChoiceOption) other;
        return index == that.index
                && enabled == that.enabled
                && action == that.action
                && Objects.equals(operand, that.operand)
                && Objects.equals(title, that.title)
                && Objects.equals(subtitle, that.subtitle)
                && Objects.equals(iconRes, that.iconRes)
                && Objects.equals(cost, that.cost)
                && costKind == that.costKind
                && Objects.equals(disabledReason, that.disabledReason)
                && accent == that.accent;
    }

    @Override
    public int hashCode() {
        return Objects.hash(action, operand, index, title, subtitle, iconRes, cost, costKind,
                enabled, disabledReason, accent);
    }

    public static final class Builder {
        private final Action action;
        private final TextRef title;
        private String operand;
        private int index = -1;
        private TextRef subtitle;
        private Integer iconRes;
        private Integer cost;
        private CostKind costKind = CostKind.TREASURY;
        private boolean enabled = true;
        private TextRef disabledReason;
        private Accent accent = Accent.NEUTRAL;

        private Builder(Action action, TextRef title) {
            this.action = action;
            this.title = title;
        }

        public Builder operand(String operand) {
            this.operand = operand;
            return this;
        }

        public Builder index(int index) {
            this.index = index;
            return this;
        }

        public Builder subtitle(@Nullable TextRef subtitle) {
            this.subtitle = subtitle;
            return this;
        }

        public Builder icon(@DrawableRes int iconRes) {
            this.iconRes = iconRes;
            return this;
        }

        public Builder cost(int treasuryCost) {
            return cost(treasuryCost, CostKind.TREASURY);
        }

        /**
         * A displayed price and its currency.
         *
         * <p>The currency is not cosmetic: political capital was being shown in the treasury's gold
         * and announced as "funds", so a doctrine looked like it cost money the player could see in
         * the treasury figure — and could not work out why affording one did not help.</p>
         */
        public Builder cost(int amount, CostKind kind) {
            this.cost = amount;
            this.costKind = kind;
            return this;
        }

        public Builder accent(Accent accent) {
            this.accent = accent;
            return this;
        }

        /**
         * Marks the option unavailable and says why. The reason is mandatory: an option that is
         * greyed out with no explanation is the specific failure this whole type exists to end.
         */
        public Builder disabled(@NonNull TextRef reason) {
            this.enabled = false;
            this.disabledReason = reason;
            return this;
        }

        public ChoiceOption build() {
            return new ChoiceOption(this);
        }
    }
}
