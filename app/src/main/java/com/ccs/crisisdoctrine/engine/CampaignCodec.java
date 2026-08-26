package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.AdvisorArchetype;
import com.ccs.crisisdoctrine.model.CheatState;
import com.ccs.crisisdoctrine.model.CampaignMode;
import com.ccs.crisisdoctrine.model.Army;
import com.ccs.crisisdoctrine.model.Difficulty;
import com.ccs.crisisdoctrine.model.Faction;
import com.ccs.crisisdoctrine.model.ForeignPower;
import com.ccs.crisisdoctrine.model.Ideology;
import com.ccs.crisisdoctrine.model.GameStatus;
import com.ccs.crisisdoctrine.model.InsurgentCell;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.model.LeaderTrait;
import com.ccs.crisisdoctrine.model.PendingDilemma;
import com.ccs.crisisdoctrine.model.PendingPerkOffer;
import com.ccs.crisisdoctrine.model.Perk;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.Terrain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Serializes a campaign to a line-based {@code key=value} text format and back.
 *
 * <p>Deliberately not JSON: every value in the schema is a number, an enum name or a
 * region id — controlled tokens with no spaces or quoting — so a line format parses
 * trivially, stays human-readable in a bug report, and needs zero dependencies (the
 * codec runs on the plain JVM, like the rest of the engine).</p>
 *
 * <h2>Compound records are named, not positional</h2>
 *
 * <p>Format 1 wrote compound records as bare pipe-separated fields and read them back by
 * index ({@code p[7]} was the budget). That makes every schema change a campaign-destroying
 * event: appending a field is fine, but reordering one silently smears the wrong numbers
 * across the world, and there is no way to tell an old record from a new one. Format 2 names
 * every subfield ({@code region=id=verhava|stab=78.0|...}), so fields can be added, reordered
 * or dropped and an unknown one is simply ignored. {@link #parseRecord} accepts both shapes,
 * which is what lets a format-1 save load rather than being thrown away.</p>
 *
 * <h2>Versioning is forward-only</h2>
 *
 * <p>Format 1 demanded exact equality with the current version, so shipping any schema change
 * deleted every in-progress campaign. Now only a save from the <em>future</em> is refused —
 * anything at or below {@link #FORMAT_VERSION} is migrated on read.</p>
 *
 * <h2>Geometry</h2>
 *
 * <p>Region lines still carry only mutable state; on restore the canonical world (ids, names,
 * adjacency) is rebuilt by {@code WorldFactory} and the saved metrics are applied over it. The
 * campaign's RNG seed <em>is</em> persisted, which is the handle a generated world will be
 * rebuilt from once worlds stop being hardcoded.</p>
 */
final class CampaignCodec {

    /** Bump when the schema changes; older saves are migrated, never rejected. */
    private static final int FORMAT_VERSION = 4;

    private static final String NONE = "-";

    private CampaignCodec() {
        // Static utility class.
    }

    /**
     * The wire model, used in both directions: {@link #encode} reads one, {@link #decode}
     * produces one. Adding campaign state is then one field here plus one line in each method,
     * rather than another parameter on an already 17-argument call.
     */
    static final class CampaignSave {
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
        CampaignMode campaignMode = CampaignMode.STANDARD;
        Advisor advisor;

        /** Absent in format 1, so a restored campaign must tolerate not having one. */
        boolean hasSeed;
        long randomSeed;
        long rngDraws;

        double politicalCapital;
        int chapter;
        boolean emergencyActive;
        int legacyScore;
        double debt;
        boolean inDefault;

        /**
         * The debug switches, packed as one field.
         *
         * <p>Five flags in one line rather than five keys: they are meaningless apart, and a save
         * from a build with a sixth switch still parses — the missing flag simply reads as off,
         * which is the safe direction for a cheat.</p>
         */
        String cheats;
        boolean cheatsUsed;
        String posture;
        final Map<String, Double> attitudes = new LinkedHashMap<>();
        final Map<String, Long> agreements = new LinkedHashMap<>();
        final Map<String, String> sponsorships = new LinkedHashMap<>();
        final Set<String> exposedSponsors = new LinkedHashSet<>();
        long postureChangedDay = Long.MIN_VALUE;
        int internationalPressure;
        int marketBlockedDays;
        int aidSuspendedDays;
        int securityGuaranteeDays;
        int espionageNetworkDays;
        final Set<String> ownedDoctrineIds = new LinkedHashSet<>();
        final Set<String> lockedOutDoctrineIds = new LinkedHashSet<>();

        /** Template id of the open dilemma, or null. */
        String pendingDilemmaId;
        String pendingDilemmaRegionId;
        PendingPerkOffer pendingPerkOffer;
        final List<GameEngine.DelayedEvent> delayedEvents = new ArrayList<>();

        /** Faction id → decoded subfields. */
        final Map<String, Map<String, String>> factionStates = new LinkedHashMap<>();

        /** Region id → decoded subfields. Insertion-ordered so restores are reproducible. */
        final Map<String, Map<String, String>> regionStates = new LinkedHashMap<>();
    }

    // ------------------------------------------------------------------
    // Encoding
    // ------------------------------------------------------------------

    static String encode(CampaignSave save, Collection<Region> regions,
                         Collection<Faction> factions) {
        StringBuilder out = new StringBuilder(2048);
        out.append("version=").append(FORMAT_VERSION).append('\n');
        out.append("day=").append(save.day).append('\n');
        out.append("treasury=").append(save.treasury).append('\n');
        out.append("reserve=").append(save.armiesInReserve).append('\n');
        out.append("nextArmy=").append(save.nextArmyOrdinal).append('\n');
        out.append("apLeft=").append(save.actionPointsLeft).append('\n');
        out.append("status=").append(save.status.name()).append('\n');
        out.append("attrition=").append(save.attritionActive).append('\n');
        out.append("lastDilemmaDay=").append(save.lastDilemmaDay).append('\n');
        out.append("deployQuote=").append(save.deployQuoteTold).append('\n');
        out.append("treasuryQuote=").append(save.treasuryQuoteTold).append('\n');
        out.append("archetype=")
                .append(save.archetype == null ? NONE : save.archetype.name()).append('\n');
        out.append("difficulty=").append(save.difficulty.name()).append('\n');
        out.append("campaignMode=").append(save.campaignMode.name()).append('\n');
        out.append("seed=").append(save.randomSeed).append('\n');
        out.append("rngDraws=").append(save.rngDraws).append('\n');
        out.append("politicalCapital=").append(save.politicalCapital).append('\n');
        out.append("chapter=").append(save.chapter).append('\n');
        out.append("emergency=").append(save.emergencyActive).append('\n');
        out.append("legacy=").append(save.legacyScore).append('\n');
        out.append("debt=").append(save.debt).append('\n');
        out.append("inDefault=").append(save.inDefault).append('\n');
        out.append("cheats=").append(save.cheats == null ? NONE : save.cheats).append('\n');
        out.append("cheatsUsed=").append(save.cheatsUsed).append('\n');
        out.append("posture=").append(save.posture == null ? NONE : save.posture).append('\n');
        out.append("postureDay=").append(save.postureChangedDay).append('\n');
        out.append("diploConsequences=")
                .append("pressure=").append(save.internationalPressure).append('|')
                .append("market=").append(save.marketBlockedDays).append('|')
                .append("aid=").append(save.aidSuspendedDays).append('|')
                .append("security=").append(save.securityGuaranteeDays).append('|')
                .append("espionage=").append(save.espionageNetworkDays).append('\n');

        // Diplomacy. Written as named subfields like everything else, so adding a fifth power or a
        // new agreement does not disturb a save written before it existed.
        for (Map.Entry<String, Double> entry : save.attitudes.entrySet()) {
            out.append("attitude=")
                    .append("power=").append(entry.getKey()).append('|')
                    .append("value=").append(entry.getValue())
                    .append('\n');
        }
        for (Map.Entry<String, Long> entry : save.agreements.entrySet()) {
            out.append("agreement=")
                    .append("id=").append(entry.getKey()).append('|')
                    .append("until=").append(entry.getValue())
                    .append('\n');
        }
        for (Map.Entry<String, String> entry : save.sponsorships.entrySet()) {
            out.append("sponsor=")
                    .append("power=").append(entry.getKey()).append('|')
                    .append("faction=").append(entry.getValue()).append('|')
                    .append("exposed=").append(save.exposedSponsors.contains(entry.getKey()))
                    .append('\n');
        }
        // Owned and locked-out are both written: a lockout must outlive the catalogue that caused
        // it, so it cannot be recomputed from the owned set on load.
        out.append("doctrines=").append(joinOrNone(save.ownedDoctrineIds)).append('\n');
        out.append("doctrinesLocked=")
                .append(joinOrNone(save.lockedOutDoctrineIds)).append('\n');

        Advisor advisor = save.advisor;
        out.append("advisor=")
                .append("auth=").append(advisor.getAuthority()).append('|')
                .append("trust=").append(advisor.getTrust()).append('|')
                .append("resolve=").append(advisor.getResolve()).append('|')
                .append("xp=").append(advisor.getExperience()).append('|')
                .append("perkPoints=").append(advisor.getPendingPerkPoints()).append('\n');

        StringBuilder perks = new StringBuilder();
        for (Perk perk : advisor.getPerks()) {
            if (perks.length() > 0) {
                perks.append(',');
            }
            perks.append(perk.name());
        }
        out.append("perks=").append(perks.length() == 0 ? NONE : perks).append('\n');

        out.append("pendingDilemma=");
        if (save.pendingDilemmaId == null) {
            out.append(NONE);
        } else {
            out.append("id=").append(save.pendingDilemmaId).append('|')
                    .append("region=").append(save.pendingDilemmaRegionId);
        }
        out.append('\n');

        out.append("pendingPerk=");
        if (save.pendingPerkOffer == null) {
            out.append(NONE);
        } else {
            out.append("a=").append(save.pendingPerkOffer.getOption(0).name()).append('|')
                    .append("b=").append(save.pendingPerkOffer.getOption(1).name()).append('|')
                    .append("level=").append(save.pendingPerkOffer.getLevel());
        }
        out.append('\n');

        StringBuilder delayed = new StringBuilder();
        for (GameEngine.DelayedEvent event : save.delayedEvents) {
            if (delayed.length() > 0) {
                delayed.append(';');
            }
            delayed.append("kind=").append(event.getKind().name()).append('|')
                    .append("region=").append(event.getRegionId()).append('|')
                    .append("due=").append(event.getDueDay());
        }
        out.append("delayed=").append(delayed.length() == 0 ? NONE : delayed).append('\n');

        for (Faction faction : factions) {
            out.append("faction=")
                    .append("id=").append(faction.getId()).append('|')
                    .append("prefix=").append(faction.getNamePrefixId()).append('|')
                    .append("root=").append(faction.getRootName()).append('|')
                    .append("leader=").append(faction.getLeaderName()).append('|')
                    .append("ideology=").append(faction.getIdeology().name()).append('|')
                    .append("home=").append(faction.getHomeRegionId()).append('|')
                    .append("treasury=").append(faction.getTreasury()).append('|')
                    .append("org=").append(faction.getOrganization()).append('|')
                    .append("legit=").append(faction.getLegitimacy()).append('|')
                    .append("hostility=").append(faction.getHostility()).append('|')
                    .append("intel=").append(faction.getKnownLevel()).append('|')
                    .append("intelProgress=").append(faction.getIntelProgress()).append('|')
                    .append("leaderTrait=").append(faction.getLeaderTrait().name()).append('|')
                    .append("leaderAlive=").append(faction.isLeaderAlive()).append('|')
                    .append("defunct=").append(faction.isDefunct())
                    .append('\n');
        }

        for (Region region : regions) {
            Army garrison = region.getGarrison();
            InsurgentCell cell = region.getInsurgentCell();
            out.append("region=")
                    .append("id=").append(region.getId()).append('|')
                    .append("stab=").append(region.getStability()).append('|')
                    .append("pres=").append(region.getInsurgentPresence()).append('|')
                    .append("infra=").append(region.getInfrastructure()).append('|')
                    .append("corr=").append(region.getCorruption()).append('|')
                    .append("supp=").append(region.getPopulationSupport()).append('|')
                    .append("res=").append(region.getResourceOutput()).append('|')
                    .append("budget=").append(region.getBudgetPerTick()).append('|')
                    .append("fighters=").append(cell.getFighters()).append('|')
                    .append("funding=").append(cell.getFunding()).append('|')
                    .append("army=").append(garrison == null
                            ? NONE : garrison.getUnitCount() + ":" + garrison.getExperience())
                    .append('|')
                    // Geometry, so a generated world can be rebuilt exactly. Format 1 was
                    // "geometry-free by design", which was fine while the only world was
                    // hardcoded and silently fatal the moment one was generated: restore
                    // rebuilt Veridia and matched saved metrics by id, so a generated
                    // campaign came back as a different country with none of its state.
                    .append("name=").append(region.getNameKey()).append('|')
                    .append("terrain=").append(region.getTerrain().name()).append('|')
                    .append("x=").append(region.getMapX()).append('|')
                    .append("y=").append(region.getMapY()).append('|')
                    .append("pop=").append(region.getPopulation()).append('|')
                    .append("adj=").append(joinList(region.getAdjacentRegionIds())).append('|')
                    .append("hub=").append(region.isSupplyHub()).append('|')
                    .append("portClosed=").append(region.getPortClosedDays()).append('|')
                    .append("escort=").append(region.getConvoyEscortDays()).append('|')
                    .append("cut=").append(joinCuts(region))
                    .append('\n');
        }
        return out.toString();
    }

    // ------------------------------------------------------------------
    // Decoding
    // ------------------------------------------------------------------

    static CampaignSave decode(String data) {
        CampaignSave save = new CampaignSave();
        EnumSet<Perk> perks = EnumSet.noneOf(Perk.class);
        Map<String, String> advisorFields = null;

        // Version drives how compound records are read, and the key order in the file is not
        // something a reader should have to trust, so resolve it before the main pass.
        int version = readVersion(data);
        if (version > FORMAT_VERSION) {
            throw new IllegalArgumentException(
                    "Save was written by a newer version of the game: " + version);
        }

        for (String line : data.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = line.substring(0, eq);
            String value = line.substring(eq + 1).trim();
            switch (key) {
                case "version":
                    break; // Already handled.
                case "day":
                    save.day = Long.parseLong(value);
                    break;
                case "treasury":
                    save.treasury = Double.parseDouble(value);
                    break;
                case "reserve":
                    save.armiesInReserve = Integer.parseInt(value);
                    break;
                case "nextArmy":
                    save.nextArmyOrdinal = Integer.parseInt(value);
                    break;
                case "apLeft":
                    save.actionPointsLeft = Integer.parseInt(value);
                    break;
                case "status":
                    save.status = GameStatus.valueOf(value);
                    break;
                case "attrition":
                    save.attritionActive = Boolean.parseBoolean(value);
                    break;
                case "lastDilemmaDay":
                    save.lastDilemmaDay = Long.parseLong(value);
                    break;
                case "deployQuote":
                    save.deployQuoteTold = Boolean.parseBoolean(value);
                    break;
                case "treasuryQuote":
                    save.treasuryQuoteTold = Boolean.parseBoolean(value);
                    break;
                case "archetype":
                    save.archetype = NONE.equals(value) ? null : AdvisorArchetype.valueOf(value);
                    break;
                case "difficulty":
                    save.difficulty = Difficulty.valueOf(value);
                    break;
                case "campaignMode":
                    try { save.campaignMode = CampaignMode.valueOf(value); } catch (RuntimeException ignored) { }
                    break;
                case "seed":
                    save.randomSeed = Long.parseLong(value);
                    save.hasSeed = true;
                    break;
                case "rngDraws":
                    save.rngDraws = Long.parseLong(value);
                    break;
                case "politicalCapital":
                    save.politicalCapital = Double.parseDouble(value);
                    break;
                case "chapter":
                    save.chapter = Integer.parseInt(value);
                    break;
                case "emergency":
                    save.emergencyActive = Boolean.parseBoolean(value);
                    break;
                case "legacy":
                    save.legacyScore = Integer.parseInt(value);
                    break;
                case "debt":
                    save.debt = Double.parseDouble(value);
                    break;
                case "cheats":
                    save.cheats = NONE.equals(value) ? null : value;
                    break;
                case "cheatsUsed":
                    save.cheatsUsed = Boolean.parseBoolean(value);
                    break;
                case "inDefault":
                    save.inDefault = Boolean.parseBoolean(value);
                    break;
                case "posture":
                    save.posture = NONE.equals(value) ? null : value;
                    break;
                case "postureDay":
                    save.postureChangedDay = Long.parseLong(value);
                    break;
                case "diploConsequences": {
                    Map<String, String> f = parseRecord(value);
                    save.internationalPressure = (int) readDouble(f, "pressure", 0.0);
                    save.marketBlockedDays = (int) readDouble(f, "market", 0.0);
                    save.aidSuspendedDays = (int) readDouble(f, "aid", 0.0);
                    save.securityGuaranteeDays = (int) readDouble(f, "security", 0.0);
                    save.espionageNetworkDays = (int) readDouble(f, "espionage", 0.0);
                    break;
                }
                case "doctrines":
                    readIds(value, save.ownedDoctrineIds);
                    break;
                case "doctrinesLocked":
                    readIds(value, save.lockedOutDoctrineIds);
                    break;
                case "advisor":
                    advisorFields = parseRecord(
                            value, "auth", "trust", "resolve", "xp", "perkPoints");
                    break;
                case "perks":
                    if (!NONE.equals(value)) {
                        for (String name : value.split(",")) {
                            perks.add(Perk.valueOf(name));
                        }
                    }
                    break;
                case "pendingDilemma":
                    if (!NONE.equals(value)) {
                        Map<String, String> f = parseRecord(value, "id", "region");
                        // "id" is the current field; "type" is the old DilemmaType name, which
                        // is migrated so an open dilemma survives the change instead of being
                        // dropped mid-decision.
                        String templateId = f.get("id");
                        if (templateId == null) {
                            templateId = DilemmaCatalog.migrateLegacyType(f.get("type"));
                        }
                        save.pendingDilemmaId = templateId;
                        save.pendingDilemmaRegionId = f.get("region");
                    }
                    break;
                case "pendingPerk":
                    if (!NONE.equals(value)) {
                        Map<String, String> f = parseRecord(value, "a", "b", "level");
                        save.pendingPerkOffer = new PendingPerkOffer(
                                Perk.valueOf(f.get("a")), Perk.valueOf(f.get("b")),
                                Integer.parseInt(f.get("level")));
                    }
                    break;
                case "delayed":
                    if (!NONE.equals(value)) {
                        for (String token : value.split(";")) {
                            Map<String, String> f = parseRecord(token, "kind", "region", "due");
                            save.delayedEvents.add(new GameEngine.DelayedEvent(
                                    Long.parseLong(f.get("due")),
                                    LogEntry.Kind.valueOf(f.get("kind")), f.get("region")));
                        }
                    }
                    break;
                case "attitude": {
                    Map<String, String> f = parseRecord(value);
                    String power = f.get("power");
                    if (power != null) {
                        save.attitudes.put(power, readDouble(f, "value", 0.0));
                    }
                    break;
                }
                case "agreement": {
                    Map<String, String> f = parseRecord(value);
                    String id = f.get("id");
                    if (id != null) {
                        save.agreements.put(id, (long) readDouble(f, "until", 0.0));
                    }
                    break;
                }
                case "sponsor": {
                    Map<String, String> f = parseRecord(value);
                    String power = f.get("power");
                    String faction = f.get("faction");
                    if (power != null && faction != null) {
                        save.sponsorships.put(power, faction);
                        if (Boolean.parseBoolean(f.get("exposed"))) {
                            save.exposedSponsors.add(power);
                        }
                    }
                    break;
                }
                case "faction": {
                    Map<String, String> f = parseRecord(value);
                    String id = f.get("id");
                    if (id != null) {
                        save.factionStates.put(id, f);
                    }
                    break;
                }
                case "region": {
                    Map<String, String> f = parseRecord(value, REGION_FIELDS);
                    String id = f.get("id");
                    if (id != null) {
                        save.regionStates.put(id, f);
                    }
                    break;
                }
                default:
                    break; // Unknown keys are ignored for forward compatibility.
            }
        }

        if (advisorFields == null) {
            throw new IllegalArgumentException("Save is missing advisor data");
        }
        save.advisor = new Advisor(
                Double.parseDouble(advisorFields.get("auth")),
                Double.parseDouble(advisorFields.get("trust")),
                Double.parseDouble(advisorFields.get("resolve")),
                (int) Double.parseDouble(advisorFields.get("xp")),
                perks,
                (int) Double.parseDouble(advisorFields.get("perkPoints")));
        return save;
    }

    private static String joinOrNone(Set<String> ids) {
        if (ids.isEmpty()) {
            return NONE;
        }
        StringBuilder out = new StringBuilder();
        for (String id : ids) {
            if (out.length() > 0) {
                out.append(',');
            }
            out.append(id);
        }
        return out.toString();
    }

    private static void readIds(String value, Set<String> into) {
        if (NONE.equals(value) || value.isEmpty()) {
            return;
        }
        for (String id : value.split(",")) {
            String trimmed = id.trim();
            if (!trimmed.isEmpty()) {
                into.add(trimmed);
            }
        }
    }

    /** Subfield order of a format-1 {@code region=} line, used to migrate positional records. */
    private static final String[] REGION_FIELDS = {
            "id", "stab", "pres", "infra", "corr", "supp", "res", "budget",
            "fighters", "funding", "army"};

    /** Cut routes as {@code neighbour:days} pairs, so an ambush survives a reload. */
    private static String joinCuts(Region region) {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, Integer> entry : region.getRouteStatus().entrySet()) {
            if (entry.getValue() == null || entry.getValue() <= 0) {
                continue;
            }
            if (out.length() > 0) {
                out.append(',');
            }
            out.append(entry.getKey()).append(':').append(entry.getValue());
        }
        return out.length() == 0 ? NONE : out.toString();
    }

    private static String joinList(List<String> values) {
        if (values.isEmpty()) {
            return NONE;
        }
        StringBuilder out = new StringBuilder();
        for (String value : values) {
            if (out.length() > 0) {
                out.append(',');
            }
            out.append(value);
        }
        return out.toString();
    }

    /**
     * Rebuilds the world's geography from a save, or returns null when the save has none.
     *
     * <p>A format-1 save, or any save written before geometry was persisted, returns null and the
     * caller falls back to the hand-authored scenario — which is correct for those campaigns,
     * because that is the world they were actually played in.</p>
     */
    static List<Region> rebuildWorld(CampaignSave saved) {
        List<Region> regions = new ArrayList<>();
        for (Map.Entry<String, Map<String, String>> entry : saved.regionStates.entrySet()) {
            Map<String, String> f = entry.getValue();
            String name = f.get("name");
            String terrainName = f.get("terrain");
            if (name == null || terrainName == null) {
                return null; // Pre-geometry save: not enough to rebuild.
            }
            Terrain terrain;
            try {
                terrain = Terrain.valueOf(terrainName);
            } catch (IllegalArgumentException e) {
                terrain = Terrain.PLAINS; // Unknown terrain from a newer build.
            }
            List<String> adjacent = new ArrayList<>();
            String adj = f.get("adj");
            if (adj != null && !NONE.equals(adj)) {
                for (String id : adj.split(",")) {
                    String trimmed = id.trim();
                    if (!trimmed.isEmpty()) {
                        adjacent.add(trimmed);
                    }
                }
            }
            Region rebuilt = new Region(entry.getKey(), name, adjacent, terrain,
                    (int) readDouble(f, "x", 0.0), (int) readDouble(f, "y", 0.0),
                    readDouble(f, "pop", 100.0));
            rebuilt.setSupplyHub(Boolean.parseBoolean(f.get("hub")));
            String cut = f.get("cut");
            if (cut != null && !NONE.equals(cut)) {
                for (String pair : cut.split(",")) {
                    int colon = pair.lastIndexOf(':');
                    if (colon <= 0) {
                        continue;
                    }
                    try {
                        rebuilt.cutRoute(pair.substring(0, colon),
                                Integer.parseInt(pair.substring(colon + 1)));
                    } catch (NumberFormatException e) {
                        // A malformed pair costs one closed road, not the campaign.
                    }
                }
            }
            regions.add(rebuilt);
        }
        return regions.isEmpty() ? null : regions;
    }

    private static int readVersion(String data) {
        for (String line : data.split("\n")) {
            if (line.startsWith("version=")) {
                try {
                    return Integer.parseInt(line.substring("version=".length()).trim());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Unreadable save version: " + line, e);
                }
            }
        }
        throw new IllegalArgumentException("Save is missing a version header");
    }

    /**
     * Reads one pipe-separated compound record in either shape.
     *
     * <p>Format 2 writes {@code name=value} subfields; format 1 wrote bare values whose meaning
     * came from their position. A record is treated as named only if <em>every</em> token carries
     * a name — a partially named record is far more likely to be corruption than a real format,
     * and reading it positionally at least keeps the fields aligned with each other.</p>
     */
    private static Map<String, String> parseRecord(String value) {
        return parseRecord(value, new String[0]);
    }

    private static Map<String, String> parseRecord(String value, String... positionalNames) {
        String[] tokens = value.split("\\|");
        Map<String, String> fields = new HashMap<>();

        boolean allNamed = true;
        for (String token : tokens) {
            if (token.indexOf('=') <= 0) {
                allNamed = false;
                break;
            }
        }

        if (allNamed) {
            for (String token : tokens) {
                int eq = token.indexOf('=');
                fields.put(token.substring(0, eq), token.substring(eq + 1));
            }
            return fields;
        }

        for (int i = 0; i < tokens.length && i < positionalNames.length; i++) {
            fields.put(positionalNames[i], tokens[i]);
        }
        return fields;
    }

    /**
     * Converts the saved string-keyed diplomacy maps back to enum keys.
     *
     * <p>Unknown power names are dropped rather than throwing: a save from a build with a fifth
     * power should load in a build without it, minus that relationship.</p>
     */
    static Map<ForeignPower, Double> powerDoubles(Map<String, Double> raw) {
        Map<ForeignPower, Double> out = new LinkedHashMap<>();
        for (Map.Entry<String, Double> entry : raw.entrySet()) {
            ForeignPower power = parsePower(entry.getKey());
            if (power != null) {
                out.put(power, entry.getValue());
            }
        }
        return out;
    }

    static Map<ForeignPower, String> powerStrings(Map<String, String> raw) {
        Map<ForeignPower, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            ForeignPower power = parsePower(entry.getKey());
            if (power != null) {
                out.put(power, entry.getValue());
            }
        }
        return out;
    }

    static Map<ForeignPower, Boolean> powerFlags(Set<String> raw) {
        Map<ForeignPower, Boolean> out = new LinkedHashMap<>();
        for (String name : raw) {
            ForeignPower power = parsePower(name);
            if (power != null) {
                out.put(power, Boolean.TRUE);
            }
        }
        return out;
    }

    private static ForeignPower parsePower(String name) {
        try {
            return ForeignPower.valueOf(name);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * The cheat switches as one compact token: four flags then the scale, e.g. {@code 1010:500}.
     *
     * <p>Positional on purpose. Named subfields exist for records that grow independently; these
     * five are one setting, and a short token keeps a debug feature from adding five lines to every
     * save file.</p>
     */
    static String encodeCheats(CheatState cheats) {
        if (cheats == null || !cheats.isAnyActive()) {
            return null;
        }
        return (cheats.isInfiniteTreasury() ? '1' : '0')
                + "" + (cheats.isFreeOrders() ? '1' : '0')
                + (cheats.isCalmInsurgents() ? '1' : '0')
                + (cheats.isRevealIntel() ? '1' : '0')
                + ":" + cheats.getEffectScalePercent();
    }

    /** Anything unreadable decodes to everything off, which is the safe direction for a cheat. */
    static CheatState decodeCheats(String token) {
        if (token == null || token.isEmpty()) {
            return CheatState.OFF;
        }
        int colon = token.indexOf(':');
        if (colon < 4) {
            return CheatState.OFF;
        }
        int scale;
        try {
            scale = Integer.parseInt(token.substring(colon + 1));
        } catch (RuntimeException e) {
            scale = 100;
        }
        return new CheatState(token.charAt(0) == '1', token.charAt(1) == '1',
                token.charAt(2) == '1', token.charAt(3) == '1', scale);
    }

    /** Rebuilds factions from a save. Empty for a campaign saved before factions existed. */
    static Map<String, Faction> rebuildFactions(CampaignSave saved) {
        Map<String, Faction> factions = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, String>> entry : saved.factionStates.entrySet()) {
            Map<String, String> f = entry.getValue();
            String prefix = f.get("prefix");
            String root = f.get("root");
            String name = f.get("name");
            
            if (prefix == null || root == null) {
                if (name != null) {
                    // Fallback for older saves
                    int spaceIdx = name.indexOf(' ');
                    if (spaceIdx >= 0) {
                        prefix = "faction_prefix_free"; // Default fallback prefix
                        root = name.substring(spaceIdx + 1);
                    } else {
                        prefix = "faction_prefix_free";
                        root = name;
                    }
                } else {
                    continue;
                }
            }
            
            String leader = f.get("leader");
            String home = f.get("home");
            if (leader == null || home == null) {
                continue;
            }
            Ideology ideology;
            try {
                ideology = Ideology.valueOf(f.get("ideology"));
            } catch (RuntimeException e) {
                ideology = Ideology.SEPARATIST;
            }
            Faction faction = new Faction(entry.getKey(), prefix, root, leader, ideology, home);
            faction.setTreasury(readDouble(f, "treasury", 0.0));
            faction.setOrganization(readDouble(f, "org", 50.0));
            faction.setLegitimacy(readDouble(f, "legit", 40.0));
            faction.setHostility(readDouble(f, "hostility", 70.0));
            faction.setKnownLevel((int) readDouble(f, "intel", 0.0));
            faction.setIntelProgress(readDouble(f, "intelProgress", 0.0));
            try {
                faction.setLeaderTrait(LeaderTrait.valueOf(f.get("leaderTrait")));
            } catch (RuntimeException ignored) {
                // Older saves did not know about leadership styles.
            }
            if (!Boolean.parseBoolean(f.get("leaderAlive"))) {
                faction.replaceLeader(faction.getLeaderTrait());
            }
            faction.setDefunct(Boolean.parseBoolean(f.get("defunct")));
            factions.put(faction.getId(), faction);
        }
        return factions;
    }

    /** Applies saved metrics onto the canonical WorldFactory regions, by id. */
    static void applyRegionStates(CampaignSave saved, Map<String, Region> regions) {
        int armyOrdinal = 1;
        for (Map.Entry<String, Map<String, String>> state : saved.regionStates.entrySet()) {
            Region region = regions.get(state.getKey());
            if (region == null) {
                continue; // Region removed from the scenario; skip gracefully.
            }
            Map<String, String> f = state.getValue();
            region.setStability(readDouble(f, "stab", region.getStability()));
            region.setInsurgentPresence(readDouble(f, "pres", region.getInsurgentPresence()));
            region.setInfrastructure(readDouble(f, "infra", region.getInfrastructure()));
            region.setCorruption(readDouble(f, "corr", region.getCorruption()));
            region.setPopulationSupport(readDouble(f, "supp", region.getPopulationSupport()));
            region.setResourceOutput(readDouble(f, "res", region.getResourceOutput()));
            region.setBudgetPerTick(readDouble(f, "budget", region.getBudgetPerTick()));
            region.closePort((int) readDouble(f, "portClosed", 0.0));
            region.protectConvoys((int) readDouble(f, "escort", 0.0));
            region.setInsurgentCell(new InsurgentCell(
                    (int) readDouble(f, "fighters", 0.0), readDouble(f, "funding", 0.0)));

            String army = f.get("army");
            if (army == null || NONE.equals(army)) {
                region.setGarrison(null);
            } else {
                String[] parts = army.split(":");
                region.setGarrison(new Army("army-restored-" + armyOrdinal++,
                        Integer.parseInt(parts[0]),
                        parts.length > 1 ? Double.parseDouble(parts[1]) : 0.0));
            }
        }
    }

    /**
     * A missing or unparseable subfield falls back to whatever the canonical world already has,
     * so one bad number costs a single metric rather than the whole campaign.
     */
    private static double readDouble(Map<String, String> fields, String name, double fallback) {
        String raw = fields.get(name);
        if (raw == null) {
            return fallback;
        }
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
