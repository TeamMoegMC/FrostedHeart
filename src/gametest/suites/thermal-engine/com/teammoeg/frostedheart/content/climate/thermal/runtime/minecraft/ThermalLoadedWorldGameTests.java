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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.PriorityQueue;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.SinglePlayerTeam;
import com.teammoeg.chorda.multiblock.CMultiblockHelper;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHAttributes;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.bootstrap.common.FHMobEffects;
import com.teammoeg.frostedheart.bootstrap.common.FHMultiblocks;
import com.teammoeg.frostedheart.content.climate.FHTemperatureDifficulty;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.block.generator.GeneratorState;
import com.teammoeg.frostedheart.content.climate.block.radiator.RadiatorState;
import com.teammoeg.frostedheart.content.climate.data.BiomeTempData;
import com.teammoeg.frostedheart.content.climate.data.ArmorTempData;
import com.teammoeg.frostedheart.content.climate.data.WorldTempData;
import com.teammoeg.frostedheart.content.climate.player.PlayerTemperatureComputation;
import com.teammoeg.frostedheart.content.climate.player.PlayerTemperatureData;
import com.teammoeg.frostedheart.content.climate.player.PlayerTemperatureData.BodyPart;
import com.teammoeg.frostedheart.content.climate.thermal.consumer.TownThermalProjection;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticField;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalFieldKey;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.ThermalPageHandle;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.query.ThermalEnvironmentSample;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftPageManager;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftThermalSectionAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.PhysicalSourceSpatialIndex;
import com.teammoeg.frostedheart.content.steamenergy.HeatEndpoint;
import com.teammoeg.frostedheart.content.steamenergy.fountain.FountainTileEntity;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.infrastructure.data.FHRecipeCachingReloadListener;
import com.teammoeg.frostedheart.util.mixin.ICampfireExtra;

import blusunrize.immersiveengineering.api.multiblocks.TemplateMultiblock;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.Services;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(FHMain.MODID)
@PrefixGameTestTemplate(false)
public final class ThermalLoadedWorldGameTests {
    private static final String TEMPLATE = "phase0a_empty";

