package com.teammoeg.frostedheart.content.assembly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.teammoeg.chorda.CompatModule;
import com.teammoeg.frostedheart.compat.create.AssemblyScene;
import com.teammoeg.frostedheart.content.assembly.AssemblyPlan.Part;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Renders the nine plates in a single local frame, irrespective of the player's approach. */
@Mod.EventBusSubscriber(modid = "frostedheart", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AssemblyTableRenderer implements BlockEntityRenderer<AssemblyTableEntity> {
    private static final String PREFIX = "block/assembly/parts/";
    private final Minecraft mc = Minecraft.getInstance();

    public AssemblyTableRenderer(BlockEntityRendererProvider.Context context) {}

    @SubscribeEvent
    public static void setup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        if (CompatModule.isCreateLoaded())
            event.enqueueWork(AssemblyScene::register);
    }

    @SubscribeEvent
    public static void registerModels(ModelEvent.RegisterAdditional event) {
        Minecraft.getInstance().getResourceManager().listResources("models/block/assembly/parts",
                id -> id.getNamespace().equals("frostedheart") && id.getPath().endsWith(".json"))
                .keySet().forEach(id -> event.register(new ResourceLocation(id.getNamespace(),
                        id.getPath().substring(7, id.getPath().length() - 5))));
    }

    @Override
    public void render(AssemblyTableEntity table, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var level = table.getLevel();
        if (level == null || mc.player == null) return;
        light = net.minecraft.client.renderer.LevelRenderer.getLightColor(level, table.getBlockPos().above());
        var plan = table.plan();
        pose.pushPose();
        pose.translate(.5, 1, .5);
        if (!table.output().isEmpty()) {
            pose.translate(0, .36, 0);
            item(table.output(), pose, buffers, light, .48f);
        } else if (plan != null) {
            long tick = level != mc.level && CompatModule.isCreateLoaded() ? AssemblyScene.time(level) : level.getGameTime();
            var recipe = table.uniqueRecipe();
            boolean hints = recipe != null && level == mc.level && mc.screen == null && !mc.options.hideGui
                    && mc.hitResult instanceof BlockHitResult hit && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                    && table.getBlockPos().getY() == hit.getBlockPos().getY()
                    && table.getBlockPos().distSqr(hit.getBlockPos()) <= 2;
            String material = recipe == null ? null : plan.variants().get(recipe.getId());
            int index = table.stageIndex(plan);
            for (int i = 0; i <= index && i < plan.stages().size(); i++) {
                for (Part part : plan.stages().get(i).parts()) {
                    if (table.installed(part)) {
                        installed(part, material, table.animation(part, tick, partial), pose, buffers, light);
                    } else if (!table.input(part).isEmpty()) {
                        loose(table, part, null, tick, partial, pose, buffers, light);
                    } else if (hints) {
                        var options = recipe.getIngredients().get(part.cell()).getItems();
                        if (options.length > 0) loose(table, part, options[0], tick, partial, pose, buffers, light);
                    }
                }
            }
        }
        pose.popPose();
    }

    private void installed(Part part, String material, float t, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        float remaining = (1 - t) * (1 - t);
        pose.translate((part.slot() % 3 - 1) * remaining * .68, .08 + .16 * Math.sin(t * Math.PI),
                (part.slot() / 3 - 1) * remaining * .68);
        pose.mulPose(Axis.YP.rotationDegrees(part.yaw()));
        pose.translate(-.5, 0, -.5);
        var manager = mc.getModelManager();
        var model = material == null ? manager.getMissingModel()
                : manager.getModel(new ResourceLocation("frostedheart", PREFIX + material + "/" + part.model()));
        if (model == manager.getMissingModel())
            model = manager.getModel(new ResourceLocation("frostedheart", PREFIX + part.model()));
        mc.getBlockRenderer().getModelRenderer().renderModel(pose.last(), buffers.getBuffer(
                RenderType.entitySolid(TextureAtlas.LOCATION_BLOCKS)), null, model, 1, 1, 1, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    private void loose(AssemblyTableEntity table, Part part, ItemStack ghost, long tick, float partial,
                       PoseStack pose, MultiBufferSource buffers, int light) {
        ItemStack stack = table.input(part);
        pose.pushPose();
        float progress = Math.max(0, table.steps(part) - 1 + table.animation(part, tick, partial)) / part.tools().size();
        pose.translate((part.slot() % 3 - 1) * (1 - .26 * progress), part.slot() == 4 ? .2 : .13,
                (part.slot() / 3 - 1) * (1 - .26 * progress));
        if (part.slot() == 4 && !stack.isEmpty()) {
            net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()),
                    -.36, -.12, -.36, .36, -.11, .36, 1, .76f, .19f, .9f);
        }
        pose.mulPose(Axis.YP.rotationDegrees((part.yaw() + 45) * progress));
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        if (ghost != null) {
            var model = mc.getItemRenderer().getModel(ghost, table.getLevel(), null, 0);
            var out = buffers.getBuffer(RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS));
            pose.scale(.65f, .65f, .65f);
            pose.translate(-.5, -.5, -.5);
            for (var quad : model.getQuads(null, null, RandomSource.create(42)))
                out.putBulkData(pose.last(), quad, new float[]{1,1,1,1}, .85f, .95f, 1, .38f,
                        new int[]{light,light,light,light}, OverlayTexture.NO_OVERLAY, false);
        } else {
            item(stack, pose, buffers, light, .65f);
        }
        pose.popPose();
    }

    private void item(ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light, float scale) {
        pose.pushPose();
        pose.scale(scale, scale, scale);
        mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.NONE, light, OverlayTexture.NO_OVERLAY,
                pose, buffers, mc.level, 0);
        pose.popPose();
    }
}
