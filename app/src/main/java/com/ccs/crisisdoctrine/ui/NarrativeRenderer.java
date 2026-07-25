package com.ccs.crisisdoctrine.ui;

import android.content.Context;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.model.LogEntry;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Turns a generated dispatch back into a sentence, in the reader's language.
 *
 * <p>The engine emitted a template id, a variant seed and some slots; this picks the phrasing. The
 * variant is resolved as {@code seed mod arrayLength} against <em>this locale's</em> array, which is
 * what lets English and Ukrainian carry different numbers of phrasings for the same event without
 * coordinating. An index would have coupled them: the tenth English variant would be an
 * out-of-bounds crash in a language that only had eight.</p>
 *
 * <p>Families are registered in a static map rather than looked up by name through
 * {@code Resources.getIdentifier}. The map is checkable at build time, survives resource shrinking,
 * and makes a missing family a warning here rather than a zero id at the point of use.</p>
 */
public final class NarrativeRenderer {

    /** Template id → the string-array of interchangeable phrasings for it. */
    private static final Map<String, Integer> FAMILIES;

    static {
        Map<String, Integer> families = new HashMap<>();
        families.put("scandal", R.array.nar_scandal);
        families.put("aid", R.array.nar_aid);
        families.put("ambush", R.array.nar_ambush);
        families.put("funding", R.array.nar_funding);
        families.put("defection", R.array.nar_defection);
        families.put("faction_attack", R.array.nar_faction_attack);
        families.put("unattributed_attack", R.array.nar_unattributed_attack);
        families.put("faction_extort", R.array.nar_faction_extort);
        families.put("unattributed_extort", R.array.nar_unattributed_extort);
        families.put("faction_recruit", R.array.nar_faction_recruit);
        families.put("unattributed_recruit", R.array.nar_unattributed_recruit);
        families.put("faction_entrench", R.array.nar_faction_entrench);
        families.put("unattributed_entrench", R.array.nar_unattributed_entrench);
        families.put("intel_named", R.array.nar_intel_named);
        families.put("intel_deepened", R.array.nar_intel_deepened);
        families.put("faction_destroyed", R.array.nar_faction_destroyed);
        families.put("faction_ambush_convoy", R.array.nar_faction_ambush_convoy);
        families.put("unattributed_ambush_convoy", R.array.nar_unattributed_ambush_convoy);
        families.put("agreement_lapsed", R.array.nar_agreement_lapsed);
        families.put("sponsorship_suspected", R.array.nar_sponsorship_suspected);
        families.put("sponsorship_exposed", R.array.nar_sponsorship_exposed);
        families.put("sponsorship_ended", R.array.nar_sponsorship_ended);
        FAMILIES = Collections.unmodifiableMap(families);
    }

    private NarrativeRenderer() {
        // Static utility class.
    }

    public static boolean isNarrative(LogEntry.Kind kind) {
        switch (kind) {
            case NARRATIVE_GRIM:
            case NARRATIVE_HOPEFUL:
            case NARRATIVE_NEUTRAL:
            case NARRATIVE_TENSE:
                return true;
            default:
                return false;
        }
    }

    /**
     * Renders {@code [templateId, variantSeed, slot...]} into prose.
     *
     * <p>Every failure degrades to something readable rather than throwing: the journal is restored
     * from disk, so it can legitimately contain a family this build no longer ships.</p>
     */
    public static String resolve(Context context, LogEntry entry) {
        String[] args = entry.getArgs();
        if (args.length < 2) {
            return "";
        }
        String templateId = args[0];
        long variantSeed = parseSeed(args[1]);

        Integer arrayRes = FAMILIES.get(templateId);
        if (arrayRes == null) {
            arrayRes = R.array.nar_unknown;
        }
        String[] variants = context.getResources().getStringArray(arrayRes);
        if (variants.length == 0) {
            return "";
        }

        // Math.floorMod, not %: a negative seed would otherwise index backwards out of the array.
        String template = variants[(int) Math.floorMod(variantSeed, variants.length)];

        Object[] slots = new Object[args.length - 2];
        for (int i = 0; i < slots.length; i++) {
            slots[i] = RegionNames.resolve(context, args[i + 2]);
        }
        try {
            return String.format(template, slots);
        } catch (RuntimeException e) {
            // A phrasing whose slot count disagrees with the family. Show it unformatted rather
            // than losing the whole journal to one bad array entry.
            return template;
        }
    }

    private static long parseSeed(String raw) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
