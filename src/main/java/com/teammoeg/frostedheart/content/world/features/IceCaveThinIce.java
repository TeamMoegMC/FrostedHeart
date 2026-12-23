package com.teammoeg.frostedheart.content.world.features;

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.block.ThinIceBlock;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.RandomSupport;

/** Initial crack stages for generated surface patches and discrete formations. */
final class IceCaveThinIce {
    private static final int PATCH_SIZE = 64;
    private static final int CRACK_ROLLS = 15;

    private IceCaveThinIce() {}

    static BlockState formation(RandomSource random) {
        return thinIce(crackFromRoll(random.nextInt(CRACK_ROLLS)));
    }

    /**
     * Shares a stage across chunks and separates different stages with a stable ice edge.
     * The world-coordinate calculation does not depend on chunk generation order.
     */
    static BlockState surface(long seed, int x, int z) {
        int patchX = Math.floorDiv(x, PATCH_SIZE);
        int patchZ = Math.floorDiv(z, PATCH_SIZE);
        int crack = surfaceCrack(seed, patchX, patchZ);
        if ((x % PATCH_SIZE == 0 && crack != surfaceCrack(seed, patchX - 1, patchZ))
                || (z % PATCH_SIZE == 0 && crack != surfaceCrack(seed, patchX, patchZ - 1))) {
            return Blocks.ICE.defaultBlockState();
        }
        return thinIce(crack);
    }

    private static int surfaceCrack(long seed, int patchX, int patchZ) {
        long hash = RandomSupport.mixStafford13(seed ^ Mth.getSeed(patchX, 0, patchZ) ^ 0x5eed1ceL);
        return crackFromRoll((int) Long.remainderUnsigned(hash, CRACK_ROLLS));
    }

    private static int crackFromRoll(int roll) {
        // Six rolls are intact. Each of the three crack stages has three rolls (20%).
        return Math.max(0, roll / 3 - 1);
    }

    private static BlockState thinIce(int crack) {
        return FHBlocks.THIN_ICE_BLOCK.get().defaultBlockState().setValue(ThinIceBlock.CRACK, crack);
    }
}
