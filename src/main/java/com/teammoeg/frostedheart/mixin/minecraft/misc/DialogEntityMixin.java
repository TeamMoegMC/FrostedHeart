package com.teammoeg.frostedheart.mixin.minecraft.misc;

import com.teammoeg.frostedheart.content.scenario.DialogFreeze;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class DialogEntityMixin {
    @Inject(method = "move", at = @At("HEAD"), cancellable = true)
    private void fh$freezeMotion(CallbackInfo ci) {
        if ((Object)this instanceof Player player && DialogFreeze.active(player)) ci.cancel();
    }

    @Inject(method = {"isInvulnerable", "isInvulnerableTo"}, at = @At("HEAD"), cancellable = true)
    private void fh$protectDialog(CallbackInfoReturnable<Boolean> ci) {
        if ((Object)this instanceof Player player && DialogFreeze.active(player)) ci.setReturnValue(true);
    }
}
