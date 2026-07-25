package com.ccs.crisisdoctrine.ui;

/**
 * Latin → Cyrillic transliteration for generated proper nouns.
 *
 * <p>Generated region names are invented syllables so that both locales can share them — a proper
 * noun does not translate. The cost was that Ukrainian text carried Latin-script names, which reads
 * as a foreign intrusion in the middle of a sentence. This converts them.</p>
 *
 * <p>Digraphs are matched before single letters, because "sh" is one sound and "с"+"х" is not.</p>
 *
 * <p>This is deliberately one-way and only for invented words. It is not a general transliterator
 * and must never be applied to authored text — a name that has a resource is resolved from that
 * resource long before this is reached.</p>
 */
final class Transliterator {

    /** Two-character sequences that are a single Cyrillic sound. Order matters; longest first. */
    private static final String[][] DIGRAPHS = {
            {"sch", "щ"},
            {"sh", "ш"},
            {"ch", "ч"},
            {"zh", "ж"},
            {"kh", "х"},
            {"ts", "ц"},
            {"yu", "ю"},
            {"ya", "я"},
            {"ye", "є"},
            {"yi", "ї"},
            {"th", "т"},
            {"ph", "ф"},
            {"ea", "е"},
            {"ou", "у"},
            {"oo", "у"},
            {"ee", "і"},
            {"ia", "ія"},
            {"ck", "к"},
    };

    private static final char[] LATIN = {
            'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'i', 'j', 'k', 'l', 'm',
            'n', 'o', 'p', 'q', 'r', 's', 't', 'u', 'v', 'w', 'x', 'y', 'z'};

    private static final String[] CYRILLIC = {
            "а", "б", "к", "д", "е", "ф", "г", "х", "і", "й", "к", "л", "м",
            "н", "о", "п", "к", "р", "с", "т", "у", "в", "в", "кс", "и", "з"};

    private Transliterator() {
        // Static utility class.
    }

    static String toCyrillic(String value) {
        String lower = value.toLowerCase();
        StringBuilder out = new StringBuilder(lower.length() + 2);

        int i = 0;
        while (i < lower.length()) {
            String matched = null;
            for (String[] pair : DIGRAPHS) {
                String from = pair[0];
                if (lower.startsWith(from, i)) {
                    matched = pair[1];
                    i += from.length();
                    break;
                }
            }
            if (matched != null) {
                out.append(matched);
                continue;
            }

            char c = lower.charAt(i);
            String single = single(c);
            out.append(single == null ? String.valueOf(c) : single);
            i++;
        }

        return capitalize(out.toString());
    }

    private static String single(char c) {
        for (int i = 0; i < LATIN.length; i++) {
            if (LATIN[i] == c) {
                return CYRILLIC[i];
            }
        }
        return null;
    }

    /** Proper nouns keep their capital, and any word after a space or hyphen gets one too. */
    private static String capitalize(String value) {
        StringBuilder out = new StringBuilder(value);
        boolean atWordStart = true;
        for (int i = 0; i < out.length(); i++) {
            char c = out.charAt(i);
            if (atWordStart && Character.isLetter(c)) {
                out.setCharAt(i, Character.toUpperCase(c));
                atWordStart = false;
            } else if (c == ' ' || c == '-' || c == '\'') {
                atWordStart = true;
            }
        }
        return out.toString();
    }
}
