package com.ccs.crisisdoctrine.model;

/**
 * Every quantity in the simulation that something can change.
 *
 * <p>Effects used to be wired directly into the code that used them: four {@code hasPerk(...)}
 * checks scattered through {@code GameEngine}, one per perk. That works for exactly four perks and
 * for nothing beyond them — a doctrine tree, a faction trait and a diplomatic agreement all want to
 * say "income is 15% higher", and with hardcoded checks each would need its own branch at the same
 * call site. Naming the quantities instead means the engine asks "what is my income multiplier"
 * once, and any source can contribute.</p>
 *
 * <p>A key is either a MULT (multiplicative, defaults to 1.0 and composes by multiplication) or a
 * FLAT (additive, defaults to 0.0). The suffix is part of the name so a call site cannot silently
 * treat one as the other.</p>
 *
 * <p>Constant <em>names</em> are persisted in save files, so they may be added but not renamed.</p>
 */
public enum ModifierKey {

    // --- National economy ---
    /** Scales total daily income before expenses. */
    INCOME_MULT(Kind.MULT),
    /** Scales total daily expenses. */
    EXPENSES_MULT(Kind.MULT),
    /** Added to income every day, before the multiplier. */
    INCOME_FLAT(Kind.FLAT),

    // --- Orders ---
    /** Scales the treasury cost of every order. */
    ORDER_COST_MULT(Kind.MULT),
    /** Scales the region effects of development orders (infrastructure, anti-corruption). */
    DEVELOPMENT_EFFECT_MULT(Kind.MULT),
    /** Scales the region effects of outreach orders (hearts and minds). */
    OUTREACH_EFFECT_MULT(Kind.MULT),
    /** Scales the insurgency reduction of a counter-insurgency sweep. */
    SWEEP_EFFECT_MULT(Kind.MULT),

    // --- Military ---
    /** Scales the suppression a garrison projects. */
    SUPPRESSION_MULT(Kind.MULT),
    /** Scales garrison upkeep. */
    UPKEEP_MULT(Kind.MULT),

    // --- The advisor ---
    /** Scales positive trust gains only; losses are never softened by this. */
    TRUST_GAIN_MULT(Kind.MULT),
    /** Scales positive authority gains only. */
    AUTHORITY_GAIN_MULT(Kind.MULT),
    /** Added to the advisor's daily action points. */
    ACTION_POINTS_FLAT(Kind.FLAT),
    /** Scales experience gained from every source. */
    EXPERIENCE_MULT(Kind.MULT),

    // --- Insurgency ---
    /** Scales insurgent recruitment across every region. */
    INSURGENT_RECRUITMENT_MULT(Kind.MULT),
    /** Scales the funding insurgent cells accumulate. */
    INSURGENT_FUNDING_MULT(Kind.MULT),

    // --- Intelligence ---
    /** Scales how fast the state learns who it is fighting. */
    INTEL_RATE_MULT(Kind.MULT),
    /** Added to intel progress every day, regardless of presence on the ground. */
    INTEL_RATE_FLAT(Kind.FLAT),
    /** Scales the effect of a counter-insurgency sweep against a known faction. */
    TARGETED_SWEEP_MULT(Kind.MULT),

    // --- Logistics ---
    /** Added to how many hops a supply hub reaches. */
    SUPPLY_RANGE_FLAT(Kind.FLAT),

    // --- Political capital: the currency doctrines and diplomacy spend ---
    /** Added to political capital every day. */
    POLITICAL_CAPITAL_FLAT(Kind.FLAT),
    /** Scales daily political capital income. */
    POLITICAL_CAPITAL_MULT(Kind.MULT);

    /** How a key composes when several sources contribute to it. */
    public enum Kind {
        /** Neutral value 1.0; contributions multiply. */
        MULT,
        /** Neutral value 0.0; contributions add. */
        FLAT
    }

    private final Kind kind;

    ModifierKey(Kind kind) {
        this.kind = kind;
    }

    public Kind getKind() {
        return kind;
    }

    /** The value this key has when nothing contributes to it. */
    public double neutral() {
        return kind == Kind.MULT ? 1.0 : 0.0;
    }
}
