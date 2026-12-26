/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.infrastructure.command;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.town.TeamTownData;
import com.teammoeg.frostedheart.content.town.network.TownSealPacket;
import com.teammoeg.frostedheart.content.town.network.TownSealReviewPacket;
import com.teammoeg.frostedheart.content.town.network.TownSealReviewPacket.Entry;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Server moderation of current town seals, including teams with no players online. */
public final class TownSealCommand {
    private static final int PERMISSION = 2;
    private TownSealCommand() {}

    /** Count teams once per administrator login. The link requests a fresh page from the server. */
    public static void onLogin(ServerPlayer player) {
        if (!player.hasPermissions(PERMISSION) || !player.server.getGameRules().getBoolean(FHMain.TOWN_SEAL_REVIEW)) return;
        long count = CTeamDataManager.INSTANCE.getAllData(FHSpecialDataTypes.TOWN_DATA)
                .filter(town -> !town.getPendingSeal().isEmpty()).count();
        var link = Component.translatable("commands.frostedheart.seal.open").withStyle(style -> style
                .withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/town seal pending")));
        player.sendSystemMessage(Component.translatable("commands.frostedheart.seal.login", count).append(" ").append(link));
    }

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("seal").requires(source -> source.hasPermission(PERMISSION))
                .then(Commands.literal("pending")
                        .executes(c -> review(c.getSource(), 0, 0, 1, true))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(c -> review(c.getSource(), 0, 0, IntegerArgumentType.getInteger(c, "page"), true))))
                .then(decision(true))
                .then(decision(false))
                .then(Commands.literal("list")
                        .executes(c -> review(c.getSource(), 24, 0, 1))
                        .then(Commands.argument("hours", IntegerArgumentType.integer(1))
                                .executes(c -> review(c.getSource(), IntegerArgumentType.getInteger(c, "hours"), 0, 1))
                                .then(Commands.argument("offsetHours", IntegerArgumentType.integer(0))
                                        .executes(c -> review(c.getSource(), IntegerArgumentType.getInteger(c, "hours"),
                                                IntegerArgumentType.getInteger(c, "offsetHours"), 1))
                                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                                .executes(c -> review(c.getSource(), IntegerArgumentType.getInteger(c, "hours"),
                                                        IntegerArgumentType.getInteger(c, "offsetHours"),
                                                        IntegerArgumentType.getInteger(c, "page")))))))
                .then(Commands.literal("all")
                        .executes(c -> review(c.getSource(), 0, 0, 1))
                        .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                .executes(c -> review(c.getSource(), 0, 0, IntegerArgumentType.getInteger(c, "page")))))
                .then(Commands.literal("clear")
                        .then(Commands.argument("team", UuidArgument.uuid())
                                .suggests((c, builder) -> SharedSuggestionProvider.suggest(
                                        CTeamDataManager.INSTANCE.getAllData().stream()
                                                .filter(team -> team.getOptional(FHSpecialDataTypes.TOWN_DATA)
                                                        .filter(town -> !town.getSeal().isEmpty() || !town.getPendingSeal().isEmpty()).isPresent())
                                                .map(team -> team.getId().toString()), builder))
                                .executes(c -> clear(c.getSource(), UuidArgument.getUuid(c, "team")))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> decision(boolean approve) {
        return Commands.literal(approve ? "approve" : "reject")
                .then(Commands.argument("team", UuidArgument.uuid())
                        .then(Commands.argument("version", LongArgumentType.longArg(1))
                                .executes(c -> decide(c, approve, 0))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(c -> decide(c, approve, IntegerArgumentType.getInteger(c, "page"))))));
    }

    /** A page argument comes from the review screen and asks to refresh it after the decision. */
    private static int decide(CommandContext<CommandSourceStack> context, boolean approve, int page) {
        var source = context.getSource();
        UUID id = UuidArgument.getUuid(context, "team");
        var team = CTeamDataManager.INSTANCE.findByHolderId(id);
        long version = LongArgumentType.getLong(context, "version");
        boolean changed = team != null && TownSealPacket.review(team, version, approve);
        if (!changed) source.sendFailure(Component.translatable("commands.frostedheart.seal.stale"));
        else source.sendSuccess(() -> Component.translatable(approve ? "commands.frostedheart.seal.approved"
                : "commands.frostedheart.seal.rejected", id.toString()), true);
        if (page > 0) review(source, 0, 0, page, true);
        return changed ? 1 : 0;
    }

    private record Match(TeamDataHolder team, TeamTownData town) {
        Entry entry() {
            String name = team.getTeam() == null ? team.getOwnerName() : team.getTeam().getName();
            return new Entry(team.getId(), name == null ? "" : name, town.createTeamTown().getName(),
                    town.getSealModifiedAt(), town.getSeal(), town.getPendingSeal());
        }
    }

    /** Real hours ending at now minus offset. Zero duration selects all custom seals, even undated ones. */
    private static int review(CommandSourceStack source, int hours, int offset, int requestedPage) {
        return review(source, hours, offset, requestedPage, false);
    }

    private static int review(CommandSourceStack source, int hours, int offset, int requestedPage, boolean pendingOnly) {
        long end = System.currentTimeMillis() - offset * 3_600_000L;
        long start = end - hours * 3_600_000L;
        var matches = new ArrayList<Match>();
        CTeamDataManager.INSTANCE.forAllData(FHSpecialDataTypes.TOWN_DATA, (town, team) -> {
            long time = town.getSealModifiedAt();
            boolean pending = !town.getPendingSeal().isEmpty();
            boolean include = pendingOnly ? pending : hours == 0 ? pending || !town.getSeal().isEmpty()
                    : time > 0 && time > start && time <= end;
            if (include) matches.add(new Match(team, town));
        });
        if (matches.isEmpty() && (!pendingOnly || source.getPlayer() == null)) {
            source.sendSuccess(() -> Component.translatable("commands.frostedheart.seal.empty"), false);
            return 0;
        }
        matches.sort(Comparator.comparingLong((Match m) -> m.town().getSealModifiedAt()).reversed()
                .thenComparing(m -> m.team().getId()));
        int size = TownSealReviewPacket.PAGE_SIZE;
        int pages = Math.max(1, (matches.size() + size - 1) / size);
        int page = Math.min(requestedPage, pages);
        int first = (page - 1) * size;
        var entries = matches.subList(first, Math.min(first + size, matches.size())).stream().map(Match::entry).toList();
        if (source.getPlayer() != null) {
            FHNetwork.INSTANCE.sendPlayer(source.getPlayer(), new TownSealReviewPacket(pendingOnly, hours, offset, page, pages, entries));
        } else {
            source.sendSuccess(() -> Component.literal("Town seals " + page + "/" + pages), false);
            for (var entry : entries) {
                String date = entry.modifiedAt() == 0 ? "undated" : Instant.ofEpochMilli(entry.modifiedAt()).toString();
                source.sendSuccess(() -> Component.literal(date + " " + entry.teamId() + " " + entry.teamName()
                        + " / " + entry.townName() + (!entry.pending().isEmpty() ? " (pending " + entry.modifiedAt() + ")"
                        : entry.pixels().isEmpty() ? " (cleared)" : "")), false);
            }
        }
        return matches.size();
    }

    private static int clear(CommandSourceStack source, UUID id) {
        var team = CTeamDataManager.INSTANCE.findByHolderId(id);
        if (team == null || team.getOptional(FHSpecialDataTypes.TOWN_DATA).isEmpty()) {
            source.sendFailure(Component.translatable("commands.frostedheart.seal.missing", id.toString()));
            return 0;
        }
        if (!TownSealPacket.clear(team)) {
            source.sendSuccess(() -> Component.translatable("commands.frostedheart.seal.unchanged", id.toString()), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("commands.frostedheart.seal.cleared", id.toString()), true);
        return 1;
    }
}
