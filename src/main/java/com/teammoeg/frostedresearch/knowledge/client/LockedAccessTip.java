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

package com.teammoeg.frostedresearch.knowledge.client;

import com.teammoeg.frostedheart.content.ui.tips.Tip;
import com.teammoeg.frostedheart.content.ui.tips.TipManager;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedresearch.knowledge.LockedAccessHints.Need;
import com.teammoeg.frostedresearch.knowledge.network.LockedAccessTipPacket;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 研究锁拒绝操作时弹出的 Tip：标题说明做不了什么，下面写要靠什么解锁。同一目标的 Tip 还在队列里时不会重复弹出，
 * 连续尝试不会刷屏。
 * <p>
 * The tip shown when a research lock refuses an action: what cannot be done, then what would unlock it. A tip for the
 * same target is not queued twice, so repeated attempts do not stack.
 */
@OnlyIn(Dist.CLIENT)
public final class LockedAccessTip {
    private static final int DISPLAY_MILLIS = 8000;

    private LockedAccessTip() {
    }

    public static void show(LockedAccessTipPacket packet) {
        if (!FHConfig.CLIENT.enableTip.get()) return;
        List<Component> contents = new ArrayList<>();
        String action = packet.action().name().toLowerCase(Locale.ROOT);
        contents.add(Component.translatable("tips.frostedresearch.locked." + action, packet.subject()));
        for (Need need : packet.needs()) contents.add(LockedAccessText.need(need));
        Tip.Builder tip = Tip.builder("/research/locked/" + action + "/" + packet.key())
                .components(contents)
                .temporary()
                .onceOnly(false)
                .displayTime(DISPLAY_MILLIS);
        if (!packet.icon().isEmpty()) tip.items(packet.icon());
        TipManager.display().general(tip.build());
    }
}
