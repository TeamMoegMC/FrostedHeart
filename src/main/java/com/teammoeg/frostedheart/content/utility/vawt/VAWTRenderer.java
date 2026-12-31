package com.teammoeg.frostedheart.content.utility.vawt;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelBakery;

/** Projects vanilla breaking cracks onto the same rotor mesh and angle used by Create. */
public final class VAWTRenderer extends KineticBlockEntityRenderer<VAWTBlockEntity> {
    public VAWTRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(VAWTBlockEntity turbine, float partialTicks, PoseStack pose,
                              MultiBufferSource buffers, int light, int overlay) {
        super.renderSafe(turbine, partialTicks, pose, buffers, light, overlay);
        if (!turbine.brokenPrototype()) return;
        var transform = pose.last();
        var cracks = new SheetedDecalTextureGenerator(buffers.getBuffer(ModelBakery.DESTROY_TYPES.get(6)),
                transform.pose(), transform.normal(), 1.0F);
        renderRotatingKineticBlock(turbine, turbine.getBlockState(), pose, cracks, light);
    }
}
