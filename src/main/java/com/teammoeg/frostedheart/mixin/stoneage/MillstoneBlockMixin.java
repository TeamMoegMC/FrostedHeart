package com.teammoeg.frostedheart.mixin.stoneage;

import com.teammoeg.frostedresearch.knowledge.IdeaAcquisitionService;
import com.yanny.age.stone.blocks.MillstoneBlock;
import com.yanny.age.stone.blocks.MillstoneTileEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Optional;

/** Credits the operator once when the hand mill accepts and consumes a new batch. */
@Pseudo
@Mixin(MillstoneBlock.class)
public abstract class MillstoneBlockMixin {
    @Unique
    private static final ResourceLocation frost$GRINDING = new ResourceLocation("frostedheart:manual_milling");

    @Redirect(method = "use", at = @At(value = "INVOKE", remap = false,
            target = "Lcom/yanny/age/stone/blocks/MillstoneTileEntity;onActivated()V"))
    private void frost$startGrinding(MillstoneTileEntity mill, BlockState state, Level level, BlockPos pos,
                                     Player player, InteractionHand hand, BlockHitResult hit) {
        var inventory = mill.getInventory();
        int before = inventory.getItem(0).getCount();
        mill.onActivated();
        if (player instanceof ServerPlayer operator && inventory.getItem(0).getCount() < before)
            IdeaAcquisitionService.emit(operator, frost$GRINDING, Optional.empty());
    }
}
