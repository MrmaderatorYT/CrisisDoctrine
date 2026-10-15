package com.ccs.crisisdoctrine.engine;

import com.ccs.crisisdoctrine.model.Advisor;
import com.ccs.crisisdoctrine.model.CampaignScenario;
import com.ccs.crisisdoctrine.model.DiplomacyState;
import com.ccs.crisisdoctrine.model.Faction;
import com.ccs.crisisdoctrine.model.ForeignPower;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.Ideology;
import com.ccs.crisisdoctrine.model.InsurgentCell;
import com.ccs.crisisdoctrine.model.LeaderTrait;
import com.ccs.crisisdoctrine.model.PolicyDecision;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.RegionalFigure;
import com.ccs.crisisdoctrine.model.RepublicAction;
import com.ccs.crisisdoctrine.model.RepublicState;
import com.ccs.crisisdoctrine.model.RepublicState.BriefingItem;
import com.ccs.crisisdoctrine.model.RepublicState.ChronicleEntry;
import com.ccs.crisisdoctrine.model.RepublicState.FigureStats;
import com.ccs.crisisdoctrine.model.RepublicState.HistoryPoint;
import com.ccs.crisisdoctrine.model.RepublicState.Promise;
import com.ccs.crisisdoctrine.model.RepublicState.PromiseStatus;
import com.ccs.crisisdoctrine.model.RepublicState.Settlement;
import com.ccs.crisisdoctrine.model.RepublicState.Story;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Deterministic political simulation. Resource keys cross the engine/UI boundary, never prose. */
public final class RepublicDirector {
    public interface World {
        List<Region> regions();
        List<Faction> factions();
        Advisor advisor();
        long day();
        double treasury();
        double debt();
        /** Must charge the exact amount atomically and return false if unaffordable. */
        boolean spend(double amount);
        void addTreasury(double amount);
        void addDebt(double amount);
        DiplomacyState diplomacy();
    }

    private static final int HISTORY_LIMIT = 120;
    private static final int CHRONICLE_LIMIT = 160;
    private static final String[] STORIES = {"strike", "corruption", "border"};
    private final RepublicState state;

    public RepublicDirector(RepublicState state) { this.state = Objects.requireNonNull(state); }
    public static double actionCost(RepublicAction action) { return action.getCost(); }

    /** Idempotent: restoring a save can never award a scenario's starting money twice. */
    public void initialize(World world) {
        ensureFigures(world);
        if (state.initialized) return;
        state.initialized = true;
        if (state.scenario == null) state.scenario = CampaignScenario.STANDARD;
        switch (state.scenario) {
            case DEBT_CRISIS:
                world.addTreasury(-Math.min(world.treasury() * .65, 1700));
                world.addDebt(1800);
                world.advisor().changeAuthority(-5);
                world.diplomacy().changeAttitude(ForeignPower.TRADER, -20);
                break;
            case COALITION_CRISIS:
                world.advisor().changeAuthority(-16);
                world.advisor().changeTrust(-8);
                for (FigureStats f : state.figures.values()) {
                    f.loyalty = clamp(f.loyalty - 18);
                    f.ambition = clamp(f.ambition + 15);
                }
                for (Region r : world.regions()) r.setStability(r.getStability() - 5);
                break;
            case BORDER_CRISIS:
                world.diplomacy().changeAttitude(ForeignPower.RIVAL, -65);
                if (!world.factions().isEmpty()) {
                    Faction faction = world.factions().get(0);
                    faction.setTreasury(faction.getTreasury() + 300);
                    faction.setKnownLevel(Math.max(Faction.INTEL_IDENTIFIED, faction.getKnownLevel()));
                    faction.setHostility(faction.getHostility() + 10);
                    world.diplomacy().setSponsoredFaction(ForeignPower.RIVAL, faction.getId());
                    world.diplomacy().exposeSponsorship(ForeignPower.RIVAL);
                }
                for (Region r : world.regions()) r.setInsurgentPresence(r.getInsurgentPresence() + 5);
                cutFirstRoute(world, riskiestRegion(world, "border"), 6);
                break;
            case AFTER_TRUCE:
                for (Region r : world.regions()) {
                    r.setInsurgentPresence(Math.min(r.getInsurgentPresence(), 12));
                    r.getInsurgentCell().setFighters(r.getInsurgentCell().getFighters() / 2);
                    r.setInfrastructure(r.getInfrastructure() - 10);
                    r.setCorruption(r.getCorruption() + 8);
                }
                for (Faction f : world.factions()) {
                    f.setHostility(35);
                    Settlement settlement = settlement(f.getId());
                    settlement.ceasefireUntil = world.day() + 20;
                    settlement.agreementDay = world.day();
                }
                startRecovery(world);
                break;
            case STANDARD: break;
        }
        state.nextStoryDay = Math.max(state.nextStoryDay, world.day() + 2);
        log(world, "republic_chronicle_scenario", state.scenario.getNameKey());
        recordHistory(world);
        updateBriefing(world);
    }

