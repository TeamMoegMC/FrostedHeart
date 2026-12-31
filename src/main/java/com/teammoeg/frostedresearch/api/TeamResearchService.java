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
package com.teammoeg.frostedresearch.api;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataClosure;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.data.TeamKnowledgeData;
import com.teammoeg.frostedresearch.item.UpgradePrototypeItem;
import com.teammoeg.frostedresearch.knowledge.KnowledgeEditMode;
import com.teammoeg.frostedresearch.knowledge.KnowledgeInfoLocks;
import com.teammoeg.frostedresearch.knowledge.PrototypeProfileDefinition;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.ResearchResultCatalog;
import com.teammoeg.frostedresearch.knowledge.TechnologyAccessResolver;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeSnapshotPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemHandlerHelper;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sole mutation service for Phase 1 team results and prototype fabrication.
 */
public final class TeamResearchService {
    private static final Set<UUID> PENDING = ConcurrentHashMap.newKeySet();

    private TeamResearchService() {
    }

    public static GrantResult grantResult(ServerPlayer player, ResourceLocation resultId) {
        ResearchResultCatalog.ResultEntry entry = ResearchResultCatalog.current().result(resultId);
        if (entry == null) return new GrantResult(Status.UNKNOWN_RESULT, resultId, null);
        TeamDataClosure<TeamKnowledgeData> closure = KnowledgeDataAPI.getData(player);
        ResearchResult result = entry.result();
        if (result instanceof ResearchResult.Prototype prototype) {
            ResourceLocation profileId = prototype.profile().orElse(null);
            PrototypeProfileDefinition profile = profileId == null ? null : ResearchResultCatalog.current().profile(profileId);
            if (profile == null) return new GrantResult(Status.UNKNOWN_PROFILE, resultId, null);
            UpgradePrototypeItem item = FRContents.Items.UPGRADE_PROTOTYPE.get();
            ItemStack stack = item.create(profileId, profile.revision(), closure.team().getId());
            ItemHandlerHelper.giveItemToPlayer(player, stack);
            return new GrantResult(Status.FABRICATED, resultId,
                    UpgradePrototypeItem.identity(stack).orElse(null));
        }

        var learned = com.teammoeg.frostedresearch.knowledge.KnowledgeService.forPlayer(player).learn(
                com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement.result(resultId),
                com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource.of("command", player),
                com.teammoeg.frostedresearch.knowledge.KnowledgeService.Grant.COMMAND);
        return new GrantResult(learned.succeeded() ? Status.ACQUIRED
                : learned.status() == com.teammoeg.frostedresearch.knowledge.KnowledgeService.Status.ALREADY_OWNED
                ? Status.ALREADY_ACQUIRED : Status.REJECTED, resultId, null);
    }

    /**
     * 以剧情、任务等非指令来源为玩家队伍学会一项研究成果；知识定义（{@code knowledge/results}）与兼容课题目录中的成果均可，
     * 跳过理解前提，不制作原型实物。
     * <p>
     * Teaches the player's team a research result from a non-command source such as a scenario script. Works for
     * knowledge definitions ({@code knowledge/results}) and compatibility topic results alike, skips understanding
     * requirements, and never fabricates a prototype shell.
     *
     * @param mechanism 记录在获得来源中的机制名，如 {@code scenario} / acquisition mechanism recorded with the entry
     */
    public static GrantResult completeResult(ServerPlayer player, ResourceLocation resultId, String mechanism) {
        var learned = com.teammoeg.frostedresearch.knowledge.KnowledgeService.forPlayer(player).learn(
                com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement.result(resultId),
                com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource.of(mechanism, player),
                com.teammoeg.frostedresearch.knowledge.KnowledgeService.Grant.COMMAND);
        Status status = switch (learned.status()) {
            case SUCCESS -> Status.ACQUIRED;
            case ALREADY_OWNED -> Status.ALREADY_ACQUIRED;
            case DEFINITION_UNAVAILABLE -> Status.UNKNOWN_RESULT;
            default -> Status.REJECTED;
        };
        return new GrantResult(status, resultId, null);
    }

