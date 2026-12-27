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

import blusunrize.immersiveengineering.common.blocks.multiblocks.IETemplateMultiblock;
import blusunrize.immersiveengineering.api.multiblocks.TemplateMultiblock;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.query.ThermalEnvironmentSample;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftThermalSectionAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.ThermalSectionTracker;
import java.lang.reflect.Field;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.Services;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.players.GameProfileCache;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;

/** Shared GameTest helpers for forming multiblocks, starting runtimes, and interacting with blocks. */
public final class ThermalLoadedWorldGameTests {
    private ThermalLoadedWorldGameTests() {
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
        if (server.getProfileCache() != null) {
            return;
        }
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

    static MinecraftThermalInput start(ServerLevel level, BlockPos center) {
        FakePlayer player = FakePlayerFactory.getMinecraft(level);
        player.setPos(center.getX() + 0.5D, center.getY() + 1.0D, center.getZ() + 0.5D);
        MinecraftThermalInput.samplePlayerAirTemperature(
                player, WorldTemperature.naturalAir(level, center), new ThermalEnvironmentSample());
        return MinecraftThermalInput.active(level);
    }

    static ThermalSectionTracker owner(ServerLevel level, BlockPos position) {
        LevelChunk chunk = level.getChunkAt(position);
        return ((MinecraftThermalSectionAttachment) (Object) chunk.getSection(chunk.getSectionIndex(position.getY())))
                .frostedheart$getThermalInputOwner();
    }

    static BlockPos room(GameTestHelper helper, BlockPos origin) {
        ServerLevel level = helper.getLevel();
        for (int x = 0; x <= 4; x++) {
            for (int y = 0; y <= 3; y++) {
                for (int z = 0; z <= 4; z++) {
                    boolean shell = x == 0 || x == 4 || y == 0 || y == 3 || z == 0 || z == 4;
                    level.setBlockAndUpdate(origin.offset(x, y, z),
                            shell ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
        }
        BlockPos fire = origin.offset(2, 1, 2);
        level.setBlockAndUpdate(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
        var fuel = level.getBlockEntity(fire).getCapability(ForgeCapabilities.ITEM_HANDLER).orElseThrow(
                () -> new IllegalStateException("Campfire has no fuel capability"));
        helper.assertTrue(fuel.insertItem(0, new ItemStack(Items.COAL, 4), false).isEmpty(),
                "Campfire must accept real fuel");
        return fire;
    }

    static void sampleAt(ServerLevel level, double x, double y, double z, ThermalEnvironmentSample out) {
        out.clear();
        BlockPos pos = BlockPos.containing(x, y, z);
        double naturalC = WorldTemperature.naturalAir(level, pos);
        FakePlayer probe = FakePlayerFactory.getMinecraft(level);
        double oldX = probe.getX();
        double oldY = probe.getY();
        double oldZ = probe.getZ();
        probe.setPos(x, y, z);
        try {
            MinecraftThermalInput.samplePlayerAirTemperature(probe, naturalC, out);
        } finally {
            probe.setPos(oldX, oldY, oldZ);
        }
    }

    static void useItem(GameTestHelper helper, BlockPos position, Item item) {
        useItem(helper.getLevel(), position, item, helper::assertTrue);
    }

    static void useItem(ServerLevel level, BlockPos position, Item item) {
        useItem(level, position, item, (valid, message) -> {
            if (!valid) {
                throw new IllegalStateException(message);
            }
        });
    }

    private static void useItem(ServerLevel level, BlockPos position, Item item, BiConsumer<Boolean, String> check) {
        FakePlayer player = FakePlayerFactory.getMinecraft(level);
        ItemStack previous = player.getMainHandItem();
        ItemStack held = new ItemStack(item);
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        try {
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false);
            check.accept(held.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(),
                    "Production item interaction must succeed: " + item);
        } finally {
            player.setItemInHand(InteractionHand.MAIN_HAND, previous);
        }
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
