package com.ccs.crisisdoctrine.ui.model;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;

import com.ccs.crisisdoctrine.R;
import com.ccs.crisisdoctrine.engine.DilemmaCatalog;
import com.ccs.crisisdoctrine.engine.AgreementCatalog;
import com.ccs.crisisdoctrine.engine.DoctrineCatalog;
import com.ccs.crisisdoctrine.engine.DoctrineRules;
import com.ccs.crisisdoctrine.engine.OrderRules;
import com.ccs.crisisdoctrine.engine.WorldGenerator;
import com.ccs.crisisdoctrine.model.AdvisorArchetype;
import com.ccs.crisisdoctrine.model.BudgetPosture;
import com.ccs.crisisdoctrine.model.CampaignScenario;
import com.ccs.crisisdoctrine.model.CheatState;
import com.ccs.crisisdoctrine.model.Difficulty;
import com.ccs.crisisdoctrine.model.DilemmaTemplate;
import com.ccs.crisisdoctrine.model.Agreement;
import com.ccs.crisisdoctrine.model.DiplomacyState;
import com.ccs.crisisdoctrine.model.DoctrineBranch;
import com.ccs.crisisdoctrine.model.DoctrineNode;
import com.ccs.crisisdoctrine.model.DoctrineState;
import com.ccs.crisisdoctrine.model.GameState;
import com.ccs.crisisdoctrine.model.ForeignPower;
import com.ccs.crisisdoctrine.model.GameStatus;
import com.ccs.crisisdoctrine.model.PendingDilemma;
import com.ccs.crisisdoctrine.model.PendingPerkOffer;
import com.ccs.crisisdoctrine.model.Perk;
import com.ccs.crisisdoctrine.model.PolicyDecision;
import com.ccs.crisisdoctrine.model.Region;
import com.ccs.crisisdoctrine.model.Faction;
import com.ccs.crisisdoctrine.model.InsurgentCell;
import com.ccs.crisisdoctrine.model.RegionalFigure;
import com.ccs.crisisdoctrine.ui.RegionArt;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns game state into the panel of choices the player sees.
 *
 * <p>This is the logic that used to live across eight {@code render*} methods in
 * {@code MainActivity}, interleaved with view construction — which is why the View ended up owning
 * game rules (whether an order was affordable, whether a region had a garrison) and why the panel's
 * modality was inferred by re-reading {@code GameState} inside a render pass.</p>
 *
 * <p>Nothing here touches a {@code Context}: text is described with {@link TextRef} and resolved at
 * bind time, so a locale change re-renders correctly without regenerating state.</p>
 */
public final class ChoiceFactory {

    private ChoiceFactory() {
        // Static factory.
    }

    // ------------------------------------------------------------------
    // Setup
    // ------------------------------------------------------------------

    public static ChoicePanelState setupHome(boolean saveAvailable) {
        return setupHome(saveAvailable, false);
    }

