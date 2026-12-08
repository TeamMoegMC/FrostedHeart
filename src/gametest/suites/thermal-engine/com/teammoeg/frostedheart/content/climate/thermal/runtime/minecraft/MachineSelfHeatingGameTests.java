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

package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import static com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.ThermalLoadedWorldGameTests.owner;
import static com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.ThermalLoadedWorldGameTests.read;

import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockFace;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.PhysicalSourceSpatialIndex;
import com.teammoeg.steampowered.registrate.SPBlocks;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Exercises machine heat with the actual vanilla and Steam Powered block entity ticks. */
@GameTestHolder("frostedheart_machine_self_heating")
@PrefixGameTestTemplate(false)
public final class MachineSelfHeatingGameTests {
    @GameTest(template = "phase0a_empty", batch = "thermal_furnace_self_heating", timeoutTicks = 200)
    public static void furnaceAddsHeatOnlyWhileBurning(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos pos = helper.absolutePos(new BlockPos(4, 3, 4));
        level.setBlockAndUpdate(pos, Blocks.FURNACE.defaultBlockState());
        var furnace = (AbstractFurnaceBlockEntity) level.getBlockEntity(pos);
        double cold = MinecraftThermalInput.sampleMaterialTemperatureWithEstimate(level, pos);
        furnace.setItem(0, new ItemStack(Items.RAW_IRON));
        furnace.setItem(1, new ItemStack(Items.COAL));
        helper.startSequence().thenWaitUntil(() -> {
            assertSelfHeating(helper, pos, 1500, cold);
            helper.assertTrue(sourceCount(level, pos) == 1, "Only the burning furnace registers a source");
        }).thenExecute(() -> {
            var nbt = furnace.saveWithoutMetadata();
            nbt.putShort("BurnTime", (short) 1);
            furnace.load(nbt);
        }).thenWaitUntil(() -> {
            helper.assertTrue(!level.getBlockState(pos).getValue(BlockStateProperties.LIT), "Furnace went out");
            helper.assertTrue(sourceCount(level, pos) == 0, "Extinguished furnace stopped supplying heat");
        }).thenExecute(() -> level.removeBlock(pos, false)).thenSucceed();
    }

    @GameTest(template = "phase0a_empty", batch = "thermal_steam_burner_self_heating", timeoutTicks = 220)
    public static void allSteamBurnerTiersHeatTheirOwnBodies(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        var burners = new net.minecraft.world.level.block.Block[]{SPBlocks.BRONZE_BURNER.get(),
                SPBlocks.CAST_IRON_BURNER.get(), SPBlocks.STEEL_BURNER.get()};
        var boilers = new net.minecraft.world.level.block.Block[]{SPBlocks.BRONZE_BOILER.get(),
                SPBlocks.CAST_IRON_BOILER.get(), SPBlocks.STEEL_BOILER.get()};
        var positions = new BlockPos[burners.length];
        var cold = new double[burners.length];
        for (int i = 0; i < burners.length; i++) {
            BlockPos pos = helper.absolutePos(new BlockPos(3 + i * 5, 3, 4));
            positions[i] = pos;
            level.setBlockAndUpdate(pos, burners[i].defaultBlockState());
            level.setBlockAndUpdate(pos.above(), boilers[i].defaultBlockState());
            assertBoilerContact(helper, pos);
            cold[i] = MinecraftThermalInput.sampleMaterialTemperatureWithEstimate(level, pos);
            var handler = level.getBlockEntity(pos).getCapability(ForgeCapabilities.ITEM_HANDLER)
                    .orElseThrow(() -> new AssertionError("Missing Steam Powered fuel handler"));
            helper.assertTrue(handler.insertItem(0, new ItemStack(Items.COAL, 4), false).isEmpty(),
                    "Steam Powered accepted the fuel");
        }
        helper.startSequence().thenWaitUntil(() -> {
            for (int i = 0; i < positions.length; i++) {
                assertSelfHeating(helper, positions[i], 3000, cold[i]);
                assertBoilerContact(helper, positions[i]);
            }
            helper.assertTrue(sourceCount(level, positions[0]) == 3, "Boilers add no separate thermal source");
        }).thenExecute(() -> {
            MinecraftThermalInput.closeActiveLevel(level);
            MinecraftThermalInput.bootstrapLoadedSources(level.getServer());
        }).thenWaitUntil(() -> {
            helper.assertTrue(sourceCount(level, positions[0]) == 3, "Discovery restores all three already-lit burners");
        }).thenExecute(() -> {
            for (BlockPos pos : positions) {
                level.removeBlock(pos.above(), false);
                level.removeBlock(pos, false);
            }
        }).thenWaitUntil(() -> {
            helper.assertTrue(sourceCount(level, positions[0]) == 0, "Removing the burners retires their sources");
        }).thenSucceed();
    }

