package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.AdvisorArchetype;
import com.ccs.crisisdoctrine.model.CheatState;
import com.ccs.crisisdoctrine.model.CampaignMode;
import com.ccs.crisisdoctrine.model.CampaignScenario;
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
import com.ccs.crisisdoctrine.model.RegionalFigure;
import com.ccs.crisisdoctrine.model.RepublicState;
import com.ccs.crisisdoctrine.model.Terrain;

import java.nio.charset.StandardCharsets;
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
 * <p>The core values are numbers, enum names and controlled ids. Format 5 stores
 * player-facing names and narrative arguments as UTF-8 Base64 subfields, so arbitrary
 * text (including newlines and record separators) cannot alter the save structure.
 * The codec stays dependency-free and runs on the plain JVM.</p>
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
    private static final int FORMAT_VERSION = 5;

    private static final String NONE = "-";
    private static final String BASE64_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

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
        RepublicState republic = new RepublicState();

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

        encodeRepublic(out, save.republic);

        for (Faction faction : factions) {
            out.append("faction=")
                    .append("id=").append(faction.getId()).append('|')
                    .append("prefix=").append(faction.getNamePrefixId()).append('|')
                    .append("root64=").append(encodeText(faction.getRootName())).append('|')
                    .append("leader64=").append(encodeText(faction.getLeaderName())).append('|')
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
            RegionalFigure figure = region.getRegionalFigure();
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
                    .append("cellFaction64=").append(encodeText(cell.getFactionId())).append('|')
                    .append("army=").append(garrison == null
                            ? NONE : garrison.getUnitCount() + ":" + garrison.getExperience())
                    .append('|')
                    // Geometry, so a generated world can be rebuilt exactly. Format 1 was
                    // "geometry-free by design", which was fine while the only world was
                    // hardcoded and silently fatal the moment one was generated: restore
                    // rebuilt Veridia and matched saved metrics by id, so a generated
                    // campaign came back as a different country with none of its state.
                    .append("name64=").append(encodeText(region.getNameKey())).append('|')
                    .append("terrain=").append(region.getTerrain().name()).append('|')
                    .append("x=").append(region.getMapX()).append('|')
                    .append("y=").append(region.getMapY()).append('|')
                    .append("pop=").append(region.getPopulation()).append('|')
                    .append("adj=").append(joinList(region.getAdjacentRegionIds())).append('|')
                    .append("hub=").append(region.isSupplyHub()).append('|')
                    .append("portClosed=").append(region.getPortClosedDays()).append('|')
                    .append("escort=").append(region.getConvoyEscortDays()).append('|')
                    .append("figureName64=").append(encodeText(
                            figure == null ? null : figure.getName())).append('|')
                    .append("figureRole=").append(figure == null ? NONE : figure.getRole().name())
                    .append('|')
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
                    readEncodedText(f, "root");
                    readEncodedText(f, "leader");
                    String id = f.get("id");
                    if (id != null) {
                        save.factionStates.put(id, f);
                    }
                    break;
                }
                case "region": {
                    Map<String, String> f = parseRecord(value, REGION_FIELDS);
                    readEncodedText(f, "name");
                    String id = f.get("id");
                    if (id != null) {
                        save.regionStates.put(id, f);
                    }
                    break;
                }
                case "republic":
                case "republicStory":
                case "republicPromise":
                case "republicFigure":
                case "republicSettlement":
                case "republicRecoveryAction":
                case "republicChronicle":
                case "republicHistory":
                case "republicBriefing":
                case "republicChange":
                    decodeRepublicRecord(save.republic, key, parseRecord(value));
                    break;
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

    private static void encodeRepublic(StringBuilder out, RepublicState state) {
        RepublicState r = state == null ? new RepublicState() : state;
        out.append("republic=scenario=").append(r.scenario == null
                        ? CampaignScenario.STANDARD : r.scenario)
                .append("|initialized=").append(r.initialized)
                .append("|nextStoryDay=").append(r.nextStoryDay)
                .append("|storySequence=").append(r.storySequence)
                .append("|recoveryActive=").append(r.recoveryActive)
                .append("|recoveryProgress=").append(r.recoveryProgress)
                .append("|completedStories=").append(r.completedStories)
                .append("|keptPromises=").append(r.keptPromises)
                .append("|brokenPromises=").append(r.brokenPromises)
                .append("|objectiveCompleted=").append(r.objectiveCompleted)
                .append("|objectiveProgress=").append(r.objectiveProgress).append('\n');
        if (r.story != null) {
            RepublicState.Story s = r.story;
            out.append("republicStory=id64=").append(encodeText(s.id))
                    .append("|region64=").append(encodeText(s.regionId))
                    .append("|stage=").append(s.stage)
                    .append("|due=").append(s.dueDay)
                    .append("|branch64=").append(encodeText(s.branch))
                    .append("|awaitingChoice=").append(s.awaitingChoice)
                    .append("|lostOutput=").append(s.lostOutput).append('\n');
        }
        for (RepublicState.Promise p : r.promises) {
            out.append("republicPromise=id64=").append(encodeText(p.id))
                    .append("|region64=").append(encodeText(p.regionId))
                    .append("|deadline=").append(p.deadline)
                    .append("|status=").append(p.status == null
                            ? RepublicState.PromiseStatus.PENDING : p.status)
                    .append("|objective64=").append(encodeText(p.objective))
                    .append("|target=").append(p.targetProgress)
                    .append("|progress=").append(p.progress).append('\n');
        }
        for (Map.Entry<String, RepublicState.FigureStats> entry : r.figures.entrySet()) {
            RepublicState.FigureStats f = entry.getValue();
            out.append("republicFigure=region64=").append(encodeText(entry.getKey()))
                    .append("|loyalty=").append(f.loyalty)
                    .append("|competence=").append(f.competence)
                    .append("|ambition=").append(f.ambition)
                    .append("|lastAction=").append(f.lastActionDay)
                    .append("|replacements=").append(f.replacements).append('\n');
        }
        for (Map.Entry<String, RepublicState.Settlement> entry : r.settlements.entrySet()) {
            RepublicState.Settlement s = entry.getValue();
            out.append("republicSettlement=faction64=").append(encodeText(entry.getKey()))
                    .append("|ceasefireUntil=").append(s.ceasefireUntil)
                    .append("|autonomous=").append(s.autonomous)
                    .append("|amnesty=").append(s.amnesty)
                    .append("|sponsorCut=").append(s.sponsorCut)
                    .append("|agreementDay=").append(s.agreementDay).append('\n');
        }
        for (String action : r.recoveryActions) {
            out.append("republicRecoveryAction=id64=").append(encodeText(action)).append('\n');
        }
        for (RepublicState.ChronicleEntry e : r.chronicle) {
            out.append("republicChronicle=day=").append(e.day).append('|');
            encodeBriefingItem(out, e);
        }
        for (RepublicState.HistoryPoint h : r.history) {
            out.append("republicHistory=day=").append(h.day)
                    .append("|authority=").append(h.authority)
                    .append("|stability=").append(h.stability)
                    .append("|treasury=").append(h.treasury)
                    .append("|debt=").append(h.debt).append('\n');
        }
        for (RepublicState.BriefingItem b : r.briefing) {
            out.append("republicBriefing=");
            encodeBriefingItem(out, b);
        }
        for (RepublicState.BriefingItem b : r.changes) {
            out.append("republicChange=");
            encodeBriefingItem(out, b);
        }
    }

    private static void encodeBriefingItem(StringBuilder out, RepublicState.BriefingItem item) {
        String[] args = item.args == null ? new String[0] : item.args;
        out.append("key64=").append(encodeText(item.key)).append("|argCount=").append(args.length);
        for (int i = 0; i < args.length; i++) {
            out.append("|arg").append(i).append("64=").append(encodeText(args[i]));
        }
        out.append('\n');
    }

    /** Optional feature records fail locally; older campaigns retain their core simulation. */
    private static void decodeRepublicRecord(RepublicState r, String key, Map<String, String> f) {
        switch (key) {
            case "republic":
                try { r.scenario = CampaignScenario.valueOf(f.get("scenario")); }
                catch (RuntimeException ignored) { r.scenario = CampaignScenario.STANDARD; }
                r.initialized = Boolean.parseBoolean(f.get("initialized"));
                r.nextStoryDay = readLong(f, "nextStoryDay", r.nextStoryDay);
                r.storySequence = readInt(f, "storySequence", 0);
                r.recoveryActive = Boolean.parseBoolean(f.get("recoveryActive"));
                r.recoveryProgress = readFinite(f, "recoveryProgress", 0.0);
                r.completedStories = readInt(f, "completedStories", 0);
                r.keptPromises = readInt(f, "keptPromises", 0);
                r.brokenPromises = readInt(f, "brokenPromises", 0);
                r.objectiveCompleted = Boolean.parseBoolean(f.get("objectiveCompleted"));
                r.objectiveProgress = readFinite(f, "objectiveProgress", 0.0);
                break;
            case "republicStory": {
                RepublicState.Story s = new RepublicState.Story();
                s.id = decodeText(f.get("id64"), null);
                s.regionId = decodeText(f.get("region64"), null);
                if (s.id == null || s.regionId == null) break;
                s.stage = readInt(f, "stage", 0);
                s.dueDay = readLong(f, "due", 0);
                s.branch = decodeText(f.get("branch64"), "");
                s.awaitingChoice = !f.containsKey("awaitingChoice")
                        || Boolean.parseBoolean(f.get("awaitingChoice"));
                s.lostOutput = readFinite(f, "lostOutput", 0.0);
                r.story = s;
                break;
            }
            case "republicPromise": {
                RepublicState.Promise p = new RepublicState.Promise();
                p.id = decodeText(f.get("id64"), null);
                p.regionId = decodeText(f.get("region64"), null);
                p.objective = decodeText(f.get("objective64"), null);
                if (p.id == null || p.regionId == null || p.objective == null) break;
                p.deadline = readLong(f, "deadline", 0);
                try { p.status = RepublicState.PromiseStatus.valueOf(f.get("status")); }
                catch (RuntimeException ignored) { p.status = RepublicState.PromiseStatus.PENDING; }
                p.targetProgress = readFinite(f, "target", 0.0);
                p.progress = readFinite(f, "progress", 0.0);
                r.promises.add(p);
                break;
            }
            case "republicFigure": {
                String region = decodeText(f.get("region64"), null);
                if (region == null) break;
                RepublicState.FigureStats figure = new RepublicState.FigureStats();
                figure.loyalty = readFinite(f, "loyalty", 50.0);
                figure.competence = readFinite(f, "competence", 50.0);
                figure.ambition = readFinite(f, "ambition", 50.0);
                figure.lastActionDay = readLong(f, "lastAction", -1);
                figure.replacements = readInt(f, "replacements", 0);
                r.figures.put(region, figure);
                break;
            }
            case "republicSettlement": {
                String faction = decodeText(f.get("faction64"), null);
                if (faction == null) break;
                RepublicState.Settlement s = new RepublicState.Settlement();
                s.ceasefireUntil = readLong(f, "ceasefireUntil", 0);
                s.autonomous = Boolean.parseBoolean(f.get("autonomous"));
                s.amnesty = Boolean.parseBoolean(f.get("amnesty"));
                s.sponsorCut = Boolean.parseBoolean(f.get("sponsorCut"));
                s.agreementDay = readLong(f, "agreementDay", 0);
                r.settlements.put(faction, s);
                break;
            }
            case "republicRecoveryAction": {
                String action = decodeText(f.get("id64"), null);
                if (action != null) r.recoveryActions.add(action);
                break;
            }
            case "republicChronicle": {
                RepublicState.BriefingItem b = decodeBriefingItem(f);
                if (b != null) r.chronicle.add(new RepublicState.ChronicleEntry(
                        readLong(f, "day", 0), b.key, b.args));
                break;
            }
            case "republicHistory":
                r.history.add(new RepublicState.HistoryPoint(readLong(f, "day", 0),
                        readFinite(f, "authority", 0.0), readFinite(f, "stability", 0.0),
                        readFinite(f, "treasury", 0.0), readFinite(f, "debt", 0.0)));
                break;
            case "republicBriefing": {
                RepublicState.BriefingItem b = decodeBriefingItem(f);
                if (b != null) r.briefing.add(b);
                break;
            }
            case "republicChange": {
                RepublicState.BriefingItem b = decodeBriefingItem(f);
                if (b != null) r.changes.add(b);
                break;
            }
            default:
                break;
        }
    }

    private static RepublicState.BriefingItem decodeBriefingItem(Map<String, String> fields) {
        String key = decodeText(fields.get("key64"), null);
        if (key == null) return null;
        int count = readInt(fields, "argCount", 0);
        // No retention trimming here: the director bounds histories, and reload must preserve
        // every retained entry. Only a corrupted allocation request is refused locally.
        if (count < 0 || count > 1024) return null;
        String[] args = new String[count];
        for (int i = 0; i < count; i++) {
            args[i] = decodeText(fields.get("arg" + i + "64"), null);
        }
        return new RepublicState.BriefingItem(key, args);
    }

    private static long readLong(Map<String, String> fields, String name, long fallback) {
        try { return Long.parseLong(fields.get(name)); }
        catch (RuntimeException ignored) { return fallback; }
    }

    private static int readInt(Map<String, String> fields, String name, int fallback) {
        try { return Integer.parseInt(fields.get(name)); }
        catch (RuntimeException ignored) { return fallback; }
    }

    private static double readFinite(Map<String, String> fields, String name, double fallback) {
        double value = readDouble(fields, name, fallback);
        return Double.isNaN(value) || Double.isInfinite(value) ? fallback : value;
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

    private static String encodeText(String text) {
        if (text == null) return NONE;
        // java.util.Base64 requires Android 26; the campaign still supports Android 24.
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        StringBuilder encoded = new StringBuilder((bytes.length + 2) / 3 * 4);
        for (int i = 0; i < bytes.length; i += 3) {
            int a = bytes[i] & 0xff;
            int b = i + 1 < bytes.length ? bytes[i + 1] & 0xff : 0;
            int c = i + 2 < bytes.length ? bytes[i + 2] & 0xff : 0;
            encoded.append(BASE64_ALPHABET.charAt(a >>> 2));
            encoded.append(BASE64_ALPHABET.charAt(((a & 3) << 4) | (b >>> 4)));
            encoded.append(i + 1 < bytes.length
                    ? BASE64_ALPHABET.charAt(((b & 15) << 2) | (c >>> 6)) : '=');
            encoded.append(i + 2 < bytes.length ? BASE64_ALPHABET.charAt(c & 63) : '=');
        }
        return encoded.toString();
    }

    private static String decodeText(String token, String fallback) {
        if (token == null || NONE.equals(token)) {
            return fallback;
        }
        try {
            if (token.length() % 4 != 0) return fallback;
            int padding = token.endsWith("==") ? 2 : token.endsWith("=") ? 1 : 0;
            byte[] bytes = new byte[token.length() / 4 * 3 - padding];
            int out = 0;
            for (int i = 0; i < token.length(); i += 4) {
                int a = BASE64_ALPHABET.indexOf(token.charAt(i));
                int b = BASE64_ALPHABET.indexOf(token.charAt(i + 1));
                char cToken = token.charAt(i + 2);
                char dToken = token.charAt(i + 3);
                int c = cToken == '=' ? 0 : BASE64_ALPHABET.indexOf(cToken);
                int d = dToken == '=' ? 0 : BASE64_ALPHABET.indexOf(dToken);
                if (a < 0 || b < 0 || c < 0 || d < 0
                        || (cToken == '=' && dToken != '=')
                        || ((cToken == '=' || dToken == '=') && i + 4 != token.length())) {
                    return fallback;
                }
                bytes[out++] = (byte) ((a << 2) | (b >>> 4));
                if (out < bytes.length) bytes[out++] = (byte) ((b << 4) | (c >>> 2));
                if (out < bytes.length) bytes[out++] = (byte) ((c << 6) | d);
            }
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    /** Keeps the old raw field when an encoded field is absent or damaged. */
    private static void readEncodedText(Map<String, String> fields, String name) {
        String decoded = decodeText(fields.get(name + "64"), fields.get(name));
        if (decoded != null) {
            fields.put(name, decoded);
        }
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
            String figureName = decodeText(f.get("figureName64"), null);
            if (figureName != null) {
                try {
                    rebuilt.setRegionalFigure(new RegionalFigure(figureName,
                            RegionalFigure.Role.valueOf(f.get("figureRole"))));
                } catch (RuntimeException ignored) {
                    // Missing figures are deterministically filled by the restored engine.
                }
            }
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
            InsurgentCell cell = new InsurgentCell(
                    (int) readDouble(f, "fighters", 0.0), readDouble(f, "funding", 0.0));
            String factionId = decodeText(f.get("cellFaction64"), null);
            if (factionId != null) cell.setFactionId(factionId);
            region.setInsurgentCell(cell);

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
