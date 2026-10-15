package com.ccs.crisisdoctrine.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.Army;
import com.ccs.crisisdoctrine.model.CampaignMode;
import com.ccs.crisisdoctrine.model.CampaignScenario;
import com.ccs.crisisdoctrine.model.DiplomacyState;
import com.ccs.crisisdoctrine.model.Faction;
import com.ccs.crisisdoctrine.model.ForeignPower;
import com.ccs.crisisdoctrine.model.GameCommand;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.GameStatus;
import com.ccs.crisisdoctrine.model.Ideology;
import com.ccs.crisisdoctrine.model.InsurgentCell;
import com.ccs.crisisdoctrine.model.LeaderTrait;
import com.ccs.crisisdoctrine.model.LogEntry;
import com.ccs.crisisdoctrine.model.PolicyDecision;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.RepublicAction;
import com.ccs.crisisdoctrine.model.RepublicState;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Exercises consequences and persisted transitions through the director and real engine thread. */
public class RepublicanCampaignCoverageTest {
    private static final double EPS = 1e-8;

    @Test
    public void everyCrisis_canCompleteAllThreeStagesWithEachDecisionBranch() {
        String[] ids = {"strike", "corruption", "border"};
        RepublicAction[] choices = {RepublicAction.STORY_NEGOTIATE,
                RepublicAction.STORY_FORCE, RepublicAction.STORY_AID};
        for (int sequence = 0; sequence < ids.length; sequence++) {
            for (RepublicAction choice : choices) {
                Fixture fixture = new Fixture(CampaignScenario.STANDARD);
                fixture.state.storySequence = sequence;
                fixture.day = fixture.state.nextStoryDay;
                double originalOutput = fixture.north().getResourceOutput();
                fixture.director.onDay(fixture);
                assertNotNull(ids[sequence], fixture.state.story);
                assertEquals(ids[sequence], fixture.state.story.id);
                String region = fixture.state.story.regionId;
                Region affected = fixture.region(region);
                if (sequence == 0) assertTrue(affected.getResourceOutput() < originalOutput);
                for (int stage = 0; stage < 3; stage++) {
                    assertEquals(stage, fixture.state.story.stage);
                    assertTrue(fixture.state.story.awaitingChoice);
                    double treasuryBefore = fixture.treasury;
                    assertTrue(ids[sequence] + "/" + choice, fixture.director.act(fixture, choice, region));
                    assertEquals(treasuryBefore - choice.getCost(), fixture.treasury, EPS);
                    if (stage < 2) {
                        assertFalse(fixture.state.story.awaitingChoice);
                        double afterChoice = fixture.treasury;
                        assertFalse("waiting stage cannot be bought twice",
                                fixture.director.act(fixture, choice, region));
                        assertEquals(afterChoice, fixture.treasury, EPS);
                        fixture.day = fixture.state.story.dueDay;
                        fixture.director.onDay(fixture);
                    }
                }
                assertNull(fixture.state.story);
                assertEquals(1, fixture.state.completedStories);
                assertTrue(containsChronicle(fixture.state, "republic_chronicle_story_completed"));
                if (sequence == 0) assertEquals(originalOutput, affected.getResourceOutput(), EPS);
                assertTrue("next chain is delayed", fixture.state.nextStoryDay > fixture.day);
            }
        }
    }

    @Test
    public void ignoringEachCrisis_hasRecurringConsequencesAndKeepsHistoryBounded() {
        for (int sequence = 0; sequence < 3; sequence++) {
            Fixture fixture = new Fixture(CampaignScenario.STANDARD);
            fixture.state.storySequence = sequence;
            fixture.day = fixture.state.nextStoryDay;
            fixture.director.onDay(fixture);
            String region = fixture.state.story.regionId;
            double initialInsurgency = fixture.region(region).getInsurgentPresence();
            double initialTrust = fixture.advisor.getTrust();
            for (int i = 0; i < 200; i++) {
                fixture.day = fixture.state.story.dueDay;
                fixture.director.onDay(fixture);
            }
            assertTrue(fixture.state.story.awaitingChoice);
            assertEquals(0, fixture.state.story.stage);
            assertEquals(0, fixture.state.completedStories);
            assertTrue(fixture.region(region).getInsurgentPresence() > initialInsurgency);
            assertTrue(fixture.advisor.getTrust() < initialTrust);
            assertEquals(160, fixture.state.chronicle.size());
            assertEquals(120, fixture.state.history.size());
            assertTrue(fixture.state.briefing.size() <= 10);
            assertTrue(containsChronicle(fixture.state, "republic_chronicle_story_ignored"));
            assertEquals(fixture.day, fixture.state.history.get(119).day);
        }
    }

