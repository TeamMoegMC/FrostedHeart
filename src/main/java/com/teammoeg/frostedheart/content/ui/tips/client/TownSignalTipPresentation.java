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

package com.teammoeg.frostedheart.content.ui.tips.client;

import com.teammoeg.chorda.math.Colors;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.research.ClientKnowledgeViews;
import com.teammoeg.frostedheart.content.town.observation.TownSignalNotice;
import com.teammoeg.frostedheart.content.town.observation.TownSignalTipPresentationModel;
import com.teammoeg.frostedheart.content.ui.tips.Tip;
import com.teammoeg.frostedheart.content.ui.tips.TipManager;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.ArrayList;
import java.util.List;

/** Converts a safe town-notice packet into one transient right-side Tip. */
@OnlyIn(Dist.CLIENT)
public final class TownSignalTipPresentation {
    private TownSignalTipPresentation() {
    }

    public static void display(long notificationId, List<TownSignalNotice> notices) {
        if (!FHConfig.CLIENT.enableTip.get() || !FHConfig.CLIENT.enableTownEventTips.get()
                || notices.isEmpty()) {
            return;
        }
        TownSignalTipPresentationModel.Presentation presentation =
                TownSignalTipPresentationModel.create(notices);
        List<Component> contents = new ArrayList<>();
        contents.add(Component.translatable(presentation.titleKey()));
        boolean nutritionUnlocked = ClientKnowledgeViews.isFoodNutritionUnlocked(Minecraft.getInstance().player);
        for (TownSignalNotice notice : presentation.visibleEvents()) {
            String key = TownSignalTipPresentationModel.eventKey(notice.type(), nutritionUnlocked);
            Component description = TownSignalTipPresentationModel.usesAffectedCount(notice.type())
                    ? com.teammoeg.frostedheart.content.town.ui.TownFormat.counted(key, notice.affectedCount())
                    : Component.translatable(key);
            contents.add(Component.literal("• ").append(description));
        }
        if (presentation.overflowCount() > 0) {
            contents.add(com.teammoeg.frostedheart.content.town.ui.TownFormat.counted("tips.frostedheart.town.overflow",
                    presentation.overflowCount()));
        }

        Tip tip = Tip.builder("/town/events/" + Long.toUnsignedString(notificationId))
                .components(contents)
                .temporary()
                .onceOnly(false)
                .displayTime(presentation.displayTimeMillis())
                .fontColor(presentation.fontColor())
                .backgroundColor(Colors.BLACK)
                .pin(presentation.preemptsTutorial())
                .clickAction(FHMain.rl("open_town_events"), "")
                .build();
        TipManager.display().general(tip);
    }
}
