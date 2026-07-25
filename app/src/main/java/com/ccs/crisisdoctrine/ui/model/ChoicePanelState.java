package com.ccs.crisisdoctrine.ui.model;

import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.List;

/**
 * Everything the choice panel shows: an optional heading and the options under it.
 *
 * <p>Previously the panel's heading was set by whichever {@code render*Choices} method happened to
 * run, and cleared by the dispatcher before it — so which of eight methods owned the title at any
 * moment was implicit. Bundling the two means a panel is described by one value, and the View's job
 * reduces to displaying it.</p>
 */
public final class ChoicePanelState {

    private final TextRef title;
    private final List<ChoiceOption> options;

    public ChoicePanelState(@Nullable TextRef title, List<ChoiceOption> options) {
        this.title = title;
        this.options = Collections.unmodifiableList(options);
    }

    public static ChoicePanelState empty() {
        return new ChoicePanelState(null, Collections.<ChoiceOption>emptyList());
    }

    @Nullable
    public TextRef getTitle() {
        return title;
    }

    public List<ChoiceOption> getOptions() {
        return options;
    }
}
