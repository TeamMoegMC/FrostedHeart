package com.teammoeg.frostedheart.content.assembly;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.teammoeg.frostedheart.content.assembly.AssemblyPlan.Part;
import com.teammoeg.frostedresearch.ResearchHooks;
import com.teammoeg.frostedresearch.knowledge.client.experiment.WorldLabels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/** Renders the nine plates in a single local frame, irrespective of the player's approach. */
@Mod.EventBusSubscriber(modid = "frostedheart", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class AssemblyTableRenderer implements BlockEntityRenderer<AssemblyTableEntity> {
    private static final String PREFIX = "block/assembly/parts/";
    private static final int GOLD = 0xffffdf88;
    private final Minecraft mc = Minecraft.getInstance();

    public AssemblyTableRenderer(BlockEntityRendererProvider.Context context) {}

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
        int target = -1;
        if (!mc.options.hideGui && mc.hitResult instanceof BlockHitResult hit && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            BlockPos delta = hit.getBlockPos().subtract(table.getBlockPos());
            for (int i = 0; i < 9; i++) if (AssemblyTableBlock.offset(i).equals(delta)) target = i;
        }
        var plan = table.plan();
        pose.pushPose();
        pose.translate(.5, 1, .5);
        if (!table.output().isEmpty()) {
            pose.translate(0, .36, 0);
            item(table.output(), pose, buffers, light, .48f);
        } else if (plan != null) {
            var matches = table.matching(plan);
            var choices = matches.size() > 1 ? matches.stream()
                    .filter(r -> ResearchHooks.canUseRecipe(mc.player, r)).toList() : matches;
            int index = table.stageIndex(plan);
            if (!choices.isEmpty() && index < plan.stages().size()) {
                var stage = plan.stages().get(index);
                var recipe = preview(table, stage, choices);
                String material = plan.variants().get(recipe.getId());
                for (int i = 0; i <= index; i++) {
                    for (Part part : plan.stages().get(i).parts()) {
                        if (table.installed(part)) {
                            installed(part, material, table.animation(part, partial), pose, buffers, light);
                        } else if (part.cell() < recipe.getIngredients().size()) {
                            var ingredient = recipe.getIngredients().get(part.cell());
                            boolean hint = target >= 0 && (mc.player.isShiftKeyDown() || target == part.slot()
                                    || ingredient.test(mc.player.getMainHandItem()));
                            loose(table, part, ingredient.getItems(), hint, partial, pose, buffers, light);
                        }
                    }
                }
                if (target >= 0) {
                    pose.popPose();
                    Part part = stage.at(target);
                    Component text;
                    if (part == null || table.installed(part)) {
                        int count = 0;
                        for (Part p : stage.parts()) if (table.installed(p)) count++;
                        var product = choices.size() > 1 ? tr("choose_plate")
                                : recipe.getResultItem(level.registryAccess()).getHoverName();
                        text = tr("progress", product,
                                index + 1, plan.stages().size(), tr(stage.name()), count, stage.parts().size());
                    } else if (table.input(part).isEmpty()) {
                        var inputs = recipe.getIngredients();
                        if (part.cell() >= inputs.size() || inputs.get(part.cell()).getItems().length == 0) return;
                        text = tr("need", inputs.get(part.cell()).getItems()[0].getHoverName());
                        if (choices.size() > 1) {
                            var other = choices.get(0) == recipe ? choices.get(1) : choices.get(0);
                            var alternative = other.getIngredients().get(part.cell()).getItems();
                            if (alternative.length > 0 && !inputs.get(part.cell()).test(alternative[0]))
                                text = tr("either", inputs.get(part.cell()).getItems()[0].getHoverName(), alternative[0].getHoverName());
                        }
                    } else if (table.prerequisite(stage, part) != null) {
                        text = tr("first", tr("part." + table.prerequisite(stage, part).model()));
                    } else {
                        text = tr("action", tr("part." + part.model()), BuiltInRegistries.ITEM
                                .get(part.tools().get(table.steps(part))).getDescription());
                        tools(table, part, pose, buffers, light);
                    }
                    label(table, target, text, pose, buffers, light);
                    return;
                }
            }
        }
        pose.popPose();
        if (target >= 0 && plan == null) label(table, 4, tr(table.output().isEmpty() ? "start" : "take"), pose, buffers, light);
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("assembly.frostedheart." + key, args);
    }

    private void label(AssemblyTableEntity table, int slot, Component text, PoseStack pose, MultiBufferSource buffers, int light) {
        var offset = AssemblyTableBlock.offset(slot);
        pose.pushPose();
        pose.translate(.25 + offset.getX(), slot == 4 ? 1.85 : 1.55, .25 + offset.getZ());
        pose.scale(.5f, .5f, .5f);
        WorldLabels.draw(pose, buffers, text, GOLD, 0xf000f0, 0, Vec3.atCenterOf(table.getBlockPos()));
        pose.popPose();
    }

    private void tools(AssemblyTableEntity table, Part part, PoseStack pose, MultiBufferSource buffers, int light) {
        var offset = AssemblyTableBlock.offset(part.slot());
        pose.pushPose();
        pose.translate(.5 + offset.getX(), part.slot() == 4 ? 1.63 : 1.33, .5 + offset.getZ());
        pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        int step = table.steps(part);
        for (int i = 0; i < part.tools().size(); i++) {
            pose.pushPose();
            pose.translate((i - (part.tools().size() - 1) / 2.0) * .25, 0, 0);
            pose.pushPose();
            float scale = i == step ? .23f : .15f;
            pose.scale(scale, scale, scale);
            mc.getItemRenderer().renderStatic(new ItemStack(BuiltInRegistries.ITEM.get(part.tools().get(i))),
                    ItemDisplayContext.GUI, i == step ? 0xf000f0 : light, OverlayTexture.NO_OVERLAY, pose, buffers, mc.level, 0);
            pose.popPose();
            if (i < step) {
                pose.scale(-.015f, -.015f, .015f);
                mc.font.drawInBatch("✓", -4, -5, 0xff65ff87, true, pose.last().pose(), buffers,
                        net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH, 0, 0xf000f0);
            }
            pose.popPose();
        }
        pose.popPose();
    }

    /** An iron rod can accept either plate. Preview the one the player is holding. */
    private Recipe<?> preview(AssemblyTableEntity table, AssemblyPlan.Stage stage, List<Recipe<?>> choices) {
        if (choices.size() > 1) {
            for (var part : stage.parts()) {
                if (!table.input(part).isEmpty()) continue;
                for (var recipe : choices)
                    if (recipe.getIngredients().get(part.cell()).test(mc.player.getMainHandItem())) return recipe;
            }
        }
        return choices.get(0);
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

    private void loose(AssemblyTableEntity table, Part part, ItemStack[] choices, boolean hint, float partial,
                       PoseStack pose, MultiBufferSource buffers, int light) {
        ItemStack stack = table.input(part);
        if (stack.isEmpty() && (!hint || choices.length == 0)) return;
        pose.pushPose();
        float progress = Math.max(0, table.steps(part) - 1 + table.animation(part, partial)) / part.tools().size();
        pose.translate((part.slot() % 3 - 1) * (1 - .26 * progress), part.slot() == 4 ? .2 : .13,
                (part.slot() / 3 - 1) * (1 - .26 * progress));
        if (part.slot() == 4 && !stack.isEmpty()) {
            net.minecraft.client.renderer.LevelRenderer.renderLineBox(pose, buffers.getBuffer(RenderType.lines()),
                    -.36, -.12, -.36, .36, -.11, .36, 1, .76f, .19f, .9f);
        }
        pose.mulPose(Axis.YP.rotationDegrees((part.yaw() + 45) * progress));
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        if (stack.isEmpty()) {
            var model = mc.getItemRenderer().getModel(choices[0], table.getLevel(), null, 0);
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
