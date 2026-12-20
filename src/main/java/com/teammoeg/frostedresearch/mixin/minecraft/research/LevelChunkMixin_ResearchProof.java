package com.teammoeg.frostedresearch.mixin.minecraft.research;
import com.teammoeg.frostedresearch.knowledge.experiment.PendingResearchProofs;
import com.teammoeg.frostedresearch.knowledge.experiment.FieldExperiments;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunk.class)
public class LevelChunkMixin_ResearchProof {
    @Shadow @Final private Level level;
    @Inject(method="setBlockState",at=@At("RETURN"))
    private void changed(BlockPos pos,BlockState next,boolean moving,CallbackInfoReturnable<BlockState> ci) {
        var previous = ci.getReturnValue();
        if (level instanceof ServerLevel server && previous != null && previous != next) {
            PendingResearchProofs.blockChanged(server, pos);
            if (previous.getBlock() != next.getBlock() || previous.is(net.minecraft.world.level.block.Blocks.LEVER)
                    || previous.is(net.minecraft.world.level.block.Blocks.REDSTONE_LAMP))
                FieldExperiments.changed(server, pos, previous, next);
        }
    }
}
