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

    private ExperimentSiteTip() {
    }

    public static void show(ExperimentSiteTipPacket packet) {
        if (!FHConfig.CLIENT.enableTip.get()) return;
        Tip.Builder tip = Tip.builder("/research/experiment_site/" + packet.key())
                .components(packet.contents())
                .temporary()
                .onceOnly(false)
                .displayTime(DISPLAY_MILLIS);
        if (!packet.icon().isEmpty()) tip.items(packet.icon());
        TipManager.display().general(tip.build());
    }
}
