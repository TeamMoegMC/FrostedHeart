package com.teammoeg.frostedheart.mixin.minecraft.misc;

import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxActions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Opt-in only. A same-tick A-to-B-to-A is observable here after B actually takes effect. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerMixin_GreyboxHeld {
    @Shadow public ServerPlayer player;

    @Inject(method = {"handleSetCarriedItem", "handlePlayerAction", "handleContainerClick",
            "handlePickItem", "handleSetCreativeModeSlot"}, at = @At("RETURN"))
    private void fh$observeGreyboxHeldMutation(CallbackInfo callback) {
        GreyboxActions.onHeldMutation(player);
    }
}
