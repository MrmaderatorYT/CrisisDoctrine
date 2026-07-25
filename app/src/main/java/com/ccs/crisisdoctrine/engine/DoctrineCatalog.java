package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.DoctrineBranch;
import com.ccs.crisisdoctrine.model.DoctrineNode;
import com.ccs.crisisdoctrine.model.ModifierKey;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.ccs.crisisdoctrine.model.DoctrineNode.effects;
import static com.ccs.crisisdoctrine.model.DoctrineNode.ids;

/**
 * The authored doctrine tree.
 *
 * <p>Five branches, each shaped tier 1 → a mutually exclusive pair at tier 2 → tier 3. That shape
 * is deliberate: the exclusive pair is where a branch stops being a ladder and becomes a choice,
 * and it guarantees no campaign can own the whole tree.</p>
 *
 * <p>Everything here is data. Adding a node is one row plus two strings per language — no engine
 * change — which is the property the old four-perk enum did not have.</p>
 */
public final class DoctrineCatalog {

    private static final Map<String, DoctrineNode> NODES = new LinkedHashMap<>();
    private static final List<DoctrineNode> ORDERED = new ArrayList<>();

    static {
        // ---------------- SECURITY ----------------
        add("sec_garrison", DoctrineBranch.SECURITY, 1, 30,
                ids(), ids(),
                effects(ModifierKey.SUPPRESSION_MULT, 0.15));

        // The branch's fork: overwhelming force, or force that keeps the population on side.
        add("sec_martial_law", DoctrineBranch.SECURITY, 2, 60,
                ids("sec_garrison"), ids("sec_civil_compact"),
                effects(ModifierKey.SUPPRESSION_MULT, 0.25,
                        ModifierKey.SWEEP_EFFECT_MULT, 0.30,
                        ModifierKey.TRUST_GAIN_MULT, -0.20));
        add("sec_civil_compact", DoctrineBranch.SECURITY, 2, 60,
                ids("sec_garrison"), ids("sec_martial_law"),
                effects(ModifierKey.SUPPRESSION_MULT, 0.10,
                        ModifierKey.INSURGENT_RECRUITMENT_MULT, -0.20,
                        ModifierKey.TRUST_GAIN_MULT, 0.15));

        add("sec_professional_corps", DoctrineBranch.SECURITY, 3, 100,
                ids("sec_garrison"), ids(),
                effects(ModifierKey.SUPPRESSION_MULT, 0.20,
                        ModifierKey.UPKEEP_MULT, -0.25));

        add("sec_paramilitary", DoctrineBranch.SECURITY, 4, 150,
                ids("sec_professional_corps"), ids(),
                effects(ModifierKey.SWEEP_EFFECT_MULT, 0.40,
                        ModifierKey.INSURGENT_RECRUITMENT_MULT, -0.15));

        // ---------------- DEVELOPMENT ----------------
        add("dev_logistics", DoctrineBranch.DEVELOPMENT, 1, 30,
                ids(), ids(),
                effects(ModifierKey.INCOME_MULT, 0.15));

        // Extract now, or build capacity that pays later.
        add("dev_extraction", DoctrineBranch.DEVELOPMENT, 2, 60,
                ids("dev_logistics"), ids("dev_public_works"),
                effects(ModifierKey.INCOME_MULT, 0.25,
                        ModifierKey.INSURGENT_RECRUITMENT_MULT, 0.10));
        add("dev_public_works", DoctrineBranch.DEVELOPMENT, 2, 60,
                ids("dev_logistics"), ids("dev_extraction"),
                effects(ModifierKey.DEVELOPMENT_EFFECT_MULT, 0.50,
                        ModifierKey.INSURGENT_RECRUITMENT_MULT, -0.10));

        add("dev_audit_office", DoctrineBranch.DEVELOPMENT, 3, 100,
                ids("dev_logistics"), ids(),
                effects(ModifierKey.ORDER_COST_MULT, -0.20,
                        ModifierKey.EXPENSES_MULT, -0.10));

        add("dev_industrial_subsidies", DoctrineBranch.DEVELOPMENT, 4, 150,
                ids("dev_audit_office"), ids(),
                effects(ModifierKey.INCOME_MULT, 0.35,
                        ModifierKey.DEVELOPMENT_EFFECT_MULT, 0.25));

        // ---------------- POLITICS ----------------
        add("pol_cabinet", DoctrineBranch.POLITICS, 1, 30,
                ids(), ids(),
                effects(ModifierKey.POLITICAL_CAPITAL_FLAT, 1.0));

        // Rule by decree, or rule by coalition.
        add("pol_emergency_powers", DoctrineBranch.POLITICS, 2, 60,
                ids("pol_cabinet"), ids("pol_broad_coalition"),
                effects(ModifierKey.ACTION_POINTS_FLAT, 1.0,
                        ModifierKey.TRUST_GAIN_MULT, -0.25));
        add("pol_broad_coalition", DoctrineBranch.POLITICS, 2, 60,
                ids("pol_cabinet"), ids("pol_emergency_powers"),
                effects(ModifierKey.TRUST_GAIN_MULT, 0.35,
                        ModifierKey.AUTHORITY_GAIN_MULT, 0.20,
                        ModifierKey.POLITICAL_CAPITAL_MULT, 0.20));

        add("pol_civil_service", DoctrineBranch.POLITICS, 3, 100,
                ids("pol_cabinet"), ids(),
                effects(ModifierKey.EXPERIENCE_MULT, 0.25,
                        ModifierKey.POLITICAL_CAPITAL_FLAT, 1.0));

        add("pol_state_ideology", DoctrineBranch.POLITICS, 4, 150,
                ids("pol_civil_service"), ids(),
                effects(ModifierKey.AUTHORITY_GAIN_MULT, 0.30,
                        ModifierKey.TRUST_GAIN_MULT, 0.20,
                        ModifierKey.ACTION_POINTS_FLAT, 1.0));

        // ---------------- FOREIGN ----------------
        add("for_attache", DoctrineBranch.FOREIGN, 1, 30,
                ids(), ids(),
                effects(ModifierKey.INCOME_FLAT, 12.0));

        // Take the money and the strings, or refuse both.
        add("for_patronage", DoctrineBranch.FOREIGN, 2, 60,
                ids("for_attache"), ids("for_non_alignment"),
                effects(ModifierKey.INCOME_FLAT, 30.0,
                        ModifierKey.INSURGENT_FUNDING_MULT, 0.15));
        add("for_non_alignment", DoctrineBranch.FOREIGN, 2, 60,
                ids("for_attache"), ids("for_patronage"),
                effects(ModifierKey.INSURGENT_FUNDING_MULT, -0.30,
                        ModifierKey.AUTHORITY_GAIN_MULT, 0.15));

        add("for_border_control", DoctrineBranch.FOREIGN, 3, 100,
                ids("for_attache"), ids(),
                effects(ModifierKey.INSURGENT_RECRUITMENT_MULT, -0.15,
                        ModifierKey.INSURGENT_FUNDING_MULT, -0.15));

        add("for_joint_exercises", DoctrineBranch.FOREIGN, 4, 150,
                ids("for_border_control"), ids(),
                effects(ModifierKey.SUPPRESSION_MULT, 0.25,
                        ModifierKey.ORDER_COST_MULT, -0.10));

        // ---------------- INTELLIGENCE ----------------
        // Declared as a branch since the tree was written, but empty until P10 gave the game an
        // intel model to attach effects to. Inventing modifiers before that would have shipped
        // doctrines that did nothing.
        add("int_station", DoctrineBranch.INTELLIGENCE, 1, 30,
                ids(), ids(),
                effects(ModifierKey.INTEL_RATE_FLAT, 1.2));

        // Buy the information, or grow it.
        add("int_paid_sources", DoctrineBranch.INTELLIGENCE, 2, 60,
                ids("int_station"), ids("int_community_watch"),
                effects(ModifierKey.INTEL_RATE_MULT, 0.60,
                        ModifierKey.EXPENSES_MULT, 0.10,
                        ModifierKey.TRUST_GAIN_MULT, -0.10));
        add("int_community_watch", DoctrineBranch.INTELLIGENCE, 2, 60,
                ids("int_station"), ids("int_paid_sources"),
                effects(ModifierKey.INTEL_RATE_MULT, 0.30,
                        ModifierKey.TRUST_GAIN_MULT, 0.15,
                        ModifierKey.INSURGENT_RECRUITMENT_MULT, -0.10));

        add("int_targeting_cell", DoctrineBranch.INTELLIGENCE, 3, 100,
                ids("int_station"), ids(),
                effects(ModifierKey.TARGETED_SWEEP_MULT, 0.50,
                        ModifierKey.INTEL_RATE_FLAT, 0.8));

        add("int_black_ops", DoctrineBranch.INTELLIGENCE, 4, 150,
                ids("int_targeting_cell"), ids(),
                effects(ModifierKey.INSURGENT_FUNDING_MULT, -0.25,
                        ModifierKey.INSURGENT_RECRUITMENT_MULT, -0.10));

        validate();
    }

