package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.model.LogEntry;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Renders the campaign journal.
 *
 * <p>{@link LogEntry} instances are language-neutral (Kind + args); this adapter is
 * where they become localized prose: the Kind selects a {@code log_*} template and
 * every argument is passed through {@link RegionNames#resolve}, which converts region
 * name keys to localized names and leaves numeric strings untouched.</p>
 *
 * <p>The journal is append-only and entries are immutable, so DiffUtil compares by
 * reference — submitting the grown list re-binds nothing that already exists.</p>
 *
 * <p>Each entry also carries a pixel-art icon ({@code drawable-nodpi/px_*}), chosen by
 * Kind; icons are decorative, so they are hidden from accessibility services.</p>
 */
public class LogAdapter extends ListAdapter<LogEntry, RecyclerView.ViewHolder> {

    private static final int TYPE_ENTRY = 0;
    private static final int TYPE_HEADER = 1;

    private static final Map<LogEntry.Kind, Integer> TEMPLATES =
            new EnumMap<>(LogEntry.Kind.class);
    private static final Map<LogEntry.Kind, Integer> ICONS =
            new EnumMap<>(LogEntry.Kind.class);
    /** Amber "needs your attention" styling: dilemma prompts and level-ups. */
    private static final Set<LogEntry.Kind> DILEMMA_PROMPTS = EnumSet.of(
            LogEntry.Kind.DILEMMA_TRUCE_PROMPT, LogEntry.Kind.DILEMMA_HOSTAGE_PROMPT,
            LogEntry.Kind.DILEMMA_AID_PROMPT, LogEntry.Kind.DILEMMA_REFUGEE_PROMPT,
            LogEntry.Kind.LEVEL_UP, LogEntry.Kind.VETERAN_MERIT,
            LogEntry.Kind.NARRATIVE_TENSE);
    private static final Set<LogEntry.Kind> NEGATIVE = EnumSet.of(
            LogEntry.Kind.TREASURY_EMPTY, LogEntry.Kind.INSURGENCY_RISE,
            LogEntry.Kind.REGION_COLLAPSE, LogEntry.Kind.SPREAD,
            LogEntry.Kind.EVENT_SCANDAL, LogEntry.Kind.EVENT_AMBUSH,
            LogEntry.Kind.EVENT_FUNDING, LogEntry.Kind.SCRIPT_OFFENSIVE,
            LogEntry.Kind.SCRIPT_ELECTIONS_LOST, LogEntry.Kind.SCRIPT_ATTRITION,
            LogEntry.Kind.TRUCE_BROKEN, LogEntry.Kind.KIDNAP_WAVE,
            LogEntry.Kind.AID_STRINGS, LogEntry.Kind.REFUGEE_BACKLASH,
            LogEntry.Kind.DEFEAT_STABILITY,
            LogEntry.Kind.DEFEAT_AUTHORITY, LogEntry.Kind.DEFEAT_INSURGENCY,
            LogEntry.Kind.DEFEAT_OBJECTIVE,
            LogEntry.Kind.NARRATIVE_GRIM,
            LogEntry.Kind.EMERGENCY_DECLARED, LogEntry.Kind.REGIONS_OVERRUN,
            LogEntry.Kind.TREASURY_DEFAULT,
            LogEntry.Kind.PRESSURE_WARNING, LogEntry.Kind.PRESSURE_CRITICAL,
            LogEntry.Kind.PRESSURE_BREACHED,
            LogEntry.Kind.DEFEAT_POST_MORTEM);
    private static final Set<LogEntry.Kind> POSITIVE = EnumSet.of(
            LogEntry.Kind.INSURGENCY_FALL, LogEntry.Kind.REGION_STABILIZED,
            LogEntry.Kind.EVENT_AID, LogEntry.Kind.EVENT_DEFECTION,
            LogEntry.Kind.SCRIPT_ELECTIONS_WON, LogEntry.Kind.PERK_GAINED,
            LogEntry.Kind.TRUCE_HELD, LogEntry.Kind.REFUGEE_GRATITUDE,
            LogEntry.Kind.DOCTRINE_ADOPTED, LogEntry.Kind.VICTORY_MILITARY,
            LogEntry.Kind.VICTORY_POLITICAL, LogEntry.Kind.VICTORY_ECONOMIC,
            LogEntry.Kind.VICTORY_DIPLOMATIC,
            LogEntry.Kind.NARRATIVE_HOPEFUL,
            LogEntry.Kind.EMERGENCY_LIFTED, LogEntry.Kind.REPUBLIC_SECURED,
            LogEntry.Kind.TREASURY_RECOVERED);

    /** Speaker key (first QUOTE argument) → pixel-art portrait. */
    private static final Map<String, Integer> SPEAKER_PORTRAITS = new HashMap<>();
    private static final Set<LogEntry.Kind> ORDERS = EnumSet.of(
            LogEntry.Kind.ORDER_DEPLOY, LogEntry.Kind.ORDER_WITHDRAW,
            LogEntry.Kind.ORDER_SWEEP, LogEntry.Kind.ORDER_INFRA,
            LogEntry.Kind.ORDER_ANTICORR, LogEntry.Kind.ORDER_HEARTS,
            LogEntry.Kind.ORDER_DEPOT, LogEntry.Kind.ORDER_REPAIR,
            LogEntry.Kind.ORDER_CONVOY_GUARD, LogEntry.Kind.ORDER_RESULT);

    static {
        TEMPLATES.put(LogEntry.Kind.INTRO_ARRIVAL, R.string.log_intro_arrival);
        TEMPLATES.put(LogEntry.Kind.INTRO_BRIEFING, R.string.log_intro_briefing);
        TEMPLATES.put(LogEntry.Kind.DAY_HEADER, R.string.log_day_header);
        TEMPLATES.put(LogEntry.Kind.ECONOMY, R.string.log_economy);
        TEMPLATES.put(LogEntry.Kind.TREASURY_EMPTY, R.string.log_treasury_empty);
        TEMPLATES.put(LogEntry.Kind.INSURGENCY_RISE, R.string.log_insurgency_rise);
        TEMPLATES.put(LogEntry.Kind.INSURGENCY_FALL, R.string.log_insurgency_fall);
        TEMPLATES.put(LogEntry.Kind.REGION_COLLAPSE, R.string.log_region_collapse);
        TEMPLATES.put(LogEntry.Kind.REGION_STABILIZED, R.string.log_region_stabilized);
        TEMPLATES.put(LogEntry.Kind.SPREAD, R.string.log_spread);
        TEMPLATES.put(LogEntry.Kind.EVENT_SCANDAL, R.string.log_event_scandal);
        TEMPLATES.put(LogEntry.Kind.EVENT_AID, R.string.log_event_aid);
        TEMPLATES.put(LogEntry.Kind.EVENT_AMBUSH, R.string.log_event_ambush);
        TEMPLATES.put(LogEntry.Kind.EVENT_FUNDING, R.string.log_event_funding);
        TEMPLATES.put(LogEntry.Kind.EVENT_DEFECTION, R.string.log_event_defection);
        TEMPLATES.put(LogEntry.Kind.ORDER_DEPLOY, R.string.log_order_deploy);
        TEMPLATES.put(LogEntry.Kind.ORDER_WITHDRAW, R.string.log_order_withdraw);
        TEMPLATES.put(LogEntry.Kind.ORDER_SWEEP, R.string.log_order_sweep);
        TEMPLATES.put(LogEntry.Kind.ORDER_INFRA, R.string.log_order_infra);
        TEMPLATES.put(LogEntry.Kind.ORDER_ANTICORR, R.string.log_order_anticorr);
        TEMPLATES.put(LogEntry.Kind.ORDER_HEARTS, R.string.log_order_hearts);
        TEMPLATES.put(LogEntry.Kind.ORDER_DEPOT, R.string.log_order_depot);
        TEMPLATES.put(LogEntry.Kind.ORDER_REPAIR, R.string.log_order_repair);
        TEMPLATES.put(LogEntry.Kind.ORDER_CONVOY_GUARD, R.string.log_order_convoy_guard);
        TEMPLATES.put(LogEntry.Kind.ORDER_RESULT, R.string.log_order_result);
        TEMPLATES.put(LogEntry.Kind.INTEL_OPERATION, R.string.log_intel_operation);
        TEMPLATES.put(LogEntry.Kind.FACTION_NEGOTIATED, R.string.log_faction_negotiated);
        TEMPLATES.put(LogEntry.Kind.REPORT_REGION, R.string.log_report_region);
        TEMPLATES.put(LogEntry.Kind.REPORT_GARRISON, R.string.log_report_garrison);
        TEMPLATES.put(LogEntry.Kind.VICTORY_MILITARY, R.string.log_victory_military);
        TEMPLATES.put(LogEntry.Kind.VICTORY_POLITICAL, R.string.log_victory_political);
        TEMPLATES.put(LogEntry.Kind.VICTORY_ECONOMIC, R.string.log_victory_economic);
        TEMPLATES.put(LogEntry.Kind.VICTORY_DIPLOMATIC, R.string.log_victory_diplomatic);
        TEMPLATES.put(LogEntry.Kind.DEFEAT_STABILITY, R.string.log_defeat_stability);
        TEMPLATES.put(LogEntry.Kind.DEFEAT_AUTHORITY, R.string.log_defeat_authority);
        TEMPLATES.put(LogEntry.Kind.PRESSURE_WARNING, R.string.log_pressure_warning);
        TEMPLATES.put(LogEntry.Kind.PRESSURE_CRITICAL, R.string.log_pressure_critical);
        TEMPLATES.put(LogEntry.Kind.PRESSURE_BREACHED, R.string.log_pressure_breached);
        TEMPLATES.put(LogEntry.Kind.DEFEAT_POST_MORTEM, R.string.log_defeat_post_mortem);
        TEMPLATES.put(LogEntry.Kind.DEFEAT_INSURGENCY, R.string.log_defeat_insurgency);
        TEMPLATES.put(LogEntry.Kind.DEFEAT_OBJECTIVE, R.string.log_defeat_objective);
        TEMPLATES.put(LogEntry.Kind.DILEMMA_TRUCE_PROMPT, R.string.log_dilemma_truce_prompt);
        TEMPLATES.put(LogEntry.Kind.DILEMMA_TRUCE_ACCEPTED, R.string.log_dilemma_truce_accepted);
        TEMPLATES.put(LogEntry.Kind.DILEMMA_TRUCE_REFUSED, R.string.log_dilemma_truce_refused);
        TEMPLATES.put(LogEntry.Kind.DILEMMA_HOSTAGE_PROMPT, R.string.log_dilemma_hostage_prompt);
        TEMPLATES.put(LogEntry.Kind.DILEMMA_HOSTAGE_STORMED, R.string.log_dilemma_hostage_stormed);
        TEMPLATES.put(LogEntry.Kind.DILEMMA_HOSTAGE_PAID, R.string.log_dilemma_hostage_paid);
        TEMPLATES.put(LogEntry.Kind.DILEMMA_AID_PROMPT, R.string.log_dilemma_aid_prompt);
        TEMPLATES.put(LogEntry.Kind.DILEMMA_AID_ACCEPTED, R.string.log_dilemma_aid_accepted);
        TEMPLATES.put(LogEntry.Kind.DILEMMA_AID_DECLINED, R.string.log_dilemma_aid_declined);
        TEMPLATES.put(LogEntry.Kind.DILEMMA_REFUGEE_PROMPT, R.string.log_dilemma_refugee_prompt);
        TEMPLATES.put(LogEntry.Kind.DILEMMA_REFUGEE_SHELTERED, R.string.log_dilemma_refugee_sheltered);
        TEMPLATES.put(LogEntry.Kind.DILEMMA_REFUGEE_CLOSED, R.string.log_dilemma_refugee_closed);
        TEMPLATES.put(LogEntry.Kind.SCRIPT_OFFENSIVE, R.string.log_script_offensive);
        TEMPLATES.put(LogEntry.Kind.SCRIPT_ELECTIONS_WON, R.string.log_script_elections_won);
        TEMPLATES.put(LogEntry.Kind.SCRIPT_ELECTIONS_LOST, R.string.log_script_elections_lost);
        TEMPLATES.put(LogEntry.Kind.SCRIPT_ATTRITION, R.string.log_script_attrition);
        TEMPLATES.put(LogEntry.Kind.LEVEL_UP, R.string.log_level_up);
        TEMPLATES.put(LogEntry.Kind.PERK_GAINED, R.string.log_perk_gained);

        ICONS.put(LogEntry.Kind.INTRO_ARRIVAL, R.drawable.px_advisor);
        ICONS.put(LogEntry.Kind.INTRO_BRIEFING, R.drawable.px_scroll);
        ICONS.put(LogEntry.Kind.ECONOMY, R.drawable.px_coins);
        ICONS.put(LogEntry.Kind.TREASURY_EMPTY, R.drawable.px_chest);
        ICONS.put(LogEntry.Kind.INSURGENCY_RISE, R.drawable.px_fist);
        ICONS.put(LogEntry.Kind.INSURGENCY_FALL, R.drawable.px_shield);
        ICONS.put(LogEntry.Kind.REGION_COLLAPSE, R.drawable.px_ruins);
        ICONS.put(LogEntry.Kind.REGION_STABILIZED, R.drawable.px_sunrise);
        ICONS.put(LogEntry.Kind.SPREAD, R.drawable.px_spread);
        ICONS.put(LogEntry.Kind.EVENT_SCANDAL, R.drawable.px_briefcase);
        ICONS.put(LogEntry.Kind.EVENT_AID, R.drawable.px_truck);
        ICONS.put(LogEntry.Kind.EVENT_AMBUSH, R.drawable.px_boom);
        ICONS.put(LogEntry.Kind.EVENT_FUNDING, R.drawable.px_moneybag);
        ICONS.put(LogEntry.Kind.EVENT_DEFECTION, R.drawable.px_whiteflag);
        ICONS.put(LogEntry.Kind.ORDER_DEPLOY, R.drawable.px_tank);
        ICONS.put(LogEntry.Kind.ORDER_WITHDRAW, R.drawable.px_retreat);
        ICONS.put(LogEntry.Kind.ORDER_SWEEP, R.drawable.px_crosshair);
        ICONS.put(LogEntry.Kind.ORDER_INFRA, R.drawable.px_tools);
        ICONS.put(LogEntry.Kind.ORDER_ANTICORR, R.drawable.px_cuffs);
        ICONS.put(LogEntry.Kind.ORDER_HEARTS, R.drawable.px_heart);
        ICONS.put(LogEntry.Kind.REPORT_REGION, R.drawable.px_scroll);
        ICONS.put(LogEntry.Kind.REPORT_GARRISON, R.drawable.px_tank);
        ICONS.put(LogEntry.Kind.VICTORY_MILITARY, R.drawable.px_trophy);
        ICONS.put(LogEntry.Kind.VICTORY_POLITICAL, R.drawable.px_trophy);
        ICONS.put(LogEntry.Kind.VICTORY_ECONOMIC, R.drawable.px_trophy);
        ICONS.put(LogEntry.Kind.VICTORY_DIPLOMATIC, R.drawable.px_trophy);
        ICONS.put(LogEntry.Kind.DEFEAT_STABILITY, R.drawable.px_ruins);
        ICONS.put(LogEntry.Kind.DEFEAT_AUTHORITY, R.drawable.px_advisor);
        ICONS.put(LogEntry.Kind.PRESSURE_WARNING, R.drawable.px_alert);
        ICONS.put(LogEntry.Kind.PRESSURE_CRITICAL, R.drawable.px_alert);
        ICONS.put(LogEntry.Kind.PRESSURE_BREACHED, R.drawable.px_alert);
        ICONS.put(LogEntry.Kind.DEFEAT_POST_MORTEM, R.drawable.px_scroll);
        ICONS.put(LogEntry.Kind.DEFEAT_INSURGENCY, R.drawable.px_skull);
        ICONS.put(LogEntry.Kind.DEFEAT_OBJECTIVE, R.drawable.px_alert);
        ICONS.put(LogEntry.Kind.REPUBLIC_EVENT, R.drawable.px_scroll);
        ICONS.put(LogEntry.Kind.DILEMMA_TRUCE_PROMPT, R.drawable.px_alert);
        ICONS.put(LogEntry.Kind.DILEMMA_TRUCE_ACCEPTED, R.drawable.px_whiteflag);
        ICONS.put(LogEntry.Kind.DILEMMA_TRUCE_REFUSED, R.drawable.px_fist);
        ICONS.put(LogEntry.Kind.DILEMMA_HOSTAGE_PROMPT, R.drawable.px_alert);
        ICONS.put(LogEntry.Kind.DILEMMA_HOSTAGE_STORMED, R.drawable.px_boom);
        ICONS.put(LogEntry.Kind.DILEMMA_HOSTAGE_PAID, R.drawable.px_moneybag);
        ICONS.put(LogEntry.Kind.DILEMMA_AID_PROMPT, R.drawable.px_alert);
        ICONS.put(LogEntry.Kind.DILEMMA_AID_ACCEPTED, R.drawable.px_coins);
        ICONS.put(LogEntry.Kind.DILEMMA_AID_DECLINED, R.drawable.px_shield);
        ICONS.put(LogEntry.Kind.DILEMMA_REFUGEE_PROMPT, R.drawable.px_alert);
        ICONS.put(LogEntry.Kind.DILEMMA_REFUGEE_SHELTERED, R.drawable.px_heart);
        ICONS.put(LogEntry.Kind.DILEMMA_REFUGEE_CLOSED, R.drawable.px_retreat);
        ICONS.put(LogEntry.Kind.SCRIPT_OFFENSIVE, R.drawable.px_boom);
        ICONS.put(LogEntry.Kind.SCRIPT_ELECTIONS_WON, R.drawable.px_sunrise);
        ICONS.put(LogEntry.Kind.SCRIPT_ELECTIONS_LOST, R.drawable.px_briefcase);
        ICONS.put(LogEntry.Kind.SCRIPT_ATTRITION, R.drawable.px_moneybag);
        ICONS.put(LogEntry.Kind.LEVEL_UP, R.drawable.px_star);
        ICONS.put(LogEntry.Kind.PERK_GAINED, R.drawable.px_star);
        ICONS.put(LogEntry.Kind.TRUCE_BROKEN, R.drawable.px_fist);
        ICONS.put(LogEntry.Kind.TRUCE_HELD, R.drawable.px_whiteflag);
        ICONS.put(LogEntry.Kind.KIDNAP_WAVE, R.drawable.px_boom);
        ICONS.put(LogEntry.Kind.AID_STRINGS, R.drawable.px_briefcase);
        ICONS.put(LogEntry.Kind.REFUGEE_BACKLASH, R.drawable.px_retreat);
        ICONS.put(LogEntry.Kind.REFUGEE_GRATITUDE, R.drawable.px_heart);
        ICONS.put(LogEntry.Kind.CAMPAIGN_RESUMED, R.drawable.px_scroll);
        ICONS.put(LogEntry.Kind.ORDER_DEPOT, R.drawable.px_truck);
        ICONS.put(LogEntry.Kind.ORDER_REPAIR, R.drawable.px_tools);
        ICONS.put(LogEntry.Kind.ORDER_CONVOY_GUARD, R.drawable.px_shield);
        ICONS.put(LogEntry.Kind.ORDER_RESULT, R.drawable.px_scroll);
        ICONS.put(LogEntry.Kind.INTEL_OPERATION, R.drawable.px_crosshair);
        ICONS.put(LogEntry.Kind.FACTION_NEGOTIATED, R.drawable.px_whiteflag);
        ICONS.put(LogEntry.Kind.VETERAN_MERIT, R.drawable.px_star);
        ICONS.put(LogEntry.Kind.DOCTRINE_ADOPTED, R.drawable.px_scroll);
        ICONS.put(LogEntry.Kind.NARRATIVE_GRIM, R.drawable.px_alert);
        ICONS.put(LogEntry.Kind.NARRATIVE_HOPEFUL, R.drawable.px_heart);
        ICONS.put(LogEntry.Kind.NARRATIVE_NEUTRAL, R.drawable.px_scroll);
        ICONS.put(LogEntry.Kind.NARRATIVE_TENSE, R.drawable.px_crosshair);
        ICONS.put(LogEntry.Kind.EMERGENCY_DECLARED, R.drawable.px_alert);
        ICONS.put(LogEntry.Kind.EMERGENCY_LIFTED, R.drawable.px_sunrise);
        ICONS.put(LogEntry.Kind.REGIONS_OVERRUN, R.drawable.px_ruins);
        ICONS.put(LogEntry.Kind.REPUBLIC_SECURED, R.drawable.px_trophy);
        ICONS.put(LogEntry.Kind.TREASURY_DEFAULT, R.drawable.px_moneybag);
        ICONS.put(LogEntry.Kind.TREASURY_RECOVERED, R.drawable.px_coins);
        ICONS.put(LogEntry.Kind.POSTURE_CHANGED, R.drawable.px_briefcase);
        ICONS.put(LogEntry.Kind.AGREEMENT_SIGNED, R.drawable.px_whiteflag);
        // QUOTE icons come from SPEAKER_PORTRAITS, keyed by the entry's first argument.

        TEMPLATES.put(LogEntry.Kind.TRUCE_BROKEN, R.string.log_truce_broken);
        TEMPLATES.put(LogEntry.Kind.TRUCE_HELD, R.string.log_truce_held);
        TEMPLATES.put(LogEntry.Kind.KIDNAP_WAVE, R.string.log_kidnap_wave);
        TEMPLATES.put(LogEntry.Kind.AID_STRINGS, R.string.log_aid_strings);
        TEMPLATES.put(LogEntry.Kind.REFUGEE_BACKLASH, R.string.log_refugee_backlash);
        TEMPLATES.put(LogEntry.Kind.REFUGEE_GRATITUDE, R.string.log_refugee_gratitude);
        TEMPLATES.put(LogEntry.Kind.VETERAN_MERIT, R.string.log_veteran_merit);
        TEMPLATES.put(LogEntry.Kind.DOCTRINE_ADOPTED, R.string.log_doctrine_adopted);
        TEMPLATES.put(LogEntry.Kind.EMERGENCY_DECLARED, R.string.log_emergency_declared);
        TEMPLATES.put(LogEntry.Kind.EMERGENCY_LIFTED, R.string.log_emergency_lifted);
        TEMPLATES.put(LogEntry.Kind.REGIONS_OVERRUN, R.string.log_regions_overrun);
        TEMPLATES.put(LogEntry.Kind.REPUBLIC_SECURED, R.string.log_republic_secured);
        TEMPLATES.put(LogEntry.Kind.TREASURY_DEFAULT, R.string.log_treasury_default);
        TEMPLATES.put(LogEntry.Kind.TREASURY_RECOVERED, R.string.log_treasury_recovered);
        TEMPLATES.put(LogEntry.Kind.POSTURE_CHANGED, R.string.log_posture_changed);
        TEMPLATES.put(LogEntry.Kind.AGREEMENT_SIGNED, R.string.log_agreement_signed);
        TEMPLATES.put(LogEntry.Kind.QUOTE, R.string.log_quote);
        TEMPLATES.put(LogEntry.Kind.CAMPAIGN_RESUMED, R.string.log_resumed);

        SPEAKER_PORTRAITS.put("speaker_def", R.drawable.px_minister_def);
        SPEAKER_PORTRAITS.put("speaker_fin", R.drawable.px_minister_fin);
        SPEAKER_PORTRAITS.put("speaker_cmd", R.drawable.px_commander);
        SPEAKER_PORTRAITS.put("speaker_press", R.drawable.px_press);
    }

    private static final DiffUtil.ItemCallback<LogEntry> DIFF_CALLBACK =
            new DiffUtil.ItemCallback<LogEntry>() {
                @Override
                public boolean areItemsTheSame(@NonNull LogEntry oldItem, @NonNull LogEntry newItem) {
                    return oldItem == newItem; // Append-only list of immutable entries.
                }

                @Override
                public boolean areContentsTheSame(@NonNull LogEntry oldItem, @NonNull LogEntry newItem) {
                    return true;
                }
            };

    public LogAdapter() {
        super(DIFF_CALLBACK);
    }

    /** Turns a language-neutral entry into localized prose. */
    public static String resolveText(Context context, LogEntry entry) {
        if (entry.getKind() == LogEntry.Kind.REPUBLIC_EVENT) {
            String[] args = entry.getArgs();
            if (args.length == 0) return "";
            return RegionNames.resolve(context, args[0],
                    (Object[]) java.util.Arrays.copyOfRange(args, 1, args.length));
        }
        // Generated dispatches have no fixed template: their sentence is chosen from a pool at
        // render time, which is what makes the prose scale without new Kinds.
        if (NarrativeRenderer.isNarrative(entry.getKind())) {
            return NarrativeRenderer.resolve(context, entry);
        }
        Integer template = TEMPLATES.get(entry.getKind());
        if (template == null) {
            return entry.toString(); // Defensive fallback; should never happen.
        }
        String[] rawArgs = entry.getArgs();
        Object[] localizedArgs = new Object[rawArgs.length];
        for (int i = 0; i < rawArgs.length; i++) {
            localizedArgs[i] = RegionNames.resolve(context, rawArgs[i]);
        }
        try {
            return context.getString(template, localizedArgs);
        } catch (RuntimeException e) {
            // A journal line restored from disk can carry fewer args than the template expects.
            // One unreadable dispatch must not take down the whole journal.
            return entry.toString();
        }
    }

    @Override
    public int getItemViewType(int position) {
        return getItem(position).getKind() == LogEntry.Kind.DAY_HEADER ? TYPE_HEADER : TYPE_ENTRY;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) {
            return new HeaderViewHolder(inflater.inflate(R.layout.item_log_header, parent, false));
        }
        return new EntryViewHolder(inflater.inflate(R.layout.item_log_entry, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        LogEntry entry = getItem(position);
        if (holder instanceof HeaderViewHolder) {
            ((HeaderViewHolder) holder).bind(entry);
        } else {
            ((EntryViewHolder) holder).bind(entry);
        }
    }

    static class HeaderViewHolder extends RecyclerView.ViewHolder {
        private final TextView textView;

        HeaderViewHolder(@NonNull View itemView) {
            super(itemView);
            textView = itemView.findViewById(R.id.txt_log_header);
        }

        void bind(LogEntry entry) {
            textView.setText(resolveText(textView.getContext(), entry));
        }
    }

    static class EntryViewHolder extends RecyclerView.ViewHolder {
        private final ImageView iconView;
        private final TextView textView;
        private final ColorStateList defaultColors;

        EntryViewHolder(@NonNull View itemView) {
            super(itemView);
            iconView = itemView.findViewById(R.id.img_log_icon);
            textView = itemView.findViewById(R.id.txt_log_entry);
            defaultColors = textView.getTextColors();
        }

        void bind(LogEntry entry) {
            Context context = textView.getContext();
            textView.setText(resolveText(context, entry));

            LogEntry.Kind kind = entry.getKind();
            String[] args = entry.getArgs();
            // A truncated journal line can yield an argless QUOTE; treat the portrait as absent
            // rather than indexing past the end.
            Integer icon = kind == LogEntry.Kind.QUOTE
                    ? (args.length > 0 ? SPEAKER_PORTRAITS.get(args[0]) : null)
                    : ICONS.get(kind);
            if (icon != null) {
                iconView.setVisibility(View.VISIBLE);
                iconView.setImageResource(icon);
            } else {
                iconView.setVisibility(View.INVISIBLE);
            }

            if (NEGATIVE.contains(kind)) {
                textView.setTextColor(ContextCompat.getColor(context, R.color.log_negative));
            } else if (POSITIVE.contains(kind)) {
                textView.setTextColor(ContextCompat.getColor(context, R.color.log_positive));
            } else if (ORDERS.contains(kind)) {
                textView.setTextColor(ContextCompat.getColor(context, R.color.log_order));
            } else if (DILEMMA_PROMPTS.contains(kind)) {
                textView.setTextColor(ContextCompat.getColor(context, R.color.log_dilemma));
            } else {
                textView.setTextColor(defaultColors);
            }
        }
    }
}
