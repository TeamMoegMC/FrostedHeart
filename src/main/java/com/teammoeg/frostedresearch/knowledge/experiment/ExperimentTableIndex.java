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

import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 运行时的队伍实验台索引：每张选用了实验的已加载实验台一条，外加所有已开工的实验，后者来自队伍的运行记录
 * （{@link TeamExperimentData}），区块卸载后照样在。研究所据此安排实验操作岗位，札记和实验台列表据此显示
 * 「在另一张实验台运行中」，空间互斥据此判断。条目在实验台或运行记录变化时更新，岗位相关字段变化时发出 {@link PostChanged}。
 * <p>
 * The runtime index of a team's experiment tables: one entry per loaded table with a chosen experiment, plus every
 * started run from the team's records ({@link TeamExperimentData}), which stay while their chunks are unloaded. The
 * institute staffs experiment posts from it, the journal and table lists show where each experiment runs, and the
 * space check finds started runs here. Entries change with the table or the run; a change to the post fires
 * {@link PostChanged}.
 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = com.teammoeg.frostedresearch.FRMain.MODID)
public final class ExperimentTableIndex {
    private static final Map<UUID, Map<Key, Entry>> TEAMS = new ConcurrentHashMap<>();

    /** Server-thread membership for a clock. A step can remove or add tables while traversing its snapshot. */
    static final class ActiveTables {
        private final Map<Key, UUID> owners = new java.util.LinkedHashMap<>();
        private List<Map.Entry<Key, UUID>> snapshot = List.of();

        void put(Key key, UUID owner) {
            if (!owner.equals(owners.put(key, owner))) snapshot = null;
        }
        void remove(Key key) {
            if (owners.remove(key) != null) snapshot = null;
        }
        void clear() {
            owners.clear();
            snapshot = List.of();
        }
        boolean isEmpty() { return owners.isEmpty(); }
        boolean contains(Key key) { return owners.containsKey(key); }
        List<Map.Entry<Key, UUID>> entries() {
            if (snapshot == null) snapshot = owners.entrySet().stream().map(Map.Entry::copyOf).toList();
            return snapshot;
        }
    }

    private ExperimentTableIndex() {
    }

    public record Key(ResourceKey<Level> dimension, BlockPos pos) {
    }

    /**
     * 一张实验台的现状。 / One table as it stands.
     *
     * @param box         实验的场地方框，没有场地为空 / the experiment's site box, if it has one
     * @param researchers 岗位需求，不需要研究员为空 / the post's need, if the experiment asks for researchers
     * @param reason      暂停或未就绪的原因行键，没有为空 / the key of the line holding it back, or empty
     * @param syncTime    记录进度时的游戏刻，供客户端推算 / game time the progress was taken at, for client estimates
     * @param preparing   研究员正在布置这张实验台的实验空间 / researchers are preparing this table's site
     */
    public record Entry(ResourceKey<Level> dimension, BlockPos pos, UUID run, String requirement,
                        ExperimentTableBlockEntity.Status status, int progress, int duration, String reason,
                        Optional<ExperimentSite.Box> box, Optional<ProjectRequirement.Researchers> researchers,
                        long syncTime, boolean preparing) {
        public Entry(ResourceKey<Level> dimension, BlockPos pos, UUID run, String requirement,
                     ExperimentTableBlockEntity.Status status, int progress, int duration, String reason,
                     Optional<ExperimentSite.Box> box, Optional<ProjectRequirement.Researchers> researchers, long syncTime) {
            this(dimension, pos, run, requirement, status, progress, duration, reason, box, researchers, syncTime, false);
        }

        public Key key() {
            return new Key(dimension, pos);
        }

        /**
         * Whether the experiment has started.
         */
        public boolean started() {
            return status == ExperimentTableBlockEntity.Status.RUNNING || status == ExperimentTableBlockEntity.Status.PAUSED;
        }

        /**
         * Whether the post's researchers stand in the site during their shift: the experiment runs, or they prepare it.
         */
        public boolean onSite() {
            return started() || preparing;
        }

        /** Journal changes which need a snapshot even when progress alone can be extrapolated. */
        boolean sameJournalState(Entry other) {
            return other != null && status == other.status && Objects.equals(reason, other.reason)
                    && Objects.equals(run, other.run) && Objects.equals(requirement, other.requirement);
        }

        /**
         * Whether two entries ask the institute for the same thing.
         */
        boolean samePost(Entry other) {
            return other != null && Objects.equals(run, other.run) && requirement.equals(other.requirement)
                    && researchers.equals(other.researchers) && box.equals(other.box) && onSite() == other.onSite();
        }
    }

    /**
     * 实验岗位需求变化：挂出、撤下、开始或结束运行。城镇研究所监听它立即重排岗位。
     * An experiment post changed: posted, withdrawn, started or stopped. The town institute re-staffs on it.
     */
    public static class PostChanged extends Event {
        private final UUID team;
        private final Key table;
        private final Optional<Entry> post;

