package com.teammoeg.frostedheart.mixin.stoneage;

import com.teammoeg.frostedresearch.knowledge.IdeaAcquisitionService;
import com.yanny.age.stone.blocks.TreeStumpTileEntity;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

/** The final chop clears the input immediately before the stump drops its recipe result. */
@Pseudo
@Mixin(value = TreeStumpTileEntity.class, remap = false)
public abstract class TreeStumpTileEntityMixin {
    @Shadow @Final private NonNullList<ItemStack> stacks;
    @Shadow private ItemStack recipeResult;
    @Unique private static final ResourceLocation frost$PLANKS = new ResourceLocation("frostedheart:stump_planks");

    @Inject(method = "onBlockRightClicked", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/NonNullList;set(ILjava/lang/Object;)Ljava/lang/Object;", ordinal = 0))
    private void frost$splitLog(Player player, CallbackInfo ci) {
        if (player instanceof ServerPlayer operator && stacks.get(0).is(ItemTags.LOGS) && recipeResult.is(ItemTags.PLANKS))
            IdeaAcquisitionService.emit(operator, frost$PLANKS, Optional.empty());
    }
}
