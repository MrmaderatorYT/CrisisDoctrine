package com.ccs.crisisdoctrine.model;

/**
 * How a generated dispatch should read: its colour, its icon, its sound.
 *
 * <p>The journal used to need one {@link LogEntry.Kind} per sentence, because the Kind was
 * simultaneously the template key, the icon key and the styling bucket. That is workable for 55
 * hand-written lines and impossible for generated content — every new sentence would need a new
 * enum constant, a new resource, and an entry in four EnumSets.</p>
 *
 * <p>Splitting tone out of identity fixes that: the template id says <em>what</em> happened and
 * lives in a string array, while the tone says <em>how it lands</em> and is all the UI needs to
 * style it. Four tones cover everything the old four styling buckets did.</p>
 */
public enum Tone {
    /** Something went wrong. */
    GRIM,
    /** Something went right. */
    HOPEFUL,
    /** Reported without judgement. */
    NEUTRAL,
    /** Something is about to go wrong. */
    TENSE
}
