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
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.IDynamicBakedModel;
import net.minecraftforge.client.model.IQuadTransformer;
import net.minecraftforge.client.model.data.ModelData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * {@link BakedModel} wrapper for snowy leaf states ({@code snow > 0}) that pre-bakes zero-bias coplanar
 * snow overlay quads for both Fancy and Fast leaf rendering with zero per-call heap allocations.
 */
@OnlyIn(Dist.CLIENT)
public class SnowyLeavesBakedModel extends BakedModelWrapper<BakedModel> {
    private static final ChunkRenderTypeSet CUTOUT_MIPPED = ChunkRenderTypeSet.of(RenderType.cutoutMipped());
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final int DIRECTION_SLOTS = DIRECTIONS.length + 1;
    private static final long BAKE_RANDOM_SEED = 42L;

    private final int tier;
    @Nullable
    private final BlockState sampleState;
    private final boolean prebakeSupported;

    private volatile List<BakedQuad>[] fancyQuads;
    private volatile List<BakedQuad>[] fastQuads;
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
     * Pre-bakes Fancy and Fast quad tables against the freshly stitched blocks texture atlas.
     */
    @SuppressWarnings("unchecked")
    public void bakeQuads(TextureAtlas blockAtlas) {
        this.cachedBlockAtlas = blockAtlas;
        if (!this.prebakeSupported) {
            return;
        }

        List<BakedQuad>[] nextFancyQuads = new List[DIRECTION_SLOTS];
        List<BakedQuad>[] nextFastQuads = new List[DIRECTION_SLOTS];
        for (int slot = 0; slot < DIRECTION_SLOTS; slot++) {
            Direction side = slot < DIRECTIONS.length ? DIRECTIONS[slot] : null;
            List<BakedQuad> baseQuads = this.originalModel.getQuads(
                    this.sampleState,
                    side,
                    RandomSource.create(BAKE_RANDOM_SEED),
                    ModelData.EMPTY,
                    null
            );
            nextFancyQuads[slot] = augmentFaceQuads(baseQuads, side, true, this.tier, blockAtlas);
            nextFastQuads[slot] = augmentFaceQuads(baseQuads, side, false, this.tier, blockAtlas);
        }
        this.fancyQuads = nextFancyQuads;
        this.fastQuads = nextFastQuads;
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
        if (this.prebakeSupported) {
            List<BakedQuad>[] quadTable = fancy ? this.fancyQuads : this.fastQuads;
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
        return augmentFaceQuads(baseQuads, side, fancy, this.tier, blockAtlas);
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
            ResourceLocation overlaySpriteId = SnowyLeafSpriteIds.snowOverlay(sourceSpriteId, tier, orientation);
            TextureAtlasSprite overlaySprite = findGeneratedSprite(blockAtlas, overlaySpriteId);
            if (overlaySprite == null) {
                augmented.add(baseQuad);
                continue;
            }

            if (fancy) {
                augmented.add(baseQuad);
            } else {
                TextureAtlasSprite opaqueSprite = null;
                if (side != null && quadIndex == 0) {
                    ResourceLocation opaqueSpriteId = SnowyLeafSpriteIds.opaqueBase(sourceSpriteId);
                    opaqueSprite = findGeneratedSprite(blockAtlas, opaqueSpriteId);
                }
                if (opaqueSprite != null) {
                    augmented.add(remapQuadSprite(baseQuad, sourceSprite, opaqueSprite, baseQuad.getTintIndex()));
                } else {
                    augmented.add(baseQuad);
                }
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
