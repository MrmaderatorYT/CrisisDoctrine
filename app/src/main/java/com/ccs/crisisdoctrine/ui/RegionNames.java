package com.ccs.crisisdoctrine.ui;

import android.content.Context;
import android.content.res.Resources;

import com.ccs.crisisdoctrine.R;

import java.util.HashMap;
import java.util.Map;

/**
 * Resolves language-neutral name keys from the model into localized strings.
 *
 * <p>Anything that is not a known key — a number, a generated proper noun — passes through, which is
 * what lets the journal run every {@link com.ccs.crisisdoctrine.model.LogEntry} argument through
 * here blindly.</p>
 *
 * <h2>Why this is a name lookup and not a hand-written map</h2>
 *
 * <p>It used to be a static map of 36 entries, described in its own comment as "compile-time
 * checked". It was not: nothing verified that the map covered every key the model could produce. So
 * when the doctrine tree added 4 branch names, 32 node names and descriptions, and 8 terrain names,
 * every one of them rendered as its raw key — the doctrine screen showed
 * {@code doctrine_branch_security} and, worse, showed its refusal reasons as keys too, so a player
 * could not even see what a doctrine required. Silent, and invisible until someone looked at the
 * screen.</p>
 *
 * <p>Resolving by name removes the class of bug: a key that has a string gets it, always, without
 * anyone remembering to register it. Each distinct key costs one {@link Resources#getIdentifier}
 * call per process and is then cached, including misses — so generated names, which are looked up
 * constantly and never found, do not pay for it twice.</p>
 */
public final class RegionNames {

    /** Resolved ids by key. {@code 0} caches a miss so unknown keys are not looked up repeatedly. */
    private static final Map<String, Integer> CACHE = new HashMap<>();

    /**
     * Finished text by key, so the work after the id lookup is not repeated either.
     *
     * <p>Caching only the id left the expensive half running every time. A generated name is not a
     * resource, so it fell through to {@link Transliterator} on every call — and the callers are
     * the map, which resolves a label per node per draw, and the journal, which resolves every
     * argument of every row it binds while scrolling. The same dozen names were being rebuilt
     * character by character, hundreds of times a second.</p>
     *
     * <p>Cleared by {@link #clearCaches()} alongside the id cache and the transliteration flag,
     * which the Activity already calls in {@code onCreate} — so a language switch cannot leave
     * text from the previous locale behind.</p>
     */
    private static final Map<String, String> TEXT = new HashMap<>();

    /**
     * Above this many entries the text cache is dropped rather than grown.
     *
     * <p>Only a backstop. Numbers are excluded below because they are the one genuinely unbounded
     * family of arguments, and every other key comes from a fixed vocabulary — regions, factions,
     * doctrines, terrain — so the live set is dozens, not hundreds. If a future caller invents keys
     * anyway, this keeps a cache from becoming a leak.</p>
     */
    // A campaign uses only dozens of stable keys. Keeping 512 strings is needless pressure on
    // 32-bit heaps, while 128 still avoids repeat work during map and journal rendering.
    private static final int TEXT_CACHE_LIMIT = 128;

    /** Whether the current locale wants generated Latin names transliterated. */
    private static Boolean transliterate;

    private RegionNames() {
        // Static utility class.
    }

    public static String resolve(Context context, String nameKey) {
        if (nameKey == null || nameKey.isEmpty()) {
            return nameKey;
        }
        String memo = TEXT.get(nameKey);
        if (memo != null) {
            return memo;
        }
        String resolved = resolveUncached(context, nameKey);
        // Numbers are the unbounded family — a stability percentage or a fighter count is a new
        // key every day — and they resolve to themselves, so caching them would cost memory to
        // save nothing.
        if (resolved != null && !isNumber(nameKey)) {
            if (TEXT.size() >= TEXT_CACHE_LIMIT) {
                TEXT.clear();
            }
            TEXT.put(nameKey, resolved);
        }
        return resolved;
    }

