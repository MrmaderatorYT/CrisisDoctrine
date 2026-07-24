package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.AdvisorArchetype;
import com.ccs.crisisdoctrine.model.Army;
import com.ccs.crisisdoctrine.model.Difficulty;
import com.ccs.crisisdoctrine.model.DilemmaType;
import com.ccs.crisisdoctrine.model.GameStatus;
import com.ccs.crisisdoctrine.model.InsurgentCell;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.model.PendingDilemma;
import com.ccs.crisisdoctrine.model.PendingPerkOffer;
import com.ccs.crisisdoctrine.model.Perk;
import com.ccs.crisisdoctrine.model.Region;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Serializes a campaign to a line-based {@code key=value} text format and back.
 *
 * <p>Deliberately not JSON: every value in the schema is a number, an enum name or a
 * region id — controlled tokens with no spaces or quoting — so a line format parses
 * trivially, stays human-readable in a bug report, and needs zero dependencies (the
 * codec runs on the plain JVM, like the rest of the engine).</p>
 *
 * <p>Geometry-free by design: region lines carry only mutable state; on restore the
 * canonical world (ids, names, adjacency) is rebuilt by {@code WorldFactory} and the
 * saved metrics are applied over it. A version header guards against stale saves.</p>
 */
final class CampaignCodec {

    private static final int FORMAT_VERSION = 1;
    private static final String NONE = "-";

    private CampaignCodec() {
        // Static utility class.
    }

    /** Mutable holder for a decoded campaign; consumed by {@code GameEngine.fromSave}. */
    static final class RestoredCampaign {
        long day;
        double treasury;
        int armiesInReserve;
        int nextArmyOrdinal;
        int actionPointsLeft;
        GameStatus status = GameStatus.RUNNING;
        boolean attritionActive;
        long lastDilemmaDay;
        boolean deployQuoteTold;
        boolean treasuryQuoteTold;
        AdvisorArchetype archetype;
        Difficulty difficulty = Difficulty.ADVISOR;
        Advisor advisor;
        DilemmaType pendingDilemmaType;
        String pendingDilemmaRegionId;
        PendingPerkOffer pendingPerkOffer;
        final List<GameEngine.DelayedEvent> delayedEvents = new ArrayList<>();
        final Map<String, String[]> regionStates = new HashMap<>();
    }

    // ------------------------------------------------------------------
    // Encoding
    // ------------------------------------------------------------------

    static String encode(long day, double treasury, int armiesInReserve, int nextArmyOrdinal,
                         int actionPointsLeft, GameStatus status, boolean attritionActive,
                         long lastDilemmaDay, boolean deployQuoteTold, boolean treasuryQuoteTold,
                         AdvisorArchetype archetype, Difficulty difficulty, Advisor advisor,
                         Collection<Region> regions, PendingDilemma pendingDilemma,
                         PendingPerkOffer pendingPerkOffer,
                         List<GameEngine.DelayedEvent> delayedEvents) {
        StringBuilder out = new StringBuilder(1024);
        out.append("version=").append(FORMAT_VERSION).append('\n');
        out.append("day=").append(day).append('\n');
        out.append("treasury=").append(treasury).append('\n');
        out.append("reserve=").append(armiesInReserve).append('\n');
        out.append("nextArmy=").append(nextArmyOrdinal).append('\n');
        out.append("apLeft=").append(actionPointsLeft).append('\n');
        out.append("status=").append(status.name()).append('\n');
        out.append("attrition=").append(attritionActive).append('\n');
        out.append("lastDilemmaDay=").append(lastDilemmaDay).append('\n');
        out.append("deployQuote=").append(deployQuoteTold).append('\n');
        out.append("treasuryQuote=").append(treasuryQuoteTold).append('\n');
        out.append("archetype=").append(archetype == null ? NONE : archetype.name()).append('\n');
        out.append("difficulty=").append(difficulty.name()).append('\n');

        out.append("advisor=")
                .append(advisor.getAuthority()).append('|')
                .append(advisor.getTrust()).append('|')
                .append(advisor.getResolve()).append('|')
                .append(advisor.getExperience()).append('|')
                .append(advisor.getPendingPerkPoints()).append('\n');
        StringBuilder perks = new StringBuilder();
        for (Perk perk : advisor.getPerks()) {
            if (perks.length() > 0) {
                perks.append(',');
            }
            perks.append(perk.name());
        }
        out.append("perks=").append(perks.length() == 0 ? NONE : perks).append('\n');

        out.append("pendingDilemma=");
        if (pendingDilemma == null) {
            out.append(NONE);
        } else {
            out.append(pendingDilemma.getType().name()).append('|')
                    .append(pendingDilemma.getRegionId());
        }
        out.append('\n');

        out.append("pendingPerk=");
        if (pendingPerkOffer == null) {
            out.append(NONE);
        } else {
            out.append(pendingPerkOffer.getOption(0).name()).append('|')
                    .append(pendingPerkOffer.getOption(1).name()).append('|')
                    .append(pendingPerkOffer.getLevel());
        }
        out.append('\n');

        StringBuilder delayed = new StringBuilder();
        for (GameEngine.DelayedEvent event : delayedEvents) {
            if (delayed.length() > 0) {
                delayed.append(';');
            }
            delayed.append(event.getKind().name()).append('|')
                    .append(event.getRegionId()).append('|')
                    .append(event.getDueDay());
        }
        out.append("delayed=").append(delayed.length() == 0 ? NONE : delayed).append('\n');

        for (Region region : regions) {
            Army garrison = region.getGarrison();
            InsurgentCell cell = region.getInsurgentCell();
            out.append("region=").append(region.getId()).append('|')
                    .append(region.getStability()).append('|')
                    .append(region.getInsurgentPresence()).append('|')
                    .append(region.getInfrastructure()).append('|')
                    .append(region.getCorruption()).append('|')
                    .append(region.getPopulationSupport()).append('|')
                    .append(region.getResourceOutput()).append('|')
                    .append(region.getBudgetPerTick()).append('|')
                    .append(cell.getFighters()).append('|')
                    .append(cell.getFunding()).append('|')
                    .append(garrison == null
                            ? NONE : garrison.getUnitCount() + ":" + garrison.getExperience())
                    .append('\n');
        }
        return out.toString();
    }

