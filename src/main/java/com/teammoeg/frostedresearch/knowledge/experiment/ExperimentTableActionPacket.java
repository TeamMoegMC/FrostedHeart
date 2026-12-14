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
package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 实验台的操作；服务端按当前队伍状态重新判断。界面中的选用、开始、停止和请研究所布置要求打开着这张实验台；
 * 预览（{@link Action#PREVIEW}、{@link Action#END_PREVIEW}）在界面关闭后进行，只要求在实验台附近且属于本队。
 * <p>
 * Experiment table actions, judged again on the server. Selecting, starting and stopping need the table's screen
 * open; previews run after the screen closes and only need the player near a table of their team.
 */
public record ExperimentTableActionPacket(BlockPos pos, Action action, String run, String requirement, UUID selection) implements CMessage {
    public ExperimentTableActionPacket(BlockPos pos, Action action, String run, String requirement) {
        this(pos, action, run, requirement, null);
    }
    /**
     * Longest requirement id the packets carry, the definition limit.
     */
    public static final int MAX_ID = 64;
    /**
     * How near a previewing player must stay, in blocks.
     */
    public static final double PREVIEW_RANGE = 48;

    /**
     * {@code WATCH}/{@code UNWATCH} subscribe the open screen to live checks of the viewed experiment;
     * {@code PREVIEW}/{@code END_PREVIEW} do the same for a site preview in the world. {@code PREPARE} asks the
     * institute's researchers to prepare the chosen experiment's site and {@code CANCEL_PREPARE} calls them off.
     */
    public enum Action {SELECT, START, STOP, WATCH, UNWATCH, PREVIEW, END_PREVIEW, PREPARE, CANCEL_PREPARE, TAKE_OVER, RETURN_TO_STAFF, SKIP}

    public ExperimentTableActionPacket(FriendlyByteBuf buffer) {
        this(buffer.readBlockPos(), buffer.readEnum(Action.class), buffer.readUtf(64), buffer.readUtf(MAX_ID), buffer.readNullable(FriendlyByteBuf::readUUID));
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBlockPos(pos);
        buffer.writeEnum(action);
        buffer.writeUtf(run, 64);
        buffer.writeUtf(requirement, MAX_ID);
        buffer.writeNullable(selection, FriendlyByteBuf::writeUUID);
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> {
            ServerPlayer player = context.get().getSender();
            if (player != null) apply(player);
        });
        context.get().setPacketHandled(true);
    }

    /** Execute the clicked target, never a different teammate's newly selected experiment. */
    public void apply(ServerPlayer player) {
        boolean screen = action != Action.PREVIEW && action != Action.END_PREVIEW;
        var table = table(player, screen);
        if (table == null) return;
        UUID id = uuid(run);
        boolean handoff = action == Action.TAKE_OVER || action == Action.RETURN_TO_STAFF;
        boolean bound = handoff || action == Action.START || action == Action.STOP || action == Action.PREPARE || action == Action.CANCEL_PREPARE
                || action == Action.SKIP;
        if (bound && (!Objects.equals(table.run(), id) || !table.requirement().equals(requirement))) {
            table.syncData();
            return;
        }
        if ((handoff || action == Action.CANCEL_PREPARE || action == Action.STOP) && !Objects.equals(selection, table.selection())) {
            table.syncData();
            return;
        }
        switch (action) {
            case SELECT -> {
                if (id != null) table.select(player, id, requirement);
            }
            case START -> table.start(player);
            case STOP -> table.stop(player);
            case PREPARE -> table.authorize(player, selection);
            case CANCEL_PREPARE -> table.cancelPreparation(player);
            case TAKE_OVER, RETURN_TO_STAFF -> ExperimentRunClock.setManual(player,pos,selection,action == Action.TAKE_OVER);
            case WATCH -> table.watch(player, id, requirement, false);
            case PREVIEW -> table.watch(player, id, requirement, true);
            case UNWATCH, END_PREVIEW -> table.unwatch(player, action == Action.END_PREVIEW);
            // Cheat mode only: the run's time passes at once.
            case SKIP -> {
                if (player.hasPermissions(2)) ExperimentRunClock.skip(player.server, CTeamDataManager.get(player), id, requirement);
            }
        }
        table.setChanged();
        table.syncData();
    }

    private ExperimentTableBlockEntity table(ServerPlayer player, boolean screen) {
        ExperimentTableBlockEntity table;
        if (screen) {
            if (!(player.containerMenu instanceof ExperimentTableMenu menu)) return null;
            table = menu.getBlock();
        } else
            table = player.serverLevel().getBlockEntity(pos) instanceof ExperimentTableBlockEntity found ? found : null;
        double range = screen ? 8 : PREVIEW_RANGE;
        if (table == null || table.isRemoved() || !pos.equals(table.getBlockPos()) || table.getLevel() != player.serverLevel()
                || player.distanceToSqr(Vec3.atCenterOf(pos)) > range * range) return null;
        var team = CTeamDataManager.get(player);
        return team != null && team.getId().equals(IOwnerTile.getOwner(table)) ? table : null;
    }

    static UUID uuid(String value) {
        try {
            return value.isEmpty() ? null : UUID.fromString(value);
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }
}