    /** Also handles worlds from older saves that lack per-figure stats. */
    public void ensureFigures(World world) {
        for (Region r : world.regions()) {
            if (r.getRegionalFigure() == null) {
                Rng identity = new Rng(r.getId().hashCode() * 31L + 104729);
                RegionalFigure.Role[] roles = RegionalFigure.Role.values();
                r.setRegionalFigure(new RegionalFigure(NameForge.personName(identity),
                        roles[identity.nextInt(roles.length)]));
            }
            if (state.figures.containsKey(r.getId())) continue;
            FigureStats figure = new FigureStats();
            figure.loyalty = clamp(72 - r.getCorruption() * .28);
            figure.competence = clamp(42 + r.getInfrastructure() * .3);
            figure.ambition = clamp(27 + r.getPopulationSupport() * .22);
            state.figures.put(r.getId(), figure);
        }
    }

    public boolean isCeasefireActive(String factionId, long day) {
        Settlement s = state.settlements.get(factionId);
        return s != null && (s.autonomous || day <= s.ceasefireUntil && s.ceasefireUntil > 0);
    }
    public boolean isAutonomous(String factionId) {
        Settlement s = state.settlements.get(factionId);
        return s != null && s.autonomous;
    }
    public boolean isSponsorCut(String factionId) {
        Settlement s = state.settlements.get(factionId);
        return s != null && s.sponsorCut;
    }

    /** One call per simulation day, after ordinary phases and before end-state evaluation. */
    public void onDay(World world) {
        ensureFigures(world);
        updateFigures(world);
        updateSettlements(world);
        updatePromises(world);
        if (!state.recoveryActive && average(world, 0) >= 70 && average(world, 1) <= 15) {
            startRecovery(world);
        }
        updateStory(world);
        // A delayed branch can itself deliver a promised improvement on its deadline.
        updatePromises(world);
        updateObjective(world);
        recordHistory(world);
        updateBriefing(world);
    }

    /** Root may call this at its campaign victory threshold. Reconstruction remains playable. */
    public void startRecovery(World world) {
        if (state.recoveryActive) return;
        state.recoveryActive = true;
        log(world, "republic_chronicle_recovery_started");
    }

    /** Actual issued orders change loyalties and count toward explicit promises. */
    public void onOrder(World world, PolicyDecision decision, String regionId) {
        Region region = findRegion(world, regionId);
        if (region == null) return;
        ensureFigures(world);
        FigureStats figure = state.figures.get(regionId);
        switch (decision) {
            case FUND_INFRASTRUCTURE:
            case HEARTS_AND_MINDS:
            case REPAIR_TRANSPORT:
                figure.loyalty = clamp(figure.loyalty + 3);
                figure.competence = clamp(figure.competence + .6);
                break;
            case ANTI_CORRUPTION_CAMPAIGN:
                figure.ambition = clamp(figure.ambition - 5);
                figure.loyalty = clamp(figure.loyalty - (region.getCorruption() > 40 ? 2 : 5));
                break;
            case COUNTER_INSURGENCY_SWEEP:
                breakDeal(world, region);
                figure.loyalty = clamp(figure.loyalty - 2);
                break;
            case WITHDRAW_ARMY:
                figure.loyalty = clamp(figure.loyalty - 2);
                break;
            default: break;
        }
        updatePromises(world);
        updateObjective(world);
    }

    /** Read-only counterpart used by both the engine and UI: a null refusal means legal. */
    public String unavailableReason(World world, RepublicAction action, String targetId) {
        if (action == null) return "republic_unavailable_target";
        if (world.treasury() < action.getCost()) return "republic_unavailable_treasury";
        if (action.isStory()) {
            if (state.story == null || !state.story.awaitingChoice) return "republic_unavailable_story_wait";
            return state.story.regionId.equals(targetId) ? null : "republic_unavailable_target";
        }
        if (action.isFigure()) {
            FigureStats figure = state.figures.get(targetId);
            if (figure == null || findRegion(world, targetId) == null) return "republic_unavailable_target";
            return figure.lastActionDay == world.day() ? "republic_unavailable_figure_busy" : null;
        }
        if (action.isNegotiation()) {
            Faction faction = findFaction(world, targetId);
            if (faction == null) return "republic_unavailable_target";
            if (faction.getKnownLevel() < Faction.INTEL_IDENTIFIED) return "republic_unavailable_intel";
            Settlement s = state.settlements.get(targetId);
            if (action == RepublicAction.CUT_SPONSOR) {
                if (s != null && s.sponsorCut) return "republic_unavailable_action_done";
                if (!hasSponsor(world, targetId)) return "republic_unavailable_no_sponsor";
                return null;
            }
            if (faction.isDefunct() || s != null && s.autonomous) return "republic_unavailable_deal_active";
            if (!faction.canNegotiate()) return "republic_unavailable_hardliners";
            if (action == RepublicAction.CEASEFIRE) {
                if (isCeasefireActive(targetId, world.day())) return "republic_unavailable_deal_active";
                if (faction.getHostility() > negotiationThreshold(faction)) return "republic_unavailable_hostility";
            }
            if (action == RepublicAction.AMNESTY) {
                if (s != null && s.amnesty) return "republic_unavailable_action_done";
                if (world.advisor().getTrust() < 30) return "republic_unavailable_trust";
            }
            if (action == RepublicAction.AUTONOMY) {
                if (faction.getIdeology() != Ideology.SEPARATIST && faction.getIdeology() != Ideology.WARLORD) {
                    return "republic_unavailable_autonomy";
                }
                if (world.advisor().getAuthority() < 35) return "republic_unavailable_authority";
                if (faction.getHostility() > negotiationThreshold(faction) + 10) return "republic_unavailable_hostility";
            }
            return null;
        }
        Region region = findRegion(world, targetId);
        if (region == null) return "republic_unavailable_target";
        if (!state.recoveryActive) return "republic_unavailable_recovery";
        if (state.recoveryActions.contains(action.name() + ":" + targetId)) return "republic_unavailable_action_done";
        if (region.getInsurgentPresence() > 30) return "republic_unavailable_security";
        if (action == RepublicAction.RETURN_REFUGEES && region.getInfrastructure() < 30) {
            return "republic_unavailable_infrastructure";
        }
        return null;
    }

