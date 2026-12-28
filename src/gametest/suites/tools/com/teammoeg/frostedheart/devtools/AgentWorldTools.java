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

package com.teammoeg.frostedheart.devtools;

import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Commands of {@link AgentClientBridge} that read or set up a whole world or pack at once. {@code batch}, {@code nbt},
 * {@code dump recipes} and {@code reload} run on the integrated server, so they need a singleplayer world.
 */
final class AgentWorldTools {
    private AgentWorldTools() {}

    /** @param folder where dumps are written */
    static CompletableFuture<Map<String, Object>> run(Minecraft mc, Path folder, String verb, String rest) {
        return switch (verb) {
            case "batch" -> onServer(mc, (server, player) -> batch(server, player, rest));
            case "nbt" -> onServer(mc, (server, player) -> nbt(player, rest.split("\\s+")));
            case "dump" -> switch (rest) {
                case "recipes" -> onServer(mc, (server, player) -> write(folder.resolve("recipes.json"), RecipeDump.all(server)));
                case "items" -> now(() -> write(folder.resolve("items.json"), itemNames()));
                default -> throw new IllegalArgumentException("usage: dump <recipes|items>");
            };
            case "tooltip" -> now(() -> tooltip(mc, rest));
            case "resources" -> resources(mc, rest);
            default -> throw new IllegalArgumentException("unknown command '" + verb + "'");
        };
    }

    private interface ServerRead {
        Map<String, Object> run(MinecraftServer server, ServerPlayer player) throws Exception;
    }

    private interface ClientRead {
        Map<String, Object> run() throws Exception;
    }

    private static MinecraftServer server(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (server == null || mc.player == null) throw new IllegalStateException("needs a singleplayer world");
        return server;
    }

    /** Does what {@code /reload} does. The future completes when the new recipes, tags and scripts are in use. */
    static CompletableFuture<Void> reload(Minecraft mc) {
        MinecraftServer server = server(mc);
        return server.submit(() -> server.reloadResources(server.getPackRepository().getSelectedIds())).thenCompose(done -> done);
    }

    private static CompletableFuture<Map<String, Object>> onServer(Minecraft mc, ServerRead read) {
        MinecraftServer server = server(mc);
        var id = mc.player.getUUID();
        return server.submit(() -> {
            try {
                return read.run(server, server.getPlayerList().getPlayer(id));
            } catch (Exception failure) {
                throw new IllegalStateException(failure.toString(), failure);
            }
        });
    }

    private static CompletableFuture<Map<String, Object>> now(ClientRead read) {
        try {
            return CompletableFuture.completedFuture(read.run());
        } catch (Exception failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    /** Runs one operator command per line at the player, without waiting between them or filling the chat. */
    private static Map<String, Object> batch(MinecraftServer server, ServerPlayer player, String lines) {
        List<String> replies = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        boolean[] refused = {false};
        CommandSource sink = new CommandSource() {
            @Override public void sendSystemMessage(Component message) {
                replies.add(message.getString());
                // Failure messages are red. Many mod commands send one and then return as if all was well.
                refused[0] |= TextColor.fromLegacyFormat(ChatFormatting.RED).equals(message.getStyle().getColor());
            }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
        int count = 0;
        for (String line : lines.split("\\R")) {
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            boolean[] succeeded = {false};
            refused[0] = false;
            int before = replies.size();
            var source = new CommandSourceStack(sink, player.position(), player.getRotationVector(), player.serverLevel(), 4,
                    player.getScoreboardName(), player.getDisplayName(), server, player)
                    .withCallback((context, success, result) -> succeeded[0] |= success);
            server.getCommands().performPrefixedCommand(source, line);
            count++;
            if (!succeeded[0] || refused[0]) failed.add(line + "  ->  " + String.join(" ", replies.subList(before, replies.size())));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("commands", count);
        out.put("failed", failed);
        out.put("replies", replies);
        return out;
    }

    private static Map<String, Object> nbt(ServerPlayer player, String[] args) {
        if (args.length != 3) throw new IllegalArgumentException("usage: nbt <x> <y> <z>");
        var pos = new BlockPos(Integer.parseInt(args[0]), Integer.parseInt(args[1]), Integer.parseInt(args[2]));
        var level = player.serverLevel();
        var entity = level.getBlockEntity(pos);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("block", BlockStateParser.serialize(level.getBlockState(pos)));
        out.put("nbt", entity == null ? null : entity.saveWithFullMetadata().toString());
        return out;
    }

    /** Every item with the name shown in the current language, to check texts against real names. */
    private static Map<String, String> itemNames() {
        Map<String, String> names = new TreeMap<>();
        BuiltInRegistries.ITEM.forEach(item -> names.put(BuiltInRegistries.ITEM.getKey(item).toString(), new ItemStack(item).getHoverName().getString()));
        return names;
    }

    private static Map<String, Object> write(Path file, Object content) throws java.io.IOException {
        Files.writeString(file, new GsonBuilder().disableHtmlEscaping().create().toJson(content), StandardCharsets.UTF_8);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("file", file.toString());
        out.put("entries", content instanceof Map<?, ?> map ? map.size() : ((List<?>) content).size());
        return out;
    }

    /** The named item, else the stack under the cursor, else the held one. */
    private static Map<String, Object> tooltip(Minecraft mc, String item) {
        ItemStack stack;
        if (!item.isEmpty())
            stack = new ItemStack(BuiltInRegistries.ITEM.getOptional(new ResourceLocation(item))
                    .orElseThrow(() -> new IllegalArgumentException("no such item: " + item)));
        else if (mc.screen instanceof AbstractContainerScreen<?> screen && screen.getSlotUnderMouse() != null)
            stack = screen.getSlotUnderMouse().getItem();
        else if (mc.player != null) stack = mc.player.getMainHandItem();
        else throw new IllegalStateException("name an item, or join a world");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        out.put("lines", Screen.getTooltipFromItem(mc, stack).stream().map(Component::getString).toList());
        return out;
    }

    /** Reloads textures, models and language files, in another language if one is named. options.txt is not written. */
    private static CompletableFuture<Map<String, Object>> resources(Minecraft mc, String language) {
        if (!language.isEmpty()) {
            mc.options.languageCode = language;
            mc.getLanguageManager().setSelected(language);
        }
        return mc.reloadResourcePacks().thenApply(done -> Map.of("language", mc.options.languageCode));
    }
}