    /**
     * Revokes team-owned results, including orphan IDs no longer present in the catalogue.
     */
    public static RevokeResult revokeResult(ServerPlayer player, ResourceLocation resultId) {
        ResearchResultCatalog.ResultEntry entry = ResearchResultCatalog.current().result(resultId);
        if (entry != null && entry.result() instanceof ResearchResult.Prototype) {
            return new RevokeResult(Status.PHYSICAL_RESULT_NOT_REVOCABLE, resultId, Set.of());
        }

        TeamDataClosure<TeamKnowledgeData> closure = KnowledgeDataAPI.getData(player);
        TeamKnowledgeData data = closure.get();
        Set<ResearchResult.ResultType> revokedTypes = acquiredTypes(data, resultId);
        var forgotten = com.teammoeg.frostedresearch.knowledge.KnowledgeService.forPlayer(player)
                .forget(com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey.result(resultId));
        if (forgotten.succeeded()) return new RevokeResult(Status.REVOKED, resultId, revokedTypes);
        if (entry != null) sync(closure.team());
        return new RevokeResult(forgotten.status() == com.teammoeg.frostedresearch.knowledge.KnowledgeService.Status.CANCELLED
                ? Status.REJECTED : entry == null ? Status.UNKNOWN_RESULT : Status.NOT_ACQUIRED, resultId, Set.of());
    }

    /**
     * Describes both current catalogue definitions and retained orphan acquisition state.
     */
    public static ResultInfo resultInfo(ServerPlayer player, ResourceLocation resultId) {
        TeamDataClosure<TeamKnowledgeData> closure = KnowledgeDataAPI.getData(player);
        TeamKnowledgeData data = closure.get();
        ResearchResultCatalog.Snapshot catalog = ResearchResultCatalog.current();
        ResearchResultCatalog.ResultEntry entry = catalog.result(resultId);
        OptionalInt profileRevision = OptionalInt.empty();
        if (entry != null && entry.result() instanceof ResearchResult.Prototype prototype) {
            PrototypeProfileDefinition profile = prototype.profile().map(catalog::profile).orElse(null);
            if (profile != null) profileRevision = OptionalInt.of(profile.revision());
        }
        return new ResultInfo(closure.team().getId(), resultId,
                Optional.ofNullable(entry).map(ResearchResultCatalog.ResultEntry::topicId),
                Optional.ofNullable(entry).map(ResearchResultCatalog.ResultEntry::result),
                acquiredTypes(data, resultId), profileRevision);
    }

    private static Set<ResearchResult.ResultType> acquiredTypes(
            TeamKnowledgeData data, ResourceLocation resultId) {
        Set<ResearchResult.ResultType> types = new LinkedHashSet<>();
        if (data.hasFinding(resultId)) types.add(ResearchResult.ResultType.FINDING);
        if (data.hasDesign(resultId)) types.add(ResearchResult.ResultType.DESIGN);
        if (data.hasConstruction(resultId)) types.add(ResearchResult.ResultType.CONSTRUCTION);
        if (data.hasProcedure(resultId)) types.add(ResearchResult.ResultType.PROCEDURE);
        return Set.copyOf(types);
    }

    /**
     * Marks the team's knowledge snapshot and server access projection stale. Any number of marks in one server tick
     * cost one snapshot, built by {@link #flush()} at the end of the tick and only for a team with an online member.
     */
    public static void sync(TeamDataHolder team) {
        PENDING.add(team.getId());
        TechnologyAccessResolver.invalidate(team.getId());
    }

    /** Whether a marked change is still unsent; the team may be part-way through an operation. */
    public static boolean pending(UUID team) {
        return PENDING.contains(team);
    }

