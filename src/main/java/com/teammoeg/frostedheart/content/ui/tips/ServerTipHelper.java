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

package com.teammoeg.frostedheart.content.ui.tips;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import com.mojang.serialization.JsonOps;
import com.teammoeg.chorda.math.Colors;
import com.teammoeg.chorda.util.CDistHelper;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.ui.tips.network.DisplayCustomTipPacket;
import com.teammoeg.frostedheart.content.ui.tips.network.DisplayTipPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.common.util.FakePlayer;

import java.util.UUID;

import static com.teammoeg.frostedheart.content.ui.tips.Tip.GSON;
import static com.teammoeg.frostedheart.content.ui.tips.Tip.LOGGER;

/** Shared tip parsing and server delivery. Must not load client editors or action handlers. */
@Mod.EventBusSubscriber(modid = "frostedheart")
public class ServerTipHelper {
    private static final TagKey<Block> STEAM_DRIVE = BlockTags.create(new ResourceLocation("frostedheart:steam_drive"));

    /** Share one placement lesson between engines and wheels, regardless of tier or placement order. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlaced(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)
                && event.getPlacedBlock().is(STEAM_DRIVE)) sendGeneral("steam_drive", player);
    }

    public static String randomString() {
        return Long.toHexString(UUID.randomUUID().getMostSignificantBits());
    }

    public static Tip parse(String jsonString) {
        try {
            return parse(GSON.fromJson(jsonString, JsonElement.class).getAsJsonObject());
        } catch (JsonSyntaxException | IllegalStateException e) {
            LOGGER.warn("Unable to parse json: {}", jsonString, e);
            return loadError("tips.frostedheart.error.load.invalid_json", jsonString, e.getMessage()).build();
        }
    }

    public static Tip parse(JsonObject json) {
        return Tip.CODEC.parse(JsonOps.INSTANCE, json).resultOrPartial(LOGGER::error).orElseGet(() -> loadError("tips.frostedheart.error.load.invalid_json", json.toString()).build());
    }

    public static Tip parse(CompoundTag nbt) {
        return Tip.CODEC.parse(NbtOps.INSTANCE, nbt).resultOrPartial(LOGGER::error).orElseGet(() -> loadError("tips.frostedheart.error.load.invalid_nbt", nbt.toString()).build());
    }

    private static Tip.Builder loadError(String... messages) {
        return Tip.builder("/error/" + randomString())
                .contents("tips.frostedheart.error.load")
                .contents(messages)
                .contents("tips.frostedheart.error.desc")
                .fontColor(Colors.RED).alwaysVisible().hide().pin().temporary();
    }


    /**
     * 使客户端显示对应 id 的 tip
     * @param id tip 的 id，在文件中定义
     * @param player 目标玩家
     */
    public static void sendGeneral(String id, ServerPlayer player) {
        FHNetwork.INSTANCE.sendPlayer(player, new DisplayTipPacket(id));
    }

    /**
     * 使客户端显示对应 id 的 tip
     * @param id tip 的 id，在文件中定义
     */
    public static void sendGeneralToALl(String id) {
        FHNetwork.INSTANCE.sendToAll(new DisplayTipPacket(id));
    }

    /**
     * 向所有玩家发送自定义 tip
     * <p>
     * 注意：自定义 tip 不会储存任何状态
     * @param tip tip
     */
    public static void sendCustomToAll(Tip tip) {
        FHNetwork.INSTANCE.sendToAll(new DisplayCustomTipPacket(tip));
    }

    /**
     * 向所有在线管理员发送自定义 tip
     * <p>
     * 注意：自定义 tip 不会储存任何状态
     * @param tip tip
     */
    public static void sendCustomToAllOps(Tip tip) {
        CDistHelper.getOnlineOPs().forEach(p -> sendCustom(tip, p));
    }

    /**
     * 向玩家发送自定义 tip
     * <p>
     * 注意：自定义 tip 不会储存任何状态
     * @param tip tip
     * @param player 目标玩家
     */
    public static void sendCustom(Tip tip, ServerPlayer player) {
        FHNetwork.INSTANCE.sendPlayer(player, new DisplayCustomTipPacket(tip));
    }
}