    private DoctrineCatalog() {
        // Static catalogue.
    }

    private static void add(String id, DoctrineBranch branch, int tier, int cost,
                            List<String> prerequisites, List<String> excluded,
                            List<DoctrineNode.Effect> effects) {
        DoctrineNode node = new DoctrineNode(id, branch, tier, cost, prerequisites, excluded,
                effects);
        NODES.put(id, node);
        ORDERED.add(node);
    }

    /**
     * Catches the authoring mistakes that would otherwise surface as a node nobody can ever take.
     *
     * <p>Runs at class-load time and throws, because a malformed tree is a programming error: a
     * typo'd prerequisite id silently makes a node unreachable, and a one-sided exclusion makes the
     * lockout depend on which of the pair the player happens to buy first.</p>
     */
    private static void validate() {
        for (DoctrineNode node : ORDERED) {
            for (String prerequisite : node.getPrerequisiteIds()) {
                if (!NODES.containsKey(prerequisite)) {
                    throw new IllegalStateException(
                            node.getId() + " requires unknown node " + prerequisite);
                }
            }
            for (String excluded : node.getExcludedIds()) {
                DoctrineNode other = NODES.get(excluded);
                if (other == null) {
                    throw new IllegalStateException(
                            node.getId() + " excludes unknown node " + excluded);
                }
                if (!other.getExcludedIds().contains(node.getId())) {
                    throw new IllegalStateException("exclusion between " + node.getId() + " and "
                            + excluded + " is declared on one side only");
                }
            }
            if (node.getEffects().isEmpty()) {
                throw new IllegalStateException(node.getId() + " has no effects");
            }
        }
    }

    public static List<DoctrineNode> all() {
        return Collections.unmodifiableList(ORDERED);
    }

    public static DoctrineNode byId(String id) {
        return NODES.get(id);
    }
}