    public static String unavailableReason(GameState snapshot, RepublicAction action, String targetId) {
        if (snapshot == null) return "republic_unavailable_target";
        return new RepublicDirector(snapshot.getRepublic()).unavailableReason(new World() {
            public List<Region> regions() { return snapshot.getRegions(); }
            public List<Faction> factions() { return snapshot.getFactions(); }
            public Advisor advisor() { return snapshot.getAdvisor(); }
            public long day() { return snapshot.getDay(); }
            public double treasury() { return snapshot.getTreasury(); }
            public double debt() { return snapshot.getDebt(); }
            public DiplomacyState diplomacy() { return snapshot.getDiplomacy(); }
            public boolean spend(double amount) { throw new UnsupportedOperationException("read-only"); }
            public void addTreasury(double amount) { throw new UnsupportedOperationException("read-only"); }
            public void addDebt(double amount) { throw new UnsupportedOperationException("read-only"); }
        }, action, targetId);
    }

    public boolean act(World world, RepublicAction action, String targetId) {
        if (unavailableReason(world, action, targetId) != null || !world.spend(action.getCost())) return false;
        if (action.isStory()) resolveStory(world, action);
        else if (action.isFigure()) manageFigure(world, action, targetId);
        else if (action.isNegotiation()) negotiate(world, action, targetId);
        else recover(world, action, targetId);
        log(world, "republic_chronicle_action", action.getNameKey(), targetId);
        updatePromises(world);
        updateObjective(world);
        recordHistory(world);
        updateBriefing(world);
        return true;
    }

    private void manageFigure(World world, RepublicAction action, String regionId) {
        Region r = findRegion(world, regionId);
        FigureStats f = state.figures.get(regionId);
        f.lastActionDay = world.day();
        switch (action) {
            case SUPPORT_FIGURE:
                f.loyalty = clamp(f.loyalty + 12);
                f.competence = clamp(f.competence + 2);
                f.ambition = clamp(f.ambition + 4);
                r.setPopulationSupport(r.getPopulationSupport() + 3);
                break;
            case INVESTIGATE_FIGURE:
                boolean evidence = r.getCorruption() >= 35;
                r.setCorruption(r.getCorruption() - (evidence ? 15 : 4));
                f.ambition = clamp(f.ambition - 10);
                f.loyalty = clamp(f.loyalty - (evidence ? 6 : 10));
                f.competence = clamp(f.competence + 2);
                world.advisor().changeTrust(evidence ? 3 : -3);
                r.setPopulationSupport(r.getPopulationSupport() + (evidence ? 3 : -3));
                break;
            case REPLACE_FIGURE:
                r.setPopulationSupport(r.getPopulationSupport() - (f.competence >= 65 ? 7 : 3));
                r.setStability(r.getStability() - 3);
                f.loyalty = 68;
                f.competence = 48;
                f.ambition = 25;
                f.replacements++;
                RegionalFigure previous = r.getRegionalFigure();
                Rng identity = new Rng(r.getId().hashCode() * 31L + f.replacements * 1009L + 104729);
                String replacement = NameForge.personName(identity);
                while (previous != null && replacement.equals(previous.getName())) {
                    replacement = NameForge.personName(identity);
                }
                r.setRegionalFigure(new RegionalFigure(replacement,
                        previous == null ? RegionalFigure.Role.GOVERNOR : previous.getRole()));
                world.advisor().changeAuthority(2);
                break;
            default: break;
        }
    }

