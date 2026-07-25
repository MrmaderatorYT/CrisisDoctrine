package com.ccs.crisisdoctrine.engine;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Invents proper nouns for generated regions.
 *
 * <p>The localization problem here has a clean answer, and it is the reason this class produces
 * <em>invented</em> names rather than words. A generated name cannot be a string resource — there is
 * no resource to write at build time — so it must travel as literal text. Literal text normally
 * means "English only". But a proper noun does not translate: "Verhava" is Verhava in both
 * languages. So the generator composes syllables that read as place names in neither language
 * specifically, and both locales render them identically and correctly.</p>
 *
 * <p>{@code RegionNames.resolve} already returns unknown keys unchanged, so a generated name flows
 * through the journal, the region cards and the dilemma surface with no special case anywhere.</p>
 *
 * <p>Consequence worth stating: generated regions have no localized descriptor. A hand-authored
 * region is "Verhava Capital District" in English and "Столичний округ Вергава" in Ukrainian; a
 * generated one is just "Verhava". Adding a localized descriptor would need a second slot and a
 * resource per terrain type, which is a later job.</p>
 */
final class NameForge {

    private static final String[] PREFIXES = {
            "Ver", "Az", "Kes", "Nor", "Mer", "Dun", "Tar", "Sol", "Bel", "Kar",
            "Zan", "Oro", "Vel", "Hal", "Mir", "Sev", "Tor", "Lum", "Gar", "Ash"};

    private static final String[] ROOTS = {
            "hav", "ar", "trel", "reach", "id", "mor", "kan", "vad", "esk", "oun",
            "dar", "lith", "sen", "gorn", "vel", "rask", "mund", "tir", "ost", "en"};

    private static final String[] SUFFIXES = {
            "a", "ia", "en", "or", "is", "um", "and", "ov", "esh", "ar", "", ""};

    private NameForge() {
        // Static utility class.
    }

    /**
     * {@code count} distinct names.
     *
     * <p>Uniqueness is enforced, not assumed: two regions sharing a display name would make the
     * journal ambiguous ("fighting in Verhava" — which one?) even though their ids differ. On
     * repeated collisions a numeral is appended rather than looping forever, since the syllable
     * pools are finite and a large map can genuinely exhaust the combinations it happens to draw.</p>
     */
    static String[] regionNames(Rng rng, int count) {
        Set<String> used = new LinkedHashSet<>();
        String[] names = new String[count];
        for (int i = 0; i < count; i++) {
            String name = null;
            for (int attempt = 0; attempt < 40 && name == null; attempt++) {
                String candidate = compose(rng);
                if (used.add(candidate)) {
                    name = candidate;
                }
            }
            if (name == null) {
                name = compose(rng) + " " + (i + 1);
                used.add(name);
            }
            names[i] = name;
        }
        return names;
    }

    private static final String[] FACTION_HEADS = {
            "Free", "United", "Sons of", "Army of", "Council of", "Front of",
            "Brotherhood of", "Guard of", "Movement of"};

    private static final String[] PERSON_FIRST = {
            "Aran", "Sevik", "Dolan", "Marek", "Ilan", "Rusko", "Teodor", "Vasil",
            "Nadia", "Lira", "Sona", "Yeva", "Milen", "Radan", "Orest", "Zoran"};

    private static final String[] PERSON_LAST = {
            "Verkos", "Azarian", "Doln", "Meskar", "Torin", "Vasek", "Ranov", "Halim",
            "Sethric", "Kovan", "Miros", "Danev", "Osk", "Bela", "Turan", "Ivek"};

    /**
     * A faction's name: a form of words plus an invented place or root.
     *
     * <p>The form is English here and transliterated for Cyrillic locales along with everything
     * else generated. That is a real limitation — "Free Verhav" transliterates to "Фрі Верхав"
     * rather than translating to "Вільний Верхав" — and it is the honest cost of names being
     * literal text the engine invents. Translating the form would need the head words to be
     * resources and the name assembled in the UI, which is a later job.</p>
     */
    static String factionName(Rng rng, com.ccs.crisisdoctrine.model.Ideology ideology) {
        String head = FACTION_HEADS[rng.nextInt(FACTION_HEADS.length)];
        String root = PREFIXES[rng.nextInt(PREFIXES.length)]
                + ROOTS[rng.nextInt(ROOTS.length)];
        return head + " " + root;
    }

    /** A leader's name. Two parts, so a faction has someone to be led by. */
    static String personName(Rng rng) {
        return PERSON_FIRST[rng.nextInt(PERSON_FIRST.length)] + " "
                + PERSON_LAST[rng.nextInt(PERSON_LAST.length)];
    }

    private static String compose(Rng rng) {
        String prefix = PREFIXES[rng.nextInt(PREFIXES.length)];
        String root = ROOTS[rng.nextInt(ROOTS.length)];
        String suffix = SUFFIXES[rng.nextInt(SUFFIXES.length)];
        String name = prefix + root + suffix;

        // A generated name travels as a LogEntry argument, so it must not contain the characters
        // the journal file uses as delimiters. Syllables are letters only, so this is a guard
        // against a future edit to the pools rather than a live problem.
        return name.replace("|", "").replace(",", "").replace("\u001F", "");
    }
}