    @Test
    public void promises_rewardCompletionAndPenalizeOnlyOneMissedDeadline() {
        Fixture kept = new Fixture(CampaignScenario.STANDARD);
        startAndNegotiate(kept, 0);
        RepublicState.Promise promise = kept.state.promises.get(0);
        double loyalBefore = kept.state.figures.get(promise.regionId).loyalty;
        kept.region(promise.regionId).setPopulationSupport(promise.targetProgress);
        kept.director.onOrder(kept, PolicyDecision.HEARTS_AND_MINDS, promise.regionId);
        assertEquals(RepublicState.PromiseStatus.KEPT, promise.status);
        assertEquals(1, kept.state.keptPromises);
        assertTrue(kept.state.figures.get(promise.regionId).loyalty > loyalBefore);
        kept.day = promise.deadline + 20;
        kept.director.onDay(kept);
        assertEquals(1, kept.state.keptPromises);
        assertEquals(0, kept.state.brokenPromises);

        Fixture broken = new Fixture(CampaignScenario.STANDARD);
        startAndNegotiate(broken, 1);
        RepublicState.Promise missed = broken.state.promises.get(0);
        double trustBefore = broken.advisor.getTrust();
        double loyaltyBefore = broken.state.figures.get(missed.regionId).loyalty;
        broken.day = missed.deadline + 1;
        broken.director.onDay(broken);
        assertEquals(RepublicState.PromiseStatus.BROKEN, missed.status);
        assertEquals(1, broken.state.brokenPromises);
        assertTrue(broken.advisor.getTrust() < trustBefore);
        assertTrue(broken.state.figures.get(missed.regionId).loyalty < loyaltyBefore);
        broken.day++;
        broken.director.onDay(broken);
        assertEquals("missed promise cannot be penalized again", 1, broken.state.brokenPromises);
    }

    @Test
    public void settlements_haveDifferentCostsEffectsAndEligibilityIncludingZealotSponsor() {
        Fixture fixture = new Fixture(CampaignScenario.STANDARD);
        Faction faction = fixture.factions.get(0);
        String id = faction.getId();
        double cash = fixture.treasury;
        assertTrue(fixture.director.act(fixture, RepublicAction.CEASEFIRE, id));
        assertEquals(cash - RepublicAction.CEASEFIRE.getCost(), fixture.treasury, EPS);
        assertTrue(fixture.director.isCeasefireActive(id, fixture.day));
        assertFalse(fixture.director.act(fixture, RepublicAction.CEASEFIRE, id));
        fixture.day = fixture.state.settlements.get(id).ceasefireUntil + 1;
        fixture.director.onDay(fixture);
        assertFalse(fixture.director.isCeasefireActive(id, fixture.day));
        assertTrue(containsChronicle(fixture.state, "republic_chronicle_ceasefire_expired"));

        int fightersBefore = fixture.north().getInsurgentCell().getFighters();
        assertTrue(fixture.director.act(fixture, RepublicAction.AMNESTY, id));
        assertEquals((int) Math.floor(fightersBefore * .7),
                fixture.north().getInsurgentCell().getFighters());
        assertTrue(fixture.state.settlements.get(id).amnesty);
        assertFalse(fixture.director.act(fixture, RepublicAction.AMNESTY, id));
        fixture.director.onOrder(fixture, PolicyDecision.COUNTER_INSURGENCY_SWEEP, "north");
        assertFalse(fixture.state.settlements.get(id).amnesty);
        assertTrue(containsChronicle(fixture.state, "republic_chronicle_deal_broken"));

        faction.setHostility(25);
        double outputBefore = fixture.north().getResourceOutput();
        assertTrue(fixture.director.act(fixture, RepublicAction.AUTONOMY, id));
        assertTrue(fixture.director.isAutonomous(id));
        assertTrue(faction.isDefunct());
        assertEquals(0, fixture.north().getInsurgentCell().getFighters());
        assertEquals(outputBefore * .7, fixture.north().getResourceOutput(), EPS);
        assertFalse(fixture.director.act(fixture, RepublicAction.AUTONOMY, id));

        Fixture zealot = new Fixture(CampaignScenario.STANDARD);
        Faction extremist = new Faction("zealot", "faction_prefix_free", "Fire", "Leader",
                Ideology.ZEALOT, "north");
        extremist.setKnownLevel(Faction.INTEL_IDENTIFIED);
        extremist.setTreasury(300);
        zealot.factions.clear();
        zealot.factions.add(extremist);
        zealot.diplomacy.setSponsoredFaction(ForeignPower.RIVAL, extremist.getId());
        assertFalse(zealot.director.act(zealot, RepublicAction.CEASEFIRE, extremist.getId()));
        assertFalse(zealot.director.act(zealot, RepublicAction.AMNESTY, extremist.getId()));
        assertTrue("diplomacy can remove a sponsor even from hardliners",
                zealot.director.act(zealot, RepublicAction.CUT_SPONSOR, extremist.getId()));
        assertEquals(150, extremist.getTreasury(), EPS);
        assertNull(zealot.diplomacy.getSponsoredFaction(ForeignPower.RIVAL));
        assertTrue(zealot.director.isSponsorCut(extremist.getId()));
        assertFalse(zealot.director.act(zealot, RepublicAction.CUT_SPONSOR, extremist.getId()));
        zealot.diplomacy.setSponsoredFaction(ForeignPower.RIVAL, extremist.getId());
        zealot.day++;
        zealot.director.onDay(zealot);
        assertNull("sponsor cut survives a later attempted sponsorship",
                zealot.diplomacy.getSponsoredFaction(ForeignPower.RIVAL));
    }

