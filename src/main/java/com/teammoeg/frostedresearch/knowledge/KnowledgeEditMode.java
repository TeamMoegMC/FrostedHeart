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

package com.teammoeg.frostedresearch.knowledge;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.api.KnowledgeDataAPI;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * 札记的编辑模式：让管理员在札记里查看数据包定义的全部想法、成果、研究项目和联络，同时放行这名玩家的全部研究锁：合成、搭建、
 * 使用方块和工具、视野，以及 JEI 里没学会的配方。队伍的知识和定义都不变，关掉后锁照旧。
 * 用 {@code /knowledge edit [on|off] [targets]} 开关，需要 2 级权限。开关记在玩家身上，每次发快照和判锁时都再看一次权限，
 * 所以失去权限的玩家和没开的队友始终按普通内容和普通的锁来；登录时没有权限就把开关清掉。
 * <p>
 * The journal's edit mode: lets an operator read every idea, result, project and link the datapacks define, and lifts
 * every research lock for that player: crafting, building, using blocks and tools, views, and the recipes JEI hides
 * until they are learned. Neither the team's knowledge nor the definitions change, and the locks are back once it is
 * off. The switch is kept on the player and the permission is checked again for every snapshot and every lock, so a
 * player who lost it, and teammates who never turned it on, get the ordinary content and the ordinary locks. A player
 * without the permission has the switch cleared at login.
 */
public final class KnowledgeEditMode {
    /** Persisted player NBT key, so the switch survives death and relogging. */
    public static final String TAG = "frostedresearch:journal_edit_mode";
    public static final int PERMISSION = 2;

    private KnowledgeEditMode() {
    }

    /**
     * Whether this player reads every definition and no research lock holds for them. Server only; the client is told by
     * the projections of its snapshot, which then manage nothing.
     */
    public static boolean active(Player player) {
        return stored(player) && player.hasPermissions(PERMISSION);
    }

    /** Whether an online member of the team has it on: a machine belongs to a team, not to the player who built it. */
    public static boolean activeIn(@Nullable UUID team) {
        TeamDataHolder holder = team == null ? null : CTeamDataManager.INSTANCE.get(team);
        return holder != null && holder.getOnlineMembers().stream().anyMatch(KnowledgeEditMode::active);
    }

    private static boolean stored(Player player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(TAG);
    }

    /** Keeps the switch in the player's NBT without sending a snapshot. */
    public static void store(Player player, boolean on) {
        CompoundTag root = player.getPersistentData();
        CompoundTag persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (on) persisted.putBoolean(TAG, true);
        else persisted.remove(TAG);
        root.put(Player.PERSISTED_NBT_TAG, persisted);
    }

    /** Turns the switch off for a player who no longer has the permission. */
    public static boolean clearIfUnauthorized(Player player) {
        if (!stored(player) || player.hasPermissions(PERMISSION)) return false;
        store(player, false);
        return true;
    }

    /** Keeps the switch and sends the player a new snapshot at once. */
    public static void set(ServerPlayer player, boolean on) {
        store(player, on);
        if (player.connection != null) TeamResearchService.send(player, KnowledgeDataAPI.getData(player).team());
    }

    /** {@code edit [on|off] [targets]}, mounted under {@code /knowledge}; without a state it flips the player's own. */
    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("edit")
                .requires(source -> source.hasPermission(PERMISSION))
                .executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    return set(context, List.of(player), !active(player));
                });
        for (boolean on : new boolean[]{true, false}) {
            root.then(Commands.literal(on ? "on" : "off")
                    .executes(context -> set(context, List.of(context.getSource().getPlayerOrException()), on))
                    .then(Commands.argument("targets", EntityArgument.players())
                            .executes(context -> set(context, EntityArgument.getPlayers(context, "targets"), on))));
        }
        return root;
    }

    private static int set(CommandContext<CommandSourceStack> context, Collection<ServerPlayer> players, boolean on) {
        int changed = 0;
        for (ServerPlayer player : players) {
            if (on && !player.hasPermissions(PERMISSION)) {
                context.getSource().sendFailure(Component.translatable("knowledge.frostedresearch.command.edit.denied", player.getDisplayName()));
                continue;
            }
            set(player, on);
            changed++;
            context.getSource().sendSuccess(() -> Component.translatable(
                    "knowledge.frostedresearch.command.edit." + (on ? "on" : "off"), player.getDisplayName()), true);
        }
        return changed;
    }
}
