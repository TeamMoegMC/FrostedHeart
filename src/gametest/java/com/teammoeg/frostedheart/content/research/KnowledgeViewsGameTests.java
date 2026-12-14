/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.research;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.tree.CommandNode;
import com.teammoeg.chorda.dataholders.team.AbstractTeam;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.SinglePlayerTeamAPIProvider;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.dataholders.team.TeamsAPI;
import com.teammoeg.chorda.dataholders.team.TeamsAPIProvider;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.climate.ForecastHandler;
import com.teammoeg.frostedheart.content.climate.tooltips.PlantTempStats;
import com.teammoeg.frostedheart.content.health.tooltip.FoodNutritionStats;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.TeamTownData;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseBuilding;
import com.teammoeg.frostedheart.content.town.buildings.house.view.HouseViewPresenter;
import com.teammoeg.frostedheart.content.town.buildings.house.view.HouseViewPresenter.HouseView;
import com.teammoeg.frostedheart.content.town.observation.TownSignalEvent;
import com.teammoeg.frostedheart.content.town.observation.TownSignalTipPresentationModel;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedheart.content.town.resident.ResidentNutrition;
import com.teammoeg.frostedheart.content.town.resident.ResidentNutritionExplanation;
import com.teammoeg.frostedheart.content.town.resource.VirtualResourceType;
import com.teammoeg.frostedheart.content.town.ui.view.BoardPresenters;
import com.teammoeg.frostedheart.content.town.ui.view.BoardView.Note;
import com.teammoeg.frostedheart.content.town.ui.view.BoardView.Person;
import com.teammoeg.frostedheart.item.townmanager.view.TownHallPresenter;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionMode;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionType;
import com.teammoeg.frostedheart.content.town.resource.action.TownResourceActions;
import com.teammoeg.frostedresearch.FRConfig;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.api.KnowledgeDataAPI;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedresearch.knowledge.AccessSource;
import com.teammoeg.frostedresearch.knowledge.KnowledgeInfoLocks;
import com.teammoeg.frostedresearch.knowledge.KnowledgeProjection;
import com.teammoeg.frostedresearch.knowledge.KnowledgeSyncSnapshot;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.ResearchResultCatalog;
import com.teammoeg.frostedresearch.knowledge.ResearchTopicDefinition;
import com.teammoeg.frostedresearch.knowledge.TechnologyAccessResolver;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.LiteralContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * M0.1 Finding 信息视野与开发者绕过专项 GameTest：
 * 覆盖未声明默认开放、天气预报 1/3/5 天分级与撤回、作物耐寒系列（标签/单方块/通配）及田间定性保底、
 * 食物营养定性提示与住宅缺口诊断/仓库菜单推荐、红外 8/16/32/64 四档半径、信息锁三态绕过与 Codec 兼容往返。
 */
@GameTestHolder("frostedheart_knowledge_views")
@PrefixGameTestTemplate(false)
public final class KnowledgeViewsGameTests {
    private static final Pattern DECIMAL = Pattern.compile("\\d[.,]\\d");

    private KnowledgeViewsGameTests() {
    }

