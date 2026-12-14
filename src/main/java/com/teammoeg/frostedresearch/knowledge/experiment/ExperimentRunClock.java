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
package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.chorda.ChordaNetwork;
import com.teammoeg.chorda.client.popup.DisplayPopupPacket;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 已开工实验的计时：每条运行记录每 {@link ExperimentTableBlockEntity#CHECK_INTERVAL} 刻推进一次，与实验台区块是否加载无关。
 * <ul>
 *   <li>研究待机时暂停，进度和实验桌都保留；待机期间需求不算开放，所以先判断。</li>
 *   <li>需求已失效（阶段推进、研究结束、定义重载）时不计入，待实验台解锁。</li>
 *   <li>实验台报告世界被改动（{@link ExperimentRun#hold()}）、需要的研究员不在岗时暂停。</li>
 *   <li>其余时候按游戏时间累计；到时长就结算知识、通知全队，用掉材料与放产物等实验台落地。</li>
 * </ul>
 * 服务器停机不计时；睡觉跳过的夜晚游戏时间不走，也不计。研究员是否上工按当时的昼夜判断，在场与否结果相同。
 * <p>
 * The clock of started experiments. Every run advances each {@link ExperimentTableBlockEntity#CHECK_INTERVAL} ticks
 * whether or not its table is loaded: standby research pauses it with everything kept, and is asked first since a
 * standby requirement is not open; a requirement no longer needed releases the run; a change to the world the table
 * reported ({@link ExperimentRun#hold()}) or researchers not at work pause it; otherwise it adds the elapsed game time. A finished run is settled with the team's knowledge and announced, while using up materials
 * and putting out products waits for the table. A stopped server and a night slept through add nothing, and whether
 * researchers work follows the time of day as it does with players around.
 */
@Mod.EventBusSubscriber(modid = FRMain.MODID)
public final class ExperimentRunClock {
    /** Tables with a run, across teams, and the team holder each belongs to. */
    private static final ExperimentTableIndex.ActiveTables ACTIVE = new ExperimentTableIndex.ActiveTables();

    private ExperimentRunClock() {
    }

    private static TeamExperimentData data(TeamDataHolder team) {
        return team.getData(FRSpecialDataTypes.EXPERIMENTS);
    }

    /** The team's run on a table, if one has started there. */
    public static Optional<ExperimentRun> find(TeamDataHolder team, ExperimentTableIndex.Key table) {
        return data(team).get(table);
    }

    /** The team's runs, for commands and tests. */
    public static Collection<ExperimentRun> runs(TeamDataHolder team) {
        return data(team).runs();
    }

    /**
     * 作弊模式下跳过等待：这项研究任务所有计时中的实验立即走完时间，照常结算材料、产物与研究进度。泵、试烧小炉等装置实验按自己的
     * 测量推进，不跳过。返回跳过的实验数。调用方负责检查权限。
     * <p>
     * Cheat-mode skip: every timed run of this research task finishes its time at once and settles as usual, using up
     * materials and counting toward the research. Rig experiments (pumps, trial kilns) follow their own measurements and
     * are not skipped. Returns how many runs were finished; callers check permissions.
     */
    public static int skip(MinecraftServer server, TeamDataHolder team, UUID researchRun, String requirement) {
        if (team == null || researchRun == null) return 0;
        int skipped = 0;
        for (var run : List.copyOf(data(team).runs())) {
            if (!run.run.equals(researchRun) || !run.requirement.equals(requirement) || run.outcome != ExperimentRun.Outcome.NONE
                    || run.rig.isPresent()) continue;
            ServerLevel level = server.getLevel(run.dimension());
            if (level == null) continue;
            run.progress = run.duration;
            run.syncTime = level.getGameTime();
            data(team).changed();
            step(level, team, run);
            skipped++;
        }
        return skipped;
    }

    /** Take over or give back this team's selected device, retaining measured water, heat and work. */
    public static void handOver(ServerPlayer player, BlockPos table, UUID session, BlockPos device) {
        var team = CTeamDataManager.get(player);
        var level = player.serverLevel();
        if (team == null) return;
        var key = new ExperimentTableIndex.Key(level.dimension(), table);
        var run = find(team, key).orElse(null);
        if (run == null || !run.session.equals(session) || run.outcome != ExperimentRun.Outcome.NONE || run.rig.isEmpty()) return;
        var service = KnowledgeService.forTeam(team, level.getGameTime());
        if (service.standby(run.run) || service.experimentRequirement(run.run, run.requirement).isEmpty()) return;
        if (!run.rig.get().manual()) step(level, team, run);
        if (run.outcome != ExperimentRun.Outcome.NONE || !run.rig.get().handOver(level, team, run, device)) return;
        boolean manual = run.rig.get().manual();
        run.reason = manual ? "rig_manual" : "";
        run.status = manual ? ExperimentTableBlockEntity.Status.PAUSED : ExperimentTableBlockEntity.Status.RUNNING;
        run.syncTime = level.getGameTime();
        changed(team);
        publish(team, run);
        table(level, run).ifPresent(t -> t.mirror(run, false));
        player.displayClientMessage(Component.translatable("message.frostedresearch.experiment." + (manual ? "manual" : "staffed")), true);
    }

    /** Records a run that has just started, or a table's own run that had no record. */
    static void begin(TeamDataHolder team, ExperimentRun run) {
        data(team).put(run);
        activate(team, run);
    }

    static void activate(TeamDataHolder team, ExperimentRun run) {
        ACTIVE.put(run.key(), team.getId());
        publish(team, run);
    }

    /** Forgets a table's run once it was settled, stopped or broken; the table publishes its own state afterwards. */
    static void end(TeamDataHolder team, ExperimentTableIndex.Key table) {
        data(team).remove(table);
        ACTIVE.remove(table);
    }

    /** A run changed in place, for the next save. */
    static void changed(TeamDataHolder team) {
        data(team).changed();
    }

    /**
     * 管理命令：忘掉队伍的运行记录（{@code only} 为空时全部）。仍然存在的实验台下次加载时按自己的状态重建记录。
     * For the administration command: forgets the team's runs, or the one on {@code only}. A table that still exists
     * records its own run again when it next loads. Returns how many were forgotten.
     */
    public static int clear(TeamDataHolder team, Optional<ExperimentTableIndex.Key> only) {
        int removed = 0;
        for (ExperimentRun run : data(team).runs()) {
            if (only.isPresent() && !only.get().equals(run.key())) continue;
            if (run.rig.isPresent()) {
                var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
                var level = server == null ? null : server.getLevel(run.dimension);
                if (level == null) continue;
                if (run.outcome == ExperimentRun.Outcome.NONE) {
                    run.rig.get().cancel(level, team, run);
                    conclude(level, team, run, ExperimentRun.Outcome.RELEASE, "unavailable");
                }
                removed++;
                continue;
            }
            end(team, run.key());
            ExperimentTableIndex.remove(team.getId(), run.key());
            removed++;
        }
        if (removed > 0) TeamResearchService.sync(team);
        return removed;
    }

    /** Called once per server tick, before the knowledge snapshots go out. */
    public static void tick(MinecraftServer server) {
        if (ACTIVE.isEmpty() || CTeamDataManager.INSTANCE == null) return;
        for (var entry : ACTIVE.entries()) {
            var table = entry.getKey();
            ServerLevel level = server.getLevel(table.dimension());
            if (level == null || (level.getGameTime() + phase(table.pos())) % ExperimentTableBlockEntity.CHECK_INTERVAL != 0) continue;
            TeamDataHolder team = CTeamDataManager.INSTANCE.get(entry.getValue());
            ExperimentRun run = team == null ? null : data(team).get(table).orElse(null);
            if (run == null) {
                ACTIVE.remove(table);
                continue;
            }
            step(level, team, run);
        }
    }

    private static void step(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        if (run.outcome != ExperimentRun.Outcome.NONE) {
            // A loaded table whose benches were still loading settles as soon as they are there.
            if (run.rig.isPresent() && !run.rig.get().land(level, team, run)) return;
            var loaded = table(level, run);
            if (loaded.isPresent() && loaded.get().benchesLoaded()) loaded.get().applyOutcome(run);
            else if (run.rig.isPresent() && loaded.isEmpty() && level.hasChunkAt(run.pos)
                    && (!(level.getBlockEntity(run.pos) instanceof ExperimentTableBlockEntity t) || !t.tableId().equals(run.tableId)
                        || !run.session.equals(t.selection()))) {
                end(team, run.key());
                ExperimentTableIndex.remove(team.getId(), run.key());
            }
            return;
        }
        run.rig.ifPresent(rig -> rig.observeManualFurnace(level, run));
        long now = level.getGameTime();
        KnowledgeService service = KnowledgeService.forTeam(team, now);
        ProjectRequirement definition = null;
        String reason;
        // A standby run keeps its progress and benches until its research needs it again; its requirement is not
        // open meanwhile, so it must not read as no longer needed.
        if (service.standby(run.run)) reason = "standby";
        else {
            definition = service.experimentRequirement(run.run, run.requirement).orElse(null);
            if (definition == null) {
                run.rig.ifPresent(rig -> rig.cancel(level, team, run));
                notifyTeam(team, Component.translatable("message.frostedresearch.experiment.cancelled", position(run.pos)), false);
                conclude(level, team, run, ExperimentRun.Outcome.RELEASE, "unavailable");
                return;
            }
            run.duration = run.rig.map(ResearchRig::duration).orElseGet(definition::duration);
            run.researchers = run.staffed ? Optional.of(ExperimentPreparation.crew(definition)) : definition.space().researchers();
            if (run.rig.isPresent() && run.rig.get().manual()) reason = "rig_manual";
            else if (!run.hold.isEmpty()) reason = run.hold;
            else reason = run.researchers.map(need -> ExperimentStaffing.status(team, level, run.pos, need, false))
                    .map(ExperimentStaffing.Status::reason).orElse("");
        }
        int previousProgress = run.progress;
        if (reason.isEmpty() && run.rig.isPresent()) {
            var rig = run.rig.get();
            int ticks = run.status == ExperimentTableBlockEntity.Status.RUNNING
                    ? (int)Math.min(ExperimentTableBlockEntity.CHECK_INTERVAL, Math.max(0, now - run.syncTime)) : 0;
            reason = rig.advance(level, team, run, definition, ticks);
            if (reason.equals("unavailable")) {
                rig.cancel(level, team, run);
                conclude(level, team, run, ExperimentRun.Outcome.RELEASE, reason);
                return;
            }
        }
        var rig = run.rig.orElse(null);
        boolean withoutCrew = rig != null && reason.startsWith("researchers.");
        boolean burned = withoutCrew && rig.burnLoaded(level, team, run);
        boolean waitForCrew = withoutCrew && rig.awaitingInspection(run);
        if (!burned && run.progress == previousProgress && !reason.isEmpty() && (run.progress < run.duration || waitForCrew)
                && run.status == ExperimentTableBlockEntity.Status.PAUSED && reason.equals(run.reason)) {
            if (reason.equals("rig_manual")) table(level, run).filter(t -> t.targetMb() > 0 && t.deliveredMb() != run.rig.orElseThrow().deliveredMb())
                    .ifPresent(t -> t.mirror(run, false));
            return;
        }
        run.status = reason.isEmpty() ? ExperimentTableBlockEntity.Status.RUNNING : ExperimentTableBlockEntity.Status.PAUSED;
        run.reason = reason;
        if (reason.isEmpty() && run.rig.isEmpty()) run.progress = Math.min(run.duration, run.progress + ExperimentTableBlockEntity.CHECK_INTERVAL);
        run.syncTime = now;
        data(team).changed();
        if (definition != null && run.progress >= run.duration && !waitForCrew) {
            settle(level, team, service, run, definition);
            return;
        }
        publish(team, run);
        table(level, run).ifPresent(table -> table.mirror(run, true));
    }

    private static void settle(ServerLevel level, TeamDataHolder team, KnowledgeService service, ExperimentRun run, ProjectRequirement definition) {
        if (run.rig.isPresent() && !run.rig.get().assembly()) {
            var rig = run.rig.get();
            boolean counted = rig.submit(level, service, run, definition);
            if (counted) notifyTeam(team, Component.translatable("message.frostedresearch.experiment.completed", Component.translatable(definition.title()), position(run.pos)), true);
            conclude(level, team, run, counted ? ExperimentRun.Outcome.SETTLE : ExperimentRun.Outcome.RELEASE, counted ? "completed" : "unavailable");
            return;
        }
        var result = service.settleExperiment(run.run, run.requirement);
        if (!result.progress().succeeded()) {
            // Another table finished the last run first, or the research moved on: nothing is used up.
            conclude(level, team, run, ExperimentRun.Outcome.RELEASE, "unavailable");
            return;
        }
        var review = result.reviewObjective();
        notifyTeam(team, review.<Component>map(Component::translatable).orElseGet(() -> Component.translatable(
                "message.frostedresearch.experiment.completed", Component.translatable(definition.title()), position(run.pos))), true);
        conclude(level, team, run, ExperimentRun.Outcome.SETTLE,
                review.map(objective -> ExperimentTableBlockEntity.REVIEW_PREFIX + objective).orElse("completed"));
    }

    /**
     * 写下结果交给实验台：台子和实验桌都已加载时当场落地，否则等它加载。离开期间完成的实验，台子上会说明。
     * Leaves the outcome to the table: carried out at once while the table and its benches are loaded, otherwise
     * when they load. A run that finished with nobody around says so on the table.
     */
    private static void conclude(ServerLevel level, TeamDataHolder team, ExperimentRun run, ExperimentRun.Outcome outcome, String message) {
        var table = table(level, run);
        run.outcome = outcome;
        run.message = table.isEmpty() && message.equals("completed") ? "completed_away" : message;
        run.status = ExperimentTableBlockEntity.Status.PAUSED;
        run.reason = "settling";
        data(team).changed();
        if (table.isPresent() && table.get().benchesLoaded() && run.rig.map(rig -> rig.land(level, team, run)).orElse(true)) table.get().applyOutcome(run);
        else publish(team, run);
    }

    /** Puts the run in the index, and tells the team's journal when its state, not just its progress, changed. */
    static void publish(TeamDataHolder team, ExperimentRun run) {
        var entry = run.entry();
        var before = ExperimentTableIndex.table(team.getId(), run.key()).orElse(null);
        ExperimentTableIndex.update(team.getId(), entry);
        if (entry.sameJournalState(before)) return;
        TeamResearchService.sync(team);
    }

    /** The run's table when it is loaded and still the one holding the run. */
    static Optional<ExperimentTableBlockEntity> table(ServerLevel level, ExperimentRun run) {
        if (!level.isLoaded(run.pos) || !(level.getBlockEntity(run.pos) instanceof ExperimentTableBlockEntity table)) return Optional.empty();
        return table.owns(run) ? Optional.of(table) : Optional.empty();
    }

    /** Spreads the checks over the second the same way the tables do, so a table and its run check on one tick. */
    static int phase(BlockPos pos) {
        return Math.floorMod(pos.hashCode(), ExperimentTableBlockEntity.CHECK_INTERVAL);
    }

    /** Pops the message up for every online teammate, and with {@code chat} also leaves it in their chat. */
    static void notifyTeam(TeamDataHolder team, Component message, boolean chat) {
        for (ServerPlayer player : team.getOnlineMembers()) {
            ChordaNetwork.INSTANCE.sendPlayer(player, new DisplayPopupPacket(message, 4000));
            if (chat) player.sendSystemMessage(message);
        }
    }

    static Component position(BlockPos pos) {
        return Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ());
    }

    /** Every team's runs come back with the saved team data, before any table ticks. */
    @SubscribeEvent
    public static void started(ServerStartedEvent event) {
        ACTIVE.clear();
        if (CTeamDataManager.INSTANCE == null) return;
        CTeamDataManager.INSTANCE.forAllData(FRSpecialDataTypes.EXPERIMENTS, (data, holder) -> {
            for (ExperimentRun run : data.runs()) {
                ACTIVE.put(run.key(), holder.getId());
                ExperimentTableIndex.restore(holder.getId(), run.entry());
            }
        });
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}