    private void updateFigures(World world) {
        for (Region r : world.regions()) {
            FigureStats f = state.figures.get(r.getId());
            f.loyalty = clamp(f.loyalty + (r.getStability() >= 65 ? .12 : -.18));
            f.ambition = clamp(f.ambition + (f.loyalty < 45 ? .2 : .035));
            if (f.loyalty >= 65 && f.competence >= 55) {
                r.setStability(r.getStability() + .35);
                r.setPopulationSupport(r.getPopulationSupport() + .2);
            } else if (f.loyalty < 30) {
                r.setStability(r.getStability() - .5);
                r.setCorruption(r.getCorruption() + .25);
            }
            if (f.ambition >= 75 && f.loyalty < 45 && world.day() % 6 == 0) {
                world.advisor().changeAuthority(-2);
                r.setPopulationSupport(r.getPopulationSupport() - 3);
                log(world, "republic_chronicle_figure_rival", r.getId());
            }
            if (state.recoveryActions.contains(RepublicAction.LIFT_EMERGENCY.name() + ":" + r.getId())) {
                world.advisor().changeTrust(.08);
                r.setPopulationSupport(r.getPopulationSupport() + .12);
                // Civilian police replace emergency powers: consent improves, coercion weakens.
                if (r.getInsurgentPresence() > 10) r.setInsurgentPresence(r.getInsurgentPresence() + .15);
            }
        }
    }

    private void negotiate(World world, RepublicAction action, String factionId) {
        Faction f = findFaction(world, factionId);
        Settlement s = settlement(factionId);
        s.agreementDay = world.day();
        switch (action) {
            case CEASEFIRE:
                s.ceasefireUntil = world.day() + (f.getLeaderTrait() == LeaderTrait.AGGRESSIVE ? 4 : 7);
                f.setHostility(f.getHostility() - 18);
                world.advisor().changeTrust(3);
                break;
            case AMNESTY:
                s.amnesty = true;
                f.setHostility(f.getHostility() - 20);
                world.advisor().changeAuthority(-4);
                world.advisor().changeTrust(4);
                for (Region r : world.regions()) {
                    if (!factionId.equals(r.getInsurgentCell().getFactionId())) continue;
                    r.getInsurgentCell().setFighters((int) Math.floor(r.getInsurgentCell().getFighters() * .7));
                    r.setInsurgentPresence(r.getInsurgentPresence() - 7);
                }
                break;
            case AUTONOMY:
                s.autonomous = true;
                f.setDefunct(true);
                f.setHostility(0);
                world.advisor().changeAuthority(-8);
                for (Region r : world.regions()) {
                    if (!factionId.equals(r.getInsurgentCell().getFactionId()) && !r.getId().equals(f.getHomeRegionId())) continue;
                    r.setResourceOutput(r.getResourceOutput() * .7);
                    if (state.story != null && r.getId().equals(state.story.regionId)) {
                        state.story.lostOutput *= .7;
                    }
                    r.setInsurgentPresence(Math.min(r.getInsurgentPresence(), 8));
                    r.getInsurgentCell().setFighters(0);
                    r.setPopulationSupport(r.getPopulationSupport() + 10);
                    r.setStability(r.getStability() + 8);
                }
                break;
            case CUT_SPONSOR:
                s.sponsorCut = true;
                for (ForeignPower power : ForeignPower.values()) {
                    if (!factionId.equals(world.diplomacy().getSponsoredFaction(power))) continue;
                    world.diplomacy().setSponsoredFaction(power, null);
                    world.diplomacy().changeAttitude(power, 45);
                }
                f.setTreasury(f.getTreasury() * .5);
                f.setOrganization(f.getOrganization() - 8);
                world.advisor().changeAuthority(-3);
                break;
            default: break;
        }
    }

    private void updateSettlements(World world) {
        for (Faction faction : world.factions()) {
            Settlement s = state.settlements.get(faction.getId());
            if (s == null) continue;
            if (s.ceasefireUntil > 0 && world.day() == s.ceasefireUntil + 1) {
                log(world, "republic_chronicle_ceasefire_expired", faction.getId());
            }
            if (s.sponsorCut) {
                for (ForeignPower p : ForeignPower.values()) {
                    if (faction.getId().equals(world.diplomacy().getSponsoredFaction(p))) {
                        world.diplomacy().setSponsoredFaction(p, null);
                    }
                }
            }
            if (!s.amnesty && !s.autonomous) continue;
            for (Region r : world.regions()) {
                if (!faction.getId().equals(r.getInsurgentCell().getFactionId())) continue;
                if (s.amnesty && world.day() % 2 == 0) {
                    InsurgentCell cell = r.getInsurgentCell();
                    cell.setFighters(Math.max(0, cell.getFighters() - Math.max(1, cell.getFighters() / 20)));
                    cell.setFunding(cell.getFunding() * .95);
                    r.setInsurgentPresence(r.getInsurgentPresence() - .9);
                }
                r.setPopulationSupport(r.getPopulationSupport() + .25);
            }
            if (s.amnesty) faction.setHostility(Math.min(faction.getHostility(), 45));
        }
    }

    private void breakDeal(World world, Region region) {
        String id = region.getInsurgentCell().getFactionId();
        Settlement s = state.settlements.get(id);
        if (s == null || s.autonomous || (!s.amnesty && !isCeasefireActive(id, world.day()))) return;
        s.ceasefireUntil = 0;
        s.amnesty = false;
        Faction f = findFaction(world, id);
        if (f != null) f.setHostility(f.getHostility() + 25);
        world.advisor().changeTrust(-6);
        log(world, "republic_chronicle_deal_broken", id);
    }