    @Test
    public void allRecoveryActions_completeOncePerRegionWithVisibleTradeoffs() {
        Fixture fixture = new Fixture(CampaignScenario.AFTER_TRUCE);
        assertTrue(fixture.state.recoveryActive);
        fixture.north().setGarrison(new Army("test", 10, 0));
        double population = fixture.north().getPopulation();
        double corruption = fixture.north().getCorruption();
        double authority = fixture.advisor.getAuthority();
        for (Region region : fixture.regions) {
            for (RepublicAction action : recoveryActions()) {
                double cash = fixture.treasury;
                assertTrue(action.name(), fixture.director.act(fixture, action, region.getId()));
                assertEquals(cash - action.getCost() + (action == RepublicAction.DEMOBILIZE ? 50 : 0),
                        fixture.treasury, EPS);
                double after = fixture.treasury;
                assertFalse(fixture.director.act(fixture, action, region.getId()));
                assertEquals(after, fixture.treasury, EPS);
            }
        }
        assertEquals(100, fixture.state.recoveryProgress, EPS);
        assertEquals(8, fixture.state.recoveryActions.size());
        assertEquals(population * 1.04, fixture.north().getPopulation(), EPS);
        assertEquals(7, fixture.north().getGarrison().getUnitCount());
        assertTrue(fixture.north().getCorruption() < corruption);
        assertTrue(fixture.advisor.getAuthority() < authority);
        assertTrue(containsChronicle(fixture.state, "republic_chronicle_recovery_completed"));
        assertEquals("republic_legacy_rebuilt", fixture.state.getLegacyKey());
    }

    @Test
    public void eachScenario_hasDistinctStartAndAchievableObjectiveWithoutDoubleRewards() {
        for (CampaignScenario scenario : CampaignScenario.values()) {
            Fixture fixture = new Fixture(scenario);
            double treasury = fixture.treasury;
            double debt = fixture.debt;
            double authority = fixture.advisor.getAuthority();
            fixture.director.initialize(fixture);
            assertEquals("idempotent starting treasury", treasury, fixture.treasury, EPS);
            assertEquals("idempotent starting debt", debt, fixture.debt, EPS);
            assertEquals("idempotent starting authority", authority, fixture.advisor.getAuthority(), EPS);
            if (scenario == CampaignScenario.DEBT_CRISIS) assertEquals(1800, fixture.debt, EPS);
            if (scenario == CampaignScenario.COALITION_CRISIS) assertEquals(64, authority, EPS);
            if (scenario == CampaignScenario.BORDER_CRISIS) assertNotNull(
                    fixture.diplomacy.getSponsoredFaction(ForeignPower.RIVAL));
            if (scenario == CampaignScenario.AFTER_TRUCE) assertTrue(fixture.state.recoveryActive);

            fixture.state.nextStoryDay = Long.MAX_VALUE;
            for (Region region : fixture.regions) {
                region.setStability(80);
                region.setPopulationSupport(85);
                region.setInsurgentPresence(5);
                fixture.state.figures.get(region.getId()).loyalty = 80;
            }
            fixture.advisor.changeAuthority(90 - fixture.advisor.getAuthority());
            fixture.debt = 500;
            if (scenario == CampaignScenario.BORDER_CRISIS) {
                assertTrue(fixture.director.act(fixture, RepublicAction.CUT_SPONSOR,
                        fixture.factions.get(0).getId()));
            }
            if (scenario == CampaignScenario.AFTER_TRUCE) {
                for (Region region : fixture.regions) {
                    for (RepublicAction action : recoveryActions()) {
                        assertTrue(fixture.director.act(fixture, action, region.getId()));
                    }
                }
            }
            fixture.day = 1;
            fixture.director.onDay(fixture);
            assertTrue(scenario.name(), fixture.state.objectiveCompleted);
            assertEquals(100, fixture.state.objectiveProgress, EPS);
            int experience = fixture.advisor.getExperience();
            fixture.day++;
            fixture.director.onDay(fixture);
            assertEquals("completed scenario cannot grant XP twice", experience,
                    fixture.advisor.getExperience());
            assertTrue(containsChronicle(fixture.state, "republic_chronicle_objective"));
        }
    }

