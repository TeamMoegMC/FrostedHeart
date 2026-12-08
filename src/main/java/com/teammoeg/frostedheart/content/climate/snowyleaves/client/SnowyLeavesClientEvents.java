/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.climate.snowyleaves.client;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.snowyleaves.SnowyLeaves;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafTextureGenerator;
import com.teammoeg.frostedheart.mixin.client.BlockColorsAccessor_SnowyLeaves;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.color.block.BlockColor;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.MultiPartBakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/**
 * Mod-bus client lifecycle hooks that wrap snowy {@link LeavesBlock} state models, pre-bake their
 * overlay quads once the blocks texture atlas has been uploaded, and wrap leaf biome tints with mild frost.
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SnowyLeavesClientEvents {
    private SnowyLeavesClientEvents() {
    }

    /**
     * Wraps existing {@link BlockColor} handlers on snowable leaves to apply progressive mild cool frost.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRegisterBlockColors(RegisterColorHandlersEvent.Block event) {
        Map<Holder.Reference<Block>, BlockColor> registeredColors =
                ((BlockColorsAccessor_SnowyLeaves) event.getBlockColors()).frostedheart$getBlockColors();
        int wrappedBlocks = 0;

        for (Map.Entry<net.minecraft.resources.ResourceKey<Block>, Block> entry : ForgeRegistries.BLOCKS.getEntries()) {
            Block block = entry.getValue();
            if (!(block instanceof LeavesBlock)) {
                continue;
            }
            if (!SnowyLeaves.isSnowableLeaf(block.defaultBlockState())) {
                continue;
            }

            Holder.Reference<Block> delegateHolder = ForgeRegistries.BLOCKS.getDelegateOrThrow(block);
            BlockColor existingColor = registeredColors.get(delegateHolder);
            if (existingColor == null || existingColor instanceof FrostedLeafBlockColor) {
                continue;
            }

            event.register(new FrostedLeafBlockColor(existingColor), block);
            wrappedBlocks++;
        }

        FHMain.LOGGER.debug("Wrapped {} tinted snowy leaf block color handlers", wrappedBlocks);
    }

    /**
     * Wraps every snowable {@link LeavesBlock} state with {@code snow > 0} in a deduplicated {@link SnowyLeavesBakedModel}.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        Map<ResourceLocation, BakedModel> models = event.getModels();
        BakedModel missingModel = models.get(ModelBakery.MISSING_MODEL_LOCATION);

        Map<BakedModel, SnowyLeavesBakedModel[]> simpleCache = new IdentityHashMap<>();
        Map<MultiPartKey, SnowyLeavesBakedModel> multiPartCache = new HashMap<>();
        int wrappedStates = 0;

        for (Map.Entry<net.minecraft.resources.ResourceKey<Block>, Block> entry : ForgeRegistries.BLOCKS.getEntries()) {
            Block block = entry.getValue();
            if (!(block instanceof LeavesBlock)) {
                continue;
            }
            if (!SnowyLeaves.isSnowableLeaf(block.defaultBlockState())) {
                continue;
            }

            ResourceLocation blockId = entry.getKey().location();
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                int tier = state.getValue(SnowyLeaves.SNOW);
                if (tier <= SnowyLeaves.MIN_TIER) {
                    continue;
                }

                ModelResourceLocation modelLocation = BlockModelShaper.stateToModelLocation(blockId, state);
                BakedModel baseModel = models.get(modelLocation);
                if (baseModel == null
                        || baseModel == missingModel
                        || baseModel instanceof SnowyLeavesBakedModel) {
                    continue;
                }

                SnowyLeavesBakedModel wrappedModel = getOrCreateWrappedModel(
                        baseModel,
                        tier,
                        state,
                        simpleCache,
                        multiPartCache
                );
                models.put(modelLocation, wrappedModel);
                wrappedStates++;
            }
        }

        FHMain.LOGGER.debug("Wrapped {} snowy leaf blockstate models", wrappedStates);
    }

    /**
     * Pre-bakes all unique {@link SnowyLeavesBakedModel} instances once the stitched blocks atlas is uploaded.
     */
    @SubscribeEvent
    public static void onBakingCompleted(ModelEvent.BakingCompleted event) {
        TextureAtlas blockAtlas = event.getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        Set<SnowyLeavesBakedModel> uniqueModels = Collections.newSetFromMap(new IdentityHashMap<>());

        for (BakedModel model : event.getModels().values()) {
            if (model instanceof SnowyLeavesBakedModel snowyModel) {
                uniqueModels.add(snowyModel);
            }
        }

        for (SnowyLeavesBakedModel snowyModel : uniqueModels) {
            snowyModel.bakeQuads(blockAtlas);
        }

        FHMain.LOGGER.debug("Pre-baked {} unique snowy leaf models", uniqueModels.size());
    }

    private static SnowyLeavesBakedModel getOrCreateWrappedModel(
            BakedModel baseModel,
            int tier,
            BlockState state,
            Map<BakedModel, SnowyLeavesBakedModel[]> simpleCache,
            Map<MultiPartKey, SnowyLeavesBakedModel> multiPartCache
    ) {
        if (baseModel instanceof MultiPartBakedModel multiPartModel) {
            BitSet selectors = (BitSet) multiPartModel.getSelectors(state).clone();
            MultiPartKey key = new MultiPartKey(multiPartModel, selectors, tier);
            SnowyLeavesBakedModel existing = multiPartCache.get(key);
            if (existing != null) {
                return existing;
            }
            SnowyLeavesBakedModel created = new SnowyLeavesBakedModel(baseModel, tier, state);
            multiPartCache.put(key, created);
            return created;
        }

        SnowyLeavesBakedModel[] byTier = simpleCache.computeIfAbsent(
                baseModel,
                ignored -> new SnowyLeavesBakedModel[SnowyLeaves.MAX_TIER]
        );
        int tierIndex = tier - 1;
        SnowyLeavesBakedModel existing = byTier[tierIndex];
        if (existing != null) {
            return existing;
        }
        SnowyLeavesBakedModel created = new SnowyLeavesBakedModel(baseModel, tier, null);
        byTier[tierIndex] = created;
        return created;
    }

    private static final class MultiPartKey {
        private final MultiPartBakedModel model;
        private final BitSet selectors;
        private final int tier;

        private MultiPartKey(MultiPartBakedModel model, BitSet selectors, int tier) {
            this.model = model;
            this.selectors = selectors;
            this.tier = tier;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof MultiPartKey otherKey)) {
                return false;
            }
            return this.model == otherKey.model
                    && this.tier == otherKey.tier
                    && this.selectors.equals(otherKey.selectors);
        }

        @Override
        public int hashCode() {
            int result = System.identityHashCode(this.model);
            result = (31 * result) + this.selectors.hashCode();
            result = (31 * result) + this.tier;
            return result;
        }
    }

    private static final class FrostedLeafBlockColor implements BlockColor {
        private final BlockColor delegate;

        private FrostedLeafBlockColor(BlockColor delegate) {
            this.delegate = delegate;
        }

        @Override
        public int getColor(
                BlockState state,
                @Nullable BlockAndTintGetter level,
                @Nullable BlockPos pos,
                int tintIndex
        ) {
            int baseColor = this.delegate.getColor(state, level, pos, tintIndex);
            if (baseColor == -1 || !SnowyLeaves.isSnowableLeaf(state)) {
                return baseColor;
            }
            int tier = state.getValue(SnowyLeaves.SNOW);
            if (tier <= SnowyLeaves.MIN_TIER) {
                return baseColor;
            }
            return SnowyLeafTextureGenerator.frostTintRgb(baseColor, tier);
        }
    }
}
