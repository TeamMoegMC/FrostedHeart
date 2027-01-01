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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.teammoeg.frostedheart.content.scenario.client.npc.NpcRig.Arm;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction;
import com.teammoeg.frostedheart.content.scenario.npc.NpcFrame;
import com.teammoeg.frostedheart.content.scenario.npc.NpcFrame.Cue;
import com.teammoeg.frostedheart.content.scenario.npc.NpcFrame.Motion;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.pipeline.VertexConsumerWrapper;
import net.minecraftforge.registries.ForgeRegistries;

/** Scene-local player rig. Angles are in degrees until applied to vanilla model parts. */
final class NpcActor {
    private record Pose(Vec3 feet, float body, float head, float pitch, float stride, Arm arm) {}

    /** Bind strings once per received plan. A repeated track needs only one copy of its keys. */
    private record Layer(Motion motion, NpcAction action, String part, NpcAction.Track track,
                         NpcActor partner, boolean other) {}

    /** The item follows a shared rigid grip while the actors exchange it. */
    private record Grip(boolean left, Vec3 local, float angle, float weight) {}

    private final PlayerModel<LivingEntity> model;
    private final ResourceLocation skin;
    private final String rightSlot, leftSlot;
    private final List<Layer> layers = new ArrayList<>();
    private ItemStack hand, offhand;
    private String rightItem, leftItem;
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
        rightSlot = actor.id() + ".right_arm";
        leftSlot = actor.id() + ".left_arm";
        hand = item(rightItem = actor.hand());
        offhand = item(leftItem = actor.offhand());
        feet = actor.position();
        Vec3 delta = actor.facing().subtract(eyes());
        previous = current = new Pose(feet, yaw(delta), yaw(delta), pitch(delta), 0, idle(0));
    }

    private static ItemStack item(String id) {
        return id.isEmpty() ? ItemStack.EMPTY : new ItemStack(ForgeRegistries.ITEMS.getValue(new ResourceLocation(id)));
    }

    void hands(Map<String, String> snapshot) {
        String right = snapshot.getOrDefault(rightSlot, ""), left = snapshot.getOrDefault(leftSlot, "");
        if (!right.equals(rightItem)) hand = item(rightItem = right);
        if (!left.equals(leftItem)) offhand = item(leftItem = left);
    }

    void beginBlock() {
        freeze();
        layers.clear();
    }

    void bind(Motion motion, NpcAction action, String part, NpcAction.Track track, NpcActor partner, boolean other) {
        layers.add(new Layer(motion, action, part, track, partner, other));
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
            arm = NpcRig.solve(aim.yRot(body * Mth.DEG_TO_RAD), false, press);
        }
        current = new Pose(feet, body, head, pitch, stride, previous.arm.towards(arm, t));
    }

    private Arm idle(float stride) {
        return new Arm(hand.isEmpty() ? -stride : -18 - stride * .45f, 0, 1, 0);
    }

    /** Render a vanilla wide skin and its clothing layers in the entity pass. */
    void render(RenderLevelStageEvent event, float alpha, double clock) {
        Minecraft mc = Minecraft.getInstance();
        float t = event.getPartialTick();
        Vec3 pos = previous.feet.lerp(current.feet, t);
        Vec3 offset = pos.subtract(event.getCamera().getPosition());
        float body = Mth.rotLerp(t, previous.body, current.body);
        float head = Mth.rotLerp(t, previous.head, current.head);
        float pitch = Mth.lerp(t, previous.pitch, current.pitch);
        float stride = Mth.lerp(t, previous.stride, current.stride);
        Arm arm = previous.arm.towards(current.arm, t);
        NpcRig.reset(model);
        NpcRig.lean(model, arm.lean() * Mth.DEG_TO_RAD);
        model.rightArm.setRotation(arm.pitch() * Mth.DEG_TO_RAD, arm.yaw() * Mth.DEG_TO_RAD, 0);
        model.rightArm.yScale = arm.length();
        model.leftArm.xRot = (offhand.isEmpty() ? stride : -18 + stride * .45f) * Mth.DEG_TO_RAD;
        model.rightLeg.xRot = stride * Mth.DEG_TO_RAD;
        model.leftLeg.xRot = -model.rightLeg.xRot;

        Vec3 torso = Vec3.ZERO;
        Grip grip = null;
        for (Layer layer : layers) {
            Motion motion = layer.motion;
            double age = clock - motion.at();
            if (age < 0) break; // The server sends motions ordered by start tick.
            int cycle = layer.action.duration();
            if (age >= (long) cycle * motion.repeat()) continue;
            Vec3 value = layer.track.sample((float) (age % cycle), layer.action.smooth());
            if (layer.track.reach().isEmpty()) {
                if (layer.part.equals("body")) torso = value;
                else NpcRig.rotate(model, layer.part, value);
                continue;
            }
            boolean passing = layer.track.reach().equals("grip");
            float weight = (float) value.x;
            float heading = yaw((passing ? layer.partner.feet : motion.target()).subtract(pos));
            body = Mth.rotLerp(weight, body, heading);
            Vec3 point = passing ? motion.grip() : motion.target();
            Vec3 aim = point.subtract(pos.add(0, 1.62, 0));
            head = Mth.rotLerp(weight, head, yaw(aim));
            pitch = Mth.lerp(weight, pitch, pitch(aim));
            Vec3 contact = point.subtract(pos).yRot(body * Mth.DEG_TO_RAD);
            NpcRig.reach(model, layer.part, contact, weight);
            if (passing) {
                // Both actors use the same world orientation, including the frame where ownership changes.
                float angle = body - heading + (layer.other ? 180 : 0);
                grip = new Grip(layer.part.equals("left_arm"), contact, angle, weight);
            }
        }
        model.head.xRot += pitch * Mth.DEG_TO_RAD;
        model.head.yRot += Mth.clamp(Mth.wrapDegrees(head - body), -85, 85) * Mth.DEG_TO_RAD;

        PoseStack stack = event.getPoseStack();
        MultiBufferSource buffers = mc.renderBuffers().bufferSource();
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(pos.add(0, 1, 0)));
        stack.pushPose();
        try {
            stack.translate(offset.x, offset.y, offset.z);
            stack.mulPose(Axis.YP.rotationDegrees(180 - body));
            stack.scale(-1, -1, 1);
            stack.translate(0, -1.5, 0);
            NpcRig.draw(model, stack, buffers.getBuffer(RenderType.entityTranslucent(skin)), light, alpha, torso);
            NpcRig.torso(stack, torso);
            if (alpha < 1) buffers = faded(buffers, alpha);
            if (!hand.isEmpty()) held(stack, buffers, light, hand, false, grip);
            if (!offhand.isEmpty()) held(stack, buffers, light, offhand, true, grip);
        } finally {
            stack.popPose();
        }
    }

    private void held(PoseStack stack, MultiBufferSource buffers, int light, ItemStack item, boolean left, Grip grip) {
        if (grip != null && grip.left == left)
            NpcRig.held(model, stack, buffers, light, item, left, grip.local, grip.angle, grip.weight);
        else
            NpcRig.held(model, stack, buffers, light, item, left, Vec3.ZERO, 0, 0);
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