    @Test
    public void figureDecisions_retainTheirTradeoffsAndSameDayCooldown() {
        Fixture fixture = new Fixture(CampaignScenario.STANDARD);
        RepublicState.FigureStats figure = fixture.state.figures.get("north");
        double loyalty = figure.loyalty;
        double ambition = figure.ambition;
        assertTrue(fixture.director.act(fixture, RepublicAction.SUPPORT_FIGURE, "north"));
        assertTrue(figure.loyalty > loyalty);
        assertTrue(figure.ambition > ambition);
        double cash = fixture.treasury;
        assertFalse(fixture.director.act(fixture, RepublicAction.INVESTIGATE_FIGURE, "north"));
        assertEquals(cash, fixture.treasury, EPS);
        fixture.day++;
        fixture.north().setCorruption(60);
        assertTrue(fixture.director.act(fixture, RepublicAction.INVESTIGATE_FIGURE, "north"));
        assertEquals(45, fixture.north().getCorruption(), EPS);
        fixture.day++;
        assertTrue(fixture.director.act(fixture, RepublicAction.REPLACE_FIGURE, "north"));
        assertEquals(1, figure.replacements);
        assertEquals(68, figure.loyalty, EPS);
        assertEquals(48, figure.competence, EPS);
        assertEquals(25, figure.ambition, EPS);
    }

    @Test
    public void versionFourCampaign_reconnectsFactionCellsAndDefaultsNewSystems()
            throws InterruptedException {
        String oldSave = "version=4\nday=6\ntreasury=2000\nreserve=2\nnextArmy=3\napLeft=3\n"
                + "seed=485\nrngDraws=23\n"
                + "advisor=auth=70|trust=60|resolve=80|xp=0|perkPoints=0\n"
                + "faction=id=movement|prefix=faction_prefix_free|root=Old|leader=Leader"
                + "|ideology=SEPARATIST|home=north|hostility=30|intel=2|leaderAlive=true\n"
                + "region=id=north|name=North|terrain=PLAINS|x=100|y=100|pop=100|adj=south"
                + "|stab=65|pres=20|infra=50|corr=20|supp=60|res=60|fighters=100|funding=80|army=-\n"
                + "region=id=south|name=South|terrain=PLAINS|x=120|y=100|pop=100|adj=north"
                + "|stab=65|pres=20|infra=50|corr=20|supp=60|res=60|fighters=80|funding=70|army=-\n";
        try (EngineSession session = new EngineSession(GameEngine.fromSave(oldSave))) {
            GameState state = session.step(session.engine::startRestored);
            assertEquals(6, state.getDay());
            assertEquals(CampaignScenario.STANDARD, state.getRepublic().scenario);
            assertEquals(2, state.getRepublic().figures.size());
            assertEquals("movement", state.findRegion("north").getInsurgentCell().getFactionId());
            assertEquals("movement", state.findRegion("south").getInsurgentCell().getFactionId());
            assertNotNull(state.findRegion("north").getRegionalFigure());
            assertNotNull(state.findRegion("south").getRegionalFigure());
            assertNull(RepublicDirector.unavailableReason(state, RepublicAction.AMNESTY, "movement"));
            assertEquals(23, CampaignCodec.decode(session.saved.encode()).rngDraws);
            state = session.step(() -> session.engine.requestRepublicAction(RepublicAction.AMNESTY,
                    "movement"));
            assertEquals(70, state.findRegion("north").getInsurgentCell().getFighters());
            assertEquals(56, state.findRegion("south").getInsurgentCell().getFighters());
            assertTrue(state.getRepublic().settlements.get("movement").amnesty);
        }
    }

    @Test
    public void restoredCeasefire_suspendsFactionActionsAmbientRecruitmentAndOffensive()
            throws InterruptedException {
        CampaignCodec.CampaignSave save = phaseSave(0);
        save.day = 14; // The next day also attempts a scripted offensive.
        RepublicState.Settlement settlement = new RepublicState.Settlement();
        settlement.ceasefireUntil = 100;
        save.republic.settlements.put("movement", settlement);
        List<Region> regions = phaseRegions("movement", 60, 100, 100);
        Faction faction = phaseFaction("movement", "north");
        faction.setOrganization(80);
        faction.setTreasury(500);
        try (EngineSession session = new EngineSession(GameEngine.fromSave(CampaignCodec.encode(
                save, regions, Collections.singletonList(faction))))) {
            GameState before = session.step(session.engine::startRestored);
            GameState after = session.step(session.engine::requestNextDay);
            assertEquals(15, after.getDay());
            for (Region region : after.getRegions()) {
                Region old = before.findRegion(region.getId());
                assertEquals("movement", region.getInsurgentCell().getFactionId());
                assertEquals(old.getInsurgentCell().getFighters(), region.getInsurgentCell().getFighters());
                assertEquals(old.getInsurgentCell().getFunding(), region.getInsurgentCell().getFunding(), EPS);
                assertEquals(old.getInsurgentPresence(), region.getInsurgentPresence(), EPS);
            }
            assertEquals(before.findFaction("movement").getOrganization(),
                    after.findFaction("movement").getOrganization(), EPS);
            assertTrue("passive intel gathering continues during peace",
                    after.findFaction("movement").getIntelProgress()
                            > before.findFaction("movement").getIntelProgress());
            assertFalse(hasEvent(after, LogEntry.Kind.SCRIPT_OFFENSIVE));
            assertFalse(hasRecipePrefix(after, "faction_recruit"));
            assertFalse(hasRecipePrefix(after, "faction_entrench"));
            assertFalse(hasRecipePrefix(after, "faction_attack"));
        }
    }

