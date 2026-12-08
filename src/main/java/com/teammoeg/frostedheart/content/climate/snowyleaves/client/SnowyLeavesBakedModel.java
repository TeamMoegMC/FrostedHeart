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

import com.teammoeg.frostedheart.content.climate.snowyleaves.SnowyLeafRules;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafOrientation;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafQuadMath;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafSpriteIds;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.MultiPartBakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.IDynamicBakedModel;
import net.minecraftforge.client.model.IQuadTransformer;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * {@link BakedModel} wrapper for snowy leaf states ({@code snow > 0}) that pre-bakes zero-bias coplanar
 * snow overlay quads (with and without top snow-layer drape) for Fancy and Fast leaf rendering with zero
 * per-call heap allocations.
 */
@OnlyIn(Dist.CLIENT)
public class SnowyLeavesBakedModel extends BakedModelWrapper<BakedModel> {
    private static final ChunkRenderTypeSet CUTOUT_MIPPED = ChunkRenderTypeSet.of(RenderType.cutoutMipped());
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int DIRECTION_SLOTS = DIRECTIONS.length + 1;
    private static final long BAKE_RANDOM_SEED = 42L;

    private static final ModelProperty<Boolean> DRAPED_PROPERTY = new ModelProperty<>();
    private static final ModelData DRAPED_MODEL_DATA =
            ModelData.builder().with(DRAPED_PROPERTY, Boolean.TRUE).build();
    private static final ThreadLocal<BlockPos.MutableBlockPos> ABOVE_POS_SCRATCH =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    private final int tier;
    @Nullable
    private final BlockState sampleState;
    private final boolean prebakeSupported;

    private volatile List<BakedQuad>[] fancyQuads;
    private volatile List<BakedQuad>[] fastQuads;
    private volatile List<BakedQuad>[] fancyDrapedQuads;
    private volatile List<BakedQuad>[] fastDrapedQuads;
    @Nullable
    private volatile TextureAtlas cachedBlockAtlas;

    public SnowyLeavesBakedModel(BakedModel originalModel, int tier, @Nullable BlockState sampleState) {
        super(originalModel);
        this.tier = tier;
        this.sampleState = sampleState;
        this.prebakeSupported = !(originalModel instanceof IDynamicBakedModel)
                || originalModel instanceof MultiPartBakedModel;
    }

    /**
     * Pre-bakes Fancy and Fast quad tables (undraped and draped) against the freshly stitched blocks texture atlas.
     */
    @SuppressWarnings("unchecked")
    public void bakeQuads(TextureAtlas blockAtlas) {
        this.cachedBlockAtlas = blockAtlas;
        if (!this.prebakeSupported) {
            return;
        }

        List<BakedQuad>[] nextFancyQuads = new List[DIRECTION_SLOTS];
        List<BakedQuad>[] nextFastQuads = new List[DIRECTION_SLOTS];
        List<BakedQuad>[] nextFancyDrapedQuads = new List[DIRECTION_SLOTS];
        List<BakedQuad>[] nextFastDrapedQuads = new List[DIRECTION_SLOTS];
        for (int slot = 0; slot < DIRECTION_SLOTS; slot++) {
            Direction side = slot < DIRECTIONS.length ? DIRECTIONS[slot] : null;
            List<BakedQuad> baseQuads = this.originalModel.getQuads(
                    this.sampleState,
                    side,
                    RandomSource.create(BAKE_RANDOM_SEED),
                    ModelData.EMPTY,
                    null
            );
            nextFancyQuads[slot] = augmentFaceQuads(baseQuads, side, true, false, this.tier, blockAtlas);
            nextFastQuads[slot] = augmentFaceQuads(baseQuads, side, false, false, this.tier, blockAtlas);
            if (side == Direction.UP || side == Direction.DOWN) {
                nextFancyDrapedQuads[slot] = nextFancyQuads[slot];
                nextFastDrapedQuads[slot] = nextFastQuads[slot];
            } else {
                nextFancyDrapedQuads[slot] = augmentFaceQuads(baseQuads, side, true, true, this.tier, blockAtlas);
                nextFastDrapedQuads[slot] = augmentFaceQuads(baseQuads, side, false, true, this.tier, blockAtlas);
            }
        }
        this.fancyQuads = nextFancyQuads;
        this.fastQuads = nextFastQuads;
        this.fancyDrapedQuads = nextFancyDrapedQuads;
        this.fastDrapedQuads = nextFastDrapedQuads;
    }

