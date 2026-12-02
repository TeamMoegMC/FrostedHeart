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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.client.observation;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.PrimaryLayer;
import com.teammoeg.chorda.client.cui.screenadapter.CUIScreenWrapper;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalDraw;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalIcons;
import com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;

/**
 * 主动观察聚焦遮罩：黄铜取景框与手账卡片式进度条，世界保持实时运行。
 * <p>
 * The world remains live; brass viewfinder brackets frame the server-locked target above a field-note progress plaque.
 */
public final class ObservationProgressScreen extends CUIScreenWrapper {
    public ObservationProgressScreen(BlockPos position, int entityId, int duration, boolean handheld) {
        super(new FocusLayer(position, entityId, duration, handheld));
    }

    @Override
    public void onClose() {
        ((FocusLayer) getPrimaryLayer()).cancel();
    }

    private static final class FocusLayer extends PrimaryLayer {
        private final BlockPos position;
        private final int entityId;
        private final int duration;
        private final boolean handheld;
        private int elapsed;
        private Component keyHint;

        FocusLayer(BlockPos position, int entityId, int duration, boolean handheld) {
            this.position = position;
            this.entityId = entityId;
            this.duration = duration;
            this.handheld = handheld;
            setRenderGradient(false);
        }

        @Override
        public boolean onInit() {
            var window = Minecraft.getInstance().getWindow();
            setSize(window.getGuiScaledWidth(), window.getGuiScaledHeight());
            keyHint = t("observation.hold", ObservationClient.inputHint());
            return super.onInit();
        }

        @Override
        public void addChildUIElements() {
        }

        @Override
        public void alignWidgets() {
        }

        @Override
        public void tick() {
            elapsed++;
        }

        void cancel() {
            ObservationClient.cancelHeld();
        }

        @Override
        public void back() {
            cancel();
        }

        @Override
        public boolean onCloseQuery() {
            return false;
        }

        @Override
        public Screen getPrevScreen() {
            return null;
        }

        @Override
        public boolean onKeyPressed(int key, int scan, int modifiers) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                cancel();
                return true;
            }
            if (ObservationClient.OBSERVE.matches(key, scan)) return true;
            return super.onKeyPressed(key, scan, modifiers);
        }

        @Override
        public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
            float progress = Math.min(1f, (elapsed + getPartialTick()) / Math.max(1, duration));
            int shade = Math.round(progress * 170) << 24;
            if (handheld) {
                g.fill(0, 0, w, h, shade);
            } else {
                int[] a = aperture();
                g.fill(0, 0, w, a[1], shade);
                g.fill(0, a[3], w, h, shade);
                g.fill(0, a[1], a[0], a[3], shade);
                g.fill(a[2], a[1], w, a[3], shade);
                drawBrassViewfinder(g, a[0], a[1], a[2], a[3]);
            }

            // Field-note progress card near lower center
            Component title = t("observation.focus");
            int cardW = Math.max(176, Math.max(getFont().width(title) + 34, getFont().width(keyHint) + 22));
            int cardH = 44;
            int cx = (w - cardW) / 2;
            int cy = Math.min(h - 68, Math.max(h - 116, h * 3 / 4));
            JournalIcons.COVER.draw(g, cx - 5, cy - 5, cardW + 10, cardH + 10);
            JournalIcons.PAGE_CARD.draw(g, cx, cy, cardW, cardH);
            JournalIcons.EMBLEM_OBSERVATION.draw(g, cx + 8, cy + 6, 14, 14);
            g.drawString(getFont(), title, cx + 26, cy + 9, KnowledgeUiTheme.INK, false);
            JournalDraw.progressBar(g, cx + 8, cy + 23, cardW - 16, 7, progress, KnowledgeUiTheme.ACCENT, false);
            int hw = getFont().width(keyHint);
            g.drawString(getFont(), keyHint, cx + (cardW - hw) / 2, cy + 33, KnowledgeUiTheme.MUTED, false);
        }

        private static void drawBrassViewfinder(GuiGraphics g, int l, int t, int r, int b) {
            if (r - l < 8 || b - t < 8) return;
            int arm = Math.min(10, Math.min(r - l, b - t) / 3);
            int brass = 0xFFE6C272;
            int dark = 0xCC281F16;
            // Top-left
            g.fill(l - 1, t - 1, l + arm + 1, t + 2, dark);
            g.fill(l - 1, t - 1, l + 2, t + arm + 1, dark);
            g.fill(l, t, l + arm, t + 1, brass);
            g.fill(l, t, l + 1, t + arm, brass);
            // Top-right
            g.fill(r - arm - 1, t - 1, r + 1, t + 2, dark);
            g.fill(r - 2, t - 1, r + 1, t + arm + 1, dark);
            g.fill(r - arm, t, r, t + 1, brass);
            g.fill(r - 1, t, r, t + arm, brass);
            // Bottom-left
            g.fill(l - 1, b - 2, l + arm + 1, b + 1, dark);
            g.fill(l - 1, b - arm - 1, l + 2, b + 1, dark);
            g.fill(l, b - 1, l + arm, b, brass);
            g.fill(l, b - arm, l + 1, b, brass);
            // Bottom-right
            g.fill(r - arm - 1, b - 2, r + 1, b + 1, dark);
            g.fill(r - 2, b - arm - 1, r + 1, b + 1, dark);
            g.fill(r - arm, b - 1, r, b, brass);
            g.fill(r - 1, b - arm, r, b, brass);
        }

        private int[] aperture() {
            var entity = entityId < 0 || Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(entityId);
            AABB bounds = entity == null ? new AABB(position) : entity.getBoundingBox();
            var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            Vec3 origin = camera.getPosition();
            Quaternionf inverse = camera.rotation().conjugate(new Quaternionf());
            double focal = getHeight() / (2 * Math.tan(Math.toRadians(Minecraft.getInstance().options.fov().get()) / 2));
            double left = getWidth(), top = getHeight(), right = 0, bottom = 0;
            boolean visible = false;
            for (int corner = 0; corner < 8; corner++) {
                Vector3f vector = new Vector3f(
                        (float) ((corner & 1) == 0 ? bounds.minX - origin.x : bounds.maxX - origin.x),
                        (float) ((corner & 2) == 0 ? bounds.minY - origin.y : bounds.maxY - origin.y),
                        (float) ((corner & 4) == 0 ? bounds.minZ - origin.z : bounds.maxZ - origin.z));
                inverse.transform(vector);
                if (vector.z >= -0.01) continue;
                visible = true;
                double x = getWidth() / 2.0 + vector.x * focal / -vector.z;
                double y = getHeight() / 2.0 - vector.y * focal / -vector.z;
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x);
                bottom = Math.max(bottom, y);
            }
            if (!visible) return new int[]{0, 0, 0, 0};
            return new int[]{Mth.clamp((int) left - 5, 0, getWidth()), Mth.clamp((int) top - 5, 0, getHeight()),
                    Mth.clamp((int) right + 5, 0, getWidth()), Mth.clamp((int) bottom + 5, 0, getHeight())};
        }
    }
}
