package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.RepublicState;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Read-only campaign history remains available during play, after an ending and from the archive. */
public final class RepublicChronicleDialog {
    private RepublicChronicleDialog() { }

    public static void show(Context context, GameState state) {
        RepublicState republic = state.getRepublic();
        ScrollView scroll = new ScrollView(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(context, 20);
        content.setPadding(padding, dp(context, 8), padding, padding);
        scroll.addView(content);
        if (state.getStatus().isGameOver()) {
            addText(context, content, context.getString(R.string.republic_chronicle_final_outcome,
                    RegionNames.resolve(context, "republic_outcome_"
                            + state.getStatus().name().toLowerCase(java.util.Locale.ROOT))), 18);
        }
        addText(context, content, RegionNames.resolve(context, republic.getLegacyKey()), 22);
        addText(context, content, RegionNames.resolve(context,
                republic.getLegacyKey() + "_desc"), 15);
        addText(context, content, context.getString(R.string.republic_chronicle_summary,
                state.getDay(), republic.completedStories, republic.keptPromises,
                republic.brokenPromises, Math.round(republic.recoveryProgress)), 15);
        addText(context, content, RegionNames.resolve(context, republic.scenario.getNameKey())
                + "\n" + RegionNames.resolve(context, republic.scenario.getObjectiveKey()), 15);
        if (state.isCheatsUsed()) addText(context, content,
                context.getString(R.string.republic_chronicle_assisted), 15);
        if (!republic.history.isEmpty()) {
            addText(context, content, context.getString(R.string.republic_chart_politics), 16);
            content.addView(new RepublicHistoryView(context, republic.history, false),
                    new LinearLayout.LayoutParams(-1, dp(context, 180)));
            addText(context, content, context.getString(R.string.republic_chart_finance), 16);
            content.addView(new RepublicHistoryView(context, republic.history, true),
                    new LinearLayout.LayoutParams(-1, dp(context, 180)));
        }
        if (republic.chronicle.isEmpty()) addText(context, content,
                context.getString(R.string.republic_chronicle_empty), 15);
        for (RepublicState.ChronicleEntry item : republic.chronicle) {
            addText(context, content, context.getString(R.string.republic_chronicle_entry,
                    item.day, RegionNames.resolve(context, item.key, (Object[]) item.args)), 15);
        }
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.republic_chronicle_title)
                .setView(scroll).setPositiveButton(android.R.string.ok, null).show();
    }

    private static void addText(Context context, LinearLayout content, String value, int size) {
        TextView text = new TextView(context);
        text.setText(value);
        text.setTextSize(size);
        text.setTextIsSelectable(true);
        text.setPadding(0, dp(context, 6), 0, dp(context, 8));
        content.addView(text);
    }
    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
