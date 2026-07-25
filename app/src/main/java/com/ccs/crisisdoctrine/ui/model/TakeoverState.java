package com.ccs.crisisdoctrine.ui.model;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * A full-attention surface that covers the campaign screen until it is answered.
 *
 * <p>Story dilemmas were previously two generic buttons appended to the same panel that holds
 * "Next day" — the most consequential moment in the game rendered exactly like its most routine
 * one. A dilemma is the point of a narrative game, so it gets the screen: art, the prose that
 * describes the situation, and options that state their price and their consequence.</p>
 *
 * <p>One type serves dilemmas, level-up rewards and endings, because all three are the same
 * interaction — the world stops, something is read, one option is taken. Three bespoke surfaces
 * would drift apart.</p>
 */
public final class TakeoverState {

    /** Which kind of moment this is; drives the accent and the heading colour. */
    public enum Mood {
        /** A decision with no good answer. */
        DILEMMA,
        /** A reward. */
        REWARD,
        /** The campaign ended well. */
        TRIUMPH,
        /** The campaign ended badly. */
        DISASTER
    }

    private final Mood mood;
    private final Integer artRes;
    private final Integer iconRes;
    private final TextRef kicker;
    private final TextRef title;
    private final TextRef body;
    private final List<ChoiceOption> options;
    private final boolean requiresConfirmation;

    private TakeoverState(Builder builder) {
        this.mood = builder.mood;
        this.artRes = builder.artRes;
        this.iconRes = builder.iconRes;
        this.kicker = builder.kicker;
        this.title = builder.title;
        this.body = builder.body;
        this.options = Collections.unmodifiableList(builder.options);
        this.requiresConfirmation = builder.requiresConfirmation;
    }

    public static Builder of(Mood mood, TextRef title, List<ChoiceOption> options) {
        return new Builder(mood, title, options);
    }

    public Mood getMood() {
        return mood;
    }

    @Nullable
    @DrawableRes
    public Integer getArtRes() {
        return artRes;
    }

    @Nullable
    @DrawableRes
    public Integer getIconRes() {
        return iconRes;
    }

    /** Small label above the title — "Decision required", "Level 3". */
    @Nullable
    public TextRef getKicker() {
        return kicker;
    }

    public TextRef getTitle() {
        return title;
    }

    @Nullable
    public TextRef getBody() {
        return body;
    }

    public List<ChoiceOption> getOptions() {
        return options;
    }

    /**
     * Whether committing takes a second, deliberate tap.
     *
     * <p>True for anything that can end or badly damage a campaign. A single tap on a full-screen
     * surface that appeared without warning is too easy to fire by accident, and these choices
     * schedule consequences days away — there is no undo to fall back on.</p>
     */
    public boolean requiresConfirmation() {
        return requiresConfirmation;
    }

    public static final class Builder {
        private final Mood mood;
        private final TextRef title;
        private final List<ChoiceOption> options;
        private Integer artRes;
        private Integer iconRes;
        private TextRef kicker;
        private TextRef body;
        private boolean requiresConfirmation;

        private Builder(Mood mood, TextRef title, List<ChoiceOption> options) {
            this.mood = mood;
            this.title = title;
            this.options = options;
        }

        public Builder art(@Nullable Integer artRes) {
            this.artRes = artRes;
            return this;
        }

        public Builder icon(@DrawableRes int iconRes) {
            this.iconRes = iconRes;
            return this;
        }

        public Builder kicker(TextRef kicker) {
            this.kicker = kicker;
            return this;
        }

        public Builder body(TextRef body) {
            this.body = body;
            return this;
        }

        public Builder requireConfirmation() {
            this.requiresConfirmation = true;
            return this;
        }

        public TakeoverState build() {
            return new TakeoverState(this);
        }
    }
}
