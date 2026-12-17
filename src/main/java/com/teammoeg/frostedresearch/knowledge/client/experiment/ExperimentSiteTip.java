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

import com.teammoeg.frostedheart.content.ui.tips.Tip;
import com.teammoeg.frostedheart.content.ui.tips.TipManager;
import com.teammoeg.frostedheart.content.ui.tips.client.gui.TipOverlay;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeClientState;
import net.minecraft.client.Minecraft;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSiteTipPacket;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 研究员布置实验空间结束时的 Tip：准备就绪，或者还需要玩家处理什么。比研究锁的 Tip 停留得久一些，列出的事项可能较多。
 * <p>
 * The tip at the end of a site preparation: the space is ready, or what is left for the player. It stays up longer than
 * a research-lock tip, as it may list several things.
 */
@OnlyIn(Dist.CLIENT)
public final class ExperimentSiteTip {
    private static final int DISPLAY_MILLIS = 15000;
    private static final String PREFIX = "/research/experiment_site/";
    private static ExperimentSiteTipPacket nextFieldTip;
    private static String displayedFieldTip;

    private ExperimentSiteTip() {
    }

    public static void show(ExperimentSiteTipPacket packet) {
        if (!FHConfig.CLIENT.enableTip.get()) return;
        if (packet.key().startsWith("field/")) {
            nextFieldTip = packet;
            return;
        }
        display(packet);
    }

    /** Show a new assignment only in the world. A notebook or desk already explains it in full. */
    static void tickFieldTip(Minecraft client) {
        if (nextFieldTip == null && displayedFieldTip == null) return;
        if (client.level == null || client.player == null) nextFieldTip = null;
        boolean inWorld = client.player != null && client.level != null && client.screen == null;
        if (displayedFieldTip != null && (!inWorld || nextFieldTip != null || !active(displayedFieldTip))) {
            TipOverlay.dismiss(PREFIX + displayedFieldTip);
            displayedFieldTip = null;
        }
        if (inWorld && nextFieldTip != null) {
            if (active(nextFieldTip.key()) && FHConfig.CLIENT.enableTip.get()) {
                displayedFieldTip = nextFieldTip.key();
                display(nextFieldTip);
            }
            nextFieldTip = null;
        }
    }

    private static boolean active(String key) {
        var trial = KnowledgeClientState.fieldTrials().getCompound(key.substring("field/".length()));
        return trial.getBoolean("active") && !trial.getBoolean("staffed");
    }

    private static void display(ExperimentSiteTipPacket packet) {
        Tip.Builder tip = Tip.builder(PREFIX + packet.key())
                .components(packet.contents())
                .temporary()
                .onceOnly(false)
                .displayTime(DISPLAY_MILLIS);
        if (!packet.icon().isEmpty()) tip.items(packet.icon());
        TipManager.display().general(tip.build());
    }
}