    @Test
    public void restoredSettlement_preventsNeighbourSpreadFromEnteringProtectedRegion()
            throws InterruptedException {
        CampaignCodec.CampaignSave save = phaseSave(0);
        List<Region> regions = phaseRegions("movement", 10, 0, 10);
        regions.get(0).setInsurgentPresence(90);
        regions.get(0).getInsurgentCell().setFighters(100);
        regions.get(1).getInsurgentCell().setFactionId("protected");
        regions.get(2).getInsurgentCell().setFactionId("protected");
        RepublicState.Settlement settlement = new RepublicState.Settlement();
        settlement.ceasefireUntil = 100;
        save.republic.settlements.put("protected", settlement);
        List<Faction> factions = Arrays.asList(phaseFaction("movement", "north"),
                phaseFaction("protected", "south"));
        try (EngineSession session = new EngineSession(GameEngine.fromSave(CampaignCodec.encode(
                save, regions, factions)))) {
            session.step(session.engine::startRestored);
            GameState after = session.step(session.engine::requestNextDay);
            assertTrue(after.findRegion("north").getInsurgentPresence()
                    > SimulationRules.SPREAD_THRESHOLD);
            assertEquals(10, after.findRegion("south").getInsurgentPresence(), EPS);
            assertEquals(0, after.findRegion("south").getInsurgentCell().getFighters());
            assertFalse(hasEvent(after, LogEntry.Kind.SPREAD));
        }
        save.republic.settlements.clear();
        try (EngineSession control = new EngineSession(GameEngine.fromSave(CampaignCodec.encode(
                save, regions, factions)))) {
            control.step(control.engine::startRestored);
            GameState unprotected = control.step(control.engine::requestNextDay);
            assertEquals(5, unprotected.findRegion("south").getInsurgentCell().getFighters());
            assertTrue(hasEvent(unprotected, LogEntry.Kind.SPREAD));
        }
    }

    @Test
    public void restoredSponsorCut_blocksDiplomaticRandomAndAttritionFunding()
            throws InterruptedException {
        // Seed 4098 deterministically rolls the random "funding" event on its first day.
        CampaignCodec.CampaignSave cut = phaseSave(4098);
        cut.attritionActive = true;
        cut.attitudes.put(ForeignPower.RIVAL.name(), -80.0);
        cut.espionageNetworkDays = 9;
        cut.sponsorships.put(ForeignPower.RIVAL.name(), "movement");
        cut.exposedSponsors.add(ForeignPower.RIVAL.name());
        RepublicState.Settlement settlement = new RepublicState.Settlement();
        settlement.sponsorCut = true;
        cut.republic.settlements.put("movement", settlement);
        List<Region> regions = phaseRegions("movement", 30, 100, 10);
        Faction faction = phaseFaction("movement", "north");
        GameState cutState;
        try (EngineSession session = new EngineSession(GameEngine.fromSave(CampaignCodec.encode(
                cut, regions, Collections.singletonList(faction))))) {
            session.step(session.engine::startRestored);
            cutState = session.step(session.engine::requestNextDay);
            assertTrue(cutState.getRepublic().settlements.get("movement").sponsorCut);
            assertNull(cutState.getDiplomacy().getSponsoredFaction(ForeignPower.RIVAL));
            assertFalse(hasRecipePrefix(cutState, "funding"));
            for (Region region : cutState.getRegions()) {
                assertEquals("only domestic funding minus decay remains", 17.5,
                        region.getInsurgentCell().getFunding(), EPS);
            }
            assertEquals("no diplomacy sponsorship income", 300.8,
                    cutState.findFaction("movement").getTreasury(), EPS);
        }
        cut.republic.settlements.clear();
        try (EngineSession control = new EngineSession(GameEngine.fromSave(CampaignCodec.encode(
                cut, regions, Collections.singletonList(faction))))) {
            control.step(control.engine::startRestored);
            GameState funded = control.step(control.engine::requestNextDay);
            assertEquals("movement", funded.getDiplomacy().getSponsoredFaction(ForeignPower.RIVAL));
            assertTrue("control confirms the random funding branch executed", hasRecipePrefix(funded, "funding"));
            assertEquals("ambient + attrition + random foreign funding", 49.5,
                    funded.findRegion("north").getInsurgentCell().getFunding(), EPS);
            assertEquals("ambient + attrition without random event target", 19.5,
                    funded.findRegion("south").getInsurgentCell().getFunding(), EPS);
            assertEquals("rival's subversion and established espionage amplify funding", 12.96,
                    funded.findFaction("movement").getTreasury()
                            - cutState.findFaction("movement").getTreasury(), EPS);
        }
    }