        public PostChanged(UUID team, Key table, Optional<Entry> post) {
            this.team = team;
            this.table = table;
            this.post = post;
        }

        public UUID team() {
            return team;
        }

        public Key table() {
            return table;
        }

        /**
         * The table's entry now, empty when it no longer asks for researchers.
         */
        public Optional<Entry> post() {
            return post;
        }
    }

    /**
     * Records a table's state, firing a post change when what it asks of the institute changed.
     */
    public static void update(UUID team, Entry entry) {
        Entry before = TEAMS.computeIfAbsent(team, id -> new ConcurrentHashMap<>()).put(entry.key(), entry);
        boolean posted = entry.researchers().isPresent(), wasPosted = before != null && before.researchers().isPresent();
        if ((posted || wasPosted) && !entry.samePost(before))
            MinecraftForge.EVENT_BUS.post(new PostChanged(team, entry.key(), posted ? Optional.of(entry) : Optional.empty()));
    }

    /**
     * 服务器启动时放回保存的运行记录，不发岗位事件：研究所的岗位已随建筑数据保存。
     * Puts back a saved run when the server starts, without a post event: the institute saved its posts itself.
     */
    public static void restore(UUID team, Entry entry) {
        TEAMS.computeIfAbsent(team, id -> new ConcurrentHashMap<>()).put(entry.key(), entry);
    }

    /**
     * Forgets a table that lost its experiment or was removed. A table with a started run keeps its entry when its
     * chunk unloads, since the run goes on.
     */
    public static void remove(UUID team, Key key) {
        Map<Key, Entry> tables = TEAMS.get(team);
        Entry before = tables == null ? null : tables.remove(key);
        if (before != null && before.researchers().isPresent())
            MinecraftForge.EVENT_BUS.post(new PostChanged(team, key, Optional.empty()));
    }

    public static Collection<Entry> tables(UUID team) {
        Map<Key, Entry> tables = TEAMS.get(team);
        return tables == null ? List.of() : List.copyOf(tables.values());
    }

    public static Optional<Entry> table(UUID team, Key key) {
        Map<Key, Entry> tables = TEAMS.get(team);
        return tables == null ? Optional.empty() : Optional.ofNullable(tables.get(key));
    }

    /**
     * Teams with at least one indexed table.
     */
    public static java.util.Set<UUID> teams() {
        return java.util.Set.copyOf(TEAMS.keySet());
    }

    /**
     * Posts asking for researchers. Drawing desks compete for the same staff but never occupy an experiment site.
     */
    public static List<Entry> posts(UUID team) {
        return java.util.stream.Stream.concat(
                tables(team).stream().filter(entry -> entry.researchers().isPresent()),
                DeskAssignments.jobs(team).stream().map(DeskAssignments.Job::post)).toList();
    }

    /** Drops everything when the server stops; tables register again as they load. */
    /**
     * 世界里某处有实验桌变了：通知方框覆盖它（含边上 {@code margin} 格）的实验台立刻重查，界面与提示面板马上更新。
     * A bench changed somewhere: every table whose box covers it (or lies within {@code margin} blocks) checks again at
     * once, so screens and previews react without waiting for the next check. Only loaded tables are told.
     */
    public static void nudge(Level level, BlockPos pos, int margin) {
        for (Map<Key, Entry> tables : TEAMS.values())
            for (Entry entry : tables.values()) {
                if (entry.dimension() != level.dimension() || entry.box().isEmpty() || !entry.box().get().near(pos, margin))
                    continue;
                if (level.isLoaded(entry.pos()) && level.getBlockEntity(entry.pos()) instanceof ExperimentTableBlockEntity table)
                    table.benchesChanged();
            }
    }

    /**
     * 与给定方框重叠、实验已开始的其他实验台，不分队伍。进行中的实验空间不许重叠。
     * Other tables of any team, in the same dimension, whose started run's box overlaps the given box: a running
     * experiment's space is its own until the run ends, its table loaded or not.
     */
    public static List<Entry> occupying(ResourceKey<Level> dimension, ExperimentSite.Box box, BlockPos self) {
        List<Entry> out = new java.util.ArrayList<>();
        for (Map<Key, Entry> tables : TEAMS.values())
            for (Entry entry : tables.values())
                if (entry.dimension() == dimension && !entry.pos().equals(self) && entry.onSite() && entry.box().isPresent()
                        && entry.box().get().intersects(box)) out.add(entry);
        out.sort(java.util.Comparator.comparingDouble(entry -> entry.pos().distSqr(box.table())));
        return out;
    }

    public static void clear() {
        TEAMS.clear();
    }

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        clear();
    }
}
