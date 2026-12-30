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
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.ui.tips.Tip;
import com.teammoeg.frostedheart.content.ui.tips.ServerTipHelper;
import com.teammoeg.frostedheart.content.ui.tips.TipHelper;
import com.teammoeg.frostedheart.content.ui.tips.TipManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static com.teammoeg.frostedheart.infrastructure.command.CommandHelper.*;

@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class TipClientCommand {
    public static boolean editMode = false;

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        var cmd = literal("tipClient")
                        .then(literal("reload")
                                .executes(c -> {TipManager.INSTANCE.loadFromFile(); c.getSource().sendSuccess(() -> Component.literal("Loaded " + TipManager.INSTANCE.getAllTips().size() + " tip(s)"), true); return Command.SINGLE_SUCCESS;}))
                        .then(literal("unlockAll")
                                .executes(c -> {TipManager.state().unlockAll(); return Command.SINGLE_SUCCESS;}))
                        .then(literal("edit").then(string("id").suggests(TipHelper::suggest)
                                .executes(c -> {TipHelper.edit(StringArgumentType.getString(c, "id"), null); return Command.SINGLE_SUCCESS;})))
                        .then(literal("editMode")
                                .executes(c -> {editMode = !editMode; return Command.SINGLE_SUCCESS;}))
                        .then(literal("display").then(string("id").suggests(TipHelper::suggest)
                                .executes(TipClientCommand::clientDisplay)))
                        .then(literal("displayCustom")
                                .then(literal("json").then(string("json")
                                        .executes(TipClientCommand::clientDisplayJson)))
                                .then(string("title").then(string("content").then(integer("displayTime")
                                        .executes(TipClientCommand::clientDisplayCustom)))));

        registerCommand(event.getDispatcher(), cmd);
    }

    private static int clientDisplay(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        TipManager.display().general(id);
        return Command.SINGLE_SUCCESS;
    }

    private static int clientDisplayJson(CommandContext<CommandSourceStack> ctx) {
        String json = StringArgumentType.getString(ctx, "json");
        Tip tip = ServerTipHelper.parse(json).copy()
                .temporary()
                .build();
        TipManager.display().general(tip);
        return Command.SINGLE_SUCCESS;
    }

    private static int clientDisplayCustom(CommandContext<CommandSourceStack> ctx) {
        String title = StringArgumentType.getString(ctx, "title");
        String content = StringArgumentType.getString(ctx, "content");
        int displayTime = IntegerArgumentType.getInteger(ctx, "displayTime");
        Tip tip = TipCommand.toTip(title, content, displayTime);
        TipManager.display().general(tip);
        return Command.SINGLE_SUCCESS;
    }
}