    @Test
    public void quickCampaignDeadline_requiresTheSelectedScenarioObjective()
            throws InterruptedException {
        CampaignCodec.CampaignSave save = phaseSave(0);
        save.campaignMode = CampaignMode.QUICK;
        save.day = 39;
        save.treasury = 500;
        save.debt = 5000;
        save.republic.scenario = CampaignScenario.DEBT_CRISIS;
        List<Region> regions = phaseRegions(null, 10, 0, 0);
        try (EngineSession session = new EngineSession(GameEngine.fromSave(CampaignCodec.encode(
                save, regions, Collections.emptyList())))) {
            session.step(session.engine::startRestored);
            GameState failed = session.step(session.engine::requestNextDay);
            assertFalse(failed.getRepublic().objectiveCompleted);
            assertEquals(GameStatus.DEFEAT_OBJECTIVE, failed.getStatus());
            assertTrue(hasEvent(failed, LogEntry.Kind.DEFEAT_OBJECTIVE));
        }
        save.republic.objectiveCompleted = true;
        save.republic.objectiveProgress = 100;
        save.debt = 500;
        save.treasury = 5000;
        try (EngineSession session = new EngineSession(GameEngine.fromSave(CampaignCodec.encode(
                save, regions, Collections.emptyList())))) {
            session.step(session.engine::startRestored);
            GameState won = session.step(session.engine::requestNextDay);
            assertTrue(won.getRepublic().objectiveCompleted);
            assertTrue(won.getStatus().name().startsWith("VICTORY_"));
            assertFalse(hasEvent(won, LogEntry.Kind.DEFEAT_OBJECTIVE));
        }
    }

    @Test
    public void quickPacification_cannotBypassAnUnfinishedScenarioObjective()
            throws InterruptedException {
        CampaignCodec.CampaignSave save = phaseSave(0);
        save.campaignMode = CampaignMode.QUICK;
        save.day = 4;
        save.treasury = 500;
        save.debt = 5000;
        save.republic.scenario = CampaignScenario.DEBT_CRISIS;
        try (EngineSession session = new EngineSession(GameEngine.fromSave(CampaignCodec.encode(
                save, phaseRegions(null, 0, 0, 0), Collections.emptyList())))) {
            session.step(session.engine::startRestored);
            GameState pacified = session.step(session.engine::requestNextDay);
            assertFalse(pacified.getRepublic().objectiveCompleted);
            assertTrue(pacified.getNationalStabilityPercent() >= 60);
            assertEquals("pacification should open recovery until debt objective is fulfilled",
                    GameStatus.RUNNING, pacified.getStatus());
        }
    }

