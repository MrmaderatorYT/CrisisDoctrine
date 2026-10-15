package com.ccs.crisisdoctrine.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.BudgetPosture;
import com.ccs.crisisdoctrine.model.CampaignScenario;
import com.ccs.crisisdoctrine.model.CheatState;
import com.ccs.crisisdoctrine.model.DiplomacyState;
import com.ccs.crisisdoctrine.model.DoctrineState;
import com.ccs.crisisdoctrine.model.Faction;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.GameStatus;
import com.ccs.crisisdoctrine.model.Ideology;
import com.ccs.crisisdoctrine.model.Pressure;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.RegionalFigure;
import com.ccs.crisisdoctrine.model.RepublicState;
import com.ccs.crisisdoctrine.model.Terrain;

import org.junit.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Save migrations run on a plain JVM so a schema change cannot strand an active campaign. */
public class CampaignCodecTest {

    @Test
    public void formatOne_positionalRecordsRemainReadable() {
        CampaignCodec.CampaignSave saved = CampaignCodec.decode("version=1\n"
                + "day=7\nadvisor=62|51|70|20|0\n"
                + "region=north|73|28|42|16|66|54|3|19|12|-\n");

        assertEquals(7, saved.day);
        assertEquals(62, saved.advisor.getAuthority(), 0.0);
        assertEquals("73", saved.regionStates.get("north").get("stab"));
        assertFalse(saved.hasSeed);
        assertNotNull(saved.republic);
        assertEquals(new RepublicState().scenario, saved.republic.scenario);
    }

    @Test
    public void formatFour_preservesRandomStreamAndWorldGeometry() {
        CampaignCodec.CampaignSave saved = CampaignCodec.decode("version=4\n"
                + "seed=-8294629270460101030\nrngDraws=461\n"
                + "advisor=auth=62|trust=51|resolve=70|xp=20|perkPoints=0\n"
                + "region=id=north|name=region_north|terrain=HILLS|x=90|y=45|pop=180"
                + "|adj=south|hub=true|cut=south:4|portClosed=2|escort=6\n");

        assertTrue(saved.hasSeed);
        assertEquals(-8294629270460101030L, saved.randomSeed);
        assertEquals(461, saved.rngDraws);
        List<Region> world = CampaignCodec.rebuildWorld(saved);
        assertNotNull(world);
        assertEquals("region_north", world.get(0).getNameKey());
        assertEquals(Terrain.HILLS, world.get(0).getTerrain());
        assertEquals(4, world.get(0).getRouteStatus().get("south").intValue());
        assertEquals(new RepublicState().scenario, saved.republic.scenario);
    }

    @Test
    public void arbitraryDisplayNames_doNotSplitSaveRecords() {
        String regionName = "Північ | name=інше\nversion=999\n = ; : , 😀";
        String rootName = "Союз|leader=підміна\nregion=чужий";
        String leaderName = "Ірина = \"Мир\";\nКоваленко";
        Region region = new Region("north", regionName, Collections.emptyList(),
                Terrain.PLAINS, 13, 17, 90);
        region.setRegionalFigure(new RegionalFigure(leaderName, RegionalFigure.Role.BROKER));
        Faction faction = new Faction("movement", "faction_prefix_free", rootName,
                leaderName, Ideology.SEPARATIST, "north");
        region.getInsurgentCell().setFactionId(faction.getId());
        region.getInsurgentCell().setFighters(25);

        CampaignCodec.CampaignSave decoded = CampaignCodec.decode(CampaignCodec.encode(
                minimalSave(), Collections.singletonList(region),
                Collections.singletonList(faction)));
        assertEquals(1, decoded.regionStates.size());
        assertEquals(1, decoded.factionStates.size());
        assertEquals(regionName, CampaignCodec.rebuildWorld(decoded).get(0).getNameKey());
        assertEquals(leaderName, CampaignCodec.rebuildWorld(decoded).get(0)
                .getRegionalFigure().getName());
        assertEquals(RegionalFigure.Role.BROKER, CampaignCodec.rebuildWorld(decoded).get(0)
                .getRegionalFigure().getRole());
        Map<String, Faction> factions = CampaignCodec.rebuildFactions(decoded);
        assertEquals(rootName, factions.get("movement").getRootName());
        assertEquals(leaderName, factions.get("movement").getLeaderName());
        Map<String, Region> rebuilt = new LinkedHashMap<>();
        Region restored = CampaignCodec.rebuildWorld(decoded).get(0);
        rebuilt.put(restored.getId(), restored);
        CampaignCodec.applyRegionStates(decoded, rebuilt);
        assertEquals("movement", restored.getInsurgentCell().getFactionId());
        assertEquals(25, restored.getInsurgentCell().getFighters());
    }

