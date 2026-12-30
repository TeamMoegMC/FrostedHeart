/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.town.network;

import java.util.BitSet;
import java.util.UUID;
import java.util.function.Supplier;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.dataholders.team.TeamsAPI;
import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.town.TeamTownData;
import com.teammoeg.frostedheart.content.town.client.TownClientUpdates;
import com.teammoeg.frostedheart.item.townmanager.TownManagerClientHelper;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

/** Player submission. The only client-provided data is the finished 48 by 48 mask. */
public record TownSealPacket(BitSet pixels) implements CMessage {
    public TownSealPacket(FriendlyByteBuf buffer) {
        this(buffer.readFixedBitSet(TeamTownData.SEAL_BITS));
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeFixedBitSet(pixels, TeamTownData.SEAL_BITS);
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> {
            var player = ctx.getSender();
            if (player != null) saveFrom(player);
        });
        ctx.setPacketHandled(true);
    }

    /** Resolve the sender's current team and rank at submission, even if the editor was opened earlier. */
    public boolean saveFrom(ServerPlayer player) {
        var holder = editableTeam(player);
        if (holder == null) return false;
        var town = holder.getOptional(FHSpecialDataTypes.TOWN_DATA).orElse(null);
        if (town == null) return false;
        var previous = town.getSeal();
        if (!town.setSeal(pixels, player.server.getGameRules().getBoolean(FHMain.TOWN_SEAL_REVIEW))) return false;
        if (town.getSeal() != previous) publish(holder, town);
        else player.displayClientMessage(Component.translatable(town.getPendingSeal().isEmpty()
                ? "commands.frostedheart.seal.withdrawn" : "commands.frostedheart.seal.submitted"), false);
        return true;
    }

    private static TeamDataHolder editableTeam(ServerPlayer player) {
        if (player == null || player.hasDisconnected() || player.server.getPlayerList().getPlayer(player.getUUID()) != player) return null;
        var manager = CTeamDataManager.INSTANCE;
        if (manager == null || manager.isStopping()) return null;
        var team = TeamsAPI.getAPI().getTeamByPlayer(player);
        if (team == null || !team.isOwnerOrAdmin(player.getUUID())) return null;
        return manager.findByExternalTeamId(team.getId());
    }

    /** Restore the name stamp for a team selected by the server's moderation command. */
    public static boolean clear(TeamDataHolder team) {
        var town = team.getOptional(FHSpecialDataTypes.TOWN_DATA).orElse(null);
        if (town == null || !town.setSeal(new BitSet(), false)) return false;
        publish(team, town);
        return true;
    }

    /** Only a successful approval changes the public image. */
    public static boolean review(TeamDataHolder team, long version, boolean approve) {
        var town = team.getOptional(FHSpecialDataTypes.TOWN_DATA).orElse(null);
        if (town == null || !town.reviewSeal(version, approve)) return false;
        if (approve) publish(team, town);
        return true;
    }

    private static void publish(TeamDataHolder team, TeamTownData town) {
        team.sendToOnline(FHNetwork.INSTANCE, new Update(town.getSeal()));
    }

    /** Read private drafts on demand, never as part of the periodic board refresh. */
    public record Open() implements CMessage {
        public Open(FriendlyByteBuf ignored) { this(); }
        @Override public void encode(FriendlyByteBuf ignored) {}

        @Override
        public void handle(Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            ctx.enqueueWork(() -> {
                var player = ctx.getSender();
                var holder = editableTeam(player);
                if (holder == null) return;
                holder.getOptional(FHSpecialDataTypes.TOWN_DATA).ifPresent(town ->
                        FHNetwork.INSTANCE.sendPlayer(player, new Editor(holder.getId(),
                                player.server.getGameRules().getBoolean(FHMain.TOWN_SEAL_REVIEW), town.getPendingSeal())));
            });
            ctx.setPacketHandled(true);
        }
    }

    /** Private reply scoped to the requesting editor. The shared client town always remains public. */
    public record Editor(UUID holderId, boolean requireReview, BitSet pending) implements TownViewPacket {
        public Editor(FriendlyByteBuf buffer) {
            this(buffer.readUUID(), buffer.readBoolean(),
                    buffer.readBoolean() ? buffer.readFixedBitSet(TeamTownData.SEAL_BITS) : new BitSet());
        }

        @Override
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(holderId);
            buffer.writeBoolean(requireReview);
            buffer.writeBoolean(!pending.isEmpty());
            if (!pending.isEmpty()) buffer.writeFixedBitSet(pending, TeamTownData.SEAL_BITS);
        }

        @Override
        public void handle(Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            ctx.enqueueWork(() -> {
                if (TownClientUpdates.canApply(ctx.getNetworkManager()) && TownClientUpdates.isCurrentHolder(holderId))
                    TownManagerClientHelper.openSealEditor(this);
            });
            ctx.setPacketHandled(true);
        }
    }

    /** Server-only publication of the stored mask, independent of the submitter's edit request. */
    public record Update(BitSet pixels) implements TownViewPacket {
        public Update(FriendlyByteBuf buffer) {
            this(buffer.readFixedBitSet(TeamTownData.SEAL_BITS));
        }

        @Override
        public void encode(FriendlyByteBuf buffer) {
            buffer.writeFixedBitSet(pixels, TeamTownData.SEAL_BITS);
        }

        @Override
        public void handle(Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            ctx.enqueueWork(() -> {
                if (TownClientUpdates.canApply(ctx.getNetworkManager()))
                    TownClientUpdates.apply(town -> town.applySealUpdate(pixels));
            });
            ctx.setPacketHandled(true);
        }
    }
}
