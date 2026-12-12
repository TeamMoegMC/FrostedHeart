package com.teammoeg.frostedresearch.mixin.create;

import com.teammoeg.frostedresearch.knowledge.experiment.SteamTrial;
import com.teammoeg.steampowered.content.engine.SteamEngineTileEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe the real power transfer without modifying Steam Powered's operating rules. */
@Pseudo
@Mixin(SteamEngineTileEntity.class)
public abstract class SteamEngineTrialMixin {
    @Inject(method = "tick", at = @At("RETURN"), remap = false)
    private void frostedresearch$observeWheel(CallbackInfo ci) {
        SteamTrial.running((SteamEngineTileEntity)(Object)this);
    }
}
