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

package com.teammoeg.frostedheart.content.handheld.stratadrill.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.teammoeg.frostedheart.content.handheld.stratadrill.StrataDrillAssembly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;

/** Observes the inherited hand-render bob; only a private copy of the drill pose is changed. */
public final class StrataDrillViewBob {
    // Scratch state used synchronously on the render thread; never retain a previous frame's sample.
    private static final Matrix4f BEFORE = new Matrix4f();
    private static final Matrix4f AFTER = new Matrix4f();
    private static final Matrix4f BOB = new Matrix4f();
    private static final Matrix4f CORRECTION = new Matrix4f();
    private static final Matrix3f NORMAL = new Matrix3f();
    private static final Quaternionf ROTATION = new Quaternionf();
    private static final Quaternionf REDUCED = new Quaternionf();
    private static final float EPSILON = 1e-4F;
    private static PoseStack sampledStack;
    private static boolean complete;

    private StrataDrillViewBob() {}

    public static void clear() {
        sampledStack = null;
        complete = false;
    }

    public static void before(PoseStack poses) {
        clear();
        Matrix4f pose = poses.last().pose();
        // The world bob is applied to a perspective projection, not this affine hand model view.
        if ((pose.properties() & Matrix4fc.PROPERTY_AFFINE) == 0) return;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || !minecraft.options.getCameraType().isFirstPerson()
                || !(StrataDrillAssembly.isDrill(player.getMainHandItem())
                || StrataDrillAssembly.isDrill(player.getOffhandItem()))) return;
        BEFORE.set(pose);
        sampledStack = poses;
    }

    public static void after(PoseStack poses) {
        if (sampledStack != poses) return;
        AFTER.set(poses.last().pose());
        complete = true;
    }

    /** Adjust the drill and both arms together; the caller brackets this with its own push/pop. */
    public static void attenuate(PoseStack poses, float retention) {
        if (retention >= 1 || !complete || sampledStack != poses) return;
        PoseStack.Pose entry = poses.last();
        Matrix4f model = entry.pose();
        // Vanilla adds a pivotless turn-lag rotation after bob. Skip a rebased/translated path.
        if ((model.properties() & Matrix4fc.PROPERTY_AFFINE) == 0
                || model.m30() != AFTER.m30() || model.m31() != AFTER.m31() || model.m32() != AFTER.m32()
                || BEFORE.equals(AFTER)) return;

        // Incoming pose is H * B * P (damage tilt, walking bob, later hand transforms).
        // Replace just B by left-multiplying H * B_reduced * inverse(H * B).
        BEFORE.invertAffine(BOB).mul(AFTER);
        if (!(Math.abs(BOB.determinant3x3() - 1) < EPSILON)
                || (BOB.properties() & Matrix4fc.PROPERTY_AFFINE) == 0) return;
        BOB.getNormalizedRotation(ROTATION).normalize();
        // Leave unusual scaled or sheared bob implementations untouched.
        if (!CORRECTION.translationRotate(BOB.m30(), BOB.m31(), BOB.m32(), ROTATION).equals(BOB, EPSILON)) return;
        REDUCED.identity().slerp(ROTATION, retention);
        CORRECTION.translationRotate(BOB.m30() * retention, BOB.m31() * retention, BOB.m32() * retention, REDUCED);
        BEFORE.mul(CORRECTION, BOB);
        AFTER.invertAffine(CORRECTION);
        BOB.mul(CORRECTION);
        BOB.mul(model, model);
        NORMAL.set(BOB).invert().transpose().mul(entry.normal(), entry.normal());
    }
}
