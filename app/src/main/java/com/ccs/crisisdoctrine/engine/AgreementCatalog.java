package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Agreement;
import com.ccs.crisisdoctrine.model.ForeignPower;
import com.ccs.crisisdoctrine.model.ModifierKey;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.ccs.crisisdoctrine.model.Agreement.clauses;

/**
 * Every deal a foreign power will offer.
 *
 * <p>Two per power, so each relationship has a cheap early option and a serious one, and every
 * agreement gives something up. A deal that is purely good is not a decision, and the whole reason
 * diplomacy is worth having is that accepting help costs something the player can feel.</p>
 */
public final class AgreementCatalog {

    private static final Map<String, Agreement> BY_ID = new LinkedHashMap<>();
    private static final List<Agreement> ORDERED = new ArrayList<>();

    static {
        // --- HEGEMON: money and weapons, at the price of looking like a client state. ---
        add(new Agreement("heg_military_aid", ForeignPower.HEGEMON, 40, 60, 10,
                clauses(ModifierKey.SUPPRESSION_MULT, 0.20,
                        ModifierKey.UPKEEP_MULT, -0.20,
                        ModifierKey.TRUST_GAIN_MULT, -0.15)));
        add(new Agreement("heg_security_pact", ForeignPower.HEGEMON, 90, 90, 45,
                clauses(ModifierKey.SUPPRESSION_MULT, 0.35,
                        ModifierKey.INSURGENT_FUNDING_MULT, -0.25,
                        ModifierKey.POLITICAL_CAPITAL_MULT, -0.30,
                        ModifierKey.TRUST_GAIN_MULT, -0.20)));
        add(new Agreement("heg_military_alliance", ForeignPower.HEGEMON, 150, 120, 80,
                clauses(ModifierKey.SUPPRESSION_MULT, 0.50,
                        ModifierKey.UPKEEP_MULT, -0.40,
                        ModifierKey.POLITICAL_CAPITAL_MULT, -0.50,
                        ModifierKey.TRUST_GAIN_MULT, -0.40)));

        // --- RIVAL: cheap money from the people who would rather you stayed weak. ---
        add(new Agreement("riv_non_aggression", ForeignPower.RIVAL, 35, 60, -20,
                clauses(ModifierKey.INSURGENT_FUNDING_MULT, -0.35,
                        ModifierKey.AUTHORITY_GAIN_MULT, -0.15)));
        add(new Agreement("riv_energy_deal", ForeignPower.RIVAL, 60, 90, 0,
                clauses(ModifierKey.INCOME_FLAT, 45.0,
                        ModifierKey.EXPENSES_MULT, -0.10,
                        ModifierKey.INSURGENT_RECRUITMENT_MULT, 0.12,
                        ModifierKey.TRUST_GAIN_MULT, -0.10)));
        add(new Agreement("riv_trade_sanctions", ForeignPower.RIVAL, 100, 120, -50,
                clauses(ModifierKey.INCOME_MULT, -0.25,
                        ModifierKey.INSURGENT_FUNDING_MULT, -0.50,
                        ModifierKey.EXPENSES_MULT, 0.15)));

        // --- TRADER: pure economics, and the corruption that travels with it. ---
        add(new Agreement("tra_transit_rights", ForeignPower.TRADER, 30, 60, 0,
                clauses(ModifierKey.INCOME_MULT, 0.18,
                        ModifierKey.SUPPLY_RANGE_FLAT, 1.0,
                        ModifierKey.INSURGENT_FUNDING_MULT, 0.10)));
        add(new Agreement("tra_concessions", ForeignPower.TRADER, 70, 90, 25,
                clauses(ModifierKey.INCOME_MULT, 0.35,
                        ModifierKey.ORDER_COST_MULT, -0.15,
                        ModifierKey.INSURGENT_RECRUITMENT_MULT, 0.15)));
        add(new Agreement("tra_mercenary_contract", ForeignPower.TRADER, 100, 120, -10,
                clauses(ModifierKey.SUPPRESSION_MULT, 0.40,
                        ModifierKey.UPKEEP_MULT, 0.30,
                        ModifierKey.AUTHORITY_GAIN_MULT, -0.20)));

        // --- BLOC: legitimacy and oversight, bought with freedom of action. ---
        add(new Agreement("blo_observers", ForeignPower.BLOC, 30, 60, 0,
                clauses(ModifierKey.TRUST_GAIN_MULT, 0.30,
                        ModifierKey.INSURGENT_RECRUITMENT_MULT, -0.12,
                        ModifierKey.SWEEP_EFFECT_MULT, -0.30)));
        add(new Agreement("blo_accession_track", ForeignPower.BLOC, 100, 120, 50,
                clauses(ModifierKey.POLITICAL_CAPITAL_MULT, 0.40,
                        ModifierKey.INCOME_MULT, 0.20,
                        ModifierKey.TRUST_GAIN_MULT, 0.25,
                        ModifierKey.SUPPRESSION_MULT, -0.25,
                        ModifierKey.SWEEP_EFFECT_MULT, -0.40)));
        add(new Agreement("blo_debt_restructuring", ForeignPower.BLOC, 150, 180, -20,
                clauses(ModifierKey.EXPENSES_MULT, -0.25,
                        ModifierKey.POLITICAL_CAPITAL_MULT, -0.30,
                        ModifierKey.AUTHORITY_GAIN_MULT, -0.15)));

        validate();
    }

    private AgreementCatalog() {
        // Static catalogue.
    }

    private static void add(Agreement agreement) {
        BY_ID.put(agreement.getId(), agreement);
        ORDERED.add(agreement);
    }

    /**
     * Refuses to load a catalogue where an agreement is free of consequence.
     *
     * <p>An all-upside deal reads as a bug even when it is intentional, and it removes the only
     * thing that makes the diplomacy screen a decision rather than a shopping list.</p>
     */
    private static void validate() {
        for (Agreement agreement : ORDERED) {
            if (agreement.getClauses().isEmpty()) {
                throw new IllegalStateException(agreement.getId() + " has no clauses");
            }
            boolean anyCost = false;
            for (Agreement.Clause clause : agreement.getClauses()) {
                if (isDownside(clause)) {
                    anyCost = true;
                    break;
                }
            }
            if (!anyCost) {
                throw new IllegalStateException(
                        agreement.getId() + " is all upside; every deal must give something up");
            }
            if (agreement.getTermDays() <= 0) {
                throw new IllegalStateException(agreement.getId() + " never expires");
            }
        }
    }

    /**
     * Whether a clause hurts the republic.
     *
     * <p>The sign alone is not enough: a negative UPKEEP_MULT is a benefit, and a positive
     * INSURGENT_FUNDING_MULT is a cost. The direction depends on what the key measures.</p>
     */
    private static boolean isDownside(Agreement.Clause clause) {
        switch (clause.getKey()) {
            case INSURGENT_RECRUITMENT_MULT:
            case INSURGENT_FUNDING_MULT:
            case EXPENSES_MULT:
            case UPKEEP_MULT:
            case ORDER_COST_MULT:
                return clause.getValue() > 0;
            default:
                return clause.getValue() < 0;
        }
    }

    public static List<Agreement> all() {
        return Collections.unmodifiableList(ORDERED);
    }

    public static List<Agreement> offeredBy(ForeignPower power) {
        List<Agreement> offers = new ArrayList<>();
        for (Agreement agreement : ORDERED) {
            if (agreement.getPower() == power) {
                offers.add(agreement);
            }
        }
        return offers;
    }

    public static Agreement byId(String id) {
        return BY_ID.get(id);
    }
}
