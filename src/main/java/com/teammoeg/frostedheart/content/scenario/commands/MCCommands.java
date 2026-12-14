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

package com.teammoeg.frostedheart.content.scenario.commands;

import java.util.HashMap;
import java.util.Map;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.teammoeg.chorda.util.CDistHelper;
import com.teammoeg.chorda.util.CRegistryHelper;
import com.teammoeg.chorda.util.CUtils;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.scenario.EventTriggerType;
import com.teammoeg.frostedheart.content.scenario.Param;
import com.teammoeg.frostedheart.content.scenario.runner.ScenarioCommandContext;
import com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteTarget;
import com.teammoeg.frostedheart.content.scenario.runner.trigger.MovementTrigger;
import com.teammoeg.frostedheart.content.scenario.runner.trigger.OrTrigger;
import com.teammoeg.frostedheart.content.scenario.runner.trigger.VariantTrigger;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.api.TeamResearchService;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public class MCCommands {
	public void giveItem(ScenarioCommandContext runner, @Param("i") String item, @Param("n") String nbt, @Param("c") int count) throws CommandSyntaxException {
		Item i = CRegistryHelper.getItem(new ResourceLocation(item));
		if (count == 0) count = 1;
		ItemStack is = new ItemStack(i, count);
		if (nbt != null)
			is.setTag(TagParser.parseTag(nbt));
		CUtils.giveItem(runner.context().player(), is);
	}
	public void mobEffect(ScenarioCommandContext runner, @Param("e") String effect, @Param("a") int amplifier, @Param("t") int time,@Param("hide")boolean hide,@Param("hideIcon")boolean hideIcon) throws CommandSyntaxException {
		MobEffect i = CRegistryHelper.getEffect(new ResourceLocation(effect));
		runner.context().player().addEffect(new MobEffectInstance(i,time,amplifier,false,!hide,!hideIcon));
	}

	/**
	 * 旧研究属性写入；天气预报等信息视野已改由 Finding 驱动，剧情解锁成果请用 {@link #completeResearchResult}。
	 * <p>
	 * Legacy research variant write. Informational views such as the weather forecast now come from Findings; scripts
	 * that unlock a result should use {@link #completeResearchResult}.
	 */
	public void setResearchAttribute(ScenarioCommandContext runner, @Param("k") String key, @Param("v") double value) {
		ResearchDataAPI.putVariantDouble(runner.context().player(), key, value);
	}

	/**
	 * 为玩家队伍学会一项研究成果（例如 Finding），跳过理解前提：{@code [completeResearchResult id=the_winter_rescue:radar_forecast]}。
	 * 已掌握时不做任何事；未知或被拒绝的成果只记日志，不打断剧情。
	 * <p>
	 * Teaches the player's team a research result (a Finding, for example), skipping understanding requirements.
	 * Already-known results are left alone; unknown or rejected ones are only logged so the story keeps running.
	 *
	 * @param id 成果 ID / result ID
	 */
	public void completeResearchResult(ScenarioCommandContext runner, @Param("id") String id) {
		ResourceLocation resultId = id == null ? null : ResourceLocation.tryParse(id);
		if (resultId == null || !(runner.context().player() instanceof ServerPlayer player)) {
			FHMain.LOGGER.warn("Scenario completeResearchResult: invalid result id '{}'", id);
			return;
		}
		TeamResearchService.GrantResult granted = TeamResearchService.completeResult(player, resultId, "scenario");
		if (!granted.succeeded())
			FHMain.LOGGER.warn("Scenario completeResearchResult {}: {}", resultId, granted.status());
	}

	public void waitPlayerStart(ScenarioCommandContext runner, @Param("s") String s, @Param("l") String l) {
		runner.thread().addTrigger(new OrTrigger(new MovementTrigger(runner.context().player()), new VariantTrigger().register(runner.context().player(), EventTriggerType.PLAYER_INTERACT)).setSync(),
			new ExecuteTarget( s, l));
	}

	public void gameCommand(ScenarioCommandContext runner,@Param("op")boolean op,@Param("asPlayer")boolean asp, @Param("cmd") @Param("command") String s) {
		Map<String, Object> overrides = new HashMap<>();
		ServerPlayer triggerPlayer = (ServerPlayer) runner.context().player();
		overrides.put("p", triggerPlayer.getGameProfile().getName());

		BlockPos pos = triggerPlayer.blockPosition();
		overrides.put("x", pos.getX());
		overrides.put("y", pos.getY());
		overrides.put("z", pos.getZ());
		ServerOpListEntry opent= CDistHelper.getServer().getPlayerList().getOps().get(triggerPlayer.getGameProfile());
		if(op)
			if(opent==null){
				CDistHelper.getServer().getPlayerList().op(triggerPlayer.getGameProfile());
			}
		try {
			Commands cmds = CDistHelper.getServer().getCommands();
			CommandSourceStack source = asp?triggerPlayer.createCommandSourceStack(): CDistHelper.getServer().createCommandSourceStack();
			for (Map.Entry<String, Object> entry : overrides.entrySet()) {
				if (entry.getValue() != null) {
					s = s.replace("@" + entry.getKey(), entry.getValue().toString());
				}
			}
			cmds.performPrefixedCommand(source, s);
		}finally {
			if(op)
				if(opent==null){
					CDistHelper.getServer().getPlayerList().deop(triggerPlayer.getGameProfile());
				}
		}
	}
}
