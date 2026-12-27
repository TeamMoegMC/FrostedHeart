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

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.resource.TownDemand;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import java.util.ArrayList;

final class TownDemandCommand {
    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root = Commands.literal("towndemand");
        for (var demand : TownDemand.values()) {
            root.then(Commands.literal(demand.id())
                    .executes(c -> configure(c.getSource(), demand, null))
                    .then(Commands.literal("reset").executes(c -> configure(c.getSource(), demand, "reset")))
                    .then(Commands.literal("none").executes(c -> configure(c.getSource(), demand, "")))
                    .then(Commands.literal("set").then(Commands.argument("items", StringArgumentType.greedyString())
                            .executes(c -> configure(c.getSource(), demand, StringArgumentType.getString(c, "items"))))));
        }
        dispatcher.register(root);
    }

    private static int configure(CommandSourceStack source, TownDemand demand, String input)
            throws CommandSyntaxException {
        var rules = TeamTown.from(source.getPlayerOrException()).getResourceHolder().demands;
        if ("reset".equals(input)) {
            rules.reset(demand);
        } else if (input != null) {
            var ids = new ArrayList<ResourceLocation>();
            if (!input.isBlank()) for (String token : input.trim().split(" +")) {
                var id = ResourceLocation.tryParse(token);
                if (id == null || BuiltInRegistries.ITEM.get(id) == Items.AIR) {
                    source.sendFailure(Component.literal("无效物品 " + token));
                    return 0;
                }
                ids.add(id);
            }
            rules.set(demand, ids);
        }
        source.sendSuccess(() -> Component.literal(demand.id() + " " +
                rules.order(demand).map(Object::toString).orElse("默认")), false);
        return 1;
    }
}
