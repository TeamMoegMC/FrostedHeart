package com.teammoeg.frostedheart.content.scenario.client.npc.editor;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.teammoeg.frostedheart.content.scenario.client.npc.NpcRig;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.LinkedHashMap;
import java.util.Map;

/** A local stage with the same player rig as world playback. Markers use the actual part transforms. */
final class ActionPreview {
    private static final ResourceLocation KAI = new ResourceLocation("textures/entity/player/wide/kai.png");
    private static final ResourceLocation EFE = new ResourceLocation("textures/entity/player/wide/efe.png");
    private final PlayerModel<LivingEntity> model = new PlayerModel<>(Minecraft.getInstance().getEntityModels()
            .bakeLayer(ModelLayers.PLAYER), false);
    private final ItemStack lantern = new ItemStack(Items.LANTERN);
    private final Map<String, Vector3f> handles = new LinkedHashMap<>();
    float angle = -18;

    ActionPreview() {
        model.young = false;
    }

    /** Return the closest joint in GUI pixels. Dragging away from the model turns the stage instead. */
    String pick(double x, double y) {
        double nearest = 49;
        String result = null;
        for (var entry : handles.entrySet()) {
            Vector3f p = entry.getValue();
            double dx = p.x - x, dy = p.y - y;
            if (dx * dx + dy * dy < nearest) {
                nearest = dx * dx + dy * dy;
                result = entry.getKey();
            }
        }
        return result;
    }

    void render(GuiGraphics g, int x, int y, int w, int h, NpcAction action, String selected, float tick, boolean playing) {
        handles.clear();
        boolean pair = action.usesOther() || selected.startsWith("other.");
        float scale = Math.min(h / 2.24f, w / (pair ? 3.25f : 2.2f));
        PoseStack stack = new PoseStack();
        stack.translate(x + w / 2f, y + h / 2f, 110);
        stack.mulPoseMatrix(new Matrix4f().scaling(scale, scale, -scale));
        stack.mulPose(Axis.YP.rotationDegrees(angle));
        stack.translate(0, -.5, 0);
        g.enableScissor(x, y, x + w, y + h);
        Lighting.setupForEntityInInventory();
        try {
            actor(g, stack, action, tick, true, pair);
            if (pair) actor(g, stack, action, tick, false, true);
        } finally {
            try {
                g.flush();
            } finally {
                Lighting.setupFor3DItems();
                g.disableScissor();
            }
        }
        if (playing) return;
        var pose = g.pose();
        pose.pushPose();
        pose.translate(0, 0, 350);
        handles.forEach((name, point) -> {
            int px = Math.round(point.x), py = Math.round(point.y);
            if (px < x + 3 || px >= x + w - 3 || py < y + 3 || py >= y + h - 3) return;
            int r = selected.equals(name) ? 3 : 2;
            g.fill(px-r, py-r, px+r+1, py+r+1, 0xdd111c22);
            g.fill(px-r+1, py-r+1, px+r, py+r, selected.equals(name) ? 0xffffc469 : 0xffb5e6e2);
        });
        pose.popPose();
    }

    private void actor(GuiGraphics g, PoseStack stack, NpcAction action, float tick, boolean first, boolean pair) {
        String prefix = first ? "who." : "other.";
        var swap = action.handoff();
        Vec3 grip = Vec3.ZERO;
        float weight = 0;
        NpcRig.reset(model);
        var body = ActionDraft.sample(action, prefix + "body", tick);
        for (var entry : action.tracks().entrySet()) {
            if (!entry.getKey().startsWith(prefix)) continue;
            String part = entry.getKey().substring(prefix.length());
            var track = entry.getValue();
            Vec3 point = track.sample(tick, action.smooth());
            if (!track.reach().isEmpty()) {
                // Place the two shoulders one block apart, or a button just in front of the hand.
                Vec3 target = new Vec3(part.equals("left_arm") ? .3125 : -.3125, 1.155, .5);
                if (track.reach().equals("grip") && swap != null) {
                    if (swap.from().endsWith("left_arm") == swap.to().endsWith("left_arm"))
                        target = new Vec3(0, 1.155, .5);
                    grip = target;
                    weight = (float)point.x;
                }
                NpcRig.reach(model, part, target, (float)point.x);
            } else if (!part.equals("body")) NpcRig.rotate(model, part, point);
        }
        stack.pushPose();
        if (pair) {
            stack.translate(first ? -.5 : .5, 0, 0);
            stack.mulPose(Axis.YP.rotationDegrees((first ? -1 : 1) * (swap == null ? 28 : 90)));
        }
        var buffers = g.bufferSource();
        NpcRig.draw(model, stack, buffers.getBuffer(RenderType.entityTranslucent(first ? KAI : EFE)),
                LightTexture.FULL_BRIGHT, 1, body);
        marker(stack, prefix + "left_leg", model.leftLeg, .38f);
        marker(stack, prefix + "right_leg", model.rightLeg, .38f);
        NpcRig.torso(stack, body);
        marker(stack, prefix + "left_arm", model.leftArm, .37f);
        marker(stack, prefix + "right_arm", model.rightArm, .37f);
        marker(stack, prefix + "head", model.head, -.25f);
        marker(stack, prefix + "body", model.body, .38f);
        if (swap != null) {
            String held = tick < swap.at() ? swap.from() : swap.to();
            if (held.startsWith(prefix))
                NpcRig.held(model, stack, buffers, LightTexture.FULL_BRIGHT, lantern,
                        held.endsWith("left_arm"), grip, first ? 0 : 180, weight);
        }
        stack.popPose();
    }

    private void marker(PoseStack stack, String bone, ModelPart part, float offset) {
        stack.pushPose();
        part.translateAndRotate(stack);
        handles.put(bone, stack.last().pose().transformPosition(new Vector3f(0, offset, 0)));
        stack.popPose();
    }
}
