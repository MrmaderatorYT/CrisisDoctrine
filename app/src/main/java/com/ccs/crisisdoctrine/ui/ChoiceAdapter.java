package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.ui.model.ChoiceOption;
import com.google.android.material.card.MaterialCardView;

import java.util.Objects;

/**
 * Renders the choice panel from a list of {@link ChoiceOption}s.
 *
 * <p>Replaces the loop in {@code MainActivity} that constructed a {@code MaterialButton} per
 * option and pushed it into a {@code LinearLayout}. Beyond the styling that bought, moving to a
 * {@link RecyclerView} means a long panel scrolls and recycles instead of building an unbounded
 * view hierarchy — which matters as soon as the order list grows past the current six.</p>
 *
 * <p>Disabled options stay visible and keep their explanation rather than being hidden or greyed
 * into silence: a locked order that states its requirement is a goal, while one that is absent
 * teaches the player nothing.</p>
 */
public class ChoiceAdapter extends ListAdapter<ChoiceOption, ChoiceAdapter.ChoiceViewHolder> {

    /** The View hands the chosen option straight back to the ViewModel to interpret. */
    public interface OnChoiceListener {
        void onChoice(ChoiceOption option);
    }

    private final OnChoiceListener listener;

    public ChoiceAdapter(OnChoiceListener listener) {
        super(DIFF_CALLBACK);
        this.listener = listener;
    }

    /**
     * Options are rebuilt from scratch on every state change, so identity comparison would report
     * everything as new and re-bind the whole panel. Comparing by action and operand keeps a row
     * stable across a rebuild; comparing the rest decides whether it needs redrawing — which is
     * what stops the panel flickering every time the treasury ticks.
     */
    private static final DiffUtil.ItemCallback<ChoiceOption> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<ChoiceOption>() {
                @Override
                public boolean areItemsTheSame(@NonNull ChoiceOption a, @NonNull ChoiceOption b) {
                    return a.getAction() == b.getAction()
                            && a.getIndex() == b.getIndex()
                            && Objects.equals(a.getOperand(), b.getOperand());
                }

                @Override
                public boolean areContentsTheSame(@NonNull ChoiceOption a, @NonNull ChoiceOption b) {
                    return a.isEnabled() == b.isEnabled()
                            && a.getAccent() == b.getAccent()
                            && Objects.equals(a.getTitle(), b.getTitle())
                            && Objects.equals(a.getSubtitle(), b.getSubtitle())
                            && Objects.equals(a.getDisabledReason(), b.getDisabledReason())
                            && Objects.equals(a.getTreasuryCost(), b.getTreasuryCost())
                            && Objects.equals(a.getIconRes(), b.getIconRes());
                }
            };

    @NonNull
    @Override
    public ChoiceViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_choice_option, parent, false);
        return new ChoiceViewHolder(view, listener);
    }

    @Override
    public void onBindViewHolder(@NonNull ChoiceViewHolder holder, int position) {
        holder.bind(getItem(position));
    }

    static class ChoiceViewHolder extends RecyclerView.ViewHolder {

        private final MaterialCardView card;
        private final ImageView iconView;
        private final TextView titleView;
        private final TextView costView;
        private final TextView subtitleView;
        private final TextView reasonView;
        private ChoiceOption bound;

        ChoiceViewHolder(@NonNull View itemView, OnChoiceListener listener) {
            super(itemView);
            card = (MaterialCardView) itemView;
            iconView = itemView.findViewById(R.id.img_choice_icon);
            titleView = itemView.findViewById(R.id.txt_choice_title);
            costView = itemView.findViewById(R.id.txt_choice_cost);
            subtitleView = itemView.findViewById(R.id.txt_choice_subtitle);
            reasonView = itemView.findViewById(R.id.txt_choice_reason);

            card.setOnClickListener(v -> {
                ChoiceOption option = bound;
                if (option != null
                        && option.isEnabled()
                        && option.getAction() != ChoiceOption.Action.NONE) {
                    listener.onChoice(option);
                }
            });
        }

        void bind(ChoiceOption option) {
            bound = option;
            Context context = card.getContext();

            String title = option.getTitle().resolve(context);
            titleView.setText(title);

            String subtitle = option.getSubtitle() == null
                    ? null : option.getSubtitle().resolve(context);
            setOptionalText(subtitleView, subtitle);

            String reason = option.getDisabledReason() == null
                    ? null : option.getDisabledReason().resolve(context);
            setOptionalText(reasonView, reason);

            Integer cost = option.getTreasuryCost();
            setOptionalText(costView, cost == null ? null : String.valueOf(cost));

            Integer icon = option.getIconRes();
            if (icon == null) {
                iconView.setVisibility(View.GONE);
            } else {
                iconView.setVisibility(View.VISIBLE);
                iconView.setImageResource(icon);
            }

            boolean interactive = option.isEnabled()
                    && option.getAction() != ChoiceOption.Action.NONE;
            card.setClickable(interactive);
            card.setFocusable(interactive);
            // An inert row must not look pressable, but it stays legible: it is usually the row
            // explaining why the others are not available.
            card.setEnabled(interactive);

            card.setStrokeColor(ContextCompat.getColor(context, strokeFor(option)));
            card.setStrokeWidth(context.getResources().getDimensionPixelSize(
                    option.getAccent() == ChoiceOption.Accent.PRIMARY && option.isEnabled()
                            ? R.dimen.stroke_emphasis
                            : R.dimen.stroke_hairline));
            titleView.setTextColor(ContextCompat.getColor(context,
                    option.isEnabled() ? R.color.text_primary : R.color.text_disabled));

            // One description for the whole option, assembled in reading order, so TalkBack says
            // "Counter-insurgency sweep, cost 200, requires authority 45" as a single utterance
            // instead of announcing five sibling views.
            StringBuilder spoken = new StringBuilder(title);
            if (cost != null) {
                spoken.append(". ").append(context.getString(R.string.cd_op_cost, cost));
            }
            if (subtitle != null) {
                spoken.append(". ").append(subtitle);
            }
            if (reason != null) {
                spoken.append(". ").append(reason);
            }
            card.setContentDescription(spoken.toString());
        }

        private static void setOptionalText(TextView view, String text) {
            if (text == null || text.isEmpty()) {
                view.setVisibility(View.GONE);
            } else {
                view.setVisibility(View.VISIBLE);
                view.setText(text);
            }
        }

        @ColorRes
        private static int strokeFor(ChoiceOption option) {
            if (!option.isEnabled()) {
                return R.color.outline_subtle;
            }
            switch (option.getAccent()) {
                case PRIMARY:
                    return R.color.pal_gold;
                case POSITIVE:
                    return R.color.metric_stability;
                case NEGATIVE:
                    return R.color.log_negative;
                case WARNING:
                    return R.color.pal_ember;
                case NEUTRAL:
                default:
                    return R.color.outline_strong;
            }
        }
    }
}
