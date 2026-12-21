package com.teammoeg.frostedheart.mixin.minecraft.misc;

import com.teammoeg.frostedheart.content.scenario.DialogFreeze;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
public abstract class DialogPlayerMixin {
    @Inject(method = {"touch", "attack"}, at = @At("HEAD"), cancellable = true)
    private void fh$blockContact(CallbackInfo ci) {
        if (DialogFreeze.active((Player)(Object)this)) ci.cancel();
    }
}
