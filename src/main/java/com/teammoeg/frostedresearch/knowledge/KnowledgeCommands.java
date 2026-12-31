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
package com.teammoeg.frostedresearch.knowledge;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.commands.*;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

/**
 * 行政操作也走统一知识事件入口。 / Commands share the ordinary knowledge transaction boundary.
 */
@Mod.EventBusSubscriber(modid = FRMain.MODID)
public final class KnowledgeCommands {
    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(tree());
    }

    static LiteralArgumentBuilder<CommandSourceStack> tree() {
        var root = Commands.literal("knowledge");
        for (String operation : List.of("grant", "forget", "status", "dream")) {
            var action = Commands.literal(operation);
            if (operation.equals("grant") || operation.equals("forget")) action.requires(s -> s.hasPermission(2));
            root.then(keyed(action, (c, key) -> operate(c, operation, key)));
        }
        root.then(Commands.literal("discuss")
                .then(Commands.literal("accept").executes(c -> feedback(c, KnowledgeDiscussion.accept(c.getSource().getPlayerOrException()) ? "SUCCESS" : "NO_DISCUSSION")))
                .then(Commands.literal("invite").then(keyed(Commands.argument("player", EntityArgument.player())
                        .executes(c -> feedback(c, KnowledgeDiscussion.invite(c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c, "player"), null) ? "SUCCESS" : "INVALID_DISCUSSION")),
                        (c, key) -> feedback(c, KnowledgeDiscussion.invite(c.getSource().getPlayerOrException(), EntityArgument.getPlayer(c, "player"), key) ? "SUCCESS" : "INVALID_DISCUSSION")))));
        root.then(Commands.literal("merge").requires(s -> s.hasPermission(2)).then(Commands.argument("source_team", UuidArgument.uuid()).executes(c -> {
            var source = com.teammoeg.frostedresearch.api.KnowledgeDataAPI.getData(UuidArgument.getUuid(c, "source_team"));
            if (source.isEmpty()) return feedback(c, "NOT_FOUND");
            KnowledgeService.forPlayer(c.getSource().getPlayerOrException()).merge(source.get().team());
            return feedback(c, "SUCCESS");
        })));
        root.then(Commands.literal("research").requires(source -> source.hasPermission(2))
                // Opens a run as the creative catalogue does, without its prerequisites; for testing and authoring.
                .then(Commands.literal("start")
                        .then(Commands.argument("project", ResourceLocationArgument.id())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(KnowledgeDefinitions.current().projects().keySet(), builder))
                                .executes(context -> {
                                    ResourceLocation project = ResourceLocationArgument.getId(context, "project");
                                    if (!KnowledgeDefinitions.current().projects().containsKey(project))
                                        return feedback(context, "NOT_FOUND");
                                    var run = KnowledgeService.forPlayer(context.getSource().getPlayerOrException()).creativeResearchRun(project);
                                    return feedback(context, run.isPresent() ? "SUCCESS" : "UNAVAILABLE");
                                })))
                .then(Commands.literal("complete")
                        .then(Commands.argument("project", ResourceLocationArgument.id())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(KnowledgeDefinitions.current().projects().keySet(), builder))
                                .executes(context -> completeProject(context, null))
                                .then(Commands.argument("idea", ResourceLocationArgument.id())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(KnowledgeDefinitions.current().ideas().keySet(), builder))
                                        .executes(context -> completeProject(context, ResourceLocationArgument.getId(context, "idea")))))));
        // Started experiment runs keep time in the team's records; these list and forget them, as when a world edit
        // left a run whose table will never load again.
        root.then(Commands.literal("experiments").requires(source -> source.hasPermission(2))
                .then(Commands.literal("list").executes(KnowledgeCommands::listExperiments))
                .then(Commands.literal("clear")
                        .executes(context -> clearExperiments(context, Optional.empty()))
                        .then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                .executes(context -> clearExperiments(context, Optional.of(
                                        net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(context, "pos")))))));
        root.then(KnowledgeInfoLocks.command());
        root.then(KnowledgeEditMode.command());
        return root;
    }

    /**
     * 本队每条已开工的实验一行：位置、需求、状态与进度；研究员正在布置的实验台也各一行，带领不到的缺口和已领未放的件数。
     * One line per started run of the player's team: where, which requirement, its state and progress; and one per
     * table researchers are preparing, with its shortfalls and how much waits to be put down.
     */
    private static int listExperiments(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        var team = com.teammoeg.chorda.dataholders.team.CTeamDataManager.get(context.getSource().getPlayerOrException());
        var runs = com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock.runs(team);
        var preparations = com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparations.all(team);
        if (runs.isEmpty() && preparations.isEmpty()) return feedback(context, "NONE");
        for (var run : runs) {
            String line = run.dimension().location() + " " + run.pos().toShortString() + " " + run.requirement() + " " + run.status()
                    + (run.reason().isEmpty() ? "" : " (" + run.reason() + ")") + " " + run.progress() + "/" + run.duration()
                    + (run.outcome() == com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRun.Outcome.NONE ? "" : " " + run.outcome());
            context.getSource().sendSuccess(() -> Component.literal(line), false);
        }
        for (var preparation : preparations) {
            StringBuilder shortfalls = new StringBuilder();
            for (var shortfall : preparation.shortfalls())
                shortfalls.append(' ').append(shortfall.kind()).append(shortfall.index() >= 0 ? "#" + shortfall.index() : "").append('x').append(shortfall.count());
            String line = preparation.key().dimension().location() + " " + preparation.pos().toShortString() + " " + preparation.requirement()
                    + " PREPARING_SITE" + (preparation.reason().isEmpty() ? "" : " (" + preparation.reason() + ")") + " " + preparation.done()
                    + "/" + preparation.total() + " pending=" + preparation.pending().size() + (shortfalls.isEmpty() ? "" : " short:" + shortfalls);
            context.getSource().sendSuccess(() -> Component.literal(line), false);
        }
        return runs.size() + preparations.size();
    }

    /**
     * Forgets the player's team's runs, or the one at {@code pos} in the player's dimension, and stops the preparations
     * there the same way, giving back their stock.
     */
    private static int clearExperiments(CommandContext<CommandSourceStack> context, Optional<net.minecraft.core.BlockPos> pos)
            throws CommandSyntaxException {
        var player = context.getSource().getPlayerOrException();
        var team = com.teammoeg.chorda.dataholders.team.CTeamDataManager.get(player);
        var only = pos.map(at -> new com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableIndex.Key(player.level().dimension(), at));
        int removed = com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock.clear(team, only)
                + com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparations.clear(player.server, team, only);
        context.getSource().sendSuccess(() -> Component.literal("CLEARED " + removed), false);
        return removed;
    }

    private interface KeyCommand {
        int run(CommandContext<CommandSourceStack> context, KnowledgeKey key) throws CommandSyntaxException;
    }

    /**
     * Adds the identity arguments under a node: an observation by record UUID, an idea or a result by definition id.
     * Definition ids are resource locations, so they need no quotes, and loaded definitions are suggested.
     */
    private static <T extends ArgumentBuilder<CommandSourceStack, T>> T keyed(T node, KeyCommand command) {
        return node
                .then(Commands.literal("observation").then(Commands.argument("id", UuidArgument.uuid())
                        .executes(c -> command.run(c, KnowledgeKey.observation(UuidArgument.getUuid(c, "id"))))))
                .then(Commands.literal("idea").then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(KnowledgeDefinitions.current().ideas().keySet(), b))
                        .executes(c -> command.run(c, KnowledgeKey.idea(ResourceLocationArgument.getId(c, "id"))))))
                .then(Commands.literal("result").then(Commands.argument("id", ResourceLocationArgument.id())
                        .suggests((c, b) -> SharedSuggestionProvider.suggestResource(KnowledgeDefinitions.current().results().keySet(), b))
                        .executes(c -> command.run(c, KnowledgeKey.result(ResourceLocationArgument.getId(c, "id"))))));
    }

    /**
     * Temporary development completion: use the real idea/run/result lifecycle, skipping tasks only.
     */
    private static int completeProject(CommandContext<CommandSourceStack> context, ResourceLocation requestedIdea)
            throws CommandSyntaxException {
        ResourceLocation project = ResourceLocationArgument.getId(context, "project");
        var definition = KnowledgeDefinitions.current().projects().get(project);
        if (definition == null) return feedback(context, "UNKNOWN_PROJECT");
        var player = context.getSource().getPlayerOrException();
        var service = KnowledgeService.forPlayer(player);
        // Existing runs retain their start permission after sources are forgotten.
        UUID run = service.openRun(project).map(com.teammoeg.frostedresearch.knowledge.state.ResearchHistory::id)
                .orElseGet(() -> requestedIdea == null ? service.startResearch(project).orElse(null)
                    : service.startResearch(project, KnowledgeKey.idea(requestedIdea)).orElse(null));
        if (run == null) {
            context.getSource().sendFailure(Component.translatable("knowledge.frostedresearch.command.project_unavailable"));
            return 0;
        }
        var results = service.completeResearch(run);
        Component title = Component.translatableWithFallback(definition.title(), definition.title());
        context.getSource().sendSuccess(() -> Component.translatable("knowledge.frostedresearch.command.project_completed", title), false);
        for (var result : results) {
            if (!result.succeeded() && result.status() != KnowledgeService.Status.ALREADY_OWNED)
                context.getSource().sendSuccess(() -> Component.translatable("knowledge.frostedresearch.command.result_retained"), false);
        }
        return 1;
    }

    private static int operate(CommandContext<CommandSourceStack> context, String operation, KnowledgeKey key) throws CommandSyntaxException {
        var player = context.getSource().getPlayerOrException();
        var service = KnowledgeService.forPlayer(player);
        return switch (operation) {
            case "grant" ->
                    key.kind() == KnowledgeKey.Kind.OBSERVATION ? feedback(context, "USE_OBSERVATION_API") : feedback(context, service.learn(service.describe(key), AcquisitionSource.of("command", player), KnowledgeService.Grant.COMMAND).status().name());
            case "forget" -> feedback(context, service.forget(key).status().name());
            case "dream" -> feedback(context, service.setDreamTopic(player.getUUID(), key).status().name());
            default -> feedback(context, service.query(key).toString());
        };
    }

    private static int feedback(CommandContext<CommandSourceStack> context, String status) {
        context.getSource().sendSuccess(() -> Component.literal(status), false);
        return status.equals("SUCCESS") ? 1 : 0;
    }
}