    /** Resolves a resource by model key and formats it with localized model-key arguments. */
    public static String resolve(Context context, String nameKey, Object... args) {
        if (args == null || args.length == 0) {
            return resolve(context, nameKey);
        }
        Integer resourceId = CACHE.get(nameKey);
        if (resourceId == null) {
            resourceId = lookUp(context, nameKey);
            CACHE.put(nameKey, resourceId);
        }
        if (resourceId == 0) {
            return resolve(context, nameKey);
        }
        Object[] localized = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            localized[i] = arg instanceof CharSequence
                    ? resolve(context, arg.toString())
                    : arg;
        }
        try {
            return context.getString(resourceId, localized);
        } catch (RuntimeException e) {
            // A malformed localized template should remain readable and must not crash a takeover.
            return resolve(context, nameKey);
        }
    }

    private static boolean isNumber(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if ((c < '0' || c > '9') && c != '-' && c != '.') {
                return false;
            }
        }
        return true;
    }

    private static String resolveUncached(Context context, String nameKey) {
        if (nameKey.contains(":")) {
            int colonIndex = nameKey.indexOf(':');
            String prefixKey = nameKey.substring(0, colonIndex);
            String rootKey = nameKey.substring(colonIndex + 1);
            return resolve(context, prefixKey) + " " + resolve(context, rootKey);
        }
        Integer cached = CACHE.get(nameKey);
        if (cached == null) {
            cached = lookUp(context, nameKey);
            CACHE.put(nameKey, cached);
        }
        if (cached != 0) {
            try {
                return context.getString(cached);
            } catch (RuntimeException e) {
                // Last line of defence: a resource that resolved once but cannot be read is not
                // worth taking the journal down for.
                CACHE.put(nameKey, 0);
            }
        }
        // Not a resource: a number, or a name the generator invented.
        return maybeTransliterate(context, nameKey);
    }

    private static Integer lookUp(Context context, String nameKey) {
        if (!looksLikeKey(nameKey)) {
            return 0;
        }
        int id;
        try {
            id = context.getResources().getIdentifier(
                    nameKey, "string", context.getPackageName());
        } catch (RuntimeException e) {
            return 0;
        }
        // getIdentifier does not only return 0 or a real id. Given a numeric-looking name it can
        // hand back that number AS a resource id, and getString then throws NotFoundException on an
        // address that was never a resource. A genuine id always has a non-zero package byte, so
        // this rejects the fabricated ones.
        return (id >>> 24) == 0 ? 0 : id;
    }

    /**
     * Whether a string could be a resource name at all.
     *
     * <p>The first character must be a letter, and that is not cosmetic. Journal arguments are
     * frequently numbers — a stability percentage, a fighter count — and a purely numeric name
     * makes {@code getIdentifier} return the number itself as a resource id. The situation report,
     * which passes five numbers per region, crashed the journal on exactly that, and kept crashing
     * after a restart because those entries were already in the saved journal.</p>
     */
    private static boolean looksLikeKey(String value) {
        char first = value.charAt(0);
        if (first < 'a' || first > 'z') {
            return false;
        }
        for (int i = 1; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_';
            if (!allowed) {
                return false;
            }
        }
        return true;
    }

    /**
     * Transliterates a generated name into the reader's script.
     *
     * <p>Generated region names are invented syllables, which is what lets them be shared by both
     * locales — a proper noun does not translate. But "Verhav" in Cyrillic-script Ukrainian text
     * reads as a foreign intrusion, so it becomes "Вергав". The generator stays language-neutral and
     * the script decision lives here, where the locale is known.</p>
     *
     * <p>Whether to transliterate is a resource flag, so the locale system decides rather than a
     * hardcoded list of languages.</p>
     */
    private static String maybeTransliterate(Context context, String value) {
        if (transliterate == null) {
            transliterate = context.getResources().getBoolean(R.bool.transliterate_names);
        }
        if (!transliterate || !isLatinWord(value)) {
            return value;
        }
        return Transliterator.toCyrillic(value);
    }

    private static boolean isLatinWord(String value) {
        boolean anyLetter = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                anyLetter = true;
            } else if (c != ' ' && c != '-' && c != '\'' && !(c >= '0' && c <= '9')) {
                return false;
            }
        }
        return anyLetter;
    }

    /** Test seam: the cache is keyed by resource name, which changes with configuration. */
    public static void clearCaches() {
        CACHE.clear();
        TEXT.clear();
        transliterate = null;
    }
}