    @Test
    public void hundredDayCampaigns_acrossAllMapSizesPreserveRepublicProgressOnReload()
            throws InterruptedException {
        for (int size : new int[] {6, 9, 12}) {
            List<Region> world = WorldGenerator.generate(100 + size, size);
            for (Region region : world) {
                region.setStability(90);
                region.setPopulationSupport(85);
                region.setInfrastructure(80);
                region.setCorruption(10);
                region.setResourceOutput(95);
                region.setInsurgentPresence(4);
                region.setInsurgentCell(new InsurgentCell(0, 0));
            }
            CampaignCodec.CampaignSave save = new CampaignCodec.CampaignSave();
            save.advisor = new Advisor(95, 85, 85);
            save.treasury = 100000;
            save.actionPointsLeft = 3;
            save.armiesInReserve = 2;
            save.randomSeed = 100 + size;
            save.hasSeed = true;
            EngineSession session = new EngineSession(GameEngine.fromSave(CampaignCodec.encode(
                    save, world, Collections.emptyList())));
            int orders = 0;
            int answeredModals = 0;
            int reloads = 0;
            try {
                GameState snapshot = session.step(session.engine::startRestored);
                for (int turn = 0; turn < 100; turn++) {
                    GameEngine current = session.engine;
                    while (snapshot.hasBlockingChoice()) {
                        snapshot = snapshot.getPendingDilemma() != null
                                ? session.step(() -> current.resolveDilemma(0))
                                : session.step(() -> current.resolvePerkChoice(0));
                        answeredModals++;
                    }
                    RepublicState republic = snapshot.getRepublic();
                    if (republic.story != null && republic.story.awaitingChoice
                            && snapshot.getActionPointsLeft() > 0) {
                        String target = republic.story.regionId;
                        snapshot = session.step(() -> current.requestRepublicAction(
                                RepublicAction.STORY_AID, target));
                    }
                    if (snapshot.getActionPointsLeft() > 0) {
                        Region target = lowestSupport(snapshot);
                        double support = target.getPopulationSupport();
                        double treasuryBefore = snapshot.getTreasury();
                        String id = target.getId();
                        snapshot = session.step(() -> current.requestOrder(
                                new GameCommand(PolicyDecision.HEARTS_AND_MINDS, id)));
                        assertTrue("ordinary order must charge money", snapshot.getTreasury() < treasuryBefore);
                        assertTrue(snapshot.findRegion(id).getPopulationSupport() >= support);
                        orders++;
                    }
                    if (!snapshot.hasBlockingChoice() && snapshot.getActionPointsLeft() > 0) {
                        boolean usedRecovery = false;
                        for (Region target : snapshot.getRegions()) {
                            for (RepublicAction action : recoveryActions()) {
                                if (RepublicDirector.unavailableReason(snapshot, action, target.getId()) == null) {
                                    String id = target.getId();
                                    snapshot = session.step(() -> current.requestRepublicAction(action, id));
                                    usedRecovery = true;
                                    break;
                                }
                            }
                            if (usedRecovery) break;
                        }
                    }
                    while (snapshot.hasBlockingChoice()) {
                        snapshot = snapshot.getPendingDilemma() != null
                                ? session.step(() -> current.resolveDilemma(0))
                                : session.step(() -> current.resolvePerkChoice(0));
                        answeredModals++;
                    }
                    snapshot = session.step(session.engine::requestNextDay);
                    assertEquals(turn + 1, snapshot.getDay());
                    assertEquals("100-day fixture should stay playable", GameStatus.RUNNING, snapshot.getStatus());
                    assertTrue(snapshot.getRepublic().briefing.size() > 0);
                    if ((turn + 1) % 25 == 0) {
                        String encoded = session.saved.encode();
                        CampaignCodec.CampaignSave captured = CampaignCodec.decode(encoded);
                        assertEquals(snapshot.getRepublic().completedStories, captured.republic.completedStories);
                        assertEquals(snapshot.getRepublic().recoveryProgress, captured.republic.recoveryProgress, EPS);
                        assertEquals(snapshot.getRepublic().history.size(), captured.republic.history.size());
                        long day = snapshot.getDay();
                        RepublicState beforeReload = snapshot.getRepublic();
                        session.close();
                        session = new EngineSession(GameEngine.fromSave(encoded));
                        snapshot = session.step(session.engine::startRestored);
                        assertEquals(day, snapshot.getDay());
                        assertEquals(size, snapshot.getRegions().size());
                        assertEquals(beforeReload.completedStories, snapshot.getRepublic().completedStories);
                        assertEquals(beforeReload.recoveryActions, snapshot.getRepublic().recoveryActions);
                        assertEquals(beforeReload.recoveryProgress, snapshot.getRepublic().recoveryProgress, EPS);
                        assertEquals(captured.randomSeed, CampaignCodec.decode(session.saved.encode()).randomSeed);
                        assertEquals(captured.rngDraws, CampaignCodec.decode(session.saved.encode()).rngDraws);
                        reloads++;
                    }
                }
                assertEquals(100, snapshot.getDay());
                assertTrue("most turns issue an affordable ordinary order", orders >= 90);
                assertTrue("real dilemmas or perk offers must be resolved", answeredModals > 0);
                assertEquals(4, reloads);
                assertEquals("all authored crises reached their ending", 3,
                        snapshot.getRepublic().completedStories);
                assertTrue(snapshot.getRepublic().recoveryProgress > 0);
                assertTrue(snapshot.getRepublic().history.size() <= 120);
                assertTrue(snapshot.getRepublic().chronicle.size() <= 160);
                assertTrue(snapshot.getRepublic().changes.size() <= 32);
                assertEquals(size, snapshot.getRepublic().figures.size());
                assertFalse(snapshot.isCheatsUsed());
            } finally {
                session.close();
            }
        }
    }

    private static Region lowestSupport(GameState state) {
        Region selected = state.getRegions().get(0);
        for (Region region : state.getRegions()) {
            if (region.getPopulationSupport() < selected.getPopulationSupport()) selected = region;
        }
        return selected;
    }

    private static CampaignCodec.CampaignSave phaseSave(long seed) {
        CampaignCodec.CampaignSave save = new CampaignCodec.CampaignSave();
        save.advisor = new Advisor(95, 80, 85);
        save.treasury = 100000;
        save.armiesInReserve = 2;
        save.actionPointsLeft = 3;
        save.hasSeed = true;
        save.randomSeed = seed;
        save.republic.initialized = true;
        save.republic.nextStoryDay = Long.MAX_VALUE;
        for (ForeignPower power : ForeignPower.values()) save.attitudes.put(power.name(), 20.0);
        return save;
    }

    private static List<Region> phaseRegions(String faction, double presence, int fighters, double funding) {
        List<Region> regions = Arrays.asList(
                new Region("north", "North", Collections.singletonList("south")),
                new Region("south", "South", Arrays.asList("north", "east")),
                new Region("east", "East", Collections.singletonList("south")));
        for (Region region : regions) {
            region.setStability(90);
            region.setPopulationSupport(50);
            region.setInfrastructure(60);
            region.setCorruption(10);
            region.setResourceOutput(70);
            region.setInsurgentPresence(presence);
            region.setInsurgentCell(new InsurgentCell(fighters, funding));
            region.getInsurgentCell().setFactionId(faction);
        }
        return regions;
    }

