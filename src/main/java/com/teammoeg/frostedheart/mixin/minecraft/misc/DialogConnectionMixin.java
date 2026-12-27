package com.teammoeg.frostedheart.mixin.minecraft.misc;

import com.teammoeg.frostedheart.content.scenario.DialogFreeze;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class DialogConnectionMixin {
    @Shadow public ServerPlayer player;
    @Shadow private boolean clientIsFloating;
    @Shadow private boolean clientVehicleIsFloating;

    @Inject(method = "tick", at = @At("HEAD"))
    private void fh$allowStationaryDialog(CallbackInfo ci) {
        if (DialogFreeze.active(player)) clientIsFloating = clientVehicleIsFloating = false;
    }

    @Inject(method = {"handleMovePlayer", "handleMoveVehicle", "handlePlayerInput", "handlePaddleBoat",
            "handleInteract", "handlePlayerAction", "handleUseItem", "handleUseItemOn", "handleAnimate",
            "handlePlayerCommand", "handlePlayerAbilities", "handleTeleportToEntityPacket", "handlePickItem",
            "handleSetCarriedItem", "handleContainerClick", "handleContainerButtonClick", "handlePlaceRecipe",
            "handleSetCreativeModeSlot", "handleEditBook", "handleSignUpdate", "handleSetBeaconPacket",
            "handleSetCommandBlock", "handleSetCommandMinecart", "handleSetStructureBlock", "handleSetJigsawBlock",
            "handleJigsawGenerate", "handleSelectTrade", "handleRenameItem"}, at = @At("HEAD"), cancellable = true)
    private void fh$blockWorldInput(CallbackInfo ci) {
        if (DialogFreeze.active(player)) ci.cancel();
    }
}
