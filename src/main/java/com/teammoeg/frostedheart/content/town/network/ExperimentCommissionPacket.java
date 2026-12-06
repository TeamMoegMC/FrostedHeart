package com.teammoeg.frostedheart.content.town.network;

import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.buildings.institute.ResearchInstituteMenu;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** Applies a research institute action to the project or batch the player selected. */
public record ExperimentCommissionPacket(int menuId, Action action, ResourceLocation project, UUID target) implements CMessage {
    public enum Action { COMMISSION, REBIND, TAKE_OVER, RETURN, CANCEL, COLLECT }

    public ExperimentCommissionPacket(FriendlyByteBuf buffer) {
        this(buffer.readVarInt(), buffer.readEnum(Action.class),
                buffer.readNullable(FriendlyByteBuf::readResourceLocation), buffer.readNullable(FriendlyByteBuf::readUUID));
    }

    @Override public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(menuId);
        buffer.writeEnum(action);
        buffer.writeNullable(project, FriendlyByteBuf::writeResourceLocation);
        buffer.writeNullable(target, FriendlyByteBuf::writeUUID);
    }

    @Override public void handle(Supplier<NetworkEvent.Context> context) {
        var event = context.get();
        event.enqueueWork(() -> {
            var player = event.getSender();
            if (player == null || !(player.containerMenu instanceof ResearchInstituteMenu menu)
                    || menu.containerId != menuId || !menu.stillValid(player) || menu.getBlock().getLevel() != player.serverLevel()
                    || player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(menu.getBlock().getBlockPos())) > 64) return;
            menu.getTown().flatMap(TeamTown::getTownData).ifPresent(data -> {
                if (action == Action.COMMISSION) {
                    if (project != null) data.experimentWorkshop().commission(player, project, target);
                } else {
                    data.experimentWorkshop().cardAction(player, target, action.ordinal() - 1);
                }
            });
        });
        event.setPacketHandled(true);
    }
}
