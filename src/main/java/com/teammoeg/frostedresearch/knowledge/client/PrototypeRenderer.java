package com.teammoeg.frostedresearch.knowledge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.experiment.PrototypeTuyereBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.PrototypePumpBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.PrototypeTuyereBlock;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Selects an existing device's appearance without storing a model or renderer on its block entity. */
public final class PrototypeRenderer implements BlockEntityRenderer<BlockEntity> {
    private static final ResourceLocation PUMP = FRMain.rl("prototype_pump");
    private static final ResourceLocation TUYERE = FRMain.rl("prototype_tuyere");
    private static final RenderType PLACEHOLDER_LAYER = RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS);
    private final BlockRenderDispatcher blocks;

    public PrototypeRenderer(BlockEntityRendererProvider.Context context) {
        blocks = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(BlockEntity entity, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, int overlay) {
        ResourceLocation appearance;
        var state = entity.getBlockState();
        if (entity instanceof PrototypePumpBlockEntity pump) {
            appearance = PUMP;
            var shaft = CachedBufferer.partialFacing(AllPartialModels.SHAFT_HALF, state, PrototypeTuyereBlock.shaft(state));
            KineticBlockEntityRenderer.renderRotatingBuffer(pump, shaft, pose, buffers.getBuffer(RenderType.solid()), light);
        } else if (entity instanceof PrototypeTuyereBlockEntity) {
            appearance = TUYERE;
        } else {
            return;
        }
        pose.pushPose();
        if (appearance == PUMP) {
            pose.translate(0.5, 0.5, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(Direction.NORTH.toYRot() - state.getValue(PrototypeTuyereBlock.FACING).toYRot()));
            pose.translate(-0.5, -0.5, -0.5);
        }
        if (!PrototypeAppearances.draw(appearance, entity.getLevel(), pose, buffers, light, overlay)) {
            blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(PLACEHOLDER_LAYER), state,
                blocks.getBlockModel(state), 1, 1, 1, light, overlay);
        }
        pose.popPose();
    }
}
