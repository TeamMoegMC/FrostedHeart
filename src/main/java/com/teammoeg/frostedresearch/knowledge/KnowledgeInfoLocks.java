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
package com.teammoeg.frostedresearch.knowledge;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.teammoeg.frostedresearch.FRConfig;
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
import java.util.Locale;

/**
 * 知识信息视野锁的开发者/管理员豁免模式：
 * <ul>
 *   <li>{@link Mode#AUTO}（默认）：创造/旁观模式绕过信息锁，生存/冒险模式按队伍知识生效；</li>
 *   <li>{@link Mode#BYPASS}：生存模式下也完全绕过所有知识信息锁；</li>
 *   <li>{@link Mode#ENFORCE}：即使处于创造/旁观模式也强制按队伍真实知识显示锁定态，便于测试与验收。</li>
 * </ul>
 * 仅 2 级权限可通过 {@code /knowledge info_locks [auto|bypass|enforce] [targets]} 切换；失去权限后登录自动回落 {@link Mode#AUTO}。
 *
 * <p>Per-player override for knowledge informational view locks, persisted in {@link Player#PERSISTED_NBT_TAG} and
 * synced inside {@link KnowledgeSyncSnapshot}.</p>
 */
public final class KnowledgeInfoLocks {
    /** Persisted player NBT key so the override survives death and relogging. */
    public static final String TAG = "frostedresearch:info_locks_mode";
    public static final int PERMISSION = 2;

    public enum Mode {
        AUTO("auto"),
        BYPASS("bypass"),
        ENFORCE("enforce");

        public static final Codec<Mode> CODEC = Codec.STRING.xmap(Mode::byToken, Mode::token);

        private final String token;

        Mode(String token) {
            this.token = token;
        }

        public String token() {
            return token;
        }

        public static Mode byToken(@Nullable String token) {
            if (token == null || token.isEmpty()) return AUTO;
            String normalized = token.toLowerCase(Locale.ROOT);
            for (Mode mode : values()) {
                if (mode.token.equals(normalized)) return mode;
            }
            return AUTO;
        }
    }

    private KnowledgeInfoLocks() {
    }

    /** Whether server configuration enables knowledge info locks globally (defaults to {@code true} before load). */
    public static boolean enabledInConfig() {
        return !FRConfig.SERVER_CONFIG.isLoaded() || FRConfig.SERVER.enableKnowledgeInfoLocks.get();
    }

    /** Reads the player's stored mode from persisted NBT, defaulting to {@link Mode#AUTO}. */
    public static Mode mode(@Nullable Player player) {
        if (player == null) return Mode.AUTO;
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return Mode.byToken(persisted.getString(TAG));
    }

    /** Persists {@code mode} in the player's NBT without sending a network snapshot. */
    public static void store(Player player, Mode mode) {
        CompoundTag root = player.getPersistentData();
        CompoundTag persisted = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (mode == null || mode == Mode.AUTO) persisted.remove(TAG);
        else persisted.putString(TAG, mode.token());
        root.put(Player.PERSISTED_NBT_TAG, persisted);
    }

    /** Resets a non-default override when a player no longer holds permission level {@value #PERMISSION}. */
    public static boolean clearIfUnauthorized(Player player) {
        if (mode(player) == Mode.AUTO || player.hasPermissions(PERMISSION)) return false;
        store(player, Mode.AUTO);
        return true;
    }

    /** Persists {@code mode} and immediately sends an updated knowledge snapshot to {@code player} if connected. */
    public static void setMode(ServerPlayer player, Mode mode) {
        store(player, mode);
        if (player.connection != null) {
            TeamResearchService.send(player, KnowledgeDataAPI.getData(player).team());
        }
    }

    /** Pure resolution of whether info locks are bypassed for the given mode, gamemode state, and server switch. */
    public static boolean bypasses(Mode mode, boolean creativeOrSpectator, boolean locksEnabled) {
        if (!locksEnabled) return true;
        return switch (mode == null ? Mode.AUTO : mode) {
            case BYPASS -> true;
            case ENFORCE -> false;
            case AUTO -> creativeOrSpectator;
        };
    }

    /** Resolves bypass using the given player's current gamemode, explicit {@code mode}, and {@code locksEnabled}. */
    public static boolean bypasses(@Nullable Player player, Mode mode, boolean locksEnabled) {
        boolean creativeOrSpectator = player != null && (player.isCreative() || player.isSpectator());
        return bypasses(mode, creativeOrSpectator, locksEnabled);
    }

    /** Server-side bypass check reading the player's stored mode and server config. */
    public static boolean bypassesServer(@Nullable Player player) {
        return bypasses(player, mode(player), enabledInConfig());
    }

    /** {@code info_locks [auto|bypass|enforce] [targets]}, mounted under {@code /knowledge}. */
    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("info_locks")
                .requires(source -> source.hasPermission(PERMISSION))
                .executes(KnowledgeInfoLocks::report);
        for (Mode mode : Mode.values()) {
            root.then(Commands.literal(mode.token())
                    .executes(context -> set(context, List.of(context.getSource().getPlayerOrException()), mode))
                    .then(Commands.argument("targets", EntityArgument.players())
                            .executes(context -> set(context, EntityArgument.getPlayers(context, "targets"), mode))));
        }
        return root;
    }

    private static int report(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        Mode current = mode(player);
        context.getSource().sendSuccess(() -> Component.translatable(
                "knowledge.frostedresearch.command.info_locks." + current.token(),
                player.getDisplayName()), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int set(CommandContext<CommandSourceStack> context, Collection<ServerPlayer> players, Mode mode) {
        for (ServerPlayer player : players) {
            setMode(player, mode);
            context.getSource().sendSuccess(() -> Component.translatable(
                    "knowledge.frostedresearch.command.info_locks." + mode.token(),
                    player.getDisplayName()), true);
        }
        return players.size();
    }
}