    private void updateStory(World world) {
        if (state.story == null) {
            if (state.storySequence < STORIES.length && world.day() >= state.nextStoryDay) startStory(world);
            return;
        }
        Story story = state.story;
        if (world.day() < story.dueDay) return;
        Region region = findRegion(world, story.regionId);
        if (!story.awaitingChoice) {
            story.stage++;
            story.awaitingChoice = true;
            story.dueDay = world.day() + 5;
            applyStoryFollowup(world, story, region);
            log(world, "republic_chronicle_story_stage", story.getTitleKey(), story.regionId);
        } else if (region != null) {
            region.setStability(region.getStability() - 3);
            region.setInsurgentPresence(region.getInsurgentPresence() + 3);
            world.advisor().changeTrust(-2);
            story.dueDay = world.day() + 3;
            log(world, "republic_chronicle_story_ignored", story.getTitleKey(), story.regionId);
        }
    }

    /** Followups depend on the previous choice, so the same crisis can develop differently. */
    private void applyStoryFollowup(World world, Story story, Region region) {
        if (region == null) return;
        if ("force".equals(story.branch)) {
            if ("strike".equals(story.id)) {
                region.setInsurgentPresence(region.getInsurgentPresence() + 5);
                region.getInsurgentCell().setFighters(region.getInsurgentCell().getFighters() + 8);
                region.setPopulationSupport(region.getPopulationSupport() - 3);
            } else if ("corruption".equals(story.id)) {
                state.figures.get(region.getId()).loyalty = clamp(state.figures.get(region.getId()).loyalty - 8);
                world.advisor().changeAuthority(-2);
            } else {
                world.diplomacy().blockMarkets(3);
                world.diplomacy().changeAttitude(ForeignPower.RIVAL, -6);
            }
        } else if ("negotiate".equals(story.branch)) {
            if ("strike".equals(story.id)) region.setStability(region.getStability() + 2);
            else if ("corruption".equals(story.id)) {
                region.setCorruption(region.getCorruption() + 3);
                state.figures.get(region.getId()).ambition = clamp(state.figures.get(region.getId()).ambition + 4);
            } else world.diplomacy().changeInternationalPressure(-3);
            for (Promise p : state.promises) {
                if (!p.id.startsWith(story.id + "_") || !p.regionId.equals(region.getId())) continue;
                if (p.status == PromiseStatus.KEPT) {
                    region.setStability(region.getStability() + 2);
                } else if (p.status == PromiseStatus.BROKEN) {
                    region.setPopulationSupport(region.getPopulationSupport() - 3);
                    world.advisor().changeAuthority(-2);
                }
            }
        } else if ("aid".equals(story.branch)) {
            region.setPopulationSupport(region.getPopulationSupport() + 2);
            region.setInfrastructure(region.getInfrastructure() + 2);
            region.protectConvoys(2);
            state.figures.get(region.getId()).competence = clamp(state.figures.get(region.getId()).competence + 2);
            if ("border".equals(story.id)) world.diplomacy().changeAttitude(ForeignPower.BLOC, 4);
        }
    }

    private void startStory(World world) {
        Story story = new Story();
        story.id = STORIES[state.storySequence++];
        Region region = riskiestRegion(world, story.id);
        if (region == null) return;
        story.regionId = region.getId();
        story.dueDay = world.day() + 5;
        state.story = story;
        if ("strike".equals(story.id)) {
            story.lostOutput = region.getResourceOutput() * .25;
            region.setResourceOutput(region.getResourceOutput() - story.lostOutput);
            region.setPopulationSupport(region.getPopulationSupport() - 5);
        } else if ("corruption".equals(story.id)) {
            region.setCorruption(region.getCorruption() + 8);
            world.advisor().changeAuthority(-3);
        } else {
            cutFirstRoute(world, region, 5);
            world.diplomacy().changeInternationalPressure(6);
        }
        log(world, "republic_chronicle_story_stage", story.getTitleKey(), story.regionId);
    }

