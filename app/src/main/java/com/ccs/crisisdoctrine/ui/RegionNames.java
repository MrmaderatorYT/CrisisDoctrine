package com.ccs.crisisdoctrine.ui;

import android.content.Context;

import com.ccs.crisisdoctrine.R;

import java.util.HashMap;
import java.util.Map;

/**
 * Resolves language-neutral name keys from the model layer (region names, perk names,
 * perk descriptions) into localized strings. Any argument that is not a known key —
 * e.g. a number — passes through untouched, which is what lets {@code LogAdapter} run
 * every {@code LogEntry} argument through this map blindly.
 *
 * <p>An explicit map (rather than reflective {@code getIdentifier()}) keeps lookups
 * fast, ProGuard-safe and compile-time checked.</p>
 */
public final class RegionNames {

    private static final Map<String, Integer> KEY_TO_RES = new HashMap<>();

    static {
        KEY_TO_RES.put("region_verhava", R.string.region_verhava);
        KEY_TO_RES.put("region_azar_highlands", R.string.region_azar_highlands);
        KEY_TO_RES.put("region_kestrel_coast", R.string.region_kestrel_coast);
        KEY_TO_RES.put("region_north_reaches", R.string.region_north_reaches);
        KEY_TO_RES.put("region_port_meridian", R.string.region_port_meridian);
        KEY_TO_RES.put("region_dust_basin", R.string.region_dust_basin);
        KEY_TO_RES.put("perk_logistician", R.string.perk_logistician);
        KEY_TO_RES.put("perk_logistician_desc", R.string.perk_logistician_desc);
        KEY_TO_RES.put("perk_commander", R.string.perk_commander);
        KEY_TO_RES.put("perk_commander_desc", R.string.perk_commander_desc);
        KEY_TO_RES.put("perk_reformer", R.string.perk_reformer);
        KEY_TO_RES.put("perk_reformer_desc", R.string.perk_reformer_desc);
        KEY_TO_RES.put("perk_orator", R.string.perk_orator);
        KEY_TO_RES.put("perk_orator_desc", R.string.perk_orator_desc);
        KEY_TO_RES.put("speaker_def", R.string.speaker_def);
        KEY_TO_RES.put("speaker_fin", R.string.speaker_fin);
        KEY_TO_RES.put("speaker_cmd", R.string.speaker_cmd);
        KEY_TO_RES.put("speaker_press", R.string.speaker_press);
        KEY_TO_RES.put("quote_def_offensive", R.string.quote_def_offensive);
        KEY_TO_RES.put("quote_fin_empty", R.string.quote_fin_empty);
        KEY_TO_RES.put("quote_fin_aid", R.string.quote_fin_aid);
        KEY_TO_RES.put("quote_cmd_deploy", R.string.quote_cmd_deploy);
        KEY_TO_RES.put("quote_press_won", R.string.quote_press_won);
        KEY_TO_RES.put("quote_press_lost", R.string.quote_press_lost);
        KEY_TO_RES.put("archetype_general", R.string.archetype_general);
        KEY_TO_RES.put("archetype_general_desc", R.string.archetype_general_desc);
        KEY_TO_RES.put("archetype_technocrat", R.string.archetype_technocrat);
        KEY_TO_RES.put("archetype_technocrat_desc", R.string.archetype_technocrat_desc);
        KEY_TO_RES.put("archetype_populist", R.string.archetype_populist);
        KEY_TO_RES.put("archetype_populist_desc", R.string.archetype_populist_desc);
        KEY_TO_RES.put("difficulty_cadet", R.string.difficulty_cadet);
        KEY_TO_RES.put("difficulty_cadet_desc", R.string.difficulty_cadet_desc);
        KEY_TO_RES.put("difficulty_advisor", R.string.difficulty_advisor);
        KEY_TO_RES.put("difficulty_advisor_desc", R.string.difficulty_advisor_desc);
        KEY_TO_RES.put("difficulty_marshal", R.string.difficulty_marshal);
        KEY_TO_RES.put("difficulty_marshal_desc", R.string.difficulty_marshal_desc);
    }

    private RegionNames() {
        // Static utility class.
    }

    public static String resolve(Context context, String nameKey) {
        Integer resId = KEY_TO_RES.get(nameKey);
        return resId != null ? context.getString(resId) : nameKey;
    }
}
