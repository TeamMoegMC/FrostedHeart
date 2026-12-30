package com.teammoeg.frostedheart.content.town.pattern;

import com.teammoeg.chorda.network.CMessage;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

/** Only a recipe ID crosses the network. The server resolves all ingredients. */
public record PatternFillPacket(int container, ResourceLocation recipe) implements CMessage {
    public PatternFillPacket(FriendlyByteBuf buf) { this(buf.readVarInt(), buf.readResourceLocation()); }
    public void encode(FriendlyByteBuf buf) { buf.writeVarInt(container).writeResourceLocation(recipe); }
    public void handle(Supplier<NetworkEvent.Context> supplier) {
        var ctx = supplier.get();
        var player = ctx.getSender();
        if (player != null) ctx.enqueueWork(() -> {
            if (player.containerMenu instanceof PatternWorkbenchMenu menu && menu.containerId == container
                    && menu.stillValid(player)) menu.fillRecipe(recipe);
        });
        ctx.setPacketHandled(true);
    }
}