    public static ChoicePanelState setupHome(boolean saveAvailable, boolean archiveAvailable) {
        List<ChoiceOption> options = new ArrayList<>();
        if (saveAvailable) {
            options.add(ChoiceOption.of(
                            ChoiceOption.Action.CONTINUE_CAMPAIGN,
                            TextRef.res(R.string.choice_continue))
                    .accent(ChoiceOption.Accent.PRIMARY)
                    .icon(R.drawable.px_scroll)
                    .build());
        }
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.BEGIN_NEW_CAMPAIGN,
                        TextRef.res(R.string.choice_new_game))
                .accent(saveAvailable ? ChoiceOption.Accent.NEUTRAL : ChoiceOption.Accent.PRIMARY)
                .icon(R.drawable.px_sunrise)
                .build());
        if (archiveAvailable) {
            options.add(ChoiceOption.of(ChoiceOption.Action.LOAD_LAST_CHRONICLE,
                            TextRef.res(R.string.republic_last_chronicle))
                    .subtitle(TextRef.res(R.string.republic_chronicle_desc))
                    .icon(R.drawable.px_trophy).build());
        }
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.OPEN_HOW_TO_PLAY,
                        TextRef.res(R.string.how_to_play_title))
                .subtitle(TextRef.res(R.string.how_to_play_entry_desc))
                .icon(R.drawable.px_scroll)
                .build());
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.OPEN_SETTINGS,
                        TextRef.res(R.string.settings_title))
                .icon(R.drawable.px_tools)
                .build());
        return new ChoicePanelState(TextRef.res(R.string.app_name), options);
    }

    /** A compact, scannable onboarding guide available before a player starts a campaign. */
    public static ChoicePanelState howToPlay() {
        List<ChoiceOption> options = new ArrayList<>();
        addGuide(options, R.string.guide_goal_title, R.string.guide_goal_body, R.drawable.px_trophy);
        addGuide(options, R.string.guide_turn_title, R.string.guide_turn_body, R.drawable.px_sunrise);
        addGuide(options, R.string.guide_regions_title, R.string.guide_regions_body, R.drawable.px_scroll);
        addGuide(options, R.string.guide_orders_title, R.string.guide_orders_body, R.drawable.px_tools);
        addGuide(options, R.string.guide_supply_title, R.string.guide_supply_body, R.drawable.px_truck);
        addGuide(options, R.string.guide_intel_title, R.string.guide_intel_body, R.drawable.px_crosshair);
        addGuide(options, R.string.guide_diplomacy_title, R.string.guide_diplomacy_body, R.drawable.px_whiteflag);
        addGuide(options, R.string.guide_endings_title, R.string.guide_endings_body, R.drawable.px_alert);
        options.add(back(ChoiceOption.Action.BACK_TO_SETUP_HOME));
        return new ChoicePanelState(TextRef.res(R.string.how_to_play_title), options);
    }

    private static void addGuide(List<ChoiceOption> options, int title, int body, int icon) {
        options.add(ChoiceOption.of(ChoiceOption.Action.NONE, TextRef.res(title))
                .subtitle(TextRef.res(body)).icon(icon).build());
    }

    public static ChoicePanelState setupArchetype() {
        List<ChoiceOption> options = new ArrayList<>();
        for (AdvisorArchetype archetype : AdvisorArchetype.values()) {
            options.add(ChoiceOption.of(
                            ChoiceOption.Action.CHOOSE_ARCHETYPE,
                            TextRef.nameKey(archetype.getNameKey()))
                    .operand(archetype.name())
                    .subtitle(TextRef.nameKey(archetype.getDescriptionKey()))
                    .icon(archetypeIcon(archetype))
                    .build());
        }
        options.add(back(ChoiceOption.Action.BACK_TO_SETUP_HOME));
        return new ChoicePanelState(TextRef.res(R.string.setup_archetype_title), options);
    }

    public static ChoicePanelState setupDifficulty() {
        List<ChoiceOption> options = new ArrayList<>();
        for (Difficulty difficulty : Difficulty.values()) {
            options.add(ChoiceOption.of(
                            ChoiceOption.Action.CHOOSE_DIFFICULTY,
                            TextRef.nameKey(difficulty.getNameKey()))
                    .operand(difficulty.name())
                    .subtitle(TextRef.nameKey(difficulty.getDescriptionKey()))
                    .icon(R.drawable.px_star)
                    .build());
        }
        // Back from difficulty returns to the archetype step, not to the home panel.
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.BEGIN_NEW_CAMPAIGN,
                        TextRef.res(R.string.choice_back))
                .build());
        return new ChoicePanelState(TextRef.res(R.string.setup_difficulty_title), options);
    }

    /**
     * The last setup step. Veridia is kept as an explicit option, not a legacy fallback: it is the
     * tuned opening scenario, and a generated republic is a rougher, different experience.
     */
    public static ChoicePanelState setupWorld() {
        List<ChoiceOption> options = new ArrayList<>();
        options.add(ChoiceOption.of(ChoiceOption.Action.CHOOSE_WORLD,
                        TextRef.res(R.string.world_quick))
                .operand("quick:0")
                .subtitle(TextRef.res(R.string.world_quick_desc))
                .icon(R.drawable.px_sunrise)
                .accent(ChoiceOption.Accent.PRIMARY)
                .build());
        options.add(ChoiceOption.of(ChoiceOption.Action.CHOOSE_WORLD,
                        TextRef.res(R.string.world_ironman))
                .operand("ironman:0")
                .subtitle(TextRef.res(R.string.world_ironman_desc))
                .icon(R.drawable.px_skull)
                .accent(ChoiceOption.Accent.WARNING)
                .build());
        options.add(ChoiceOption.of(ChoiceOption.Action.CHOOSE_WORLD,
                        TextRef.res(R.string.world_veridia))
                .operand("0")
                .subtitle(TextRef.res(R.string.world_veridia_desc))
                .icon(R.drawable.region_verhava)
                .accent(ChoiceOption.Accent.PRIMARY)
                .build());
        for (Integer size : WorldGenerator.offeredSizes()) {
            options.add(ChoiceOption.of(ChoiceOption.Action.CHOOSE_WORLD,
                            TextRef.res(R.string.world_generated, size))
                    .operand(String.valueOf(size))
                    .subtitle(TextRef.res(R.string.world_generated_desc))
                    .icon(R.drawable.px_scroll)
                    .build());
        }
        options.add(ChoiceOption.of(ChoiceOption.Action.BACK_TO_SCENARIO,
                        TextRef.res(R.string.choice_back))
                .build());
        return new ChoicePanelState(TextRef.res(R.string.setup_world_title), options);
    }

    public static ChoicePanelState setupScenario() {
        List<ChoiceOption> options = new ArrayList<>();
        for (CampaignScenario scenario : CampaignScenario.values()) {
            options.add(ChoiceOption.of(ChoiceOption.Action.CHOOSE_SCENARIO,
                            TextRef.nameKey(scenario.getNameKey()))
                    .operand(scenario.name())
                    .subtitle(TextRef.nameKey(scenario.getDescriptionKey()))
                    .icon(R.drawable.px_scroll)
                    .accent(scenario == CampaignScenario.STANDARD
                            ? ChoiceOption.Accent.PRIMARY : ChoiceOption.Accent.NEUTRAL)
                    .build());
        }
        options.add(back(ChoiceOption.Action.BEGIN_NEW_CAMPAIGN));
        return new ChoicePanelState(TextRef.res(R.string.republic_setup_scenario), options);
    }

    // ------------------------------------------------------------------
    // In-game
    // ------------------------------------------------------------------

    /**
     * The State tab: what the player does that is not about one region.
     *
     * <p>"Next day" is first and accented because it is the action of every single turn, and this
     * is the default tab so it is always one tap from the journal.</p>
     */
    public static ChoicePanelState state(GameState state) {
        List<ChoiceOption> options = new ArrayList<>();
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.NEXT_DAY,
                        TextRef.res(R.string.choice_next_day))
                .accent(ChoiceOption.Accent.PRIMARY)
                .icon(R.drawable.px_sunrise)
                .build());
        options.add(ChoiceOption.of(ChoiceOption.Action.OPEN_REPUBLIC,
                        TextRef.res(R.string.republic_hub_title))
                .subtitle(TextRef.res(R.string.republic_hub_desc))
                .icon(R.drawable.px_scroll)
                .accent(ChoiceOption.Accent.POSITIVE)
                .build());
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.OPEN_POSTURES,
                        TextRef.res(R.string.choice_postures))
                .subtitle(TextRef.nameKey(state.getPosture().getNameKey()))
                .icon(R.drawable.px_briefcase)
                .build());
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.OPEN_DIPLOMACY,
                        TextRef.res(R.string.diplo_title))
                .subtitle(TextRef.res(R.string.diplo_subtitle))
                .icon(R.drawable.px_whiteflag)
                .build());
        options.add(ChoiceOption.of(ChoiceOption.Action.OPEN_INTELLIGENCE,
                        TextRef.res(R.string.intel_title))
                .subtitle(TextRef.res(R.string.intel_subtitle))
                .icon(R.drawable.px_crosshair)
                .build());
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.REGION_REPORT,
                        TextRef.res(R.string.choice_region_report))
                .icon(R.drawable.px_scroll)
                .build());
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.OPEN_SETTINGS,
                        TextRef.res(R.string.settings_title))
                .icon(R.drawable.px_tools)
                .build());
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.LEAVE_CAMPAIGN,
                        TextRef.res(R.string.choice_leave_campaign))
                .subtitle(TextRef.res(R.string.choice_leave_campaign_desc))
                .icon(R.drawable.px_retreat)
                .build());
        return new ChoicePanelState(null, options);
    }

    /**
     * Settings. Reachable from the start screen and mid-campaign both, because the language a
     * player wants is not something they should have to decide before they have seen the game.
     *
     * <p>Each language is written in its own script rather than translated. Someone whose phone is
     * in a language they cannot read needs to recognise their own — "Ukrainian" is no help to them,
     * "Українська" is.</p>
     */
    public static ChoicePanelState settings(String activeLanguageTag, boolean soundEnabled,
                                            boolean inCampaign, int themeMode) {
        List<ChoiceOption> options = new ArrayList<>();

        options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                        TextRef.res(R.string.settings_language))
                .build());
        addLanguage(options, "", TextRef.res(R.string.language_system), activeLanguageTag);
        addLanguage(options, "en", TextRef.literal("English"), activeLanguageTag);
        addLanguage(options, "uk", TextRef.literal("Українська"), activeLanguageTag);

        options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                        TextRef.res(R.string.settings_theme))
                .build());
        addTheme(options, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
                TextRef.res(R.string.theme_system), themeMode);
        addTheme(options, AppCompatDelegate.MODE_NIGHT_NO,
                TextRef.res(R.string.theme_light), themeMode);
        addTheme(options, AppCompatDelegate.MODE_NIGHT_YES,
                TextRef.res(R.string.theme_dark), themeMode);
        addTheme(options, 3, TextRef.res(R.string.theme_oled), themeMode);

        options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                        TextRef.res(R.string.settings_sound))
                .build());
        options.add(ChoiceOption.of(ChoiceOption.Action.TOGGLE_SOUND,
                        TextRef.res(soundEnabled
                                ? R.string.settings_sound_on : R.string.settings_sound_off))
                .icon(R.drawable.px_star)
                .accent(soundEnabled
                        ? ChoiceOption.Accent.POSITIVE : ChoiceOption.Accent.NEUTRAL)
                .build());

        // Only inside a campaign: the switches write to a running world, and there is nothing for
        // them to act on from the start screen.
        if (inCampaign) {
            options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                            TextRef.res(R.string.settings_debug))
                    .build());
            options.add(ChoiceOption.of(ChoiceOption.Action.OPEN_CHEATS,
                            TextRef.res(R.string.cheats_title))
                    .subtitle(TextRef.res(R.string.cheats_entry_desc))
                    .icon(R.drawable.px_tools)
                    .build());
        }

        options.add(back(inCampaign
                ? ChoiceOption.Action.BACK_TO_MAIN : ChoiceOption.Action.BACK_TO_SETUP_HOME));
        return new ChoicePanelState(TextRef.res(R.string.settings_title), options);
    }

    /**
     * The debug switches.
     *
     * <p>Each row states what it does and whether it is on, because a cheat whose effect is a guess
     * is no use for debugging. The scale dial is a single cycling row rather than four exclusive
     * ones: it has an obvious order, and four rows of it would push everything else off screen.</p>
     *
     * <p>The header says the campaign is marked once anything has been switched on. That is not a
     * punishment — nothing is disabled — but an ending reached with infinite money should not look
     * to its own player like one that was earned.</p>
     */
    public static ChoicePanelState cheats(GameState state) {
        List<ChoiceOption> options = new ArrayList<>();
        CheatState cheats = state.getCheats();

        options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                        TextRef.res(state.isCheatsUsed()
                                ? R.string.cheats_marked : R.string.cheats_clean))
                .subtitle(TextRef.res(R.string.cheats_explainer))
                .icon(R.drawable.px_tools)
                .accent(state.isCheatsUsed()
                        ? ChoiceOption.Accent.WARNING : ChoiceOption.Accent.NEUTRAL)
                .build());

        addSwitch(options, "money", R.string.cheat_money, "cheat_money_desc",
                cheats.isInfiniteTreasury(), R.drawable.px_coins);
        addSwitch(options, "orders", R.string.cheat_orders, "cheat_orders_desc",
                cheats.isFreeOrders(), R.drawable.px_scroll);
        addSwitch(options, "calm", R.string.cheat_calm, "cheat_calm_desc",
                cheats.isCalmInsurgents(), R.drawable.px_whiteflag);
        addSwitch(options, "intel", R.string.cheat_intel, "cheat_intel_desc",
                cheats.isRevealIntel(), R.drawable.px_crosshair);

        // One row, cycling. The label carries the current value so the row answers "what is it now"
        // as well as "what will tapping do".
        options.add(ChoiceOption.of(ChoiceOption.Action.TOGGLE_CHEAT,
                        TextRef.res(R.string.cheat_scale, cheats.getEffectScalePercent()))
                .operand("scale")
                .subtitle(TextRef.res(R.string.cheat_scale_desc))
                .icon(R.drawable.px_star)
                .accent(cheats.getEffectScalePercent() == 100
                        ? ChoiceOption.Accent.NEUTRAL : ChoiceOption.Accent.POSITIVE)
                .build());

        options.add(ChoiceOption.of(ChoiceOption.Action.TOGGLE_CHEAT,
                        TextRef.res(R.string.cheat_clear))
                .operand("clear")
                .subtitle(TextRef.res(R.string.cheat_clear_desc))
                .icon(R.drawable.px_retreat)
                .accent(cheats.isAnyActive()
                        ? ChoiceOption.Accent.NEGATIVE : ChoiceOption.Accent.NEUTRAL)
                .build());

        options.add(ChoiceOption.of(ChoiceOption.Action.OPEN_SETTINGS,
                        TextRef.res(R.string.choice_back))
                .build());
        return new ChoicePanelState(TextRef.res(R.string.cheats_title), options);
    }

    /**
     * One switch as a row that both reads and writes.
     *
     * <p>Deliberately not {@code disabled()} to show an active switch. That marks an option
     * unavailable, which for a toggle would mean it could be turned on and never off — the state
     * belongs in the row's text and colour, not in its availability.</p>
     *
     * <p>The state word and the description are passed as resource keys and resolved by
     * {@link TextRef}, the same way the diplomacy rows compose their two lines.</p>
     */
    private static void addSwitch(List<ChoiceOption> options, String operand, int labelRes,
                                  String descKey, boolean on, int iconRes) {
        options.add(ChoiceOption.of(ChoiceOption.Action.TOGGLE_CHEAT, TextRef.res(labelRes))
                .operand(operand)
                .subtitle(TextRef.res(R.string.cheat_row,
                        on ? "cheat_state_on" : "cheat_state_off", descKey))
                .icon(iconRes)
                .accent(on ? ChoiceOption.Accent.POSITIVE : ChoiceOption.Accent.NEUTRAL)
                .build());
    }

    private static void addLanguage(List<ChoiceOption> options, String tag, TextRef label,
                                    String activeTag) {
        boolean active = tag.equals(activeTag == null ? "" : activeTag);
        ChoiceOption.Builder builder = ChoiceOption.of(ChoiceOption.Action.CHOOSE_LANGUAGE, label)
                .operand(tag)
                .accent(active ? ChoiceOption.Accent.POSITIVE : ChoiceOption.Accent.NEUTRAL);
        if (active) {
            builder.disabled(TextRef.res(R.string.language_active));
        }
        options.add(builder.build());
    }

    private static void addTheme(List<ChoiceOption> options, int mode, TextRef label,
                                 int activeMode) {
        boolean active = mode == activeMode;
        ChoiceOption.Builder builder = ChoiceOption.of(ChoiceOption.Action.CHOOSE_THEME, label)
                .operand(String.valueOf(mode))
                .accent(active ? ChoiceOption.Accent.POSITIVE : ChoiceOption.Accent.NEUTRAL);
        if (active) {
            builder.disabled(TextRef.res(R.string.theme_active));
        }
        options.add(builder.build());
    }

    /**
     * Foreign relations: where each power stands, and what it will sign.
     *
     * <p>Attitude is shown as a subtitle on the power's own heading row rather than as a separate
     * screen, because the number only matters next to the deals it gates. Exposed sponsorship is
     * called out on the same row: the point of paying for intelligence is being able to see it
     * written down.</p>
     *
     * <h2>Saying where attitude comes from</h2>
     *
     * <p>Nothing on this screen raises a relationship — attitude follows the national figures each
     * power happens to watch, and the screen is only where it is spent. That was true in the
     * simulation and stated nowhere in the UI, which left the player looking at four locked deals
     * with no idea what unlocks them. A note at the top says how the system works once, and every
     * power carries the sentence naming the figures it reads.</p>
     */
    public static ChoicePanelState diplomacy(GameState state) {
        List<ChoiceOption> options = new ArrayList<>();
        DiplomacyState diplomacy = state.getDiplomacy();
        double capital = state.getPoliticalCapital();

        options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                        TextRef.res(R.string.diplo_how_title))
                .subtitle(TextRef.res(R.string.diplo_how_body))
                .icon(R.drawable.px_advisor)
                .accent(ChoiceOption.Accent.NEUTRAL)
                .build());
        if (diplomacy.getMarketBlockedDays() > 0 || diplomacy.getAidSuspendedDays() > 0
                || diplomacy.getSecurityGuaranteeDays() > 0
                || diplomacy.getEspionageNetworkDays() > 0) {
            options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                            TextRef.res(R.string.diplo_consequences_title))
                    .subtitle(TextRef.res(R.string.diplo_consequences_body,
                            diplomacy.getMarketBlockedDays(), diplomacy.getAidSuspendedDays(),
                            diplomacy.getSecurityGuaranteeDays(),
                            diplomacy.getEspionageNetworkDays()))
                    .icon(R.drawable.px_alert)
                    .accent(ChoiceOption.Accent.WARNING)
                    .build());
        }

        for (ForeignPower power : ForeignPower.values()) {
            int attitude = diplomacy.getAttitudePercent(power);
            boolean exposed = diplomacy.isSponsorshipExposed(power);
            // The description and the driver are resource keys, which TextRef resolves like any
            // other name key — so both lines stay localized without being assembled here.
            options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                            TextRef.nameKey(power.getNameKey()))
                    .subtitle(exposed
                            ? TextRef.res(R.string.diplo_attitude_sponsoring,
                                    power.getDescriptionKey(), attitude,
                                    power.getInterest().getDriverKey())
                            : TextRef.res(R.string.diplo_attitude,
                                    power.getDescriptionKey(), attitude,
                                    power.getInterest().getDriverKey()))
                    .accent(exposed ? ChoiceOption.Accent.NEGATIVE
                            : attitude >= 25 ? ChoiceOption.Accent.POSITIVE
                            : attitude <= DiplomacyState.HOSTILE_THRESHOLD
                                ? ChoiceOption.Accent.WARNING
                                : ChoiceOption.Accent.NEUTRAL)
                    .icon(R.drawable.px_briefcase)
                    .build());

            for (Agreement agreement : AgreementCatalog.offeredBy(power)) {
                boolean active = diplomacy.hasAgreement(agreement.getId());
                ChoiceOption.Builder builder = ChoiceOption.of(
                                ChoiceOption.Action.SIGN_AGREEMENT,
                                TextRef.nameKey(agreement.getNameKey()))
                        .operand(agreement.getId())
                        .subtitle(TextRef.nameKey(agreement.getDescriptionKey()))
                        .cost(agreement.getCapitalCost(),
                                ChoiceOption.CostKind.POLITICAL_CAPITAL)
                        .accent(active ? ChoiceOption.Accent.POSITIVE
                                : ChoiceOption.Accent.NEUTRAL);

                if (active) {
                    Long until = diplomacy.agreementExpiry(agreement.getId());
                    long remaining = until == null ? 0 : Math.max(0, until - state.getDay());
                    builder.disabled(TextRef.res(R.string.diplo_in_force, remaining));
                } else if (attitude < agreement.getRequiredAttitude()) {
                    builder.disabled(TextRef.res(R.string.diplo_needs_attitude,
                            agreement.getRequiredAttitude()));
                } else if (capital < agreement.getCapitalCost()) {
                    builder.disabled(TextRef.res(R.string.reason_doctrine_capital,
                            agreement.getCapitalCost()));
                }
                options.add(builder.build());
            }
        }

        options.add(back(ChoiceOption.Action.BACK_TO_MAIN));
        return new ChoicePanelState(TextRef.res(R.string.diplo_title), options);
    }

    /** The Orders tab with nothing selected: an instruction, not an empty list. */
    public static ChoicePanelState noRegionSelected() {
        List<ChoiceOption> options = new ArrayList<>();
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.NONE,
                        TextRef.res(R.string.orders_pick_region))
                .subtitle(TextRef.res(R.string.orders_pick_region_desc))
                .icon(R.drawable.px_advisor)
                .build());
        return new ChoicePanelState(null, options);
    }

    /**
     * The national budget stance.
     *
     * <p>The current posture is listed as adopted rather than hidden, so the screen also answers
     * "what am I on right now" without the player having to remember.</p>
     */
    public static ChoicePanelState postures(GameState state) {
        List<ChoiceOption> options = new ArrayList<>();
        for (BudgetPosture posture : BudgetPosture.values()) {
            ChoiceOption.Builder builder = ChoiceOption.of(
                            ChoiceOption.Action.CHOOSE_POSTURE,
                            TextRef.nameKey(posture.getNameKey()))
                    .operand(posture.name())
                    .subtitle(TextRef.nameKey(posture.getDescriptionKey()))
                    .icon(R.drawable.px_briefcase)
                    .accent(posture == state.getPosture()
                            ? ChoiceOption.Accent.POSITIVE : ChoiceOption.Accent.NEUTRAL);
            if (posture == state.getPosture()) {
                builder.disabled(TextRef.res(R.string.reason_posture_current));
            } else if (!state.isPostureChangeable()) {
                builder.disabled(TextRef.res(R.string.reason_posture_cooldown));
            }
            options.add(builder.build());
        }
        options.add(back(ChoiceOption.Action.BACK_TO_MAIN));
        return new ChoicePanelState(TextRef.res(R.string.posture_title), options);
    }

    /** Orders available in one region, each carrying its cost, effect and any refusal. */
    public static ChoicePanelState orders(GameState state, Region region) {
        List<ChoiceOption> options = new ArrayList<>();
        options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                        TextRef.res(R.string.region_priority_title))
                .subtitle(regionPriority(state, region))
                .icon(R.drawable.px_alert)
                .accent(ChoiceOption.Accent.WARNING)
                .build());
        RegionalFigure figure = region.getRegionalFigure();
        if (figure != null) {
            options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                            TextRef.res(R.string.regional_figure_title,
                                    figure.getRole().getNameKey(), figure.getName()))
                    .subtitle(TextRef.nameKey(figure.getRole().getDescriptionKey()))
                    .icon(R.drawable.px_advisor)
                    .accent(ChoiceOption.Accent.WARNING)
                    .build());
        }
        for (PolicyDecision decision : PolicyDecision.values()) {
            OrderRules.Refusal refusal = OrderRules.evaluate(state, region, decision);
            ChoiceOption.Builder builder = ChoiceOption.of(
                            ChoiceOption.Action.ISSUE_ORDER,
                            TextRef.res(orderLabel(decision)))
                    .operand(decision.name())
                    .subtitle(TextRef.res(orderDescription(decision)))
                    .icon(orderIcon(decision))
                    .accent(orderAccent(decision));

            int cost = OrderRules.effectiveOrderCost(state, decision);
            if (cost > 0) {
                builder.cost(cost);
            }
            if (refusal != OrderRules.Refusal.NONE) {
                builder.disabled(refusalText(refusal, decision));
            }
            options.add(builder.build());
        }
        return new ChoicePanelState(
                TextRef.res(R.string.choice_order_title, region.getNameKey()), options);
    }

    private static TextRef regionPriority(GameState state, Region region) {
        if (region.isPortClosed() || hasClosedRoute(region)) {
            return TextRef.res(R.string.region_priority_isolated);
        }
        if (region.hasGarrison() && region.getSupplyPercent() < 70) {
            return TextRef.res(R.string.region_priority_supply, region.getSupplyPercent());
        }
        if (region.getInsurgentPresencePercent() >= 45) {
            String factionKey = region.getInsurgentCell().getFactionId();
            for (Faction faction : state.getFactions()) {
                if (faction.getId().equals(factionKey) && faction.isNamed()) {
                    factionKey = faction.getNameKey();
                    break;
                }
            }
            return TextRef.res(R.string.region_priority_faction, factionKey,
                    region.getInsurgentPresencePercent());
        }
        if (region.getCorruptionPercent() >= 45) {
            return TextRef.res(R.string.region_priority_corruption,
                    region.getCorruptionPercent());
        }
        return TextRef.res(R.string.region_priority_stable, region.getSupplyPercent());
    }

    private static boolean hasClosedRoute(Region region) {
        for (Integer daysClosed : region.getRouteStatus().values()) {
            if (daysClosed != null && daysClosed > 0) return true;
        }
        return false;
    }

    public static ChoicePanelState intelligence(GameState state) {
        List<ChoiceOption> options = new ArrayList<>();
        for (Faction faction : state.getFactions()) {
            int cells = 0;
            int fighters = 0;
            for (Region region : state.getRegions()) {
                InsurgentCell cell = region.getInsurgentCell();
                if (faction.getId().equals(cell.getFactionId())) {
                    cells++;
                    fighters += cell.getFighters();
                }
            }
            boolean identified = faction.getKnownLevel() >= Faction.INTEL_IDENTIFIED;
            options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                            TextRef.nameKey(faction.isNamed() ? faction.getNameKey()
                                    : "intel_unknown_faction"))
                    .subtitle(identified
                            ? TextRef.res(R.string.intel_faction_detail, faction.getLeaderName(),
                                    "leader_trait_" + faction.getLeaderTrait().name().toLowerCase(),
                                    cells, fighters, Math.round(faction.getTreasury()))
                            : TextRef.res(R.string.intel_faction_unidentified, cells))
                    .icon(R.drawable.px_crosshair)
                    .accent(faction.isDefunct() ? ChoiceOption.Accent.POSITIVE
                            : identified ? ChoiceOption.Accent.WARNING : ChoiceOption.Accent.NEUTRAL)
                    .build());
            if (!faction.isDefunct() && faction.getKnownLevel() < Faction.INTEL_PENETRATED) {
                ChoiceOption.Builder operation = ChoiceOption.of(ChoiceOption.Action.RUN_INTEL_OPERATION,
                                TextRef.res(R.string.intel_operation_title))
                        .operand(faction.getId()).subtitle(TextRef.res(R.string.intel_operation_desc))
                        .icon(R.drawable.px_crosshair).cost(25, ChoiceOption.CostKind.POLITICAL_CAPITAL)
                        .accent(ChoiceOption.Accent.NEUTRAL);
                if (state.getPoliticalCapital() < 25) operation.disabled(
                        TextRef.res(R.string.reason_doctrine_capital, 25));
                options.add(operation.build());
            }
            if (identified && faction.canNegotiate()) {
                ChoiceOption.Builder negotiation = ChoiceOption.of(ChoiceOption.Action.NEGOTIATE_FACTION,
                                TextRef.res(R.string.republic_open_negotiation))
                        .operand(faction.getId()).subtitle(TextRef.res(R.string.republic_negotiations_desc))
                        .icon(R.drawable.px_whiteflag)
                        .accent(ChoiceOption.Accent.WARNING);
                options.add(negotiation.build());
            }
        }
        options.add(back(ChoiceOption.Action.BACK_TO_MAIN));
        return new ChoicePanelState(TextRef.res(R.string.intel_title), options);
    }

    /**
     * The story decision, as a full-attention surface.
     *
     * <p>Unaffordable options stay listed and state their price: knowing what you cannot afford is
     * part of the decision. Each option carries the consequence it actually produces, taken from
     * the engine's effects, including whether it schedules something days away — for half of these
     * "this may come back" is the most important thing to know.</p>
     */
    public static TakeoverState dilemma(GameState state, PendingDilemma dilemma) {
        DilemmaTemplate template = DilemmaCatalog.byId(dilemma.getTemplateId());
        if (template == null) {
            // A dilemma this build no longer ships. The engine clears it on the next answer, so
            // offer a way to do that rather than a surface with no options.
            List<ChoiceOption> only = new ArrayList<>();
            only.add(ChoiceOption.of(ChoiceOption.Action.RESOLVE_DILEMMA,
                            TextRef.res(R.string.dilemma_unknown_dismiss))
                    .index(0)
                    .build());
            return TakeoverState.of(TakeoverState.Mood.DILEMMA,
                            TextRef.nameKey(dilemma.getRegionNameKey()), only)
                    .kicker(TextRef.res(R.string.dilemma_kicker))
                    .build();
        }

        List<ChoiceOption> options = new ArrayList<>();
        List<DilemmaTemplate.Option> templateOptions = template.getOptions();
        for (int index = 0; index < templateOptions.size(); index++) {
            DilemmaTemplate.Option option = templateOptions.get(index);
            int cost = (int) option.getTreasuryCost();
            ChoiceOption.Builder builder = ChoiceOption.of(
                            ChoiceOption.Action.RESOLVE_DILEMMA,
                            TextRef.nameKey(option.getLabelKey()))
                    .index(index)
                    .subtitle(TextRef.nameKey(option.getEffectKey()))
                    // Accent by position: the first option is the interventionist one in every
                    // template, which is a catalogue convention rather than a per-type table.
                    .accent(index == 0
                            ? ChoiceOption.Accent.WARNING : ChoiceOption.Accent.NEUTRAL);
            if (cost > 0) {
                builder.cost(cost);
                if (state.getTreasury() < cost) {
                    builder.disabled(TextRef.res(R.string.reason_too_expensive));
                }
            }
            options.add(builder.build());
        }
        return TakeoverState.of(TakeoverState.Mood.DILEMMA,
                        TextRef.nameKey(dilemma.getRegionNameKey()), options)
                .kicker(TextRef.res(R.string.dilemma_kicker))
                .body(TextRef.nameKey(
                        template.getPromptKey(), dilemma.getRegionNameKey()))
                .art(dilemmaArt(state, dilemma))
                .icon(dilemmaIcon(template.getIconKey()))
                .requireConfirmation()
                .build();
    }

    public static TakeoverState perkOffer(PendingPerkOffer offer) {
        List<ChoiceOption> options = new ArrayList<>();
        for (int index = 0; index < 2; index++) {
            Perk perk = offer.getOption(index);
            options.add(ChoiceOption.of(
                            ChoiceOption.Action.CHOOSE_PERK,
                            TextRef.nameKey(perk.getNameKey()))
                    .index(index)
                    .subtitle(TextRef.nameKey(perk.getDescriptionKey()))
                    .icon(R.drawable.px_star)
                    .accent(ChoiceOption.Accent.POSITIVE)
                    .build());
        }
        // No confirmation step: a perk is a reward, every option is an improvement, and there is
        // nothing here to fire by accident and regret.
        return TakeoverState.of(TakeoverState.Mood.REWARD,
                        TextRef.res(R.string.perk_title, offer.getLevel()), options)
                .kicker(TextRef.res(R.string.perk_kicker))
                .icon(R.drawable.px_star)
                .build();
    }

    /**
     * The doctrine tree, grouped by branch.
     *
     * <p>Rendered as a grouped list rather than a pannable graph of icons. On a phone the graph
     * loses to the list on legibility every time, and the information that actually matters — what
     * a doctrine does, what it costs, why it is unavailable — is text either way.</p>
     *
     * <p>Nothing is hidden. A locked-out doctrine stays listed as given up, because seeing the road
     * not taken is what makes the choice feel committed to; an unmet prerequisite stays listed
     * because it tells the player what to buy next.</p>
     */
    public static ChoicePanelState doctrines(GameState state) {
        List<ChoiceOption> options = new ArrayList<>();
        DoctrineState owned = state.getDoctrines();
        double capital = state.getPoliticalCapital();

        DoctrineBranch heading = null;
        for (DoctrineNode node : DoctrineCatalog.all()) {
            if (node.getBranch() != heading) {
                heading = node.getBranch();
                // An inert row: no subtitle, cost or reason, which is what ChoiceAdapter reads
                // to draw it as a heading rather than as something tappable.
                options.add(ChoiceOption.of(ChoiceOption.Action.NONE,
                                TextRef.nameKey(heading.getNameKey()))
                        .accent(ChoiceOption.Accent.NEUTRAL)
                        .build());
            }

            DoctrineRules.Refusal refusal = DoctrineRules.evaluate(owned, node, capital);
            ChoiceOption.Builder builder = ChoiceOption.of(
                            ChoiceOption.Action.ADOPT_DOCTRINE,
                            TextRef.nameKey(node.getNameKey()))
                    .operand(node.getId())
                    .subtitle(TextRef.nameKey(node.getDescriptionKey()))
                    .cost(node.getPoliticalCapitalCost(),
                            ChoiceOption.CostKind.POLITICAL_CAPITAL)
                    .accent(doctrineAccent(refusal));
            if (refusal != DoctrineRules.Refusal.NONE) {
                builder.disabled(doctrineRefusalText(refusal, node));
            }
            options.add(builder.build());
        }

        return new ChoicePanelState(TextRef.res(R.string.doctrine_title), options);
    }

    private static ChoiceOption.Accent doctrineAccent(DoctrineRules.Refusal refusal) {
        switch (refusal) {
            case NONE:
                return ChoiceOption.Accent.PRIMARY;
            case ALREADY_OWNED:
                return ChoiceOption.Accent.POSITIVE;
            default:
                return ChoiceOption.Accent.NEUTRAL;
        }
    }

    private static TextRef doctrineRefusalText(DoctrineRules.Refusal refusal, DoctrineNode node) {
        switch (refusal) {
            case ALREADY_OWNED:
                return TextRef.res(R.string.reason_doctrine_owned);
            case LOCKED_OUT:
                return TextRef.res(R.string.reason_doctrine_locked);
            case MISSING_PREREQUISITE:
                return TextRef.res(R.string.reason_doctrine_prerequisite);
            case NOT_ENOUGH_CAPITAL:
            default:
                return TextRef.res(R.string.reason_doctrine_capital,
                        node.getPoliticalCapitalCost());
        }
    }

    /** The campaign is over: what happened, and the way to start again. */
    public static TakeoverState ending(GameState state) {
        boolean won = state.getStatus() == GameStatus.VICTORY_MILITARY
                || state.getStatus() == GameStatus.VICTORY_POLITICAL
                || state.getStatus() == GameStatus.VICTORY_ECONOMIC
                || state.getStatus() == GameStatus.VICTORY_DIPLOMATIC;
        List<ChoiceOption> options = new ArrayList<>();
        options.add(ChoiceOption.of(ChoiceOption.Action.SHOW_CHRONICLE,
                        TextRef.res(R.string.republic_chronicle_title))
                .subtitle(TextRef.res(R.string.republic_chronicle_desc))
                .icon(R.drawable.px_trophy).build());
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.BEGIN_NEW_CAMPAIGN,
                        TextRef.res(R.string.choice_new_game))
                .accent(ChoiceOption.Accent.PRIMARY)
                .icon(R.drawable.px_sunrise)
                .build());
        int destroyed = 0;
        for (Faction faction : state.getFactions()) {
            if (faction.isDefunct()) destroyed++;
        }
        return TakeoverState.of(
                        won ? TakeoverState.Mood.TRIUMPH : TakeoverState.Mood.DISASTER,
                        TextRef.res(won ? endingTitle(state.getStatus())
                                : state.getStatus() == GameStatus.DEFEAT_OBJECTIVE
                                        ? R.string.ending_defeat_objective_title
                                        : R.string.ending_defeat_title),
                        options)
                .kicker(TextRef.res(R.string.ending_kicker, String.valueOf(state.getDay())))
                .body(state.getStatus() == GameStatus.DEFEAT_OBJECTIVE
                        ? TextRef.res(R.string.ending_defeat_objective_desc,
                                state.getRepublic().scenario.getObjectiveKey())
                        : TextRef.res(R.string.campaign_summary, state.getDay(),
                                state.getNationalStabilityPercent(), (int) Math.round(state.getTreasury()),
                                state.getDoctrines().getOwnedIds().size(), destroyed,
                                state.getFactions().size()))
                .icon(won ? R.drawable.px_trophy : R.drawable.px_ruins)
                .build();
    }

    public static ChoicePanelState gameOver() {
        List<ChoiceOption> options = new ArrayList<>();
        options.add(ChoiceOption.of(ChoiceOption.Action.SHOW_CHRONICLE,
                        TextRef.res(R.string.republic_chronicle_title))
                .icon(R.drawable.px_trophy).build());
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.BEGIN_NEW_CAMPAIGN,
                        TextRef.res(R.string.choice_new_game))
                .accent(ChoiceOption.Accent.PRIMARY)
                .icon(R.drawable.px_sunrise)
                .build());
        return new ChoicePanelState(null, options);
    }

    /** The simulation died. One inert explanation plus the only way out. */
    public static ChoicePanelState faulted() {
        List<ChoiceOption> options = new ArrayList<>();
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.NONE,
                        TextRef.res(R.string.faulted_body))
                .icon(R.drawable.px_alert)
                .build());
        options.add(ChoiceOption.of(
                        ChoiceOption.Action.BEGIN_NEW_CAMPAIGN,
                        TextRef.res(R.string.choice_new_game))
                .accent(ChoiceOption.Accent.PRIMARY)
                .build());
        return new ChoicePanelState(TextRef.res(R.string.faulted_title), options);
    }

    // ------------------------------------------------------------------
    // Mapping tables
    // ------------------------------------------------------------------

    private static ChoiceOption back(ChoiceOption.Action action) {
        return ChoiceOption.of(action, TextRef.res(R.string.choice_back)).build();
    }

    private static TextRef refusalText(OrderRules.Refusal refusal, PolicyDecision decision) {
        switch (refusal) {
            case NO_ACTION_POINTS:
                return TextRef.res(R.string.reason_no_action_points);
            case TOO_EXPENSIVE:
                return TextRef.res(R.string.reason_too_expensive);
            case NEEDS_AUTHORITY:
                return TextRef.res(R.string.reason_needs_authority,
                        (int) decision.getRequiredAuthority());
            case NEEDS_TRUST:
                return TextRef.res(R.string.reason_needs_trust,
                        (int) decision.getRequiredTrust());
            case NO_ARMY_IN_RESERVE:
                return TextRef.res(R.string.reason_no_army_in_reserve);
            case REGION_ALREADY_GARRISONED:
                return TextRef.res(R.string.reason_region_garrisoned);
            case NO_GARRISON_TO_WITHDRAW:
                return TextRef.res(R.string.reason_no_garrison);
            case ALREADY_A_DEPOT:
                return TextRef.res(R.string.reason_already_depot);
            case NOTHING_TO_REPAIR:
                return TextRef.res(R.string.reason_nothing_to_repair);
            case CONVOY_ALREADY_PROTECTED:
                return TextRef.res(R.string.reason_convoy_protected);
            case BLOCKED_BY_PENDING_CHOICE:
            case GAME_OVER:
            default:
                return TextRef.res(R.string.reason_pending_choice);
        }
    }

    private static int orderLabel(PolicyDecision decision) {
        switch (decision) {
            case DEPLOY_ARMY:
                return R.string.op_deploy_army;
            case WITHDRAW_ARMY:
                return R.string.op_withdraw_army;
            case COUNTER_INSURGENCY_SWEEP:
                return R.string.op_sweep;
            case FUND_INFRASTRUCTURE:
                return R.string.op_fund_infrastructure;
            case ANTI_CORRUPTION_CAMPAIGN:
                return R.string.op_anti_corruption;
            case BUILD_SUPPLY_DEPOT:
                return R.string.op_build_depot;
            case REPAIR_TRANSPORT:
                return R.string.op_repair_transport;
            case PROTECT_CONVOYS:
                return R.string.op_protect_convoys;
            case HEARTS_AND_MINDS:
            default:
                return R.string.op_hearts_minds;
        }
    }

    private static int orderDescription(PolicyDecision decision) {
        switch (decision) {
            case DEPLOY_ARMY:
                return R.string.op_deploy_army_desc;
            case WITHDRAW_ARMY:
                return R.string.op_withdraw_army_desc;
            case COUNTER_INSURGENCY_SWEEP:
                return R.string.op_sweep_desc;
            case FUND_INFRASTRUCTURE:
                return R.string.op_fund_infrastructure_desc;
            case ANTI_CORRUPTION_CAMPAIGN:
                return R.string.op_anti_corruption_desc;
            case BUILD_SUPPLY_DEPOT:
                return R.string.op_build_depot_desc;
            case REPAIR_TRANSPORT:
                return R.string.op_repair_transport_desc;
            case PROTECT_CONVOYS:
                return R.string.op_protect_convoys_desc;
            case HEARTS_AND_MINDS:
            default:
                return R.string.op_hearts_minds_desc;
        }
    }

    private static int orderIcon(PolicyDecision decision) {
        switch (decision) {
            case DEPLOY_ARMY:
                return R.drawable.px_tank;
            case WITHDRAW_ARMY:
                return R.drawable.px_retreat;
            case COUNTER_INSURGENCY_SWEEP:
                return R.drawable.px_crosshair;
            case FUND_INFRASTRUCTURE:
                return R.drawable.px_tools;
            case ANTI_CORRUPTION_CAMPAIGN:
                return R.drawable.px_cuffs;
            case BUILD_SUPPLY_DEPOT:
                return R.drawable.px_truck;
            case REPAIR_TRANSPORT:
                return R.drawable.px_tools;
            case PROTECT_CONVOYS:
                return R.drawable.px_shield;
            case HEARTS_AND_MINDS:
            default:
                return R.drawable.px_heart;
        }
    }

    /** Colour by what the order costs the population, not by whether it is useful. */
    private static ChoiceOption.Accent orderAccent(PolicyDecision decision) {
        switch (decision) {
            case COUNTER_INSURGENCY_SWEEP:
                return ChoiceOption.Accent.NEGATIVE;
            case WITHDRAW_ARMY:
                return ChoiceOption.Accent.WARNING;
            case HEARTS_AND_MINDS:
            case FUND_INFRASTRUCTURE:
            case BUILD_SUPPLY_DEPOT:
            case REPAIR_TRANSPORT:
            case PROTECT_CONVOYS:
                return ChoiceOption.Accent.POSITIVE;
            default:
                return ChoiceOption.Accent.NEUTRAL;
        }
    }

    private static int archetypeIcon(AdvisorArchetype archetype) {
        switch (archetype) {
            case GENERAL:
                return R.drawable.px_commander;
            case TECHNOCRAT:
                return R.drawable.px_briefcase;
            case POPULIST:
            default:
                return R.drawable.px_press;
        }
    }

    private static Integer dilemmaArt(GameState state, PendingDilemma dilemma) {
        Region region = state.findRegion(dilemma.getRegionId());
        return region == null
                ? RegionArt.resolve(dilemma.getRegionId())
                : RegionArt.resolveByTerrain(region.getId(), region.getTerrain());
    }


    /** Icon by name: the catalogue names one, so a new dilemma needs no code here. */
    private static int dilemmaIcon(String iconKey) {
        if (iconKey == null) {
            return R.drawable.px_alert;
        }
        switch (iconKey) {
            case "whiteflag":
                return R.drawable.px_whiteflag;
            case "cuffs":
                return R.drawable.px_cuffs;
            case "briefcase":
                return R.drawable.px_briefcase;
            case "retreat":
                return R.drawable.px_retreat;
            case "fist":
                return R.drawable.px_fist;
            case "crosshair":
                return R.drawable.px_crosshair;
            case "commander":
                return R.drawable.px_commander;
            case "moneybag":
                return R.drawable.px_moneybag;
            default:
                return R.drawable.px_alert;
        }
    }

    /** Consequence text, written from the effects {@code applyDilemmaChoice} actually applies. */

    /**
     * Accent by what the option costs the population, not by which is "correct". Both options of a
     * dilemma are meant to hurt somewhere; the colour says where.
     */

    private static int endingBody(GameStatus status) {
        switch (status) {
            case VICTORY_MILITARY:
                return R.string.ending_victory_military_body;
            case VICTORY_POLITICAL:
                return R.string.ending_victory_political_body;
            case VICTORY_ECONOMIC:
                return R.string.ending_victory_economic_body;
            case VICTORY_DIPLOMATIC:
                return R.string.ending_victory_diplomatic_body;
            case DEFEAT_AUTHORITY:
                return R.string.log_defeat_authority;
            case DEFEAT_INSURGENCY:
                return R.string.log_defeat_insurgency;
            case DEFEAT_OBJECTIVE:
                return R.string.ending_defeat_objective_desc;
            case DEFEAT_STABILITY:
            default:
                return R.string.log_defeat_stability;
        }
    }

    private static int endingTitle(GameStatus status) {
        switch (status) {
            case VICTORY_MILITARY:
                return R.string.ending_victory_military_title;
            case VICTORY_POLITICAL:
                return R.string.ending_victory_political_title;
            case VICTORY_ECONOMIC:
                return R.string.ending_victory_economic_title;
            case VICTORY_DIPLOMATIC:
                return R.string.ending_victory_diplomatic_title;
            default:
                return R.string.ending_victory_title;
        }
    }


    @Nullable
    public static PolicyDecision decisionOf(ChoiceOption option) {
        String operand = option.getOperand();
        if (operand == null) {
            return null;
        }
        try {
            return PolicyDecision.valueOf(operand);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
