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
import com.mojang.brigadier.arguments.BoolArgumentType;
import net.minecraft.network.chat.Component;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.scenario.FHScenario;
import com.teammoeg.frostedheart.content.scenario.runner.ActNamespace;
import com.teammoeg.frostedheart.content.scenario.runner.ScenarioConductor;
import com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteTarget;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ScenarioCommand {
    private static int complete(CommandSourceStack source, ServerPlayer player, String id) {
        var runner = FHScenario.getNullable(player);
        if (runner == null || !runner.objectives.forceComplete(id)) {
            source.sendFailure(Component.translatable("objectives.frostedheart.force_unavailable", id));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("objectives.frostedheart.force_completed", id), true);
        return Command.SINGLE_SUCCESS;
    }

	@SubscribeEvent
	public static void register(RegisterCommandsEvent event) {
		CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
		LiteralArgumentBuilder<CommandSourceStack> run=Commands.literal("scenario")
            .then(Commands.literal("complete").then(Commands.argument("id", ResourceLocationArgument.id())
                .executes(ct -> complete(ct.getSource(), ct.getSource().getPlayerOrException(),
                        ResourceLocationArgument.getId(ct, "id").toString()))
                .then(Commands.argument("player", EntityArgument.player())
                    .executes(ct -> complete(ct.getSource(), EntityArgument.getPlayer(ct, "player"),
                            ResourceLocationArgument.getId(ct, "id").toString())))))
            .then(Commands.literal("debug").requires(source -> source.hasPermission(2))
                .then(Commands.argument("enabled", BoolArgumentType.bool()).executes(ct -> {
                    var player = ct.getSource().getPlayerOrException();
                    boolean enabled = BoolArgumentType.getBool(ct, "enabled");
                    if (!FHScenario.get(player).objectives.setDebug(player, enabled)) return 0;
                    ct.getSource().sendSuccess(() -> Component.translatable("objectives.frostedheart."
                            + (enabled ? "debug_on" : "debug_off")), false);
                    return Command.SINGLE_SUCCESS;
                }))).then(
			
			Commands.literal("jump").then(
			Commands.argument("scenario", StringArgumentType.string()).then(
				Commands.argument("label", StringArgumentType.string()).executes(ct->{
					FHScenario.get(ct.getSource().getPlayerOrException()).jump(
						new ExecuteTarget(StringArgumentType.getString(ct, "scenario"),StringArgumentType.getString(ct, "label")));
					return Command.SINGLE_SUCCESS;
				})
				).executes(ct->{
					
					FHScenario.get(ct.getSource().getPlayerOrException()).jump(
						new ExecuteTarget(StringArgumentType.getString(ct, "scenario"),null));
					return Command.SINGLE_SUCCESS;
				})
			)).then(Commands.literal("queue").then(
				Commands.argument("scenario", StringArgumentType.string()).then(
					Commands.argument("label", StringArgumentType.string()).executes(ct->{
						FHScenario.get(ct.getSource().getPlayerOrException()).queue(
							new ExecuteTarget(StringArgumentType.getString(ct, "scenario"),StringArgumentType.getString(ct, "label")));
						return Command.SINGLE_SUCCESS;
					})
					).executes(ct->{
						FHScenario.get(ct.getSource().getPlayerOrException()).queue(
							new ExecuteTarget(StringArgumentType.getString(ct, "scenario"),null));
						return Command.SINGLE_SUCCESS;
					})
			)).then(Commands.literal("run").then(
				Commands.argument("script", StringArgumentType.string()).executes(ct->{
					try {
                    String sb = StringArgumentType.getString(ct, "script") + "\n" + "@return";
						ScenarioConductor cdt=FHScenario.get(ct.getSource().getPlayerOrException());
						cdt.getCurrentAct().addCallStack(null);
						cdt.getCurrentAct().run(FHScenario.parser.parseString("<anoymous_command>", sb));
					}catch(Exception ex) {
						ex.printStackTrace();
					}
						return Command.SINGLE_SUCCESS;
					})
			)).then(Commands.literal("pause").executes(ct->{
				ScenarioConductor cdt=FHScenario.get(ct.getSource().getPlayerOrException());
				cdt.pauseAct();
				return Command.SINGLE_SUCCESS;
			})).then(Commands.literal("continue")
				.then(Commands.literal("chapter").then(
					Commands.literal("act").executes(ct->{
						ScenarioConductor cdt=FHScenario.get(ct.getSource().getPlayerOrException());
						cdt.continueAct(new ActNamespace(StringArgumentType.getString(ct, "chapter"),StringArgumentType.getString(ct, "act")));
						return Command.SINGLE_SUCCESS;
					})))
				);
		for (String string : new String[]{FHMain.MODID, FHMain.ALIAS, FHMain.TWRID}) {
			dispatcher.register(Commands.literal(string).requires(s -> s.hasPermission(2)).then(run));
		}
	}

}
