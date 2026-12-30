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

package com.teammoeg.frostedheart.infrastructure.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.teammoeg.chorda.text.Components;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WhiteCurtainFieldModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.InterpolationClimateEvent;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.ChatFormatting;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ClimateCommand {
    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        LiteralArgumentBuilder<CommandSourceStack> get = Commands.literal("get")
                .executes((ct) -> {
                    try {
                        ct.getSource().sendSuccess(()-> Components.str(String.valueOf(WorldClimate.get(ct.getSource().getLevel()))), true);
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                    return Command.SINGLE_SUCCESS;
                });
        LiteralArgumentBuilder<CommandSourceStack> rebuild = Commands.literal("rebuild").then(Commands.literal("cache").executes(ct -> {

                    WorldClimate.get(ct.getSource().getLevel()).rebuildCache(ct.getSource().getLevel());
                    ct.getSource().sendSuccess(()-> Components.str("Succeed!").withStyle(ChatFormatting.GREEN), false);
                    return Command.SINGLE_SUCCESS;
                }))
                .executes((ct) -> {

                    WorldClimate.get(ct.getSource().getLevel()).resetTempEvent(ct.getSource().getLevel());
                    ct.getSource().sendSuccess(()-> Components.str("Succeed!").withStyle(ChatFormatting.GREEN), false);
                    return Command.SINGLE_SUCCESS;
                });
        LiteralArgumentBuilder<CommandSourceStack> init = Commands.literal("init")
                .executes((ct) -> {
                    WorldClimate.get(ct.getSource().getLevel()).addInitTempEvent(ct.getSource().getLevel());
                    ct.getSource().sendSuccess(()-> Components.str("Succeed!").withStyle(ChatFormatting.GREEN), false);
                    return Command.SINGLE_SUCCESS;
                });

        LiteralArgumentBuilder<CommandSourceStack> app = Commands.literal("append").then(Commands.argument("track", IntegerArgumentType.integer(0))
        	.suggests((ct,builder)->{
        		for(int i=0;i<WorldClimate.get(ct.getSource().getLevel()).getTrackSize();i++)
        			builder.suggest(i);
    			return builder.buildFuture();
    		})
        	.then(
                Commands.literal("warm").executes(ct -> {
                    WorldClimate.get(ct.getSource().getLevel()).appendTempEvent(IntegerArgumentType.getInteger(ct, "track"),InterpolationClimateEvent::getWarmClimateEvent);
                    ct.getSource().sendSuccess(()-> Components.str("Succeed!").withStyle(ChatFormatting.GREEN), false);
                    return Command.SINGLE_SUCCESS;
                })
        ).then(
                Commands.literal("cold").executes(ct -> {
                    WorldClimate.get(ct.getSource().getLevel()).appendTempEvent(IntegerArgumentType.getInteger(ct, "track"),InterpolationClimateEvent::getColdClimateEvent);
                    ct.getSource().sendSuccess(()-> Components.str("Succeed!").withStyle(ChatFormatting.GREEN), false);
                    return Command.SINGLE_SUCCESS;
                })
        ).then(
                Commands.literal("blizzard").executes(ct -> {
                    WorldClimate.get(ct.getSource().getLevel()).appendTempEvent(IntegerArgumentType.getInteger(ct, "track"),InterpolationClimateEvent::getBlizzardClimateEvent);
                    ct.getSource().sendSuccess(()-> Components.str("Succeed!").withStyle(ChatFormatting.GREEN), false);
                    return Command.SINGLE_SUCCESS;
                })
        ).executes(ct -> {
            WorldClimate.get(ct.getSource().getLevel()).appendTempEvent(IntegerArgumentType.getInteger(ct, "track"),InterpolationClimateEvent::getClimateEvent);
            ct.getSource().sendSuccess(()-> Components.str("Succeed!").withStyle(ChatFormatting.GREEN), false);
            return Command.SINGLE_SUCCESS;
        }));
        LiteralArgumentBuilder<CommandSourceStack> reset = Commands.literal("resetVanilla")
                .executes((ct) -> {
                    ServerLevelData serverWorldInfo=ct.getSource().getLevel().serverLevelData;
                    serverWorldInfo.setThunderTime(0);
                    serverWorldInfo.setRainTime(0);
                    serverWorldInfo.setClearWeatherTime(0);
                    return Command.SINGLE_SUCCESS;
                });
        LiteralArgumentBuilder<CommandSourceStack> whitecurtain = Commands.literal("white_curtain")
        	.then(Commands.literal("clear") .executes((ct) -> {
			WorldClimate.get(ct.getSource().getLevel()).clearWhiteCurtain(ct.getSource().getLevel());
        		ct.getSource().sendSuccess(()-> Components.str("Succeed!").withStyle(ChatFormatting.GREEN), false);
                return Command.SINGLE_SUCCESS;
            }))
            .then(Commands.literal("query").executes(ct -> queryCurtains(ct.getSource())))
            .then(curtainAdd("add", false))
            .then(curtainAdd("force", true));
        for (String string : new String[]{FHMain.MODID, FHMain.ALIAS, FHMain.TWRID}) {
            dispatcher.register(Commands.literal(string).requires(s -> s.hasPermission(2)).then(Commands.literal("climate").then(get).then(init).then(rebuild).then(reset).then(app).then(whitecurtain)));
        }

        // register a simple /climate comand to skip /fh climate
        dispatcher.register(Commands.literal("climate").requires(s -> s.hasPermission(2)).then(get).then(init).then(rebuild).then(reset).then(app).then(whitecurtain));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> curtainAdd(String name, boolean force) {
        var command = Commands.literal(name);
        curtainOptions(command, force, false);
        var position = Commands.argument("pos", BlockPosArgument.blockPos());
        curtainOptions(position, force, true);
        return command.then(position);
    }

    private static void curtainOptions(ArgumentBuilder<CommandSourceStack, ?> node, boolean force, boolean positioned) {
        node.executes(ct -> addCurtain(ct, force, positioned, 0, null))
            .then(Commands.literal("strength").then(Commands.argument("tier", IntegerArgumentType.integer(5, 8))
                .executes(ct -> addCurtain(ct, force, positioned, IntegerArgumentType.getInteger(ct, "tier"), null))
                .then(delayOption(force, positioned, true))))
            .then(delayOption(force, positioned, false));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> delayOption(boolean force, boolean positioned, boolean tier) {
        return Commands.literal("delay").then(Commands.argument("seconds", IntegerArgumentType.integer(0))
                .executes(ct -> addCurtain(ct, force, positioned, tier ? IntegerArgumentType.getInteger(ct, "tier") : 0,
                        IntegerArgumentType.getInteger(ct, "seconds"))));
    }

    private static int addCurtain(CommandContext<CommandSourceStack> ct, boolean force, boolean positioned,
                                  int tier, Integer delay) throws CommandSyntaxException {
        var source = ct.getSource();
        var pos = positioned ? BlockPosArgument.getBlockPos(ct, "pos") : BlockPos.containing(source.getPosition());
        if (!WorldClimate.get(source.getLevel()).addDebugCurtain(source.getLevel(), pos, force, tier, delay)) {
            source.sendFailure(Components.str("白幕范围重叠，可用 force 强制添加"));
            return 0;
        }
        source.sendSuccess(() -> Components.str("已添加白幕 " + pos.toShortString()), false);
        return Command.SINGLE_SUCCESS;
    }

    /** List every corridor in gameplay priority order, including approaching storms. */
    private static int queryCurtains(CommandSourceStack source) {
        var climate = WorldClimate.get(source.getLevel());
        var chunk = new ChunkPos(BlockPos.containing(source.getPosition()));
        long now = climate.getSec();
        int count = 0;
        for (var curtain : climate.getWhiteCurtainDescriptors()) {
            if (!WhiteCurtainFieldModel.isAffected(curtain, chunk)) continue;
            var phase = WhiteCurtainFieldModel.sampleGameplay(curtain, now, chunk).climate();
            String detail = "";
            if (curtain.climate() instanceof InterpolationClimateEvent event) {
                long first = event.firstBlizzardSecond();
                long remaining = first + WhiteCurtainFieldModel.deltaSeconds(curtain, chunk) - now;
                detail = " 最低温 " + event.getBottomTemp() + "°C " + (first == Long.MAX_VALUE ? "无暴风雪阶段"
                        : remaining > 0 ? remaining + " 气候秒后到达" : "已于 " + (-remaining) + " 气候秒前到达");
            }
            String line = "#" + (++count) + " " + curtain.affectedArea().toCornerString()
                    + " " + curtain.moveDirection() + " " + phase + detail;
            source.sendSuccess(() -> Components.str(line), false);
        }
        if (count == 0) source.sendSuccess(() -> Components.str("当前区块无白幕覆盖"), false);
        return count;
    }
}
