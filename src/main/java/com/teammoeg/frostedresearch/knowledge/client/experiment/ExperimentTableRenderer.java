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
package com.teammoeg.frostedresearch.knowledge.client.experiment;

import com.mojang.blaze3d.vertex.PoseStack;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * 实验台上方的一行状态，不打开界面也能看懂：运行进度与剩余时间、暂停原因、场地是否就绪、刚完成。12 格内可见，按 F1 隐藏。
 * <p>
 * One line of status above the table, readable without opening it: progress and time left, why it paused, whether the
 * site is ready, or that a run just finished. Seen within 12 blocks and hidden with F1.
 */
public final class ExperimentTableRenderer implements BlockEntityRenderer<ExperimentTableBlockEntity> {
    private static final double RANGE = 12;
    private static final int GREEN = 0xFF7FD36A, AMBER = 0xFFF0B04A, RED = 0xFFF06A5A, MUTED = 0xFFD8C69E;

    public ExperimentTableRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(ExperimentTableBlockEntity table, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null || table.getLevel() == null) return;
        Vec3 center = Vec3.atCenterOf(table.getBlockPos());
        if (minecraft.player.distanceToSqr(center) > RANGE * RANGE) return;
        Component text;
        int color;
        long time = table.getLevel().getGameTime();
        switch (table.status()) {
            case RUNNING -> {
                int percent = Math.round(ExperimentTableViewPresenter.share(table.progressAt(time), table.duration()) * 100);
                text = Component.translatable("gui.frostedresearch.experiment.world.running", percent,
                        ExperimentTableViewPresenter.clock(table.duration() - table.progressAt(time)));
                color = GREEN;
            }
            case PAUSED -> {
                text = Component.translatable("gui.frostedresearch.experiment.world.paused", shortReason(table.reason()));
                color = AMBER;
            }
            case PREPARING -> {
                var tone = table.tone();
                if (table.preparing()) {
                    // The institute's researchers at work on the site, or held up.
                    String held = table.preparationReason();
                    text = held.isEmpty() ? Component.translatable("gui.frostedresearch.experiment.world.preparing",
                            table.preparationDone(), table.preparationTotal())
                            : Component.translatable("gui.frostedresearch.experiment.world.preparing_paused", shortReason(held));
                    color = held.isEmpty() ? MUTED : AMBER;
                    WorldLabels.draw(pose, buffers, text, color, light, 1.8, center);
                    return;
                }
                // The first unmet condition, in the order base, special, researchers, benches.
                String reason = table.reason();
                if (tone == ExperimentReport.Tone.BAD) {
                    text = Component.translatable("gui.frostedresearch.experiment.world.site_bad", shortReason(reason));
                    color = RED;
                } else if (tone == ExperimentReport.Tone.WARN) {
                    text = Component.translatable(reason.startsWith("researchers.") ? "gui.frostedresearch.experiment.world.crew"
                            : "gui.frostedresearch.experiment.world.site_warn", shortReason(reason));
                    color = AMBER;
                } else if (!table.report().ok()) {
                    // The benches: a material missing or no empty bench for a product.
                    text = Component.translatable("gui.frostedresearch.experiment.world.materials", shortReason(reason));
                    color = MUTED;
                } else if (table.message().equals("completed") || table.message().equals("completed_away")) {
                    // A run just finished, here or while nobody was around, and the next one could start right away.
                    text = Component.translatable("gui.frostedresearch.experiment.world." + table.message() + "_more");
                    color = GREEN;
                } else {
                    text = Component.translatable("gui.frostedresearch.experiment.world.ready");
                    color = GREEN;
                }
            }
            default -> {
                if (!table.message().equals("completed") && !table.message().equals("completed_away")) return;
                text = Component.translatable("gui.frostedresearch.experiment.world." + table.message());
                color = GREEN;
            }
        }
        // Above the retort stand on the top.
        WorldLabels.draw(pose, buffers, text, color, light, 1.8, center);
    }

    /**
     * A paused table's reason in a word or two; the full line is in the screen.
     */
    static Component shortReason(String reason) {
        String key = reason.startsWith("researchers.") ? reason : reason.isEmpty() ? "site" : reason;
        return Component.translatableWithFallback("gui.frostedresearch.experiment.reason." + key,
                Component.translatable("gui.frostedresearch.experiment.reason.other").getString());
    }

    @Override
    public boolean shouldRenderOffScreen(ExperimentTableBlockEntity table) {
        return true;
    }
}