    private static Faction phaseFaction(String id, String home) {
        Faction faction = new Faction(id, "faction_prefix_free", "Movement", "Leader",
                Ideology.SEPARATIST, home);
        faction.setKnownLevel(Faction.INTEL_IDENTIFIED);
        faction.setOrganization(0);
        faction.setTreasury(300);
        faction.setHostility(40);
        faction.setLeaderTrait(LeaderTrait.ORGANIZER);
        return faction;
    }

    private static boolean hasEvent(GameState state, LogEntry.Kind kind) {
        for (LogEntry event : state.getEvents()) if (event.getKind() == kind) return true;
        return false;
    }

    private static boolean hasRecipePrefix(GameState state, String prefix) {
        for (LogEntry event : state.getEvents()) {
            switch (event.getKind()) {
                case NARRATIVE_GRIM:
                case NARRATIVE_HOPEFUL:
                case NARRATIVE_NEUTRAL:
                case NARRATIVE_TENSE:
                    String[] args = event.getArgs();
                    if (args.length > 0 && args[0].startsWith(prefix)) return true;
                    break;
                default: break;
            }
        }
        return false;
    }

    private static List<RepublicAction> recoveryActions() {
        return Arrays.asList(RepublicAction.RETURN_REFUGEES, RepublicAction.DEMOBILIZE,
                RepublicAction.RESTORE_INSTITUTIONS, RepublicAction.LIFT_EMERGENCY);
    }

    private static void startAndNegotiate(Fixture fixture, int sequence) {
        fixture.state.storySequence = sequence;
        fixture.day = fixture.state.nextStoryDay;
        fixture.director.onDay(fixture);
        assertTrue(fixture.director.act(fixture, RepublicAction.STORY_NEGOTIATE,
                fixture.state.story.regionId));
        assertEquals(1, fixture.state.promises.size());
    }

    private static boolean containsChronicle(RepublicState state, String key) {
        for (RepublicState.ChronicleEntry entry : state.chronicle) if (key.equals(entry.key)) return true;
        return false;
    }

    private static final class Fixture implements RepublicDirector.World {
        final List<Region> regions = new ArrayList<>();
        final List<Faction> factions = new ArrayList<>();
        final Advisor advisor = new Advisor(80, 70, 70);
        final DiplomacyState diplomacy = new DiplomacyState();
        final RepublicState state;
        final RepublicDirector director;
        long day;
        double treasury = 100000;
        double debt;
        Fixture(CampaignScenario scenario) {
            regions.add(new Region("north", "North", Collections.singletonList("south")));
            regions.add(new Region("south", "South", Collections.singletonList("north")));
            for (Region region : regions) {
                region.setStability(65);
                region.setPopulationSupport(55);
                region.setInfrastructure(50);
                region.setCorruption(35);
                region.setResourceOutput(60);
                region.setInsurgentPresence(20);
                region.setInsurgentCell(new InsurgentCell(100, 100));
                region.getInsurgentCell().setFactionId("movement");
            }
            Faction faction = new Faction("movement", "faction_prefix_free", "Movement", "Leader",
                    Ideology.SEPARATIST, "north");
            faction.setLeaderTrait(LeaderTrait.ORGANIZER);
            faction.setKnownLevel(Faction.INTEL_IDENTIFIED);
            faction.setHostility(35);
            factions.add(faction);
            state = new RepublicState(scenario);
            director = new RepublicDirector(state);
            director.initialize(this);
        }
        Region north() { return regions.get(0); }
        Region region(String id) {
            for (Region region : regions) if (id.equals(region.getId())) return region;
            throw new AssertionError(id);
        }
        public List<Region> regions() { return regions; }
        public List<Faction> factions() { return factions; }
        public Advisor advisor() { return advisor; }
        public long day() { return day; }
        public double treasury() { return treasury; }
        public double debt() { return debt; }
        public DiplomacyState diplomacy() { return diplomacy; }
        public boolean spend(double amount) {
            if (amount < 0 || treasury < amount) return false;
            treasury -= amount;
            return true;
        }
        public void addTreasury(double amount) { treasury = Math.max(0, treasury + amount); }
        public void addDebt(double amount) { debt = Math.max(0, debt + amount); }
    }

    private static final class EngineSession implements AutoCloseable {
        final GameEngine engine;
        final BlockingQueue<GameState> states = new LinkedBlockingQueue<>();
        final BlockingQueue<GameEngine.SaveData> saves = new LinkedBlockingQueue<>();
        GameEngine.SaveData saved;
        EngineSession(GameEngine engine) {
            this.engine = engine;
            engine.setListener(states::add);
            engine.setSaveSink(saves::add);
        }
        GameState step(Runnable action) throws InterruptedException {
            action.run();
            GameState state = states.poll(5, TimeUnit.SECONDS);
            assertNotNull("simulation step did not publish", state);
            if (state.getStatus() == GameStatus.RUNNING) {
                saved = saves.poll(5, TimeUnit.SECONDS);
                assertNotNull("simulation step did not capture autosave", saved);
            }
            return state;
        }
        public void close() { engine.shutdown(); }
    }
}