    private void resolveStory(World world, RepublicAction action) {
        Story story = state.story;
        Region r = findRegion(world, story.regionId);
        FigureStats figure = state.figures.get(story.regionId);
        String branch = action == RepublicAction.STORY_NEGOTIATE ? "negotiate"
                : action == RepublicAction.STORY_FORCE ? "force" : "aid";
        story.branch = branch;
        if ("strike".equals(story.id)) {
            if (action == RepublicAction.STORY_NEGOTIATE) {
                r.setPopulationSupport(r.getPopulationSupport() + 4);
                figure.loyalty = clamp(figure.loyalty + 4);
                if (story.stage == 0) promise(world, r, "republic_promise_support", Math.min(95, r.getPopulationSupport() + 6));
                if (story.stage == 1) promise(world, r, "republic_promise_infrastructure", Math.min(95, r.getInfrastructure() + 8));
            } else if (action == RepublicAction.STORY_FORCE) {
                r.setPopulationSupport(r.getPopulationSupport() - 8);
                r.setInsurgentPresence(r.getInsurgentPresence() + 4);
                world.advisor().changeAuthority(4);
                r.protectConvoys(4);
            } else {
                r.setPopulationSupport(r.getPopulationSupport() + 9);
                r.setInfrastructure(r.getInfrastructure() + 5);
                world.advisor().changeTrust(3);
            }
        } else if ("corruption".equals(story.id)) {
            if (action == RepublicAction.STORY_NEGOTIATE) {
                r.setCorruption(r.getCorruption() - 4);
                figure.loyalty = clamp(figure.loyalty + 5);
                figure.ambition = clamp(figure.ambition + 6);
                if (story.stage == 0) promise(world, r, "republic_promise_corruption", Math.max(5, r.getCorruption() - 12));
            } else if (action == RepublicAction.STORY_FORCE) {
                r.setCorruption(r.getCorruption() - 12);
                r.setStability(r.getStability() - 4);
                figure.loyalty = clamp(figure.loyalty - 10);
                figure.ambition = clamp(figure.ambition - 8);
                world.advisor().changeAuthority(3);
            } else {
                r.setCorruption(r.getCorruption() - 7);
                r.setPopulationSupport(r.getPopulationSupport() + 6);
                figure.competence = clamp(figure.competence + 4);
                world.advisor().changeTrust(3);
            }
        } else {
            if (action == RepublicAction.STORY_NEGOTIATE) {
                r.setInsurgentPresence(r.getInsurgentPresence() - 5);
                world.diplomacy().changeInternationalPressure(-8);
                world.diplomacy().changeAttitude(ForeignPower.RIVAL, 8);
                if (story.stage == 0) promise(world, r, "republic_promise_peace", Math.max(15, r.getInsurgentPresence() - 8));
                repairRegionRoutes(world, r);
            } else if (action == RepublicAction.STORY_FORCE) {
                r.setInsurgentPresence(r.getInsurgentPresence() - 10);
                r.getInsurgentCell().setFighters((int) (r.getInsurgentCell().getFighters() * .8));
                world.diplomacy().changeInternationalPressure(10);
                world.diplomacy().changeAttitude(ForeignPower.RIVAL, -8);
                world.advisor().changeAuthority(4);
                r.setPopulationSupport(r.getPopulationSupport() - 4);
                breakDeal(world, r);
            } else {
                r.setPopulationSupport(r.getPopulationSupport() + 8);
                r.setStability(r.getStability() + 4);
                r.setInfrastructure(r.getInfrastructure() + 5);
                world.diplomacy().changeAttitude(ForeignPower.BLOC, 8);
            }
        }
        if (story.stage >= 2) {
            if (story.lostOutput > 0) r.setResourceOutput(r.getResourceOutput() + story.lostOutput);
            state.completedStories++;
            world.advisor().addExperience(24);
            log(world, "republic_chronicle_story_completed", story.getTitleKey(), story.getBranchKey());
            state.story = null;
            state.nextStoryDay = world.day() + 7;
        } else {
            story.awaitingChoice = false;
            story.dueDay = world.day() + 3;
        }
    }

    private void promise(World world, Region region, String objective, double target) {
        Promise promise = new Promise();
        promise.id = state.story.id + "_" + state.story.stage;
        promise.regionId = region.getId();
        promise.deadline = world.day() + 7;
        promise.objective = objective;
        promise.targetProgress = target;
        promise.progress = promiseMetric(region, objective);
        state.promises.add(promise);
        log(world, "republic_chronicle_promise_made", objective, region.getId(), Long.toString(promise.deadline));
    }

    private void updatePromises(World world) {
        for (Promise p : state.promises) {
            if (p.status != PromiseStatus.PENDING) continue;
            Region r = findRegion(world, p.regionId);
            if (r == null) continue;
            p.progress = promiseMetric(r, p.objective);
            boolean downward = "republic_promise_corruption".equals(p.objective) || "republic_promise_peace".equals(p.objective);
            boolean satisfied = downward ? p.progress <= p.targetProgress : p.progress >= p.targetProgress;
            if (satisfied && world.day() <= p.deadline) {
                p.status = PromiseStatus.KEPT;
                state.keptPromises++;
                world.advisor().changeTrust(4);
                state.figures.get(p.regionId).loyalty = clamp(state.figures.get(p.regionId).loyalty + 8);
                log(world, "republic_chronicle_promise_kept", p.objective, p.regionId);
            } else if (world.day() > p.deadline) {
                p.status = PromiseStatus.BROKEN;
                state.brokenPromises++;
                world.advisor().changeTrust(-6);
                world.advisor().changeAuthority(-2);
                r.setPopulationSupport(r.getPopulationSupport() - 5);
                state.figures.get(p.regionId).loyalty = clamp(state.figures.get(p.regionId).loyalty - 12);
                log(world, "republic_chronicle_promise_broken", p.objective, p.regionId);
            }
        }
    }