    private static void assertBoilerContact(GameTestHelper helper, BlockPos pos) {
        var level = helper.getLevel();
        var profiles = MinecraftThermalProfiles.prepare();
        var signatures = profiles.signatures();
        var materials = profiles.materials();
        int burner = profiles.states().signatureId(level.getBlockState(pos));
        int boiler = profiles.states().signatureId(level.getBlockState(pos.above()));
        int burnerBody = signatures.materialProfileId(burner);
        int boilerBody = signatures.materialProfileId(boiler);
        for (BlockFace face : BlockFace.values()) {
            double expected = face == BlockFace.POSITIVE_Y ? 5.6 : 1.4;
            helper.assertTrue(materials.faceConductance(burnerBody, face.ordinal()) == expected,
                    "Steam Powered burner uses the loaded conductance on " + face);
        }
        helper.assertTrue(materials.faceConductance(boilerBody, BlockFace.NEGATIVE_Y.ordinal()) == 1.4,
                "Steam Powered boiler uses the ordinary bottom face conductance");
        int stone = profiles.states().signatureId(Blocks.STONE.defaultBlockState());
        double stoneArea = signatures.contactFraction(burner, stone, BlockFace.POSITIVE_Y.ordinal());
        double stoneContact = materials.contactConductance(burnerBody, signatures.materialProfileId(stone), stoneArea, 1);
        helper.assertTrue(Math.abs(stoneContact - 30) < 1e-12, "burner top to full stone at 30 W/K: " + stoneContact);
        int stoneBody = signatures.materialProfileId(stone);
        helper.assertTrue(Math.abs(materials.contactConductance(burnerBody, stoneBody, 0.5, 1) - 15) < 1e-12,
                "half the area transfers half the heat");
        for (BlockFace face : BlockFace.values()) {
            if (face == BlockFace.POSITIVE_Y) continue;
            int side = face.ordinal();
            boolean positive = (side & 1) != 0;
            double actual = materials.contactConductance(positive ? burnerBody : stoneBody,
                    positive ? stoneBody : burnerBody, 1, side / 2);
            helper.assertTrue(Math.abs(actual - 10) < 1e-12, "burner face against stone at 10 W/K: " + face);
        }
        double area = signatures.contactFraction(burner, boiler, BlockFace.POSITIVE_Y.ordinal());
        double conductance = materials.contactConductance(burnerBody, boilerBody, area, 1);
        helper.assertTrue(area == 1 && Math.abs(conductance - 30) < 1e-12,
                "the boiler contacts the full burner top at 30 W/K: " + conductance);
    }

    private static int sourceCount(ServerLevel level, BlockPos pos) {
        var sectionOwner = owner(level, pos);
        return sectionOwner == null ? 0 : slots(index(sectionOwner.input())).size();
    }

    private static PhysicalSourceSpatialIndex index(MinecraftThermalInput input) {
        return read(input, "physicalSources");
    }

    private static Long2IntOpenHashMap slots(PhysicalSourceSpatialIndex index) {
        return read(index, "slotsById");
    }

    private static void assertSelfHeating(GameTestHelper helper, BlockPos pos, double powerW, double cold) {
        var level = helper.getLevel();
        var state = level.getBlockState(pos);
        helper.assertTrue(state.getValue(BlockStateProperties.LIT), "Machine is burning");
        var sectionOwner = owner(level, pos);
        helper.assertTrue(sectionOwner != null, "Machine ignition started the thermal runtime");
        var index = index(sectionOwner.input());
        var slots = slots(index);
        helper.assertTrue(slots.containsKey(pos.asLong()), "Machine owns a source at its position");
        int slot = slots.get(pos.asLong());
        double[] powers = read(index, "desiredPowerW");
        byte[] profiles = read(index, "profileIds");
        var profile = MinecraftPhysicalSourceProfile.byId(profiles[slot]);
        helper.assertTrue(powers[slot] == powerW && profile.portCount() == 1, "Only the rated power is injected");
        var port = profile.port(0);
        helper.assertTrue(port.kind() == MinecraftPhysicalSourceProfile.PortKind.SOURCE_MATERIAL
                        && port.powerShare() == 1 && port.offsetX() == 0 && port.offsetY() == 0 && port.offsetZ() == 0,
                "All power goes into the machine body");
        helper.assertTrue(profile.radiativePowerW(powerW) == 0
                        && !MinecraftThermalProfiles.prepare().states().hasStaticRadiation(state),
                "Machine contributes no direct or static radiation");
        var sample = new MaterialSample();
        helper.assertTrue(MinecraftThermalInput.sampleMaterialTemperature(level, pos, sample)
                && sample.temperatureC() > cold + 0.25, "The thermal solver warmed the machine body");
    }
}
