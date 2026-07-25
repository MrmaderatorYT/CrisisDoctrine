package com.ccs.crisisdoctrine.model;

/**
 * A dispatch the engine has decided to emit, described without any words in it.
 *
 * <p>This is the core of how the story stays endless <em>and</em> stays translated. The engine never
 * composes prose: it names a template family, picks a variant by seed, and supplies the slots. The
 * UI holds one array of alternative sentences per family, per language, and renders from that. So
 * adding variety is adding array entries — in both languages independently — rather than writing a
 * generator that would inevitably be English-shaped and would leave Ukrainian broken.</p>
 *
 * <p>The variant is a <em>seed</em>, not an index, which is the detail that makes the two languages
 * independent: each renders {@code seed mod arrayLength} against its own array, so English can have
 * six phrasings of an ambush and Ukrainian nine without either side needing to know.</p>
 *
 * <p>A recipe travels through {@link LogEntry} args, so it survives the journal file with no new
 * format: {@code [templateId, variantSeed, slot...]}.</p>
 */
public final class NarrativeRecipe {

    private final String templateId;
    private final Tone tone;
    private final long variantSeed;
    private final String[] slots;

    public NarrativeRecipe(String templateId, Tone tone, long variantSeed, String... slots) {
        this.templateId = templateId;
        this.tone = tone;
        this.variantSeed = variantSeed;
        this.slots = slots == null ? new String[0] : slots.clone();
    }

    public String getTemplateId() {
        return templateId;
    }

    public Tone getTone() {
        return tone;
    }

    public long getVariantSeed() {
        return variantSeed;
    }

    public String[] getSlots() {
        return slots.clone();
    }

    /**
     * Packs the recipe into {@link LogEntry} arguments.
     *
     * <p>The tone is not packed: it is carried by the entry's Kind, which is what the styling and
     * sound layers already switch on.</p>
     */
    public String[] toArgs() {
        String[] args = new String[2 + slots.length];
        args[0] = templateId;
        args[1] = Long.toString(variantSeed);
        System.arraycopy(slots, 0, args, 2, slots.length);
        return args;
    }

    /** The Kind that carries this recipe's tone through the journal and its save file. */
    public LogEntry.Kind kind() {
        switch (tone) {
            case GRIM:
                return LogEntry.Kind.NARRATIVE_GRIM;
            case HOPEFUL:
                return LogEntry.Kind.NARRATIVE_HOPEFUL;
            case TENSE:
                return LogEntry.Kind.NARRATIVE_TENSE;
            case NEUTRAL:
            default:
                return LogEntry.Kind.NARRATIVE_NEUTRAL;
        }
    }

    public LogEntry toLogEntry(long day) {
        return new LogEntry(kind(), day, toArgs());
    }
}
