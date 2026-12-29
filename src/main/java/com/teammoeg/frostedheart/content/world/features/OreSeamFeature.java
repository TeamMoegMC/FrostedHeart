package com.teammoeg.frostedheart.content.world.features;

import com.mojang.serialization.Codec;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.world.OreSeam;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Place only the part of the shared ore lens inside the decorated chunk. */
public final class OreSeamFeature extends Feature<NoneFeatureConfiguration> {
    public OreSeamFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        var level = context.level();
        if (level.getLevel().dimension() != Level.OVERWORLD) return false;
        return OreSeam.place(level.getSeed(), level.getChunk(context.origin()), FHBlocks.ORE_SEAMS);
    }
}