    @NotNull
    @Override
    public ModelData getModelData(
            @NotNull BlockAndTintGetter level,
            @NotNull BlockPos pos,
            @NotNull BlockState state,
            @NotNull ModelData modelData
    ) {
        ModelData delegateData = this.originalModel.getModelData(level, pos, state, modelData);
        BlockPos.MutableBlockPos abovePos = ABOVE_POS_SCRATCH.get();
        abovePos.set(pos.getX(), pos.getY() + 1, pos.getZ());
        BlockState aboveState = level.getBlockState(abovePos);
        if (!SnowyLeafRules.isSnowCoverForDrape(aboveState)) {
            return delegateData;
        }
        if (delegateData == ModelData.EMPTY) {
            return DRAPED_MODEL_DATA;
        }
        return delegateData.derive().with(DRAPED_PROPERTY, Boolean.TRUE).build();
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(
            @NotNull BlockState state,
            @NotNull RandomSource rand,
            @NotNull ModelData data
    ) {
        return CUTOUT_MIPPED;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
        return getQuads(state, side, rand, ModelData.EMPTY, null);
    }

    @NotNull
    @Override
    public List<BakedQuad> getQuads(
            @Nullable BlockState state,
            @Nullable Direction side,
            @NotNull RandomSource rand,
            @NotNull ModelData extraData,
            @Nullable RenderType renderType
    ) {
        if (renderType != null && renderType != RenderType.cutoutMipped()) {
            return List.of();
        }
        boolean fancy = isFancyLeaves(state);
        boolean draped = Boolean.TRUE.equals(extraData.get(DRAPED_PROPERTY));
        if (this.prebakeSupported) {
            List<BakedQuad>[] quadTable;
            if (fancy) {
                quadTable = draped ? this.fancyDrapedQuads : this.fancyQuads;
            } else {
                quadTable = draped ? this.fastDrapedQuads : this.fastQuads;
            }
            if (quadTable != null) {
                int slot = side == null ? DIRECTIONS.length : side.ordinal();
                return quadTable[slot];
            }
            return this.originalModel.getQuads(state, side, rand, extraData, renderType);
        }

        TextureAtlas blockAtlas = this.cachedBlockAtlas;
        List<BakedQuad> baseQuads = this.originalModel.getQuads(state, side, rand, extraData, null);
        if (blockAtlas == null || baseQuads.isEmpty()) {
            return baseQuads;
        }
        return augmentFaceQuads(baseQuads, side, fancy, draped, this.tier, blockAtlas);
    }

    private static boolean isFancyLeaves(@Nullable BlockState state) {
        if (state == null) {
            return Minecraft.useFancyGraphics();
        }
        return ItemBlockRenderTypes.getRenderLayers(state).contains(RenderType.cutoutMipped());
    }

    private static List<BakedQuad> augmentFaceQuads(
            List<BakedQuad> baseQuads,
            @Nullable Direction side,
            boolean fancy,
            boolean draped,
            int tier,
            TextureAtlas blockAtlas
    ) {
        if (baseQuads.isEmpty()) {
            return List.of();
        }

        List<BakedQuad> augmented = new ArrayList<>(baseQuads.size() * 2);
        for (int quadIndex = 0; quadIndex < baseQuads.size(); quadIndex++) {
            BakedQuad baseQuad = baseQuads.get(quadIndex);
            TextureAtlasSprite sourceSprite = baseQuad.getSprite();
            if (sourceSprite == null || !TextureAtlas.LOCATION_BLOCKS.equals(sourceSprite.atlasLocation())) {
                augmented.add(baseQuad);
                continue;
            }

            ResourceLocation sourceSpriteId = sourceSprite.contents().name();
            if (MissingTextureAtlasSprite.getLocation().equals(sourceSpriteId)
                    || SnowyLeafSpriteIds.isGeneratedSprite(sourceSpriteId)) {
                augmented.add(baseQuad);
                continue;
            }

            SnowyLeafOrientation orientation = SnowyLeafOrientation.fromDirection(baseQuad.getDirection());
            TextureAtlasSprite overlaySprite = null;
            if (draped && orientation == SnowyLeafOrientation.SIDE) {
                ResourceLocation drapedOverlayId = SnowyLeafSpriteIds.drapedSideOverlay(sourceSpriteId, tier);
                overlaySprite = findGeneratedSprite(blockAtlas, drapedOverlayId);
            }
            if (overlaySprite == null) {
                ResourceLocation overlaySpriteId = SnowyLeafSpriteIds.snowOverlay(sourceSpriteId, tier, orientation);
                overlaySprite = findGeneratedSprite(blockAtlas, overlaySpriteId);
            }
            if (overlaySprite == null) {
                augmented.add(baseQuad);
                continue;
            }

            boolean untintedBase = baseQuad.getTintIndex() < 0;
            boolean primaryFastFace = !fancy && side != null && quadIndex == 0;
            TextureAtlasSprite replacementBaseSprite = null;
            if (untintedBase) {
                if (primaryFastFace) {
                    replacementBaseSprite = findGeneratedSprite(
                            blockAtlas,
                            SnowyLeafSpriteIds.frostedOpaqueBase(sourceSpriteId, tier)
                    );
                }
                if (replacementBaseSprite == null) {
                    replacementBaseSprite = findGeneratedSprite(
                            blockAtlas,
                            SnowyLeafSpriteIds.frostedBase(sourceSpriteId, tier)
                    );
                }
                if (replacementBaseSprite == null && primaryFastFace) {
                    replacementBaseSprite = findGeneratedSprite(
                            blockAtlas,
                            SnowyLeafSpriteIds.opaqueBase(sourceSpriteId)
                    );
                }
            } else if (primaryFastFace) {
                replacementBaseSprite = findGeneratedSprite(
                        blockAtlas,
                        SnowyLeafSpriteIds.opaqueBase(sourceSpriteId)
                );
            }

            if (replacementBaseSprite != null) {
                augmented.add(remapQuadSprite(baseQuad, sourceSprite, replacementBaseSprite, baseQuad.getTintIndex()));
            } else {
                augmented.add(baseQuad);
            }

            augmented.add(remapQuadSprite(baseQuad, sourceSprite, overlaySprite, -1));
        }

        return List.copyOf(augmented);
    }

    @Nullable
    private static TextureAtlasSprite findGeneratedSprite(TextureAtlas blockAtlas, ResourceLocation spriteId) {
        TextureAtlasSprite sprite = blockAtlas.getSprite(spriteId);
        if (sprite == null || MissingTextureAtlasSprite.getLocation().equals(sprite.contents().name())) {
            return null;
        }
        return sprite;
    }

    private static BakedQuad remapQuadSprite(
            BakedQuad sourceQuad,
            TextureAtlasSprite sourceSprite,
            TextureAtlasSprite targetSprite,
            int tintIndex
    ) {
        int[] sourceVertices = sourceQuad.getVertices();
        int[] remappedVertices = Arrays.copyOf(sourceVertices, sourceVertices.length);
        SnowyLeafQuadMath.remapQuadVerticesUv(
                remappedVertices,
                IQuadTransformer.STRIDE,
                IQuadTransformer.UV0,
                sourceSprite.getU0(),
                sourceSprite.getU1(),
                sourceSprite.getV0(),
                sourceSprite.getV1(),
                targetSprite.getU0(),
                targetSprite.getU1(),
                targetSprite.getV0(),
                targetSprite.getV1()
        );
        return new BakedQuad(
                remappedVertices,
                tintIndex,
                sourceQuad.getDirection(),
                targetSprite,
                sourceQuad.isShade(),
                sourceQuad.hasAmbientOcclusion()
        );
    }
}
