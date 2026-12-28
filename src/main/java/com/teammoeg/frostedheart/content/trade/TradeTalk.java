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

package com.teammoeg.frostedheart.content.trade;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedresearch.knowledge.IdeaAcquisitionService;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;

import java.util.Arrays;
import java.util.Optional;

/**
 * 玩家找难民或村民说话时，把谈得怎么样告诉知识系统，好让玩家从中得到想法。
 * <p>
 * Tells the knowledge system how a talk with a refugee or villager went, so that it can give the player an idea.
 */
public final class TradeTalk {
    /** The player understood nothing. */
    public static final ResourceLocation LANGUAGE_BARRIER = FHMain.rl("language_barrier");
    /** The player was understood and sent away. */
    public static final ResourceLocation REFUSED = FHMain.rl("trade_refused");
    /** The player was understood and may trade. */
    public static final ResourceLocation WELCOMED = FHMain.rl("trade_welcomed");
    /** The other side still counts people the player killed. Comes along with one of the two above. */
    public static final ResourceLocation KILLINGS_REMEMBERED = FHMain.rl("killings_remembered");

    private TradeTalk() {
    }

    /**
     * Called on the server once per talk about trade, after the other side has answered and whether or not a trade follows.
     *
     * @param relations what the refugee or villager thinks of the player
     */
    public static void happened(ServerPlayer player, RelationList relations) {
        if (relations.get(RelationModifier.UNKNOWN_LANGUAGE) < 0) {
            notUnderstood(player);
            return;
        }
        ResourceLocation answer = relations.sum() < TradeConstants.RELATION_TO_TRADE ? REFUSED : WELCOMED;
        if (relations.get(RelationModifier.KILLED_HISTORY) < 0) fire(player, answer, KILLINGS_REMEMBERED);
        else fire(player, answer);
    }

    /** Called on the server when the player talked with someone whose language the team does not know. */
    public static void notUnderstood(ServerPlayer player) {
        fire(player, LANGUAGE_BARRIER);
    }

    private static void fire(ServerPlayer player, ResourceLocation... events) {
        if (player instanceof FakePlayer) return;
        IdeaAcquisitionService.fire(KnowledgeService.forPlayer(player),
                Arrays.stream(events).map(event -> new IdeaAcquisitionService.Signal(event, Optional.empty())).toList(),
                player.getRandom()::nextDouble);
    }
}
