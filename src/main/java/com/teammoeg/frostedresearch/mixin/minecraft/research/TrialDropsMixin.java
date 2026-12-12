package com.teammoeg.frostedresearch.mixin.minecraft.research;

import com.teammoeg.frostedresearch.knowledge.experiment.SteamTrial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Preserve only the trial identity, never the machine's inventory or kinetic network. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class TrialDropsMixin {
    @Inject(method = "getDrops", at = @At("RETURN"))
    private void frostedresearch$keepTrial(LootParams.Builder params, CallbackInfoReturnable<List<ItemStack>> result) {
        var entity = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
        if (entity != null && entity.getPersistentData().contains(SteamTrial.KEY))
            SteamTrial.preserve(entity, result.getReturnValue());
    }
}