    // ------------------------------------------------------------------
    // Decoding
    // ------------------------------------------------------------------

    static RestoredCampaign decode(String data) {
        RestoredCampaign restored = new RestoredCampaign();
        double[] advisorStats = null;
        EnumSet<Perk> perks = EnumSet.noneOf(Perk.class);

        for (String line : data.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = line.substring(0, eq);
            String value = line.substring(eq + 1).trim();
            switch (key) {
                case "version":
                    if (Integer.parseInt(value) != FORMAT_VERSION) {
                        throw new IllegalArgumentException("Unsupported save version: " + value);
                    }
                    break;
                case "day":
                    restored.day = Long.parseLong(value);
                    break;
                case "treasury":
                    restored.treasury = Double.parseDouble(value);
                    break;
                case "reserve":
                    restored.armiesInReserve = Integer.parseInt(value);
                    break;
                case "nextArmy":
                    restored.nextArmyOrdinal = Integer.parseInt(value);
                    break;
                case "apLeft":
                    restored.actionPointsLeft = Integer.parseInt(value);
                    break;
                case "status":
                    restored.status = GameStatus.valueOf(value);
                    break;
                case "attrition":
                    restored.attritionActive = Boolean.parseBoolean(value);
                    break;
                case "lastDilemmaDay":
                    restored.lastDilemmaDay = Long.parseLong(value);
                    break;
                case "deployQuote":
                    restored.deployQuoteTold = Boolean.parseBoolean(value);
                    break;
                case "treasuryQuote":
                    restored.treasuryQuoteTold = Boolean.parseBoolean(value);
                    break;
                case "archetype":
                    restored.archetype = NONE.equals(value) ? null : AdvisorArchetype.valueOf(value);
                    break;
                case "difficulty":
                    restored.difficulty = Difficulty.valueOf(value);
                    break;
                case "advisor": {
                    String[] parts = value.split("\\|");
                    advisorStats = new double[] {
                            Double.parseDouble(parts[0]), Double.parseDouble(parts[1]),
                            Double.parseDouble(parts[2]), Double.parseDouble(parts[3]),
                            Double.parseDouble(parts[4])};
                    break;
                }
                case "perks":
                    if (!NONE.equals(value)) {
                        for (String name : value.split(",")) {
                            perks.add(Perk.valueOf(name));
                        }
                    }
                    break;
                case "pendingDilemma":
                    if (!NONE.equals(value)) {
                        String[] parts = value.split("\\|");
                        restored.pendingDilemmaType = DilemmaType.valueOf(parts[0]);
                        restored.pendingDilemmaRegionId = parts[1];
                    }
                    break;
                case "pendingPerk":
                    if (!NONE.equals(value)) {
                        String[] parts = value.split("\\|");
                        restored.pendingPerkOffer = new PendingPerkOffer(
                                Perk.valueOf(parts[0]), Perk.valueOf(parts[1]),
                                Integer.parseInt(parts[2]));
                    }
                    break;
                case "delayed":
                    if (!NONE.equals(value)) {
                        for (String token : value.split(";")) {
                            String[] parts = token.split("\\|");
                            restored.delayedEvents.add(new GameEngine.DelayedEvent(
                                    Long.parseLong(parts[2]),
                                    LogEntry.Kind.valueOf(parts[0]), parts[1]));
                        }
                    }
                    break;
                case "region": {
                    String[] parts = value.split("\\|");
                    restored.regionStates.put(parts[0], parts);
                    break;
                }
                default:
                    break; // Unknown keys are ignored for forward compatibility.
            }
        }

        if (advisorStats == null) {
            throw new IllegalArgumentException("Save is missing advisor data");
        }
        restored.advisor = new Advisor(advisorStats[0], advisorStats[1], advisorStats[2],
                (int) advisorStats[3], perks, (int) advisorStats[4]);
        return restored;
    }

    /** Applies saved metrics onto the canonical WorldFactory regions, by id. */
    static void applyRegionStates(RestoredCampaign saved, Map<String, Region> regions) {
        int armyOrdinal = 1;
        for (Map.Entry<String, String[]> state : saved.regionStates.entrySet()) {
            Region region = regions.get(state.getKey());
            if (region == null) {
                continue; // Region removed from the scenario; skip gracefully.
            }
            String[] p = state.getValue();
            region.setStability(Double.parseDouble(p[1]));
            region.setInsurgentPresence(Double.parseDouble(p[2]));
            region.setInfrastructure(Double.parseDouble(p[3]));
            region.setCorruption(Double.parseDouble(p[4]));
            region.setPopulationSupport(Double.parseDouble(p[5]));
            region.setResourceOutput(Double.parseDouble(p[6]));
            region.setBudgetPerTick(Double.parseDouble(p[7]));
            region.setInsurgentCell(new InsurgentCell(
                    Integer.parseInt(p[8]), Double.parseDouble(p[9])));
            if (NONE.equals(p[10])) {
                region.setGarrison(null);
            } else {
                String[] army = p[10].split(":");
                region.setGarrison(new Army("army-restored-" + armyOrdinal++,
                        Integer.parseInt(army[0]), Double.parseDouble(army[1])));
            }
        }
    }
}