    @Test
    public void livingRepublic_roundTripPreservesEverySystemAndTextArgument() {
        CampaignCodec.CampaignSave save = minimalSave();
        RepublicState r = new RepublicState(CampaignScenario.COALITION_CRISIS);
        save.republic = r;
        r.initialized = true;
        r.nextStoryDay = Long.MAX_VALUE - 2;
        r.storySequence = 13;
        r.recoveryActive = true;
        r.recoveryProgress = 73.25;
        r.completedStories = 11;
        r.keptPromises = 7;
        r.brokenPromises = 3;
        r.objectiveCompleted = true;
        r.objectiveProgress = 100.0;
        r.recoveryActions.add("north|=;\n/REBUILD");

        r.story = new RepublicState.Story();
        r.story.id = "strike";
        r.story.regionId = "north";
        r.story.stage = 2;
        r.story.dueDay = 37;
        r.story.branch = "dialogue|=\nкомпроміс";
        r.story.awaitingChoice = false;
        r.story.lostOutput = 16.125;

        RepublicState.Promise promise = new RepublicState.Promise();
        promise.id = "roads-1";
        promise.regionId = "north";
        promise.deadline = 42;
        promise.status = RepublicState.PromiseStatus.KEPT;
        promise.objective = "republic_promise_roads";
        promise.targetProgress = 3;
        promise.progress = 3;
        r.promises.add(promise);

        RepublicState.FigureStats figure = new RepublicState.FigureStats();
        figure.loyalty = 38.125;
        figure.competence = 91.75;
        figure.ambition = 72.5;
        figure.lastActionDay = 34;
        figure.replacements = 2;
        r.figures.put("north", figure);

        RepublicState.Settlement settlement = new RepublicState.Settlement();
        settlement.ceasefireUntil = 43;
        settlement.autonomous = true;
        settlement.amnesty = true;
        settlement.sponsorCut = true;
        settlement.agreementDay = 29;
        r.settlements.put("movement", settlement);

        String[] args = {"Північ | = ; : ,\nМир 😀", "", null, " ", "-"};
        r.chronicle.add(new RepublicState.ChronicleEntry(23, "republic_chronicle_story", args));
        r.history.add(new RepublicState.HistoryPoint(23, 64.5, 72.75, -321.125, 981.25));
        r.briefing.add(new RepublicState.BriefingItem("republic_briefing_budget", args));
        r.changes.add(new RepublicState.BriefingItem("republic_change_support", args));

        String encoded = CampaignCodec.encode(save, Collections.emptyList(), Collections.emptyList());
        CampaignCodec.CampaignSave decoded = CampaignCodec.decode(encoded);
        RepublicState actual = decoded.republic;
        assertEquals(r.scenario, actual.scenario);
        assertEquals(r.initialized, actual.initialized);
        assertEquals(r.nextStoryDay, actual.nextStoryDay);
        assertEquals(r.storySequence, actual.storySequence);
        assertEquals(r.recoveryActive, actual.recoveryActive);
        assertEquals(r.recoveryProgress, actual.recoveryProgress, 0.0);
        assertEquals(r.completedStories, actual.completedStories);
        assertEquals(r.keptPromises, actual.keptPromises);
        assertEquals(r.brokenPromises, actual.brokenPromises);
        assertEquals(r.objectiveCompleted, actual.objectiveCompleted);
        assertEquals(r.objectiveProgress, actual.objectiveProgress, 0.0);
        assertEquals(r.recoveryActions, actual.recoveryActions);
        assertEquals(r.story.id, actual.story.id);
        assertEquals(r.story.regionId, actual.story.regionId);
        assertEquals(r.story.stage, actual.story.stage);
        assertEquals(r.story.dueDay, actual.story.dueDay);
        assertEquals(r.story.branch, actual.story.branch);
        assertEquals(r.story.awaitingChoice, actual.story.awaitingChoice);
        assertEquals(r.story.lostOutput, actual.story.lostOutput, 0.0);
        assertEquals(promise.id, actual.promises.get(0).id);
        assertEquals(promise.regionId, actual.promises.get(0).regionId);
        assertEquals(promise.deadline, actual.promises.get(0).deadline);
        assertEquals(promise.status, actual.promises.get(0).status);
        assertEquals(promise.objective, actual.promises.get(0).objective);
        assertEquals(promise.targetProgress, actual.promises.get(0).targetProgress, 0.0);
        assertEquals(promise.progress, actual.promises.get(0).progress, 0.0);
        RepublicState.FigureStats actualFigure = actual.figures.get("north");
        assertEquals(figure.loyalty, actualFigure.loyalty, 0.0);
        assertEquals(figure.competence, actualFigure.competence, 0.0);
        assertEquals(figure.ambition, actualFigure.ambition, 0.0);
        assertEquals(figure.lastActionDay, actualFigure.lastActionDay);
        assertEquals(figure.replacements, actualFigure.replacements);
        RepublicState.Settlement actualSettlement = actual.settlements.get("movement");
        assertEquals(settlement.ceasefireUntil, actualSettlement.ceasefireUntil);
        assertEquals(settlement.autonomous, actualSettlement.autonomous);
        assertEquals(settlement.amnesty, actualSettlement.amnesty);
        assertEquals(settlement.sponsorCut, actualSettlement.sponsorCut);
        assertEquals(settlement.agreementDay, actualSettlement.agreementDay);
        assertEquals(23, actual.chronicle.get(0).day);
        assertEquals(r.chronicle.get(0).key, actual.chronicle.get(0).key);
        assertArrayEquals(args, actual.chronicle.get(0).args);
        assertArrayEquals(args, actual.briefing.get(0).args);
        assertArrayEquals(args, actual.changes.get(0).args);
        assertEquals(23, actual.history.get(0).day);
        assertEquals(64.5, actual.history.get(0).authority, 0.0);
        assertEquals(72.75, actual.history.get(0).stability, 0.0);
        assertEquals(-321.125, actual.history.get(0).treasury, 0.0);
        assertEquals(981.25, actual.history.get(0).debt, 0.0);
        assertEquals(save.randomSeed, decoded.randomSeed);
        assertEquals(save.rngDraws, decoded.rngDraws);
        assertEquals("round-trip encoding must be stable", encoded,
                CampaignCodec.encode(decoded, Collections.emptyList(), Collections.emptyList()));
    }