    @GameTest(template = "phase0a_empty", batch = "kv_unmanaged", timeoutTicks = 40)
    public static void unmanagedViewsRemainDefaultOpen(GameTestHelper helper) {
        withIsolatedEnv(helper, "kv-unmanaged", player -> {
            ResearchResultCatalog.install(new ResearchResultCatalog.Candidate(Map.of(), Map.of()));
            TechnologyAccessResolver.invalidateAll();

            helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == KnowledgeViews.MAX_FORECAST_DAYS,
                    "unmanaged forecast must stay full 5 days, got " + KnowledgeViews.visibleForecastDays(player));
            helper.assertTrue(KnowledgeViews.isCropTemperatureUnlocked(Blocks.WHEAT, player),
                    "unmanaged crop temperature must stay unlocked");
            helper.assertTrue(KnowledgeViews.isFoodNutritionUnlocked(player),
                    "unmanaged food nutrition must stay unlocked");
            helper.assertTrue(KnowledgeViews.infraredScanRadius(player) == KnowledgeViews.MAX_INFRARED_RADIUS,
                    "unmanaged infrared scan radius must stay 64, got " + KnowledgeViews.infraredScanRadius(player));
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "kv_forecast", timeoutTicks = 40)
    public static void weatherForecastTiersProgressAndRevoke(GameTestHelper helper) {
        ResourceLocation topicId = id("gametest/forecast_topic");
        ResourceLocation f3 = id("gametest/forecast_3d");
        ResourceLocation f5 = id("gametest/forecast_5d");
        withIsolatedEnv(helper, "kv-forecast", player -> {
            try {
                installFindings(topicId,
                        new ResearchResult.Finding(f3, List.of(KnowledgeViews.WEATHER_FORECAST_DAYS_3)),
                        new ResearchResult.Finding(f5, List.of(KnowledgeViews.WEATHER_FORECAST_DAYS_5)));

                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 1,
                        "managed forecast starts at 1 day, got " + KnowledgeViews.visibleForecastDays(player));
                helper.assertTrue(TeamResearchService.grantResult(player, f3).succeeded(), "granting 3-day finding must succeed");
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 3,
                        "3-day finding must expand forecast to 3 days, got " + KnowledgeViews.visibleForecastDays(player));
                helper.assertTrue(TeamResearchService.grantResult(player, f5).succeeded(), "granting 5-day finding must succeed");
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 5,
                        "5-day finding must expand forecast to 5 days, got " + KnowledgeViews.visibleForecastDays(player));

                helper.assertTrue(TeamResearchService.revokeResult(player, f5).succeeded(), "revoking 5-day finding must succeed");
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 3,
                        "revoking 5-day finding must fall back to 3 days, got " + KnowledgeViews.visibleForecastDays(player));
                helper.assertTrue(TeamResearchService.revokeResult(player, f3).succeeded(), "revoking 3-day finding must succeed");
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 1,
                        "revoking 3-day finding must fall back to 1 day, got " + KnowledgeViews.visibleForecastDays(player));
                helper.succeed();
            } finally {
                revokeQuietly(player, f5, f3);
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "kv_forecast_base", timeoutTicks = 40)
    public static void baseForecastFindingHidesForecastUntilScenarioGrant(GameTestHelper helper) {
        ResourceLocation topicId = id("gametest/forecast_base_topic");
        ResourceLocation radar = id("gametest/forecast_radar");
        ResourceLocation f3 = id("gametest/forecast_base_3d");
        withIsolatedEnv(helper, "kv-forecast-base", player -> {
            try {
                installFindings(topicId,
                        new ResearchResult.Finding(radar, List.of(KnowledgeViews.WEATHER_FORECAST_DAYS_1)),
                        new ResearchResult.Finding(f3, List.of(KnowledgeViews.WEATHER_FORECAST_DAYS_3)));

                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 0,
                        "a declared base days_1 Finding must hide the forecast until known, got " + KnowledgeViews.visibleForecastDays(player));
                helper.assertTrue(KnowledgeViews.applyForecastConfig(0, true, false) == 0
                                && KnowledgeViews.applyForecastConfig(0, true, true) == 1
                                && KnowledgeViews.applyForecastConfig(0, false, true) == 1
                                && KnowledgeViews.applyForecastConfig(3, true, true) == 3
                                && KnowledgeViews.applyForecastConfig(5, false, false) == 0,
                        "forceEnable must keep at least one day, research tiers still apply, and a disabled forecast shows nothing");
                helper.assertTrue(ForecastHandler.forecastHours(0) == 0
                                && ForecastHandler.forecastHours(1) == ForecastHandler.REPORT_SPAN_HOURS
                                && ForecastHandler.tomorrowOutlookEnd(ForecastHandler.forecastHours(1)) == 24
                                && ForecastHandler.tomorrowOutlookEnd(ForecastHandler.forecastHours(3)) == ForecastHandler.TOMORROW_END_HOURS,
                        "forecast broadcasts must stay within the unlocked days");

                // The scenario path ([completeResearchResult id=...]) learns the base Finding idempotently.
                helper.assertTrue(TeamResearchService.completeResult(player, radar, "scenario").status() == TeamResearchService.Status.ACQUIRED,
                        "scenario grant of the base Finding must be acquired");
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 1,
                        "the base Finding must show a one-day forecast, got " + KnowledgeViews.visibleForecastDays(player));
                helper.assertTrue(TeamResearchService.completeResult(player, radar, "scenario").status() == TeamResearchService.Status.ALREADY_ACQUIRED,
                        "a repeated scenario grant must be a no-op");
                helper.assertTrue(TeamResearchService.completeResult(player, id("gametest/no_such_result"), "scenario").status()
                                == TeamResearchService.Status.UNKNOWN_RESULT,
                        "an unknown result id must be reported, not learned");

                helper.assertTrue(TeamResearchService.grantResult(player, f3).succeeded(), "granting the 3-day Finding must succeed");
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 3,
                        "the 3-day Finding must expand the forecast, got " + KnowledgeViews.visibleForecastDays(player));
                helper.assertTrue(TeamResearchService.revokeResult(player, radar).succeeded(), "revoking the base Finding must succeed");
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 3,
                        "a higher tier keeps the forecast without the base Finding, got " + KnowledgeViews.visibleForecastDays(player));
                helper.assertTrue(TeamResearchService.revokeResult(player, f3).succeeded(), "revoking the 3-day Finding must succeed");
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 0,
                        "with no tier left the forecast must be hidden again, got " + KnowledgeViews.visibleForecastDays(player));
                helper.succeed();
            } finally {
                revokeQuietly(player, f3, radar);
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "kv_crops", timeoutTicks = 40)
    public static void cropTemperatureSeriesTagBlockWildcardAndTooltips(GameTestHelper helper) {
        ResourceLocation topicId = id("gametest/crop_topic");
        ResourceLocation tagFinding = id("gametest/crop_tag");
        ResourceLocation blockFinding = id("gametest/crop_oak");
        ResourceLocation wildcardFinding = id("gametest/crop_all");
        ResourceLocation cropsTagView = KnowledgeViews.cropTemperatureTagView(BlockTags.CROPS.location());
        ResourceLocation oakBlockView = KnowledgeViews.cropTemperatureBlockView(new ResourceLocation("minecraft", "oak_sapling"));
        withIsolatedEnv(helper, "kv-crops", player -> {
            try {
                installFindings(topicId,
                        new ResearchResult.Finding(tagFinding, List.of(cropsTagView)),
                        new ResearchResult.Finding(blockFinding, List.of(oakBlockView)));

                helper.assertTrue(!KnowledgeViews.isCropTemperatureUnlocked(Blocks.WHEAT, player),
                        "wheat inside managed #minecraft:crops tag must be locked");
                helper.assertTrue(!KnowledgeViews.isCropTemperatureUnlocked(Blocks.POTATOES, player),
                        "potatoes inside managed #minecraft:crops tag must be locked");
                helper.assertTrue(!KnowledgeViews.isCropTemperatureUnlocked(Blocks.OAK_SAPLING, player),
                        "managed oak_sapling block view must be locked");
                helper.assertTrue(KnowledgeViews.isCropTemperatureUnlocked(Blocks.SPRUCE_SAPLING, player),
                        "unmanaged spruce_sapling must remain unlocked");

                // Inventory S tooltip when locked hides exact bands and shows locked hint
                List<Component> lockedInv = PlantTempStats.getStats(Blocks.WHEAT, player, null, 0, false, false, false);
                helper.assertTrue(hasTranslationKey(lockedInv, "tooltip.frostedheart.temp.plant.locked"),
                        "locked inventory tooltip must show locked hint: " + flattenAll(lockedInv));
                helper.assertTrue(!hasTranslationKey(lockedInv, "tooltip.frostedheart.temp.plant.grow"),
                        "locked inventory tooltip must hide exact grow range: " + flattenAll(lockedInv));

                // In-world Soil Thermometer HUD keeps qualitative status even when Shift is held, hiding exact °C bands
                BlockPos cropRel = new BlockPos(2, 2, 2);
                helper.setBlock(cropRel.below(), Blocks.FARMLAND);
                helper.setBlock(cropRel, Blocks.WHEAT);
                BlockPos cropAbs = helper.absolutePos(cropRel);
                List<Component> lockedWorld = PlantTempStats.getStats(Blocks.WHEAT, player, cropAbs, -20.0F, false, false, true);
                helper.assertTrue(hasTranslationKey(lockedWorld, "tooltip.frostedheart.temp.plant.survivability.state")
                                && hasTranslationKey(lockedWorld, "tooltip.frostedheart.temp.plant.growth_temperature")
                                && hasTranslationKey(lockedWorld, "tooltip.frostedheart.temp.plant.survivability.temp.low")
                                && hasTranslationKey(lockedWorld, "tooltip.frostedheart.temp.plant.locked"),
                        "locked in-world crop HUD must keep qualitative status + current temp + locked hint: " + flattenAll(lockedWorld));
                helper.assertTrue(!hasTranslationKey(lockedWorld, "tooltip.frostedheart.temp.plant.grow")
                                && !hasTranslationKey(lockedWorld, "tooltip.frostedheart.temp.plant.survive")
                                && !hasTranslationKey(lockedWorld, "tooltip.frostedheart.temp.plant.shift"),
                        "locked in-world crop HUD must suppress Shift expansion and exact bands: " + flattenAll(lockedWorld));

                // Unlocked Shift expansion restores exact bands
                List<Component> unlockedWorld = PlantTempStats.getStats(Blocks.WHEAT, player, cropAbs, -20.0F, false, true, true);
                helper.assertTrue(hasTranslationKey(unlockedWorld, "tooltip.frostedheart.temp.plant.grow"),
                        "unlocked Shift crop HUD must show exact grow band: " + flattenAll(unlockedWorld));

                // Tag finding unlocks crops in #minecraft:crops without unlocking oak_sapling
                helper.assertTrue(TeamResearchService.grantResult(player, tagFinding).succeeded(), "granting tag finding must succeed");
                helper.assertTrue(KnowledgeViews.isCropTemperatureUnlocked(Blocks.WHEAT, player)
                                && KnowledgeViews.isCropTemperatureUnlocked(Blocks.POTATOES, player)
                                && !KnowledgeViews.isCropTemperatureUnlocked(Blocks.OAK_SAPLING, player),
                        "tag finding must unlock only tagged crops");

                helper.assertTrue(TeamResearchService.grantResult(player, blockFinding).succeeded(), "granting block finding must succeed");
                helper.assertTrue(KnowledgeViews.isCropTemperatureUnlocked(Blocks.OAK_SAPLING, player),
                        "block finding must unlock oak_sapling");

                helper.assertTrue(TeamResearchService.revokeResult(player, tagFinding).succeeded(), "revoking tag finding must succeed");
                helper.assertTrue(!KnowledgeViews.isCropTemperatureUnlocked(Blocks.WHEAT, player),
                        "revoking tag finding must re-lock wheat");

                // Wildcard view manages all crops and unlocks all crops when acquired
                installFindings(topicId, new ResearchResult.Finding(wildcardFinding, List.of(KnowledgeViews.CROP_TEMPERATURE_ALL)));
                helper.assertTrue(!KnowledgeViews.isCropTemperatureUnlocked(Blocks.SPRUCE_SAPLING, player),
                        "wildcard crop_temperature manages previously unmanaged crops");
                helper.assertTrue(TeamResearchService.grantResult(player, wildcardFinding).succeeded(), "granting wildcard must succeed");
                helper.assertTrue(KnowledgeViews.isCropTemperatureUnlocked(Blocks.WHEAT, player)
                                && KnowledgeViews.isCropTemperatureUnlocked(Blocks.SPRUCE_SAPLING, player),
                        "acquiring wildcard must unlock all crops");
                helper.succeed();
            } finally {
                revokeQuietly(player, tagFinding, blockFinding, wildcardFinding);
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "kv_nutrition", timeoutTicks = 40)
    public static void foodNutritionTooltipAndHouseMenuRecommendation(GameTestHelper helper) {
        ResourceLocation topicId = id("gametest/nutrition_topic");
        ResourceLocation nutritionFinding = id("gametest/food_nutrition");
        withIsolatedEnv(helper, "kv-nutrition", player -> {
            try {
                installFindings(topicId, new ResearchResult.Finding(nutritionFinding, List.of(KnowledgeViews.FOOD_NUTRITION)));
                helper.assertTrue(!KnowledgeViews.isFoodNutritionUnlocked(player),
                        "managed food_nutrition view must start locked");

                // Locked food tooltip shows qualitative grade, hides exact % and max_level header
                List<Component> lockedFood = FoodNutritionStats.getFoodStats(new ItemStack(Items.COOKED_BEEF), player, false);
                helper.assertTrue(lockedFood != null && !lockedFood.isEmpty(), "cooked beef must produce nutrition stats");
                String lockedFoodFlat = flattenAll(lockedFood);
                helper.assertTrue(lockedFoodFlat.contains("gui.frostedheart.nutrition.level.")
                                && lockedFoodFlat.contains("tooltip.frostedheart.nutrition.locked"),
                        "locked food tooltip must show qualitative grade and locked hint: " + lockedFoodFlat);
                helper.assertTrue(!lockedFoodFlat.contains("%") && !lockedFoodFlat.contains("gui.frostedheart.nutrition.max_level"),
                        "locked food tooltip must hide exact percentage and profile header: " + lockedFoodFlat);

                List<Component> unlockedFood = FoodNutritionStats.getFoodStats(new ItemStack(Items.COOKED_BEEF), player, true);
                String unlockedFoodFlat = flattenAll(unlockedFood);
                helper.assertTrue(unlockedFoodFlat.contains("gui.frostedheart.nutrition.max_level")
                                && !unlockedFoodFlat.contains("tooltip.frostedheart.nutrition.locked"),
                        "unlocked food tooltip must restore exact nutrition profile: " + unlockedFoodFlat);

                // House presenter: locked vs unlocked empty warehouse vs unlocked stocked warehouse
                TeamDataHolder team = CTeamDataManager.INSTANCE.get(new TestTeam(UUID.randomUUID(), "Pine Ridge"));
                TeamTownData townData = team.getData(FHSpecialDataTypes.TOWN_DATA);
                townData.createTeamTown().setName("Pine Ridge");
                BlockPos housePos = helper.absolutePos(new BlockPos(3, 2, 3));
                HouseBuilding house = new HouseBuilding(housePos);
                house.setInitialized(true);
                house.setIsStructureValid(true);
                house.setConnectivityWorkable(true);
                house.setArea(64);
                house.setVolume(256);
                house.setMaxResidents(3);
                house.setTemperature(20.0);
                townData.applyBuildingUpdate(Map.of(housePos, house), Set.of());

                Resident resident = new Resident("Mina", "Frost");
                resident.setHealth(80.0);
                resident.setMental(80.0);
                // (fat=90, carb=90, protein=15, vegetable=25) -> deficient in protein & vegetable only
                resident.completeNutritionMeal(new ResidentNutrition(90.0, 90.0, 15.0, 25.0));
                TeamTown town = townData.createTeamTown();
                town.addResident(resident);
                resident.setHousePos(housePos);
                house.addResident(resident);

                HouseView lockedHouse = HouseViewPresenter.present(new HouseViewPresenter.Inputs(
                        house, housePos, List.of(resident), town, "Pine Ridge", 5, helper.getLevel(), false));
                helper.assertTrue(!lockedHouse.meal().nutritionUnlocked()
                                && lockedHouse.meal().nutrition().isEmpty()
                                && lockedHouse.meal().recommendations().isEmpty()
                                && flatten(lockedHouse.meal().nutritionLine()).contains("meal.nutrition.locked"),
                        "locked house view must hide nutrition bars and recommendations");
                helper.assertTrue(lockedHouse.residents().people().get(0).bars().size() == 2,
                        "locked resident card must keep only health and mental bars");
                helper.assertTrue(lockedHouse.notes().stream().noneMatch(note -> note.problem().equals("nutrition")),
                        "locked house overview must not name specific nutrient deficits");
                helper.assertTrue(lockedHouse.notes().stream()
                                .noneMatch(note -> (flatten(note.line()) + " " + flatten(note.action())).contains("board.nutrient.")),
                        "no locked house note may name a nutrient");

                HouseView emptyWarehouse = HouseViewPresenter.present(new HouseViewPresenter.Inputs(
                        house, housePos, List.of(resident), town, "Pine Ridge", 5, helper.getLevel(), true));
                helper.assertTrue(emptyWarehouse.meal().nutritionUnlocked()
                                && emptyWarehouse.meal().nutrition().size() == 4
                                && emptyWarehouse.meal().recommendations().isEmpty()
                                && flatten(emptyWarehouse.meal().recommendationNote()).contains("meal.recommend.need_two"),
                        "empty warehouse with two deficits must advise stocking those nutrient categories: "
                                + flatten(emptyWarehouse.meal().recommendationNote()));

                // Stock warehouse with bread (carb only — not needed), cooked beef (protein), and carrot (vegetable)
                town.getActionExecutorHandler().execute(new TownResourceActions.VirtualResourceAttributeAction(
                        VirtualResourceType.MAX_CAPACITY.generateAttribute(0), 1000, ResourceActionType.ADD, ResourceActionMode.ATTEMPT));
                town.getActionExecutorHandler().execute(new TownResourceActions.ItemResourceAction(
                        new ItemStack(Items.BREAD), ResourceActionType.ADD, 20, ResourceActionMode.ATTEMPT));
                town.getActionExecutorHandler().execute(new TownResourceActions.ItemResourceAction(
                        new ItemStack(Items.COOKED_BEEF), ResourceActionType.ADD, 12, ResourceActionMode.ATTEMPT));
                town.getActionExecutorHandler().execute(new TownResourceActions.ItemResourceAction(
                        new ItemStack(Items.CARROT), ResourceActionType.ADD, 15, ResourceActionMode.ATTEMPT));

                HouseView stockedHouse = HouseViewPresenter.present(new HouseViewPresenter.Inputs(
                        house, housePos, List.of(resident), town, "Pine Ridge", 5, helper.getLevel(), true));
                helper.assertTrue(!stockedHouse.meal().recommendations().isEmpty(),
                        "stocked warehouse must produce concrete food recommendations");
                List<net.minecraft.world.item.Item> recItems = stockedHouse.meal().recommendations().stream()
                        .map(line -> line.icon().getItem()).toList();
                helper.assertTrue(recItems.contains(Items.COOKED_BEEF) && recItems.contains(Items.CARROT)
                                && !recItems.contains(Items.BREAD),
                        "recommendations must pick deficit-closing beef and carrot and exclude unneeded bread, got " + recItems);
                helper.assertTrue(flatten(stockedHouse.meal().recommendationNote()).contains("meal.recommend.focus_two"),
                        "stocked recommendations must name priority deficit channels: "
                                + flatten(stockedHouse.meal().recommendationNote()));
                // Verify zero decimals in recommendation texts
                for (var line : stockedHouse.meal().recommendations()) {
                    String text = flatten(line.amount()) + " " + flattenAll(line.tooltip());
                    helper.assertTrue(!DECIMAL.matcher(text).find(), "recommendation text must not show decimals: " + text);
                }

                helper.assertTrue(TeamResearchService.grantResult(player, nutritionFinding).succeeded(),
                        "granting food_nutrition finding must succeed");
                helper.assertTrue(KnowledgeViews.isFoodNutritionUnlocked(player),
                        "acquiring food_nutrition finding must unlock nutrition views");
                helper.succeed();
            } finally {
                revokeQuietly(player, nutritionFinding);
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "kv_nutrition_boards", timeoutTicks = 40)
    public static void foodNutritionLockCoversMayorsSealBoardsAndTips(GameTestHelper helper) {
        TeamDataHolder team = CTeamDataManager.INSTANCE.get(new TestTeam(UUID.randomUUID(), "Birch Hollow"));
        TeamTownData townData = team.getData(FHSpecialDataTypes.TOWN_DATA);
        townData.createTeamTown().setName("Birch Hollow");
        BlockPos housePos = helper.absolutePos(new BlockPos(3, 2, 3));
        HouseBuilding house = new HouseBuilding(housePos);
        house.setInitialized(true);
        house.setIsStructureValid(true);
        house.setConnectivityWorkable(true);
        house.setArea(64);
        house.setVolume(256);
        house.setMaxResidents(3);
        house.setTemperature(20.0);
        townData.applyBuildingUpdate(Map.of(housePos, house), Set.of());
        Resident resident = new Resident("Ilse", "Frost");
        resident.setHealth(80.0);
        resident.setMental(80.0);
        resident.completeNutritionMeal(new ResidentNutrition(90.0, 90.0, 15.0, 25.0));
        TeamTown town = townData.createTeamTown();
        town.addResident(resident);
        resident.setHousePos(housePos);
        house.addResident(resident);

        // Mayor's seal (Town Hall): the four nutrient bars only with food nutrition knowledge.
        TownHallPresenter.TownHallView lockedHall = TownHallPresenter.present(new TownHallPresenter.Inputs(town, townData, null, 5, false));
        TownHallPresenter.TownHallView openHall = TownHallPresenter.present(new TownHallPresenter.Inputs(town, townData, null, 5, true));
        helper.assertTrue(lockedHall.people().size() == 1 && openHall.people().size() == 1
                        && openHall.people().get(0).bars().size() == lockedHall.people().get(0).bars().size() + 4,
                "locked Town Hall resident card must drop exactly the four nutrient bars");

        // Unfit-worker notes on every board say "poor diet" without naming the nutrient while locked.
        helper.assertTrue(!ResidentNutritionExplanation.limitingNutrients(resident, 1).isEmpty(),
                "test resident must have a limiting nutrient");
        Person person = HouseViewPresenter.present(new HouseViewPresenter.Inputs(house, housePos, List.of(resident), town,
                "Birch Hollow", 5, helper.getLevel(), false)).residents().people().get(0);
        Note lockedNote = BoardPresenters.unfitNote(resident, person, List.of(person), town.getTownBuildings(), false);
        Note openNote = BoardPresenters.unfitNote(resident, person, List.of(person), town.getTownBuildings(), true);
        String lockedText = flatten(lockedNote.line()) + " " + flatten(lockedNote.action());
        String openText = flatten(openNote.line()) + " " + flatten(openNote.action());
        helper.assertTrue(lockedNote.problem().equals("sick_food") && lockedText.contains("note.sick.food.locked")
                        && !lockedText.contains("board.nutrient."),
                "locked unfit note must not name the nutrient: " + lockedText);
        helper.assertTrue(openText.contains("board.nutrient."), "unlocked unfit note must name the nutrient: " + openText);

        // Town event tips fall back to generic malnutrition texts while locked.
        helper.assertTrue(TownSignalTipPresentationModel.eventKey(TownSignalEvent.Type.NUTRITION_PROTEIN_SEVERE, false)
                        .equals("tips.frostedheart.town.event.nutrition_severe")
                        && TownSignalTipPresentationModel.eventKey(TownSignalEvent.Type.NUTRITION_VEGETABLE_RECOVERED, false)
                        .equals("tips.frostedheart.town.event.nutrition_recovered")
                        && TownSignalTipPresentationModel.eventKey(TownSignalEvent.Type.NUTRITION_PROTEIN_SEVERE, true)
                        .equals(TownSignalTipPresentationModel.eventKey(TownSignalEvent.Type.NUTRITION_PROTEIN_SEVERE))
                        && TownSignalTipPresentationModel.eventKey(TownSignalEvent.Type.HOUSE_TEMPERATURE_UNSAFE, false)
                        .equals(TownSignalTipPresentationModel.eventKey(TownSignalEvent.Type.HOUSE_TEMPERATURE_UNSAFE)),
                "town event tips must hide only the nutrient name while locked");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "kv_infrared", timeoutTicks = 40)
    public static void infraredViewFourTiersAndRevocation(GameTestHelper helper) {
        ResourceLocation topicId = id("gametest/ir_topic");
        ResourceLocation t1 = id("gametest/ir_1");
        ResourceLocation t2 = id("gametest/ir_2");
        ResourceLocation t3 = id("gametest/ir_3");
        withIsolatedEnv(helper, "kv-infrared", player -> {
            try {
                installFindings(topicId,
                        new ResearchResult.Finding(t1, List.of(KnowledgeViews.INFRARED_TIER_1)),
                        new ResearchResult.Finding(t2, List.of(KnowledgeViews.INFRARED_TIER_2)),
                        new ResearchResult.Finding(t3, List.of(KnowledgeViews.INFRARED_TIER_3)));

                helper.assertTrue(KnowledgeViews.infraredScanRadius(player) == 8,
                        "managed infrared view starts at 8 blocks, got " + KnowledgeViews.infraredScanRadius(player));
                helper.assertTrue(TeamResearchService.grantResult(player, t1).succeeded(), "grant tier 1");
                helper.assertTrue(KnowledgeViews.infraredScanRadius(player) == 16,
                        "tier 1 infrared radius must be 16, got " + KnowledgeViews.infraredScanRadius(player));
                helper.assertTrue(TeamResearchService.grantResult(player, t2).succeeded(), "grant tier 2");
                helper.assertTrue(KnowledgeViews.infraredScanRadius(player) == 32,
                        "tier 2 infrared radius must be 32, got " + KnowledgeViews.infraredScanRadius(player));
                helper.assertTrue(TeamResearchService.grantResult(player, t3).succeeded(), "grant tier 3");
                helper.assertTrue(KnowledgeViews.infraredScanRadius(player) == 64,
                        "tier 3 infrared radius must be 64, got " + KnowledgeViews.infraredScanRadius(player));

                helper.assertTrue(TeamResearchService.revokeResult(player, t3).succeeded(), "revoke tier 3");
                helper.assertTrue(KnowledgeViews.infraredScanRadius(player) == 32, "revoking tier 3 returns to 32");
                helper.assertTrue(TeamResearchService.revokeResult(player, t2).succeeded(), "revoke tier 2");
                helper.assertTrue(KnowledgeViews.infraredScanRadius(player) == 16, "revoking tier 2 returns to 16");
                helper.assertTrue(TeamResearchService.revokeResult(player, t1).succeeded(), "revoke tier 1");
                helper.assertTrue(KnowledgeViews.infraredScanRadius(player) == 8, "revoking tier 1 returns to 8");
                helper.succeed();
            } finally {
                revokeQuietly(player, t3, t2, t1);
            }
        });
    }

    @GameTest(template = "phase0a_empty", batch = "kv_bypass_codec", timeoutTicks = 40)
    public static void infoLocksBypassModesPermissionsAndCodecRoundTrip(GameTestHelper helper) {
        boolean previousConfig = FRConfig.SERVER.enableKnowledgeInfoLocks.get();
        ResourceLocation topicId = id("gametest/bypass_topic");
        withIsolatedEnv(helper, "kv-bypass", player -> {
            try {
                installFindings(topicId,
                        new ResearchResult.Finding(id("gametest/b_f3"), List.of(KnowledgeViews.WEATHER_FORECAST_DAYS_3)),
                        new ResearchResult.Finding(id("gametest/b_crop"), List.of(KnowledgeViews.CROP_TEMPERATURE_ALL)),
                        new ResearchResult.Finding(id("gametest/b_food"), List.of(KnowledgeViews.FOOD_NUTRITION)),
                        new ResearchResult.Finding(id("gametest/b_ir"), List.of(KnowledgeViews.INFRARED_TIER_1)));

                // Pure truth table
                helper.assertTrue(!KnowledgeInfoLocks.bypasses(KnowledgeInfoLocks.Mode.AUTO, false, true)
                                && KnowledgeInfoLocks.bypasses(KnowledgeInfoLocks.Mode.AUTO, true, true)
                                && KnowledgeInfoLocks.bypasses(KnowledgeInfoLocks.Mode.BYPASS, false, true)
                                && !KnowledgeInfoLocks.bypasses(KnowledgeInfoLocks.Mode.ENFORCE, true, true)
                                && KnowledgeInfoLocks.bypasses(KnowledgeInfoLocks.Mode.ENFORCE, false, false),
                        "info-lock bypass truth table must match AUTO/BYPASS/ENFORCE and config switch");

                // Survival AUTO -> locked
                player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
                KnowledgeInfoLocks.store(player, KnowledgeInfoLocks.Mode.AUTO);
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 1
                                && KnowledgeViews.infraredScanRadius(player) == 8
                                && !KnowledgeViews.isCropTemperatureUnlocked(Blocks.WHEAT, player)
                                && !KnowledgeViews.isFoodNutritionUnlocked(player),
                        "survival AUTO must enforce managed info locks");

                // Creative AUTO -> bypassed
                player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 5
                                && KnowledgeViews.infraredScanRadius(player) == 64
                                && KnowledgeViews.isCropTemperatureUnlocked(Blocks.WHEAT, player)
                                && KnowledgeViews.isFoodNutritionUnlocked(player),
                        "creative AUTO must bypass all info locks");

                // Creative ENFORCE -> locked for QA testing
                KnowledgeInfoLocks.store(player, KnowledgeInfoLocks.Mode.ENFORCE);
                helper.assertTrue(player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                                .getString(KnowledgeInfoLocks.TAG).equals("enforce"),
                        "mode must persist in Player.PERSISTED_NBT_TAG");
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 1
                                && KnowledgeViews.infraredScanRadius(player) == 8
                                && !KnowledgeViews.isCropTemperatureUnlocked(Blocks.WHEAT, player)
                                && !KnowledgeViews.isFoodNutritionUnlocked(player),
                        "creative ENFORCE must enforce team knowledge locks");

                // Survival BYPASS -> bypassed
                player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
                KnowledgeInfoLocks.store(player, KnowledgeInfoLocks.Mode.BYPASS);
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 5
                                && KnowledgeViews.infraredScanRadius(player) == 64
                                && KnowledgeViews.isCropTemperatureUnlocked(Blocks.WHEAT, player)
                                && KnowledgeViews.isFoodNutritionUnlocked(player),
                        "survival BYPASS must bypass all info locks");

                // Unauthorized player loses override on login check; command requires permission level 2
                helper.assertTrue(KnowledgeInfoLocks.clearIfUnauthorized(player)
                                && KnowledgeInfoLocks.mode(player) == KnowledgeInfoLocks.Mode.AUTO,
                        "player without permission level 2 must drop override to AUTO");
                CommandSourceStack source = player.createCommandSourceStack().withPermission(0);
                CommandNode<CommandSourceStack> cmdNode = KnowledgeInfoLocks.command().build();
                helper.assertTrue(!cmdNode.canUse(source) && cmdNode.canUse(source.withPermission(2)),
                        "/knowledge info_locks must require permission level 2");

                // Global config switch disables locks even under ENFORCE
                KnowledgeInfoLocks.store(player, KnowledgeInfoLocks.Mode.ENFORCE);
                FRConfig.SERVER.enableKnowledgeInfoLocks.set(false);
                helper.assertTrue(KnowledgeViews.visibleForecastDays(player) == 5
                                && KnowledgeViews.infraredScanRadius(player) == 64,
                        "enableKnowledgeInfoLocks=false must bypass locks globally");
                FRConfig.SERVER.enableKnowledgeInfoLocks.set(true);

                // Teamless FakePlayer safely falls back to ownerless managed projection without NPE
                ServerPlayer teamless = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "kv-fake"));
                TeamsAPIProvider spProvider = TeamsAPI.getAPI();
                TeamsAPI.register(new TeamsAPIProvider() {
                    @Override public com.teammoeg.chorda.dataholders.team.AbstractTeam getTeamByPlayer(ServerPlayer p) { return null; }
                    @Override public com.teammoeg.chorda.dataholders.team.AbstractTeam getTeamByUuid(UUID id) { return null; }
                    @Override public String getProviderName() { return "gametest-null"; }
                });
                try {
                    helper.assertTrue(KnowledgeViews.visibleForecastDays(teamless) == 1
                                    && !KnowledgeViews.isFoodNutritionUnlocked(teamless),
                            "teamless player must safely resolve ownerless managed projection");
                } finally {
                    TeamsAPI.register(spProvider);
                }

                // KnowledgeProjection CODEC round-trip (new object format + legacy list fallback)
                KnowledgeProjection.FindingEntry entry = new KnowledgeProjection.FindingEntry(
                        id("gametest/sample_finding"),
                        List.of(KnowledgeViews.WEATHER_FORECAST_DAYS_3),
                        new AccessSource.ResultSource(topicId, ResearchResult.ResultType.FINDING, id("gametest/sample_finding")));
                KnowledgeProjection original = new KnowledgeProjection(
                        List.of(entry),
                        Set.of(KnowledgeViews.WEATHER_FORECAST_DAYS_3, KnowledgeViews.WEATHER_FORECAST_DAYS_5));
                Tag encoded = KnowledgeProjection.CODEC.encodeStart(NbtOps.INSTANCE, original)
                        .getOrThrow(false, msg -> { throw new AssertionError(msg); });
                KnowledgeProjection decoded = KnowledgeProjection.CODEC.parse(NbtOps.INSTANCE, encoded)
                        .getOrThrow(false, msg -> { throw new AssertionError(msg); });
                helper.assertTrue(decoded.hasFinding(entry.findingId())
                                && decoded.hasView(KnowledgeViews.WEATHER_FORECAST_DAYS_3)
                                && decoded.isViewManaged(KnowledgeViews.WEATHER_FORECAST_DAYS_5)
                                && !decoded.hasView(KnowledgeViews.WEATHER_FORECAST_DAYS_5),
                        "KnowledgeProjection CODEC must preserve findings and managed_views");

                // Legacy list-format compatibility decode
                CompoundTag encodedObj = (CompoundTag) encoded;
                Tag legacyList = encodedObj.get("findings");
                KnowledgeProjection legacyDecoded = KnowledgeProjection.CODEC.parse(NbtOps.INSTANCE, legacyList)
                        .getOrThrow(false, msg -> { throw new AssertionError(msg); });
                helper.assertTrue(legacyDecoded.hasFinding(entry.findingId()) && legacyDecoded.managedViews().isEmpty(),
                        "KnowledgeProjection CODEC must still decode legacy list format");

                // KnowledgeSyncSnapshot CODEC preserves info_lock_mode & info_locks_enabled
                KnowledgeSyncSnapshot snapshot = KnowledgeSyncSnapshot.create(
                        KnowledgeDataAPI.getData(player).team(), false, KnowledgeInfoLocks.Mode.ENFORCE);
                Tag snapTag = KnowledgeSyncSnapshot.CODEC.encodeStart(NbtOps.INSTANCE, snapshot)
                        .getOrThrow(false, msg -> { throw new AssertionError(msg); });
                KnowledgeSyncSnapshot decodedSnap = KnowledgeSyncSnapshot.CODEC.parse(NbtOps.INSTANCE, snapTag)
                        .getOrThrow(false, msg -> { throw new AssertionError(msg); });
                helper.assertTrue(decodedSnap.infoLockMode() == KnowledgeInfoLocks.Mode.ENFORCE
                                && decodedSnap.infoLocksEnabled()
                                && decodedSnap.knowledge().isViewManaged(KnowledgeViews.FOOD_NUTRITION),
                        "KnowledgeSyncSnapshot CODEC must preserve infoLockMode, infoLocksEnabled, and managed views");

                helper.succeed();
            } finally {
                FRConfig.SERVER.enableKnowledgeInfoLocks.set(previousConfig);
                KnowledgeInfoLocks.store(player, KnowledgeInfoLocks.Mode.AUTO);
            }
        });
    }

    // ------------------------------------------------------------------ helpers

    private static void withIsolatedEnv(GameTestHelper helper, String playerName, java.util.function.Consumer<ServerPlayer> body) {
        ResearchResultCatalog.Snapshot previousCatalog = ResearchResultCatalog.current();
        TeamsAPIProvider previousProvider = TeamsAPI.getAPI();
        TeamsAPI.register(new SinglePlayerTeamAPIProvider());
        ServerPlayer player = survivalPlayer(helper, playerName);
        try {
            body.accept(player);
        } finally {
            KnowledgeInfoLocks.store(player, KnowledgeInfoLocks.Mode.AUTO);
            restoreCatalog(previousCatalog);
            TeamsAPI.register(previousProvider);
        }
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(FHMain.MODID, path);
    }

    private record TestTeam(UUID id, String name) implements AbstractTeam {
        @Override public java.util.Collection<ServerPlayer> getOnlineMembers() { return List.of(); }
        @Override public UUID getId() { return id; }
        @Override public String getName() { return name; }
        @Override public UUID getOwner() { return id; }
    }

    private static ServerPlayer survivalPlayer(GameTestHelper helper, String name) {
        ServerPlayer player = new ServerPlayer(
                helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), name));
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        KnowledgeInfoLocks.store(player, KnowledgeInfoLocks.Mode.AUTO);
        return player;
    }

    private static void installFindings(ResourceLocation topicId, ResearchResult.Finding... findings) {
        ResearchTopicDefinition topic = new ResearchTopicDefinition(
                1, ResearchTopicDefinition.Presentation.EMPTY, List.of(findings), List.of());
        ResearchResultCatalog.install(new ResearchResultCatalog.Candidate(Map.of(topicId, topic), Map.of()));
        TechnologyAccessResolver.invalidateAll();
    }

    private static void restoreCatalog(ResearchResultCatalog.Snapshot previous) {
        ResearchResultCatalog.install(new ResearchResultCatalog.Candidate(previous.topics(), previous.profiles()));
        TechnologyAccessResolver.invalidateAll();
    }

    private static void revokeQuietly(ServerPlayer player, ResourceLocation... ids) {
        for (ResourceLocation id : ids) {
            TeamResearchService.revokeResult(player, id);
        }
    }

    private static boolean hasTranslationKey(List<Component> lines, String key) {
        if (lines == null) return false;
        for (Component line : lines) {
            if (hasTranslationKey(line, key)) return true;
        }
        return false;
    }

    private static boolean hasTranslationKey(Component component, String key) {
        if (component == null) return false;
        if (component.getContents() instanceof TranslatableContents translatable) {
            if (key.equals(translatable.getKey())) return true;
            for (Object arg : translatable.getArgs()) {
                if (arg instanceof Component nested && hasTranslationKey(nested, key)) return true;
            }
        }
        for (Component sibling : component.getSiblings()) {
            if (hasTranslationKey(sibling, key)) return true;
        }
        return false;
    }

    private static String flattenAll(List<Component> lines) {
        if (lines == null) return "";
        StringBuilder out = new StringBuilder();
        for (Component line : lines) out.append(flatten(line)).append('\n');
        return out.toString();
    }

    private static String flatten(Component component) {
        if (component == null) return "";
        StringBuilder out = new StringBuilder();
        if (component.getContents() instanceof TranslatableContents translatable) {
            out.append(translatable.getKey());
            for (Object arg : translatable.getArgs()) {
                out.append(' ');
                out.append(arg instanceof Component nested ? flatten(nested) : String.valueOf(arg));
            }
        } else if (component.getContents() instanceof LiteralContents literal) {
            out.append(literal.text());
        }
        for (Component sibling : component.getSiblings()) {
            out.append(' ').append(flatten(sibling));
        }
        return out.toString();
    }
}
