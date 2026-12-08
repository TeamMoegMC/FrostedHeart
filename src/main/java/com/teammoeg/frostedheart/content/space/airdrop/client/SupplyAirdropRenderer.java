package com.teammoeg.frostedheart.content.space.airdrop.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.teammoeg.frostedheart.content.space.airdrop.SupplyAirdropEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Pixel-textured crate, suspension lines and striped canopy; gentle airborne sway and landing collapse. */
public final class SupplyAirdropRenderer extends EntityRenderer<SupplyAirdropEntity> {
    private static final ResourceLocation TEXTURE=new ResourceLocation("frostedheart","textures/entity/supply_airdrop.png");
    private final ModelPart box;
    private final ModelPart parachute;
    public SupplyAirdropRenderer(EntityRendererProvider.Context context) {
        super(context);shadowRadius=0.6F;
        MeshDefinition mesh=new MeshDefinition();var root=mesh.getRoot();
        root.addOrReplaceChild("box",CubeListBuilder.create().texOffs(0,0).addBox(-8,0,-8,16,16,16)
            .texOffs(192,40).addBox(-8.2F,4,-8.2F,16.4F,2,16.4F).addBox(-8.2F,11,-8.2F,16.4F,2,16.4F)
            .texOffs(192,80).addBox(-4,5,-8.4F,8,6,0.5F),PartPose.ZERO);
        var chute=root.addOrReplaceChild("parachute",CubeListBuilder.create().texOffs(0,40).addBox(-20,-34,-20,40,4,40)
            .texOffs(0,84).addBox(-15,-39,-15,30,5,30),PartPose.ZERO);
        for(int x:new int[]{-1,1})for(int z:new int[]{-1,1})
            chute.addOrReplaceChild("rope_"+x+"_"+z,CubeListBuilder.create().texOffs(200,0).addBox(-0.5F,0,-0.5F,1,33,1),
                PartPose.offsetAndRotation(x*18,-30,z*18,-z*0.33F,0,x*0.33F));
        ModelPart model=LayerDefinition.create(mesh,256,128).bakeRoot();box=model.getChild("box");parachute=model.getChild("parachute");
    }
    @Override public ResourceLocation getTextureLocation(SupplyAirdropEntity entity) { return TEXTURE; }
    @Override public void render(SupplyAirdropEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light) {
        pose.pushPose();pose.translate(0,1,0);
        if(!entity.isLanded())pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin((entity.tickCount+partial)*0.06F)*3));
        pose.scale(1,-1,-1);
        var vertices=buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        box.render(pose,vertices,light,OverlayTexture.NO_OVERLAY);
        float spread=entity.isLanded()?Math.max(0,1-(entity.landedTicks()+partial)/12F):1;
        if(spread>0) { pose.pushPose();pose.scale(spread,spread,spread);parachute.render(pose,vertices,light,OverlayTexture.NO_OVERLAY);pose.popPose(); }
        pose.popPose();super.render(entity,yaw,partial,pose,buffers,light);
    }
}
