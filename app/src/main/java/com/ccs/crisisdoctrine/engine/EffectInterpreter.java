package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.Effect;
import com.ccs.crisisdoctrine.model.InsurgentCell;
import com.ccs.crisisdoctrine.model.Region;

import java.util.logging.Logger;

/**
 * Applies {@link Effect}s to the world.
 *
 * <p>Written once, replacing eight hardcoded branches inside {@code applyDilemmaChoice}. Everything
 * that can change the world now goes through one place, which is also what will let generated
 * content and diplomatic agreements reuse it without another switch.</p>
 *
 * <p>Sim-thread only, like everything else that mutates the world.</p>
 */
final class EffectInterpreter {

    private static final Logger LOG = Logger.getLogger(EffectInterpreter.class.getName());

    /** Callbacks for the two quantities the interpreter cannot reach on its own. */
    interface World {
        Region subjectRegion();

        Region hottestRegion();

        Advisor advisor();

        void changeTreasury(double delta);

        /** Routed through the engine so trust modifiers still apply to gains. */
        void changeTrust(double delta);

        /** Likewise for authority: AUTHORITY_GAIN_MULT is applied by the engine, not here. */
        void changeAuthority(double delta);
    }

    private EffectInterpreter() {
        // Static utility class.
    }

    static void apply(Iterable<Effect> effects, World world) {
        for (Effect effect : effects) {
            applyOne(effect, world);
        }
    }

    private static void applyOne(Effect effect, World world) {
        switch (effect.getTarget()) {
            case ADVISOR:
                applyToAdvisor(effect, world);
                return;
            case NATION:
                if (effect.getMetric() == Effect.Metric.TREASURY) {
                    world.changeTreasury(effect.getValue());
                } else {
                    unsupported(effect);
                }
                return;
            case HOTTEST_REGION:
                applyToRegion(effect, world.hottestRegion());
                return;
            case SUBJECT_REGION:
            default:
                applyToRegion(effect, world.subjectRegion());
        }
    }

    private static void applyToAdvisor(Effect effect, World world) {
        Advisor advisor = world.advisor();
        double value = effect.getValue();
        switch (effect.getMetric()) {
            case AUTHORITY:
                // Not advisor.changeAuthority: that bypasses AUTHORITY_GAIN_MULT, so the Politics
                // and Foreign doctrines would stop applying to anything a dilemma awards.
                world.changeAuthority(value);
                break;
            case TRUST:
                // Not advisor.changeTrust: gains are scaled by the modifier bag, and bypassing that
                // would make the Orator perk and the Politics doctrines quietly stop working here.
                world.changeTrust(value);
                break;
            case RESOLVE:
                advisor.changeResolve(value);
                break;
            default:
                unsupported(effect);
        }
    }

    private static void applyToRegion(Effect effect, Region region) {
        if (region == null) {
            return; // The subject vanished; nothing to do.
        }
        boolean scale = effect.getMode() == Effect.Mode.SCALE;
        double value = effect.getValue();
        InsurgentCell cell = region.getInsurgentCell();

        switch (effect.getMetric()) {
            case STABILITY:
                region.setStability(combine(region.getStability(), value, scale));
                break;
            case INSURGENT_PRESENCE:
                region.setInsurgentPresence(
                        combine(region.getInsurgentPresence(), value, scale));
                break;
            case POPULATION_SUPPORT:
                region.setPopulationSupport(
                        combine(region.getPopulationSupport(), value, scale));
                break;
            case CORRUPTION:
                region.setCorruption(combine(region.getCorruption(), value, scale));
                break;
            case INFRASTRUCTURE:
                region.setInfrastructure(combine(region.getInfrastructure(), value, scale));
                break;
            case INSURGENT_FIGHTERS:
                cell.setFighters((int) Math.round(combine(cell.getFighters(), value, scale)));
                break;
            case INSURGENT_FUNDING:
                cell.setFunding(combine(cell.getFunding(), value, scale));
                break;
            default:
                unsupported(effect);
        }
    }

    private static double combine(double current, double value, boolean scale) {
        return scale ? current * value : current + value;
    }

    /**
     * A catalogue typo costs one effect, not a campaign.
     *
     * <p>Throwing here would kill the simulation thread mid-dilemma and leave the world half
     * updated, which is far worse than one effect quietly not applying — and the log line is enough
     * to find it.</p>
     */
    private static void unsupported(Effect effect) {
        LOG.warning("Effect " + effect.getMetric() + " is not supported on target "
                + effect.getTarget() + "; skipped");
    }
}