    private void recover(World world, RepublicAction action, String regionId) {
        Region r = findRegion(world, regionId);
        state.recoveryActions.add(action.name() + ":" + regionId);
        switch (action) {
            case RETURN_REFUGEES:
                r.setPopulation(r.getPopulation() * 1.04);
                r.setPopulationSupport(r.getPopulationSupport() + 7);
                r.setResourceOutput(r.getResourceOutput() + 3);
                r.setStability(r.getStability() + 3);
                break;
            case DEMOBILIZE:
                if (r.hasGarrison()) r.getGarrison().setUnitCount(Math.max(0, r.getGarrison().getUnitCount() - 3));
                // In an ungarrisoned province this pays for civilian militia reintegration.
                r.getInsurgentCell().setFighters((int) (r.getInsurgentCell().getFighters() * .9));
                r.getInsurgentCell().setFunding(r.getInsurgentCell().getFunding() * .9);
                r.setInsurgentPresence(r.getInsurgentPresence() - 2);
                r.setPopulationSupport(r.getPopulationSupport() + 5);
                world.advisor().changeAuthority(-2);
                world.addTreasury(50);
                break;
            case RESTORE_INSTITUTIONS:
                r.setCorruption(r.getCorruption() - 12);
                r.setInfrastructure(r.getInfrastructure() + 8);
                r.setStability(r.getStability() + 5);
                state.figures.get(regionId).competence = clamp(state.figures.get(regionId).competence + 5);
                break;
            case LIFT_EMERGENCY:
                world.advisor().changeAuthority(-3);
                world.advisor().changeTrust(3);
                r.setPopulationSupport(r.getPopulationSupport() + 8);
                r.setInsurgentPresence(r.getInsurgentPresence() + 2);
                break;
            default: break;
        }
        double previous = state.recoveryProgress;
        state.recoveryProgress = Math.min(100, 100.0 * state.recoveryActions.size() / (Math.max(1, world.regions().size()) * 4));
        if (previous < 100 && state.recoveryProgress >= 100) {
            world.advisor().changeTrust(8);
            log(world, "republic_chronicle_recovery_completed");
        }
    }

    private void updateObjective(World world) {
        double stability = average(world, 0), insurgency = average(world, 1);
        double progress;
        switch (state.scenario) {
            case DEBT_CRISIS:
                progress = (ratio(stability, 65) + ratio(world.treasury(), 400)
                        + Math.max(0, Math.min(1, (1800 - world.debt()) / 1200))) / 3;
                break;
            case COALITION_CRISIS:
                double loyalty = 0;
                for (FigureStats f : state.figures.values()) loyalty += f.loyalty;
                loyalty /= Math.max(1, state.figures.size());
                progress = (ratio(stability, 65) + ratio(world.advisor().getAuthority(), 60) + ratio(loyalty, 65)) / 3;
                break;
            case BORDER_CRISIS:
                boolean cut = false;
                for (Settlement s : state.settlements.values()) if (s.sponsorCut) cut = true;
                progress = (ratio(stability, 65) + (cut ? 1 : 0) + Math.max(0, Math.min(1, (50 - insurgency) / 30))) / 3;
                break;
            case AFTER_TRUCE:
                progress = (state.recoveryProgress / 100 + ratio(stability, 70)
                        + Math.max(0, Math.min(1, (40 - insurgency) / 25))) / 3;
                break;
            default:
                progress = (ratio(stability, 70) + ratio(average(world, 2), 55)
                        + Math.max(0, Math.min(1, (50 - insurgency) / 35))) / 3;
                break;
        }
        state.objectiveProgress = Math.min(100, Math.max(0, progress * 100));
        if (!state.objectiveCompleted && state.objectiveProgress >= 99.999) {
            state.objectiveCompleted = true;
            world.advisor().addExperience(35);
            log(world, "republic_chronicle_objective", state.scenario.getObjectiveKey());
        }
    }

    /** Refreshes current warnings without erasing causal entries recorded by engine phases. */
    public void updateBriefing(World world) {
        state.briefing.clear();
        if (world.debt() > 0) state.briefing.add(new BriefingItem("republic_brief_debt", number(world.debt())));
        if (world.treasury() < 400) state.briefing.add(new BriefingItem("republic_brief_treasury", number(world.treasury())));
        Region weakest = null;
        for (Region r : world.regions()) {
            if (weakest == null || r.getStability() < weakest.getStability()) weakest = r;
            if (r.getSupplyRatio() < .5 && state.briefing.size() < 5) {
                state.briefing.add(new BriefingItem("republic_brief_supply", r.getId(), Integer.toString(r.getSupplyPercent())));
            }
        }
        if (weakest != null) state.briefing.add(new BriefingItem("republic_brief_region", weakest.getId(), number(weakest.getStability())));
        if (state.story != null) {
            state.briefing.add(new BriefingItem(state.story.awaitingChoice ? "republic_brief_story" : "republic_brief_story_wait",
                    state.story.getTitleKey(), state.story.regionId, Long.toString(state.story.dueDay)));
        }
        for (Promise p : state.promises) {
            if (p.status == PromiseStatus.PENDING && p.deadline - world.day() <= 3) {
                state.briefing.add(new BriefingItem("republic_brief_promise", p.objective, p.regionId, Long.toString(p.deadline)));
            }
        }
        if (state.recoveryActive) state.briefing.add(new BriefingItem("republic_brief_recovery", number(state.recoveryProgress)));
        state.briefing.add(new BriefingItem("republic_brief_objective", number(state.objectiveProgress)));
        for (BriefingItem item : state.briefing) item.args = localizedArguments(world, item.args);
        while (state.briefing.size() > 10) state.briefing.remove(0);
        while (state.changes.size() > 32) state.changes.remove(0);
    }