    @GameTest(template = TEMPLATE, batch = "thermal_stable_environment_attribute", timeoutTicks = 100)
    public static void stablePlayerEnvironmentReusesItsModifierAndObservesChanges(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        var player = FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "ThermalAttrTest"));
        BlockPos pos = helper.absolutePos(new BlockPos(2, 3, 2));
        player.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
        var data = new PlayerTemperatureData();
        var attribute = player.getAttribute(FHAttributes.ENV_TEMPERATURE.get());
        var fieldKey = ThermalFieldKey.of(FHMain.rl("gametest_attribute"), player.getUUID(), 0);
        var extra = new net.minecraft.world.entity.ai.attributes.AttributeModifier(java.util.UUID.randomUUID(),
                "test environment bonus", 5, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION);
        try {
            PlayerTemperatureComputation.updatePlayer(player, data, 20);
            var first = attribute.getModifier(PlayerTemperatureComputation.ENV_TEMP_ATTRIBUTE_UUID);
            helper.assertTrue(first != null, "production player update must install its environment modifier");
            PlayerTemperatureComputation.updatePlayer(player, data, 20);
            helper.assertTrue(attribute.getModifier(PlayerTemperatureComputation.ENV_TEMP_ATTRIBUTE_UUID) == first,
                    "unchanged sampled air must reuse the modifier");
            attribute.addTransientModifier(extra);
            PlayerTemperatureComputation.updatePlayer(player, data, 20);
            helper.assertTrue(attribute.getModifier(PlayerTemperatureComputation.ENV_TEMP_ATTRIBUTE_UUID) == first
                            && Math.abs(attribute.getValue() - first.getAmount() - 5) < 1e-6,
                    "reused air input must still observe another modifier's change");
            MinecraftGameplayFields.upsert(level, new ThermalAnalyticField(fieldKey, 100,
                    ThermalAnalyticField.CombineMode.OVERRIDE, player.getX(), player.getEyeY(), player.getZ(), 2, 20));
            PlayerTemperatureComputation.updatePlayer(player, data, 20);
            helper.assertTrue(attribute.getModifier(PlayerTemperatureComputation.ENV_TEMP_ATTRIBUTE_UUID).getAmount() == 20
                            && Math.abs(attribute.getValue() - 25) < 1e-6,
                    "a changed field must update sampled air while retaining other modifiers");
            helper.succeed();
        } finally {
            attribute.removeModifier(extra);
            MinecraftGameplayFields.remove(level, fieldKey);
            MinecraftThermalInput.closeActiveLevel(level);
        }
    }

    @GameTest(template = TEMPLATE, batch = "thermal_player_clothing_production", timeoutTicks = 180)
    public static void realClothingSlowsColdLossWhileCampfireStillWarms(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos position = helper.absolutePos(new BlockPos(4, 2, 2));
        BlockPos fire = helper.absolutePos(new BlockPos(2, 2, 2));
        var player = FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "ClothingTest"));
        player.setPos(position.getX() + .5D, position.getY(), position.getZ() + .5D);
        ThermalFieldKey fieldKey = ThermalFieldKey.of(FHMain.rl("gametest_clothing"), player.getUUID(), 0);
        ItemStack original = player.getItemBySlot(EquipmentSlot.CHEST).copy();
        MinecraftGameplayFields.upsert(level, new ThermalAnalyticField(fieldKey, 100,
                ThermalAnalyticField.CombineMode.OVERRIDE,
                player.getX(), player.getEyeY(), player.getZ(), 5, -15));
        try {
            ItemStack wool = new ItemStack(FHItems.wool_jacket.get());
            ItemStack bear = new ItemStack(FHItems.polar_bear_jacket.get());
            helper.assertTrue(ArmorTempData.getData(wool, BodyPart.TORSO) != null
                            && ArmorTempData.getData(bear, BodyPart.TORSO) != null,
                    "production clothing recipes must be loaded");

            player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            PlayerTemperatureData naked = new PlayerTemperatureData();
            PlayerTemperatureComputation.updatePlayer(player, naked, 20);
            player.setItemSlot(EquipmentSlot.CHEST, wool);
            PlayerTemperatureData dressed = new PlayerTemperatureData();
            PlayerTemperatureComputation.updatePlayer(player, dressed, 20);
            player.setItemSlot(EquipmentSlot.CHEST, bear);
            PlayerTemperatureData heavy = new PlayerTemperatureData();
            PlayerTemperatureComputation.updatePlayer(player, heavy, 20);
            helper.assertTrue(naked.getCoreBodyTemp() < dressed.getCoreBodyTemp()
                            && dressed.getCoreBodyTemp() < heavy.getCoreBodyTemp(),
                    "real armor and player update must progressively reduce cold loss");
            helper.assertTrue(Math.abs(heavy.getEnvTemp() - heavy.getSampledAirTemperatureC()) < 0.01F,
                    "HUD environment must report sampled Air, not wind-equivalent temperature");

            player.addEffect(new MobEffectInstance(FHMobEffects.WET.get(), 100));
            PlayerTemperatureData wetHeavy = new PlayerTemperatureData();
            PlayerTemperatureComputation.updatePlayer(player, wetHeavy, 20);
            helper.assertTrue(wetHeavy.getCoreBodyTemp() < heavy.getCoreBodyTemp(),
                    "Wet must add cooling while the same clothing remains equipped");
            player.removeEffect(FHMobEffects.WET.get());

            campfire(level, fire, true);
            helper.runAfterDelay(80, () -> {
                try {
                    PlayerTemperatureData nearFire = new PlayerTemperatureData();
                    PlayerTemperatureComputation.updatePlayer(player, nearFire, 20);
                    helper.assertTrue(nearFire.getSampledRadiantFluxWPerM2() > 0.0F,
                            "lit campfire must deliver direct radiation to the clothed player");
                    helper.assertTrue(nearFire.getCoreBodyTemp() > heavy.getCoreBodyTemp(),
                            "campfire radiation must improve the clothed player's heat balance");
                    helper.succeed();
                } finally {
                    level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
                    player.setItemSlot(EquipmentSlot.CHEST, original);
                    player.removeEffect(FHMobEffects.WET.get());
                    MinecraftGameplayFields.remove(level, fieldKey);
                    MinecraftThermalInput.closeActiveLevel(level);
                }
            });
        } catch (RuntimeException | AssertionError error) {
            player.setItemSlot(EquipmentSlot.CHEST, original);
            player.removeEffect(FHMobEffects.WET.get());
            MinecraftGameplayFields.remove(level, fieldKey);
            MinecraftThermalInput.closeActiveLevel(level);
            throw error;
        }
    }

    @GameTest(template = TEMPLATE, batch = "thermal_player_regulation_production", timeoutTicks = 100)
    public static void foodEnabledColdRegulationImprovesRealPlayerHeatBalance(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        var player = FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "RegulationTest"));
        BlockPos position = helper.absolutePos(new BlockPos(4, 2, 2));
        player.setPos(position.getX() + .5D, position.getY(), position.getZ() + .5D);
        ThermalFieldKey fieldKey = ThermalFieldKey.of(FHMain.rl("gametest_regulation"), player.getUUID(), 0);
        MinecraftGameplayFields.upsert(level, new ThermalAnalyticField(fieldKey, 100,
                ThermalAnalyticField.CombineMode.OVERRIDE,
                player.getX(), player.getEyeY(), player.getZ(), 5, -15));
        int originalFood = player.getFoodData().getFoodLevel();
        try {
            player.getFoodData().setFoodLevel(20);
            PlayerTemperatureData fed = new PlayerTemperatureData();
            fed.setDifficulty(FHTemperatureDifficulty.normal);
            fed.setAllPartsBodyTemp(-0.2F);
            PlayerTemperatureComputation.updatePlayer(player, fed, 20);

            player.getFoodData().setFoodLevel(0);
            PlayerTemperatureData hungry = new PlayerTemperatureData();
            hungry.setDifficulty(FHTemperatureDifficulty.normal);
            hungry.setAllPartsBodyTemp(-0.2F);
            PlayerTemperatureComputation.updatePlayer(player, hungry, 20);
            helper.assertTrue(fed.getCoreBodyTemp() > hungry.getCoreBodyTemp(),
                    "food-enabled cold regulation must improve body heat balance");
            helper.succeed();
        } finally {
            player.getFoodData().setFoodLevel(originalFood);
            MinecraftGameplayFields.remove(level, fieldKey);
            MinecraftThermalInput.closeActiveLevel(level);
        }
    }

    @GameTest(template = TEMPLATE, batch = "thermal_campfire_ignition_callback", timeoutTicks = 120)
    public static void campfireIgnitionBootstrapsOnlyAfterPlacementIsAccepted(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos fire = helper.absolutePos(new BlockPos(2, 2, 2));
        campfire(level, fire, false);
        MinecraftThermalInput.closeActiveLevel(level);
        var player = FakePlayerFactory.getMinecraft(level);
        ItemStack previous = player.getMainHandItem();
        ItemStack lighter = new ItemStack(Items.FLINT_AND_STEEL);
        player.setItemInHand(InteractionHand.MAIN_HAND, lighter);
        UseOnContext use = new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(fire), Direction.UP, fire, false));
        boolean[] cancelled = {false};
        Consumer<BlockEvent.EntityPlaceEvent> reject = event -> {
            if (event.getLevel() == level && event.getPos().equals(fire)) {
                cancelled[0] = true;
                event.setCanceled(true);
            }
        };
        try {
            level.setBlockAndUpdate(fire.east(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(fire.east(), Blocks.AIR.defaultBlockState());
            helper.assertTrue(owner(level, fire) == null, "ordinary block changes must not bootstrap thermal runtime");
            MinecraftForge.EVENT_BUS.addListener(reject);
            try {
                lighter.useOn(use);
            } finally {
                MinecraftForge.EVENT_BUS.unregister(reject);
            }
            helper.assertTrue(cancelled[0] && !level.getBlockState(fire).getValue(CampfireBlock.LIT),
                    "real Forge placement cancellation must restore the unlit campfire");
            helper.assertTrue(owner(level, fire) == null, "cancelled ignition must not create a runtime");
            helper.assertTrue(lighter.useOn(use).consumesAction(), "accepted flint-and-steel use must ignite the campfire");
            helper.assertTrue(level.getBlockState(fire).getValue(CampfireBlock.LIT) && owner(level, fire) != null,
                    "same-block ignition must bootstrap through CampfireBlock.onPlace");
        } finally {
            player.setItemInHand(InteractionHand.MAIN_HAND, previous);
        }
        MinecraftThermalInput input = owner(level, fire).input();
        helper.runAfterDelay(40, () -> {
            try {
                helper.assertTrue(present(input, fire), "accepted ignition must enter the normal source discovery path");
                helper.succeed();
            } finally {
                level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
                MinecraftThermalInput.closeActiveLevel(level);
            }
        });
    }

    @GameTest(template = TEMPLATE, batch = "thermal_complete_tag_reload", timeoutTicks = 900)
    public static void completeReloadRebuildsMaterialProfilesAfterTagsBind(GameTestHelper helper) throws IOException {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos fire = helper.absolutePos(new BlockPos(2, 2, 2));
        campfire(level, fire, true);
        MinecraftThermalInput original = owner(level, fire).input();
        var before = MinecraftThermalProfiles.prepare();
        int stoneMaterial = before.signatures().materialProfileId(before.states().signatureId(Blocks.STONE.defaultBlockState()));
        int woolMaterial = before.signatures().materialProfileId(before.states().signatureId(Blocks.WHITE_WOOL.defaultBlockState()));
        helper.assertTrue(stoneMaterial != woolMaterial, "the fixture must change a real material classification");
        var selected = new ArrayList<>(server.getPackRepository().getSelectedIds());
        Path packs = Files.createDirectories(server.getWorldPath(LevelResource.DATAPACK_DIR));
        Path pack = Files.createTempDirectory(packs, "thermal-tags-");
        try {
            Files.writeString(pack.resolve("pack.mcmeta"),
                    "{\"pack\":{\"pack_format\":15,\"description\":\"Thermal GameTest tag reload\"}}");
            Path tags = Files.createDirectories(pack.resolve("data/minecraft/tags/blocks"));
            Files.writeString(tags.resolve("wool.json"), "{\"replace\":false,\"values\":[\"minecraft:stone\"]}");
            server.getPackRepository().reload();
            String packId = "file/" + pack.getFileName();
            helper.assertTrue(server.getPackRepository().getAvailableIds().contains(packId),
                    "the server must discover the real test datapack");
            var withFixture = new ArrayList<>(selected);
            withFixture.add(packId);
            server.reloadResources(withFixture).join();
            helper.assertTrue(Blocks.STONE.defaultBlockState().is(net.minecraft.tags.BlockTags.WOOL),
                    "the complete server reload must bind the new wool tag");
            // Other loaded chunks can win startup. Wait for this particular heat source's discovery slot.
            helper.startSequence().thenWaitUntil(() -> {
                java.util.Map<ServerLevel, MinecraftThermalInput> active = read(MinecraftThermalInput.class, "ACTIVE");
                MinecraftThermalInput now = active.get(level);
                helper.assertTrue(now != null && now != original && present(now, fire),
                        "reload discovers the existing lit fire after tags bind: runtime=" + (now != null)
                                + ", fire=" + level.getBlockState(fire) + ", discovery=" + MinecraftThermalInput.sourceDiscoveryStats(level));
            }).thenExecute(() -> {
                try {
                    var after = MinecraftThermalProfiles.prepare();
                    helper.assertTrue(after.signatures().materialProfileId(after.states().signatureId(Blocks.STONE.defaultBlockState()))
                            == woolMaterial, "the restarted runtime uses the newly bound material tag");
                } finally {
                    restoreMaterialTestPack(level, fire, selected, pack);
                }
                var restored = MinecraftThermalProfiles.prepare();
                helper.assertTrue(restored.signatures().materialProfileId(restored.states().signatureId(Blocks.STONE.defaultBlockState()))
                                == stoneMaterial, "removing the test pack restores the original material table");
            }).thenSucceed();
        } catch (IOException | RuntimeException | Error failure) {
            restoreMaterialTestPack(level, fire, selected, pack);
            throw failure;
        }
    }

    private static void restoreMaterialTestPack(ServerLevel level, BlockPos fire, java.util.List<String> selected, Path pack) {
        var server = level.getServer();
        try {
            server.reloadResources(selected).join();
        } finally {
            level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
            MinecraftThermalInput.closeActiveLevel(level);
            try (var paths = Files.walk(pack)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            server.getPackRepository().reload();
        }
    }

    @GameTest(template = TEMPLATE, batch = "thermal_recipe_temperature_reload", timeoutTicks = 100)
    public static void recipeRebuildInvalidatesCachedNaturalTemperatures(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var biome = level.getBiome(pos).value();
        var biomeKey = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME).getKey(biome);
        var oldBiomes = BiomeTempData.cacheList;
        var oldWorlds = WorldTempData.cacheList;
        float expectedBiome = BiomeTempData.getBiomeTemp(level, biome);
        float expectedWorld = WorldTempData.getWorldTemp(level);
        try {
            BiomeTempData.cacheList = new HashMap<>(oldBiomes);
            BiomeTempData.cacheList.put(biomeKey, new BiomeTempData(biomeKey, expectedBiome + 30));
            WorldTempData.cacheList = new HashMap<>(oldWorlds);
            WorldTempData.cacheList.put(level.dimension().location(), new WorldTempData(level.dimension().location(), expectedWorld + 40));
            WorldTemperature.clear();
            helper.assertTrue(WorldTemperature.biome(level, pos) == expectedBiome + 30
                            && WorldTemperature.dimension(level) == expectedWorld + 40,
                    "old temperature tables must populate the real lookup caches");
            FHRecipeCachingReloadListener.buildRecipeLists(level.getRecipeManager());
            helper.assertTrue(WorldTemperature.biome(level, pos) == expectedBiome
                            && WorldTemperature.dimension(level) == expectedWorld,
                    "production recipe rebuild must expose the loaded recipes without manual cache clearing");
            FHRecipeCachingReloadListener.buildRecipeLists(new net.minecraft.world.item.crafting.RecipeManager());
            helper.assertTrue(BiomeTempData.cacheList.isEmpty() && WorldTempData.cacheList.isEmpty()
                            && WorldTemperature.biome(level, pos) == 0,
                    "an empty recipe set must remove previous temperature recipes and cached results");
            helper.succeed();
        } finally {
            FHRecipeCachingReloadListener.buildRecipeLists(level.getRecipeManager());
        }
    }

    @GameTest(template = TEMPLATE, batch = "thermal_natural_refresh_backlog", timeoutTicks = 140)
    public static void overdueNaturalRefreshWaitsAFullIntervalAfterSampling(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos fire = helper.absolutePos(new BlockPos(2, 2, 2));
        campfire(level, fire, true);
        helper.runAfterDelay(40, () -> {
            MinecraftThermalInput input = owner(level, fire).input();
            Object environment = read(input, "environment");
            PriorityQueue<?> queue = read(environment, "naturalQueue");
            helper.assertTrue(!queue.isEmpty(), "a real source Page must be tracked for natural refresh");
            Object entry = queue.peek();
            long delayedAt = level.getGameTime();
            // Emulate a delayed head entry in the real production queue.
            write(entry, "nextRefreshTick", delayedAt - 990L);
            helper.runAfterDelay(2, () -> {
                try {
                    long next = read(entry, "nextRefreshTick");
                    helper.assertTrue(next >= delayedAt + 200 && next <= level.getGameTime() + 200,
                            "current-world sampling must schedule a full interval, not catch up old deadlines");
                    helper.succeed();
                } finally {
                    level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
                    MinecraftThermalInput.closeActiveLevel(level);
                }
            });
        });
    }

    @GameTest(template = TEMPLATE, batch = "thermal_zero_and_radiation", timeoutTicks = 160)
    public static void zeroPowerAndPureRadiationDoNotSeedConvection(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos fire = helper.absolutePos(new BlockPos(2, 2, 2));
        campfire(level, fire, true);
        double power = FHConfig.COMMON.THERMAL_RUNTIME.campfirePowerW.get();
        double share = FHConfig.COMMON.THERMAL_RUNTIME.campfireRadiationShare.get();
        FHConfig.COMMON.THERMAL_RUNTIME.campfirePowerW.set(0.0);
        MinecraftThermalInput.invalidateGameplayProfilesForRecipeReload();
        MinecraftThermalInput input = start(level, fire);
        helper.runAfterDelay(40, () -> {
            try {
                helper.assertTrue(!present(input, fire), "zero-power fire must not occupy a source slot");
            } finally {
                FHConfig.COMMON.THERMAL_RUNTIME.campfirePowerW.set(power);
                FHConfig.COMMON.THERMAL_RUNTIME.campfireRadiationShare.set(1.0);
                MinecraftThermalInput.invalidateGameplayProfilesForRecipeReload();
            }
            MinecraftThermalInput radiation = start(level, fire);
            helper.runAfterDelay(40, () -> {
                try {
                    PhysicalSourceSpatialIndex sources = read(radiation, "physicalSources");
                    Long2IntOpenHashMap slots = read(sources, "slotsById");
                    helper.assertTrue(present(radiation, fire), "pure radiation must retain its source");
                    byte[] targets = read(sources, "targetCount");
                    helper.assertTrue(targets[slots.get(fire.asLong())] == 0,
                            "zero-share AIR_FACE must not create convection targets: config="
                                    + FHConfig.COMMON.THERMAL_RUNTIME.campfireRadiationShare.get()
                                    + ", sourceAirShare=" + ((MinecraftPhysicalSourceProfile) read(sources, "campfireProfile")).port(0).powerShare());
                    helper.succeed();
                } finally {
                    level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
                    FHConfig.COMMON.THERMAL_RUNTIME.campfireRadiationShare.set(share);
                    MinecraftThermalInput.invalidateGameplayProfilesForRecipeReload();
                }
            });
        });
    }

    @GameTest(template = TEMPLATE, batch = "thermal_loaded_world_reload", timeoutTicks = 600)
    public static void loadedCampfiresRecoverAndLaterMutationSurvivesReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos fire = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos later = fire.east(2);
        level.setChunkForced(fire.getX() >> 4, fire.getZ() >> 4, true);
        campfire(level, fire, true);
        campfire(level, later, false);
        helper.assertTrue(owner(level, fire) != null, "ignition must start runtime without a player query");
        MinecraftThermalInput first = owner(level, fire).input();
        MinecraftPageManager.SectionOwner firstOwner = owner(level, fire);
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(present(first, fire) && !present(first, later),
                    "startup must discover the existing lit fire without retaining the unlit fire");
            level.getServer().reloadResources(level.getServer().getPackRepository().getSelectedIds()).join();
            helper.startSequence().thenWaitUntil(() -> {
                var recovered = owner(level, fire);
                helper.assertTrue(recovered != null && recovered != firstOwner && recovered.input() != first,
                        "source discovery attaches a fresh owner after reload");
                MinecraftThermalInput second = recovered.input();
                var loaded = level.getChunkSource().getChunkNow(fire.getX() >> 4, fire.getZ() >> 4);
                Long2ObjectLinkedOpenHashMap<LevelChunk> pending = read(second, "pendingSourceChunks");
                helper.assertTrue(present(second, fire), "unchanged lit fire must recover after reload: chunk="
                        + (loaded == null ? "unloaded" : loaded.getBlockState(fire))
                        + ", pending=" + pending.size() + ", runtimeClosed=" + read(second, "closed"));
            }).thenExecute(() -> {
                MinecraftThermalInput second = owner(level, fire).input();
                first.close();
                helper.assertTrue(owner(level, fire).input() == second, "old close preserves the new owner");
                MinecraftPageManager.SectionOwner before = owner(level, later);
                campfire(level, later, true);
                MinecraftThermalInput.onChunkLoad(level, level.getChunkAt(later));
                helper.assertTrue(owner(level, later) == before, "repeat load must retain pending mutation");
                helper.runAfterDelay(40, () -> {
                    helper.assertTrue(present(second, later), "later ignition must reach the new owner");
                    level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(later, Blocks.AIR.defaultBlockState());
                    helper.runAfterDelay(40, () -> {
                        helper.assertTrue(!present(second, fire) && !present(second, later),
                                "removed fires must release their slots");
                        MinecraftThermalInput.closeActiveLevel(level);
                        level.setChunkForced(fire.getX() >> 4, fire.getZ() >> 4, false);
                        helper.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = TEMPLATE, batch = "thermal_loaded_world_capacity", timeoutTicks = 600)
    public static void rejectedMutationRecoversThroughTheRuntimeQueue(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos first = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos second = first.east(2);
        ArrayList<BlockPos> capacityFillers = new ArrayList<>();
        campfire(level, first, false);
        campfire(level, second, false);
        MinecraftThermalInput input = start(level, first);
        helper.startSequence().thenWaitUntil(() -> {
            Long2ObjectLinkedOpenHashMap<LevelChunk> pending = read(input, "pendingSourceChunks");
            helper.assertTrue(pending.isEmpty(), "initial discovery must settle before constraining capacity");
        }).thenExecute(() -> {
            PhysicalSourceSpatialIndex sources = read(input, "physicalSources");
            campfire(level, first, true);
            helper.runAfterDelay(30, () -> {
                helper.assertTrue(present(input, first), "first fire must occupy the available slot");
                int highWater = read(sources, "highWaterMark");
                write(sources, "maximumSources", highWater);
                // Earlier world activity may have recycled slots below highWater.
                // Fill those with real fueled campfires before testing refusal.
                while (sources.hasAvailableCapacity()) {
                    BlockPos filler = first.above(4 + 2 * capacityFillers.size());
                    campfire(level, filler, true);
                    capacityFillers.add(filler);
                    helper.assertTrue(sources.resyncBlock(filler.getX(), filler.getY(), filler.getZ(),
                            level.getBlockState(filler)), "capacity filler must occupy a recycled slot");
                }
                FHMain.LOGGER.info("Source capacity production fixture: limit={}, recycled slots filled={}",
                        highWater, capacityFillers.size());
                campfire(level, second, true);
                helper.runAfterDelay(30, () -> {
                    helper.assertTrue(!present(input, second), "second fire must be refused at capacity");
                    Long2ObjectLinkedOpenHashMap<LevelChunk> pending = read(input, "pendingSourceChunks");
                    helper.assertTrue(pending.containsKey(level.getChunkAt(second).getPos().toLong()),
                            "mutation refusal must retain its exact chunk");
                    level.setBlockAndUpdate(first, Blocks.AIR.defaultBlockState());
                    helper.runAfterDelay(60, () -> {
                        helper.assertTrue(!present(input, first) && present(input, second),
                                "normal removal and cut must free capacity for the queued fire: first="
                                        + present(input, first) + ", second=" + present(input, second)
                                        + ", pending=" + pending.size()
                                        + ", slots=" + read(sources, "slotsById")
                                        + ", state=" + level.getBlockState(second));
                        level.setBlockAndUpdate(second, Blocks.AIR.defaultBlockState());
                        for (BlockPos filler : capacityFillers) {
                            level.setBlockAndUpdate(filler, Blocks.AIR.defaultBlockState());
                            level.setBlockAndUpdate(filler.below(), Blocks.AIR.defaultBlockState());
                        }
                        MinecraftThermalInput.closeActiveLevel(level);
                        helper.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = TEMPLATE, batch = "thermal_loaded_world_owner", timeoutTicks = 160)
    public static void sectionReplacementAndAsyncMutationUseTheCurrentOwner(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos fire = helper.absolutePos(new BlockPos(2, 2, 2));
        campfire(level, fire, false);
        MinecraftThermalInput input = start(level, fire);
        LevelChunk chunk = level.getChunkAt(fire);
        int index = chunk.getSectionIndex(fire.getY());
        LevelChunkSection previous = chunk.getSections()[index];
        LevelChunkSection replacement = new LevelChunkSection(level.registryAccess().registryOrThrow(
                net.minecraft.core.registries.Registries.BIOME));
        // Preserve the real section contents while changing its identity.
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            replacement.setBlockState(x, y, z, previous.getBlockState(x, y, z));
        }
        chunk.getSections()[index] = replacement;
        MinecraftThermalInput.onSectionIdentityReplaced(level, chunk, index, previous);
        MinecraftPageManager.SectionOwner current = owner(level, fire);
        helper.assertTrue(((MinecraftThermalSectionAttachment) (Object) previous)
                .frostedheart$getThermalInputOwner() == null, "replaced section must be detached");
        CompletableFuture.runAsync(() -> {
            replacement.setBlockState(fire.getX() & 15, fire.getY() & 15, fire.getZ() & 15,
                    Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
            current.recordFullResync(ThermalPageHandle.GeometryResyncReason.EXPLICIT_INVALIDATION);
        }).join();
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(present(input, fire), "off-thread mutation/full resync must be consumed");
            level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
            helper.runAfterDelay(40, () -> {
                helper.assertTrue(!present(input, fire), "owner must enqueue again after its first drain");
                MinecraftThermalInput.closeActiveLevel(level);
                helper.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, batch = "thermal_machine_t1", timeoutTicks = 340)
    public static void formedT1RecoversFromItsNormalProductionTick(GameTestHelper helper) {
        generator(helper, FHMultiblocks.GENERATOR_T1);
    }

    @GameTest(template = TEMPLATE, batch = "thermal_machine_t2", timeoutTicks = 340)
    public static void formedT2RecoversFromItsNormalProductionTick(GameTestHelper helper) {
        generator(helper, FHMultiblocks.GENERATOR_T2);
    }

    private static void generator(GameTestHelper helper, TemplateMultiblock structure) {
        ServerLevel level = helper.getLevel();
        double expectedOutletPowerW = structure == FHMultiblocks.GENERATOR_T2 ? 8_000 : 6_000;
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos anchor = helper.absolutePos(new BlockPos(1, 2, 1));
        // The bottom center lies at a Chunk corner so east/south outlets cross it.
        BlockPos origin = new BlockPos((anchor.getX() & ~15) + 14, anchor.getY(), (anchor.getZ() & ~15) + 14);
        BlockPos master = form(helper, structure, origin);
        GeneratorState state = (GeneratorState) CMultiblockHelper.getBEHelper(level, master).getState();
        var player = FakePlayerFactory.getMinecraft(level);
        prepareProfileCache(level.getServer());
        level.getServer().getProfileCache().add(player.getGameProfile());
        var team = CTeamDataManager.INSTANCE.get(new SinglePlayerTeam(player.getUUID()));
        state.setOwner(team.getId());
        state.regist(level, master, (short) structure.getMasterFromOriginOffset().getY());
        var data = state.getData(master).orElseThrow();
        data.isWorking = true;
        data.isActive = true;
        data.TLevel = 10;
        data.RLevel = 1;
        data.heated = 1_000;
        data.process = 10_000;
        data.baseAccountedThrough = level.getGameTime() + 1_000;
        BlockPos source = master.below(structure.getMasterFromOriginOffset().getY());
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos outlet = source.above(2).relative(direction, 2);
            level.setBlockAndUpdate(outlet, Blocks.AIR.defaultBlockState());
        }
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(data.baseAccountedThrough - level.getGameTime() < 1_000 && data.process == 10_000 && state.getTempLevel() == 10,
                    "formed machine must tick through the town-processed branch");
            BlockPos query = source.east(5);
            double natural = WorldTemperature.naturalAir(level, query);
            var field = MinecraftThermalInput.analyticFieldsAt(level, query).get(0);
            double floor = natural + field.temperatureCAt(query.getX() + .5, query.getY() + .5, query.getZ() + .5);
            helper.assertTrue(owner(level, source) != null,
                    "active generator production must start runtime without a player query");
            helper.assertTrue(Math.abs(WorldTemperature.getTempAtBlock(level, query) - floor) < 0.001,
                    "formed generator must supply its gameplay temperature floor");
            TownThermalProjection projection = new TownThermalProjection();
            projection.include(query);
            helper.assertTrue(Math.abs(MinecraftThermalInput.sampleWeightedAirTemperature(level, projection, natural)
                    - floor) < 0.001, "town queries must receive the same regional floor");
            int fuel = data.process;
            MinecraftThermalInput input = owner(level, source).input();
            helper.assertTrue(data.process == fuel, "bootstrap must not consume generator fuel");
            helper.runAfterDelay(50, () -> {
                helper.assertTrue(present(input, source), "normal generator tick must restore source");
                assertGeneratorExhaustPower(helper, input, source, expectedOutletPowerW);
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    BlockPos outlet = source.above(2).relative(direction, 2);
                    double naturalAir = WorldTemperature.naturalAir(level, outlet);
                    double physicalAir = ThermalGameplayFieldGameTests.rawAir(input, outlet);
                    helper.assertTrue(Double.isFinite(physicalAir) && physicalAir > naturalAir + .05,
                            "real generator must heat every horizontal outlet, including across Chunk boundaries: "
                                    + direction + ", physical=" + physicalAir + ", natural=" + naturalAir);
                }
                helper.assertTrue(MinecraftThermalInput.analyticFieldsAt(level, query).contains(field),
                        "unchanged reports must retain the same field definition");
                BlockPos blockedOutlet = source.above(2).east(2);
                level.setBlockAndUpdate(blockedOutlet, Blocks.STONE.defaultBlockState());
                MinecraftThermalInput.invalidateGameplayProfilesForRecipeReload();
                helper.assertTrue(MinecraftThermalInput.analyticFieldsAt(level, query).contains(field),
                        "profile reload must preserve the world-owned field");
                helper.runAfterDelay(50, () -> {
                    helper.assertTrue(owner(level, source) != null, "generator tick must restart runtime after reload");
                    MinecraftThermalInput next = owner(level, source).input();
                    helper.assertTrue(present(next, source) && data.process == fuel,
                            "unchanged production must recover without duplicate fuel consumption");
                    helper.assertTrue(!Double.isFinite(ThermalGameplayFieldGameTests.rawAir(next, blockedOutlet)),
                            "a blocked outlet must not receive Air heat through the solid block");
                    for (Direction direction : Direction.Plane.HORIZONTAL) {
                        if (direction == Direction.EAST) continue;
                        BlockPos outlet = source.above(2).relative(direction, 2);
                        helper.assertTrue(Double.isFinite(ThermalGameplayFieldGameTests.rawAir(next, outlet)),
                                "blocking one outlet must leave the other three available: " + direction);
                    }
                    level.setBlockAndUpdate(blockedOutlet, Blocks.AIR.defaultBlockState());
                    data.isActive = false;
                    helper.runAfterDelay(40, () -> {
                        helper.assertTrue(!present(next, source), "inactive generator must release its source");
                        helper.assertTrue(WorldTemperature.getTempAtBlock(level, query) >= floor - 0.001,
                                "inactive power must retain positive-level gameplay afterheat");
                        data.isActive = true;
                        helper.runAfterDelay(40, () -> {
                            helper.assertTrue(present(next, source), "generator must register after restart");
                            for (Direction direction : Direction.Plane.HORIZONTAL) {
                                BlockPos outlet = source.above(2).relative(direction, 2);
                                double physicalAir = ThermalGameplayFieldGameTests.rawAir(next, outlet);
                                helper.assertTrue(Double.isFinite(physicalAir)
                                                && physicalAir > WorldTemperature.naturalAir(level, outlet) + .05,
                                        "every outlet must heat again after reopening and restart: " + direction);
                            }
                            data.TLevel = 1;
                            helper.runAfterDelay(10, () -> {
                                helper.assertTrue(state.getTempLevel() == 1,
                                        "the actual machine must observe the lower temperature level");
                                assertGeneratorExhaustPower(helper, next, source, expectedOutletPowerW);
                                level.destroyBlock(master, false);
                                helper.assertTrue(MinecraftThermalInput.analyticFieldsAt(level, query).isEmpty(),
                                        "authoritative disassembly must immediately remove the floor");
                                helper.runAfterDelay(40, () -> {
                                    helper.assertTrue(!present(next, source), "disassembly must remove the source ID");
                                    MinecraftThermalInput.closeActiveLevel(level);
                                    helper.succeed();
                                });
                            });
                        });
                    });
                });
            });
        });
    }

    private static void assertGeneratorExhaustPower(GameTestHelper helper, MinecraftThermalInput input,
            BlockPos source, double expectedOutletPowerW) {
        com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.PhysicalSourceSpatialIndex index =
                read(input, "physicalSources");
        it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap slots = read(index, "slotsById");
        int slot = slots.get(source.asLong());
        helper.assertTrue(slot >= 0, "the actual generator source must be registered");
        double[] offered = read(index, "offeredPowerW");
        double expectedTotalW = 4 * expectedOutletPowerW + 2_000;
        helper.assertTrue(Math.abs(offered[slot] - expectedTotalW) < .001,
                "generator total power must remain fixed at every positive temperature level: expected="
                        + expectedTotalW + ", actual=" + offered[slot]);
        byte[] profiles = read(index, "profileIds");
        var profile = com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile
                .byId(Byte.toUnsignedInt(profiles[slot]));
        helper.assertTrue(Math.abs(profile.radiativePowerW(offered[slot]) - 2_000) < .001,
                "both generator tiers must retain exactly 2,000 W of radiation");
        helper.assertTrue(source.equals(index.nearestEnabledGenerator(source, 0)),
                "both generator tier profiles must be discoverable by the existing generator query");
        int airPorts = 0;
        for (int port = 0; port < profile.portCount(); port++) {
            var definition = profile.port(port);
            if (definition.kind() != com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile.PortKind.AIR_FACE)
                continue;
            airPorts++;
            helper.assertTrue(Math.abs(offered[slot] * definition.powerShare() - expectedOutletPowerW) < .001,
                    "every generator outlet must receive its tier's fixed power: port=" + definition.portId()
                            + ", expected=" + expectedOutletPowerW);
        }
        helper.assertTrue(airPorts == 4, "the generator must retain four physical Air outlets");
    }

    /** The radius follows the steam level while every covered block receives the same 15°C floor increase. */
    @GameTest(template = TEMPLATE, batch = "thermal_radiator_gameplay_field", timeoutTicks = 160)
    public static void poweredRadiatorPublishesUniformSphere(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = form(helper, FHMultiblocks.RADIATOR, helper.absolutePos(new BlockPos(5, 2, 5)));
        var state = (RadiatorState) CMultiblockHelper.getBEHelper(level, base).getState();
        HeatEndpoint endpoint = read(state, "network");
        endpoint.setTempLevel(1);
        endpoint.setHeat(1_000);
        helper.startSequence().thenIdle(5).thenExecute(() -> {
            assertRadiatorField(helper, level, base, 8, 16_000);
            endpoint.setTempLevel(1.25F);
        }).thenIdle(5).thenExecute(() -> {
            assertRadiatorField(helper, level, base, 10, 20_000);
            endpoint.setHeat(0);
        }).thenIdle(5).thenExecute(() -> {
            helper.assertTrue(!MinecraftThermalInput.hasAnalyticFieldAt(level, base), "drained radiator withdraws its floor");
            endpoint.setTempLevel(1);
            endpoint.setHeat(1_000);
        }).thenIdle(5).thenExecute(() -> {
            assertRadiatorField(helper, level, base, 8, 16_000);
            var master = level.getBlockEntity(base);
            master.onChunkUnloaded();
            helper.assertTrue(!MinecraftThermalInput.hasAnalyticFieldAt(level, base), "master unload withdraws its sphere");
            master.reviveCaps();
        }).thenIdle(5).thenExecute(() -> {
            assertRadiatorField(helper, level, base, 8, 16_000);
            level.destroyBlock(base.above(), false);
            helper.assertTrue(!MinecraftThermalInput.hasAnalyticFieldAt(level, base), "dismantling a powered part clears its sphere");
        }).thenSucceed();
    }

    private static void assertRadiatorField(GameTestHelper helper, ServerLevel level, BlockPos base,
            int radius, double powerW) {
        var fields = MinecraftThermalInput.analyticFieldsAt(level, base);
        helper.assertTrue(fields.size() == 1, "one radiator field at the base");
        var field = fields.get(0);
        helper.assertTrue(field.radius() == radius && field.combineMode() == ThermalAnalyticField.CombineMode.FLOOR_FROM_NATURAL,
                "radius and floor mode follow the heat network level");
        for (var point : List.of(base, base.east(radius), base.below(radius), base.above(radius))) {
            helper.assertTrue(field.temperatureCAt(point.getX() + .5, point.getY() + .5, point.getZ() + .5) == 15,
                    "uniform temperature increase through the spherical boundary at " + point);
        }
        helper.assertTrue(!MinecraftThermalInput.hasAnalyticFieldAt(level, base.east(radius).north())
                        && !MinecraftThermalInput.hasAnalyticFieldAt(level, base.above(radius + 1)),
                "points outside the sphere receive no floor");
        var indexAtLevel = MinecraftGameplayFields.existing(level);
        helper.assertTrue(indexAtLevel.compose(base.getX() + .5, base.getY() + .5, base.getZ() + .5, -10, -10) == 5,
                "natural minus ten gives plus five at the base");
        PhysicalSourceSpatialIndex index = read(owner(level, base).input(), "physicalSources");
        Long2IntOpenHashMap slots = read(index, "slotsById");
        int slot = slots.get(base.asLong());
        double[] desired = read(index, "desiredPowerW");
        helper.assertTrue(slot >= 0 && desired[slot] == powerW, "radiator registered rated physical power " + powerW);
    }

    @GameTest(template = TEMPLATE, batch = "thermal_machine_radiator", timeoutTicks = 200)
    public static void formedRadiatorRestoresAndStopsThroughHeatConsumption(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos master = form(helper, FHMultiblocks.RADIATOR,
                helper.absolutePos(new BlockPos(1, 2, 1)));
        RadiatorState state = (RadiatorState) CMultiblockHelper.getBEHelper(level, master).getState();
        HeatEndpoint endpoint = read(state, "network");
        endpoint.setTempLevel(10);
        endpoint.setHeat(400);
        BlockPos source = master.below(FHMultiblocks.RADIATOR.getMasterFromOriginOffset().getY());
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(endpoint.getHeat() < 400 && state.isActive(), "real radiator tick must consume heat");
            float before = endpoint.getHeat();
            helper.assertTrue(owner(level, source) != null, "radiator tick must bootstrap without players");
            MinecraftThermalInput input = owner(level, source).input();
            helper.assertTrue(endpoint.getHeat() == before, "bootstrap must not drain extra heat");
            helper.runAfterDelay(30, () -> {
                helper.assertTrue(present(input, source), "radiator normal tick must publish its source");
                MinecraftThermalInput.invalidateGameplayProfilesForRecipeReload();
                helper.runAfterDelay(30, () -> {
                    helper.assertTrue(owner(level, source) != null, "radiator tick must restart runtime after reload");
                    MinecraftThermalInput next = owner(level, source).input();
                    helper.assertTrue(present(next, source), "radiator must recover after reload");
                    endpoint.setHeat(0);
                    helper.runAfterDelay(40, () -> {
                        helper.assertTrue(!present(next, source), "empty radiator must release its source");
                        level.destroyBlock(master, false);
                        MinecraftThermalInput.closeActiveLevel(level);
                        helper.succeed();
                    });
                });
            });
        });
    }

    @GameTest(template = TEMPLATE, batch = "thermal_machine_fountain", timeoutTicks = 200)
    public static void fountainRestoresFromItsNormalBlockEntityTick(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos source = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(source, FHBlocks.FOUNTAIN_BASE.get().defaultBlockState());
        level.setBlockAndUpdate(source.above(), FHBlocks.FOUNTAIN_NOZZLE.get().defaultBlockState());
        FountainTileEntity fountain = (FountainTileEntity) level.getBlockEntity(source);
        CompoundTag stored = new CompoundTag();
        stored.putFloat("power", 400);
        stored.putInt("height", 1);
        fountain.readCustomNBT(stored, false);
        HeatEndpoint endpoint = read(fountain, "network");
        endpoint.setTempLevel(10);
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(fountain.isWorking() && (float) read(fountain, "power") < 400,
                    "existing fountain must run before runtime starts");
            helper.assertTrue(owner(level, source) != null, "fountain tick must bootstrap without players");
            MinecraftThermalInput input = owner(level, source).input();
            helper.runAfterDelay(40, () -> {
                helper.assertTrue(present(input, source), "normal fountain tick must restore heat");
                MinecraftThermalInput.invalidateGameplayProfilesForRecipeReload();
                helper.runAfterDelay(40, () -> {
                    helper.assertTrue(owner(level, source) != null, "fountain tick must restart runtime after reload");
                    MinecraftThermalInput next = owner(level, source).input();
                    helper.assertTrue(present(next, source), "fountain must recover after reload");
                    level.destroyBlock(source, false);
                    helper.runAfterDelay(40, () -> {
                        helper.assertTrue(!present(next, source), "fountain removal must release heat");
                        MinecraftThermalInput.closeActiveLevel(level);
                        helper.succeed();
                    });
                });
            });
        });
    }

    static BlockPos form(GameTestHelper helper, TemplateMultiblock structure, BlockPos origin) {
        ServerLevel level = helper.getLevel();
        for (var block : structure.getStructure(level)) {
            level.setBlockAndUpdate(origin.offset(block.pos()), block.state());
        }
        helper.assertTrue(structure.createStructure(level, origin.offset(structure.getTriggerOffset()),
                Direction.SOUTH, FakePlayerFactory.getMinecraft(level)), "production multiblock must form");
        return origin.offset(structure.getMasterFromOriginOffset());
    }

    static void prepareProfileCache(MinecraftServer server) {
        if (server.getProfileCache() != null) return;
        // GameTestServer omits this standard server service; real team data needs it.
        try {
            Field field = MinecraftServer.class.getDeclaredField("services");
            field.setAccessible(true);
            Services original = (Services) field.get(server);
            GameProfileCache cache = new GameProfileCache(original.profileRepository(),
                    server.getWorldPath(LevelResource.ROOT).resolve("usercache.json").toFile());
            field.set(server, new Services(original.sessionService(), original.servicesKeySet(),
                    original.profileRepository(), cache));
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void campfire(ServerLevel level, BlockPos position, boolean lit) {
        level.setBlockAndUpdate(position.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(position, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, lit));
        ((ICampfireExtra) level.getBlockEntity(position)).setLifeTime(20_000);
    }

    static MinecraftThermalInput start(ServerLevel level, BlockPos center) {
        var player = FakePlayerFactory.getMinecraft(level);
        player.setPos(center.getX() + 0.5, center.getY() + 1.0, center.getZ() + 0.5);
        long begin = System.nanoTime();
        MinecraftThermalInput.samplePlayerAirTemperature(player, WorldTemperature.naturalAir(level, center),
                new ThermalEnvironmentSample());
        FHMain.LOGGER.info("Thermal production test startup: {} ms", (System.nanoTime() - begin) / 1_000_000.0);
        return owner(level, center).input();
    }

    static MinecraftPageManager.SectionOwner owner(ServerLevel level, BlockPos position) {
        LevelChunk chunk = level.getChunkAt(position);
        return ((MinecraftThermalSectionAttachment) (Object) chunk.getSection(chunk.getSectionIndex(position.getY())))
                .frostedheart$getThermalInputOwner();
    }

    private static boolean present(MinecraftThermalInput input, BlockPos source) {
        PhysicalSourceSpatialIndex sources = read(input, "physicalSources");
        Long2IntOpenHashMap slots = read(sources, "slotsById");
        return slots.containsKey(source.asLong());
    }

    @SuppressWarnings("unchecked")
    static <T> T read(Object target, String name) {
        try {
            Class<?> type = target instanceof Class<?> selected ? selected : target.getClass();
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return (T) field.get(target instanceof Class<?> ? null : target);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    static void write(Object target, String name, Object value) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }
}