    @Test
    public void malformedOptionalRepublicFields_doNotDiscardTheCampaign() {
        String baseline = CampaignCodec.encode(minimalSave(), Collections.emptyList(),
                Collections.emptyList());
        CampaignCodec.CampaignSave saved = CampaignCodec.decode(baseline
                + "republic=scenario=FUTURE_SCENARIO|nextStoryDay=not-a-day|recoveryProgress=NaN\n"
                + "republicFigure=region64=bm9ydGg=|loyalty=Infinity|lastAction=bad\n"
                + "republicBriefing=key64=%%%%|argCount=2147483647\n"
                + "republicPromise=id64=%%%%|region64=bm9ydGg=|objective64=abc=\n");
        assertEquals(CampaignScenario.STANDARD, saved.republic.scenario);
        assertEquals(2, saved.republic.nextStoryDay);
        assertEquals(0, saved.republic.recoveryProgress, 0.0);
        assertEquals(50, saved.republic.figures.get("north").loyalty, 0.0);
        assertEquals(-1, saved.republic.figures.get("north").lastActionDay);
        assertTrue(saved.republic.briefing.isEmpty());
        assertTrue(saved.republic.promises.isEmpty());
        assertEquals(62, saved.advisor.getAuthority(), 0.0);
    }

    @Test
    public void gameSnapshot_detachesNestedRepublicStateInBothDirections() {
        RepublicState source = new RepublicState(CampaignScenario.BORDER_CRISIS);
        source.story = new RepublicState.Story();
        source.story.id = "border";
        source.story.branch = "diplomacy";
        RepublicState.FigureStats figure = new RepublicState.FigureStats();
        figure.loyalty = 73;
        source.figures.put("north", figure);
        source.briefing.add(new RepublicState.BriefingItem("notice", "before"));
        GameState snapshot = new GameState(1, 1000, 2, Collections.emptyList(),
                Collections.emptyList(), new Advisor(60, 60, 60), 3, GameStatus.RUNNING,
                null, null, 10, new DoctrineState(), 0, BudgetPosture.BALANCED, true,
                new DiplomacyState(), 1, CheatState.OFF, false, Pressure.NONE,
                source, Collections.emptyList());

        source.story.branch = "force";
        source.figures.get("north").loyalty = 0;
        source.briefing.get(0).args[0] = "after";
        RepublicState firstRead = snapshot.getRepublic();
        assertEquals("diplomacy", firstRead.story.branch);
        assertEquals(73, firstRead.figures.get("north").loyalty, 0.0);
        assertEquals("before", firstRead.briefing.get(0).args[0]);
        firstRead.story.branch = "tampered";
        firstRead.figures.clear();
        firstRead.briefing.get(0).args[0] = "tampered";
        assertEquals("diplomacy", snapshot.getRepublic().story.branch);
        assertEquals(73, snapshot.getRepublic().figures.get("north").loyalty, 0.0);
        assertEquals("before", snapshot.getRepublic().briefing.get(0).args[0]);
    }

    @Test(expected = IllegalArgumentException.class)
    public void futureVersion_isRefusedWithoutPretendingMigrationSucceeded() {
        CampaignCodec.decode("version=999\nadvisor=60|60|60|0|0\n");
    }

    private static CampaignCodec.CampaignSave minimalSave() {
        CampaignCodec.CampaignSave save = new CampaignCodec.CampaignSave();
        save.advisor = new Advisor(62, 51, 70);
        save.randomSeed = -8294629270460101030L;
        save.rngDraws = 461;
        return save;
    }
}