    /** One graph point per day: orders update that day's point instead of growing history. */
    public void recordHistory(World world) {
        HistoryPoint point = new HistoryPoint(world.day(), world.advisor().getAuthority(), average(world, 0), world.treasury(), world.debt());
        if (!state.history.isEmpty() && state.history.get(state.history.size() - 1).day == world.day()) {
            state.history.set(state.history.size() - 1, point);
        } else state.history.add(point);
        while (state.history.size() > HISTORY_LIMIT) state.history.remove(0);
    }

    private void log(World world, String key, String... args) {
        state.chronicle.add(new ChronicleEntry(world.day(), key, localizedArguments(world, args)));
        while (state.chronicle.size() > CHRONICLE_LIMIT) state.chronicle.remove(0);
    }
    private static String[] localizedArguments(World world, String[] args) {
        String[] result = args.clone();
        for (int i = 0; i < result.length; i++) {
            Region region = findRegion(world, result[i]);
            if (region != null) {
                result[i] = region.getNameKey();
                continue;
            }
            Faction faction = findFaction(world, result[i]);
            if (faction != null) result[i] = faction.getNameKey();
        }
        return result;
    }
    private Settlement settlement(String id) {
        Settlement s = state.settlements.get(id);
        if (s == null) { s = new Settlement(); state.settlements.put(id, s); }
        return s;
    }
    private static double negotiationThreshold(Faction f) {
        double threshold = 72 + f.getIdeology().getNegotiability() * 10;
        if (f.getLeaderTrait() == LeaderTrait.AGGRESSIVE) threshold -= 20;
        if (f.getLeaderTrait() == LeaderTrait.CUNNING) threshold -= 8;
        if (f.getLeaderTrait() == LeaderTrait.POPULIST) threshold += 5;
        return threshold;
    }
    private static boolean hasSponsor(World world, String factionId) {
        for (ForeignPower p : ForeignPower.values()) {
            if (factionId.equals(world.diplomacy().getSponsoredFaction(p))) return true;
        }
        return false;
    }
    private static Region findRegion(World world, String id) {
        if (id == null) return null;
        for (Region r : world.regions()) if (id.equals(r.getId())) return r;
        return null;
    }
    private static Faction findFaction(World world, String id) {
        if (id == null) return null;
        for (Faction f : world.factions()) if (id.equals(f.getId())) return f;
        return null;
    }
    private static Region riskiestRegion(World world, String storyId) {
        Region selected = null;
        double best = -Double.MAX_VALUE;
        for (Region r : world.regions()) {
            double risk = "strike".equals(storyId) ? r.getResourceOutput() + 100 - r.getPopulationSupport()
                    : "corruption".equals(storyId) ? r.getCorruption()
                    : r.getInsurgentPresence() + (r.isSupplyHub() ? 0 : 15);
            if (risk > best) { best = risk; selected = r; }
        }
        return selected;
    }
    private static void cutFirstRoute(World world, Region r, int days) {
        if (r == null || r.getAdjacentRegionIds().isEmpty()) return;
        String neighbor = r.getAdjacentRegionIds().get(0);
        r.cutRoute(neighbor, days);
        Region opposite = findRegion(world, neighbor);
        if (opposite != null) opposite.cutRoute(r.getId(), days);
    }
    private static void repairRegionRoutes(World world, Region r) {
        r.repairRoutes(); r.reopenPort();
        for (String id : r.getAdjacentRegionIds()) {
            Region other = findRegion(world, id);
            if (other != null) other.repairRoute(r.getId());
        }
    }
    private static double promiseMetric(Region r, String key) {
        if ("republic_promise_support".equals(key)) return r.getPopulationSupport();
        if ("republic_promise_corruption".equals(key)) return r.getCorruption();
        if ("republic_promise_peace".equals(key)) return r.getInsurgentPresence();
        return r.getInfrastructure();
    }
    private static double average(World world, int metric) {
        double sum = 0;
        for (Region r : world.regions()) {
            sum += metric == 0 ? r.getStability() : metric == 1 ? r.getInsurgentPresence() : r.getPopulationSupport();
        }
        return sum / Math.max(1, world.regions().size());
    }
    private static double clamp(double value) { return Math.max(0, Math.min(100, value)); }
    private static double ratio(double value, double target) { return Math.max(0, Math.min(1, value / target)); }
    private static String number(double value) { return String.format(Locale.ROOT, "%.0f", value); }
}
