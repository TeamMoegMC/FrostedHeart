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

package com.teammoeg.frostedheart.content.scenario.client.npc;

import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.teammoeg.frostedheart.content.scenario.npc.NpcFrame;
import com.teammoeg.frostedheart.content.scenario.npc.NpcFrame.Cue;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.pipeline.VertexConsumerWrapper;
import net.minecraftforge.registries.ForgeRegistries;

/** Scene-local player rig. Angles are in degrees until applied to vanilla model parts. */
final class NpcActor {
    private record Arm(float pitch, float yaw, float length, float lean) {
        Arm towards(Arm other, float t) {
            return new Arm(Mth.lerp(t, pitch, other.pitch), Mth.rotLerp(t, yaw, other.yaw),
                    Mth.lerp(t, length, other.length), Mth.lerp(t, lean, other.lean));
        }
    }

    private record Pose(Vec3 feet, float body, float head, float pitch, float stride, Arm arm) {}

    private final PlayerModel<LivingEntity> model;
    private final ResourceLocation skin;
    private final ItemStack hand;
    private Pose previous, current;
    private Vec3 feet;
    private Cue move, look, pose;
    private int segment, turnTicks, poseTicks;
    private double distance, length, segmentStart;
    private float phase;

    NpcActor(NpcFrame.Actor actor) {
        model = new PlayerModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
        model.young = false;
        skin = new ResourceLocation("textures/entity/player/wide/" + actor.skin() + ".png");
        hand = actor.hand().isEmpty() ? ItemStack.EMPTY
                : new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation(actor.hand())));
        feet = actor.position();
        Vec3 delta = actor.facing().subtract(eyes());
        previous = current = new Pose(feet, yaw(delta), yaw(delta), pitch(delta), 0, idle(0));
    }

    Vec3 eyes() {
        return feet.add(0, 1.62, 0);
    }

    private static float yaw(Vec3 direction) {
        return (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
    }

    private static float pitch(Vec3 direction) {
        return (float) Math.toDegrees(Math.atan2(-direction.y, direction.horizontalDistance()));
    }

    void freeze() {
        previous = current;
        move = null;
    }

    void start(Cue cue) {
        switch (cue.kind()) {
            case "move" -> {
                if (cue.duration() == 0)
                    return;
                move = cue;
                segment = 1;
                distance = segmentStart = length = 0;
                List<Vec3> path = cue.path();
                for (int i = 1; i < path.size(); i++)
                    length += path.get(i - 1).distanceTo(path.get(i));
            }
            case "look" -> {
                look = cue;
                turnTicks = cue.duration();
            }
            case "pose" -> {
                pose = cue;
                poseTicks = cue.duration();
            }
        }
    }

    /** Walk each segment once, retaining fractional distance through corners and stairs. */
    void walk(int tick) {
        previous = current;
        if (move == null)
            return;
        List<Vec3> path = move.path();
        double next = tick == move.at() + move.duration() ? length : length * (tick - move.at()) / move.duration();
        phase += (float) ((next - distance) * 4);
        distance = next;
        while (segment < path.size()) {
            Vec3 a = path.get(segment - 1), b = path.get(segment);
            double step = a.distanceTo(b);
            if (segmentStart + step > distance) {
                feet = a.lerp(b, (distance - segmentStart) / step);
                return;
            }
            segmentStart += step;
            segment++;
        }
        feet = path.get(path.size() - 1);
    }

    /** Resolve gaze and hand targets after every actor has reached the same tick. */
    void animate(NpcPlayback show) {
        Vec3 delta = feet.subtract(previous.feet);
        float body = previous.body, head = previous.head, pitch = previous.pitch;
        float stride = 0;
        if (move != null) {
            if (delta.horizontalDistanceSqr() > 1e-8)
                body = yaw(delta);
            if (look == null) {
                head = body;
                pitch = 0;
            }
            if (segment >= move.path().size())
                move = null;
            else
                stride = Mth.sin(phase) * Math.min(38, (float) (length / move.duration()) * 300);
        }
        if (look != null) {
            Vec3 aim = show.target(look).subtract(eyes());
            float t = turnTicks > 0 ? 1f / turnTicks-- : 1;
            head = Mth.rotLerp(t, head, yaw(aim));
            pitch = Mth.lerp(t, pitch, pitch(aim));
            if (move == null)
                body = head + Mth.clamp(Mth.wrapDegrees(body - head), -35, 35);
        }
        float t = poseTicks > 0 ? 1f / poseTicks-- : 1;
        Arm arm = idle(stride);
        if (pose != null && !pose.value().equals("idle")) {
            Vec3 aim = show.target(pose).subtract(feet);
            boolean press = pose.value().equals("press");
            if (move == null && (press || look == null))
                body = Mth.rotLerp(t, body, yaw(aim));
            arm = reach(aim, body, press);
        }
        current = new Pose(feet, body, head, pitch, stride, previous.arm.towards(arm, t));
    }

    private Arm idle(float stride) {
        return new Arm(hand.isEmpty() ? -stride : -18 - stride * .45f, 0, 1, 0);
    }

    /**
     * Transform the contact into shoulder space. The wide arm pivots 5 pixels to
     * the right, with its palm another pixel off axis and 10 pixels below the pivot.
     */
    private static Arm reach(Vec3 target, float body, boolean press) {
        Vec3 aim = target.yRot(body * Mth.DEG_TO_RAD).add(5 / 16d, -1.375, 0);
        // Lean around the hips before extending the arm towards a distant surface.
        float lean = press ? Mth.clamp((float) (aim.length() - .625) * 60, 0, 22) : 0;
        float radians = lean * Mth.DEG_TO_RAD;
        aim = aim.add(0, .625 * (1 - Mth.cos(radians)), -.625 * Mth.sin(radians));
        double horizontal = Math.max(1 / 16d, aim.horizontalDistance());
        float angle = yaw(aim) - (float) Math.toDegrees(Math.asin(1 / (16 * horizontal)));
        double forward = Math.sqrt(horizontal * horizontal - 1 / 256d);
        float extension = (float) Math.toDegrees(Math.atan2(forward, -aim.y));
        if (!press)
            return new Arm(-Mth.clamp(extension, 110, 135), angle, 1, 0);
        float scale = (float) Math.hypot(forward, aim.y) / .625f;
        return new Arm(-extension, angle, Mth.clamp(scale, .5f, 1.6f), lean);
    }

    /** Render a vanilla wide skin and its clothing layers in the entity pass. */
    void render(RenderLevelStageEvent event, float alpha) {
        Minecraft mc = Minecraft.getInstance();
        float t = event.getPartialTick();
        Vec3 pos = previous.feet.lerp(current.feet, t);
        Vec3 offset = pos.subtract(event.getCamera().getPosition());
        float body = Mth.rotLerp(t, previous.body, current.body);
        float head = Mth.rotLerp(t, previous.head, current.head);
        float stride = Mth.lerp(t, previous.stride, current.stride) * Mth.DEG_TO_RAD;
        Arm arm = previous.arm.towards(current.arm, t);
        float lean = arm.lean * Mth.DEG_TO_RAD;
        float sin = Mth.sin(lean), cos = Mth.cos(lean);
        model.body.xRot = lean;
        model.body.setPos(0, 12 * (1 - cos), -12 * sin);
        model.jacket.copyFrom(model.body);
        model.head.setPos(0, model.body.y, model.body.z);
        model.rightArm.setPos(-5, 12 - 10 * cos, -10 * sin);
        model.leftArm.setPos(5, 12 - 10 * cos, -10 * sin);
        model.head.setRotation(Mth.lerp(t, previous.pitch, current.pitch) * Mth.DEG_TO_RAD,
                Mth.clamp(Mth.wrapDegrees(head - body), -85, 85) * Mth.DEG_TO_RAD, 0);
        model.rightArm.setRotation(arm.pitch * Mth.DEG_TO_RAD, arm.yaw * Mth.DEG_TO_RAD, 0);
        model.rightArm.yScale = arm.length;
        model.leftArm.xRot = stride;
        model.rightLeg.xRot = stride;
        model.leftLeg.xRot = -stride;
        model.hat.copyFrom(model.head);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);

        PoseStack stack = event.getPoseStack();
        MultiBufferSource buffers = mc.renderBuffers().bufferSource();
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(pos.add(0, 1, 0)));
        stack.pushPose();
        try {
            stack.translate(offset.x, offset.y, offset.z);
            stack.mulPose(Axis.YP.rotationDegrees(180 - body));
            stack.scale(-1, -1, 1);
            stack.translate(0, -1.5, 0);
            model.renderToBuffer(stack, buffers.getBuffer(RenderType.entityTranslucent(skin)), light,
                    OverlayTexture.NO_OVERLAY, 1, 1, 1, alpha);
            if (!hand.isEmpty()) {
                model.translateToHand(HumanoidArm.RIGHT, stack);
                stack.mulPose(Axis.XP.rotationDegrees(-90));
                stack.mulPose(Axis.YP.rotationDegrees(180));
                stack.translate(1 / 16f, .125f, -.625f);
                stack.scale(1, 1, 1 / arm.length);
                mc.getItemRenderer().renderStatic(hand, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, light,
                        OverlayTexture.NO_OVERLAY, stack, alpha < 1 ? faded(buffers, alpha) : buffers, mc.level, 0);
            }
        } finally {
            stack.popPose();
        }
    }

    private static MultiBufferSource faded(MultiBufferSource buffers, float opacity) {
        return type -> new VertexConsumerWrapper(buffers.getBuffer(
                type == Sheets.cutoutBlockSheet() || type == Sheets.solidBlockSheet() ? Sheets.translucentItemSheet() : type)) {
            @Override
            public VertexConsumer color(int red, int green, int blue, int alpha) {
                return super.color(red, green, blue, Math.round(alpha * opacity));
            }
        };
    }
}