    /** Sends every pending snapshot. Called once at the end of each server tick. */
    public static void flush() {
        if (PENDING.isEmpty()) return;
        for (UUID id : List.copyOf(PENDING)) {
            TeamDataHolder team = CTeamDataManager.INSTANCE.get(id);
            if (team == null) {
                PENDING.remove(id);
                continue;
            }
            try {
                flush(team);
            } catch (RuntimeException exception) {
                FRMain.LOGGER.error("Could not send the knowledge snapshot of team {}", id, exception);
            }
        }
    }

    /** Sends the team's pending snapshot now, so that a reply sent next is applied on top of it. */
    public static void flush(TeamDataHolder team) {
        send(team, null);
    }

    /** Sends the current snapshot to one player, together with the team's pending snapshot if there is one. */
    public static void send(ServerPlayer player, TeamDataHolder team) {
        send(team, player);
    }

    /** Drops pending snapshots and cached projections when the server stops. */
    public static void clear() {
        PENDING.clear();
        TechnologyAccessResolver.invalidateAll();
    }

    private static void send(TeamDataHolder team, ServerPlayer requester) {
        Set<ServerPlayer> recipients = new LinkedHashSet<>();
        if (PENDING.remove(team.getId())) recipients.addAll(team.getOnlineMembers());
        if (requester != null) recipients.add(requester);
        // A player can already appear in team membership during login or a GameTest before its network listener
        // has been attached. The login event sends the snapshot once that listener exists.
        recipients.removeIf(player -> player.connection == null);
        if (recipients.isEmpty()) return;
        var snapshots = new java.util.HashMap<SnapshotKey, java.util.List<KnowledgeSnapshotPacket>>();
        for (ServerPlayer player : recipients) {
            SnapshotKey key = new SnapshotKey(player.isCreative(), KnowledgeInfoLocks.mode(player), KnowledgeEditMode.active(player));
            var fragments = snapshots.computeIfAbsent(key,
                    k -> KnowledgeSnapshotPacket.create(team, k.creative(), k.infoLockMode(), k.editing()));
            for (var fragment : fragments) FRNetwork.INSTANCE.sendPlayer(player, fragment);
        }
    }

    /** What a member's snapshot depends on besides the team; members with the same key share one. */
    private record SnapshotKey(boolean creative, KnowledgeInfoLocks.Mode infoLockMode, boolean editing) {
    }

    public enum Status {
        REJECTED,
        UNKNOWN_RESULT,
        UNKNOWN_PROFILE,
        ACQUIRED,
        ALREADY_ACQUIRED,
        FABRICATED,
        REVOKED,
        NOT_ACQUIRED,
        PHYSICAL_RESULT_NOT_REVOCABLE
    }

    public record GrantResult(Status status, ResourceLocation resultId,
                              UpgradePrototypeItem.Identity prototype) {
        public boolean succeeded() {
            return status == Status.ACQUIRED || status == Status.ALREADY_ACQUIRED || status == Status.FABRICATED;
        }
    }

    public record RevokeResult(Status status, ResourceLocation resultId,
                               Set<ResearchResult.ResultType> revokedTypes) {
        public RevokeResult {
            revokedTypes = Set.copyOf(revokedTypes);
        }

        public boolean succeeded() {
            return status == Status.REVOKED || status == Status.NOT_ACQUIRED;
        }
    }

    public record ResultInfo(UUID teamId, ResourceLocation resultId,
                             Optional<ResourceLocation> topicId,
                             Optional<ResearchResult> definition,
                             Set<ResearchResult.ResultType> acquiredTypes,
                             OptionalInt profileRevision) {
        public ResultInfo {
            acquiredTypes = Set.copyOf(acquiredTypes);
        }

        public boolean exists() {
            return definition.isPresent() || !acquiredTypes.isEmpty();
        }

        public boolean orphan() {
            return definition.isEmpty() && !acquiredTypes.isEmpty();
        }
    }
}
