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

import com.mojang.serialization.Codec;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Tier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 一张实验台正在进行的研究员布置，存在队伍数据里。研究员按 {@link ExperimentSitePlan.Unit} 逐个干活，只在上工时间计时，
 * 区块不加载也照样进行：区块加载时当场放下，否则先从镇仓领料，记在 {@link #pending} 里，等区块加载时放下。
 * 领不到的、放不下的记进 {@link #shortfalls}，结束时连同研究员做不到的条件一起写进 Tip。
 * <p>
 * One table's site preparation in progress, kept in the team's data. Researchers work through the
 * {@link ExperimentSitePlan.Unit}s on their shift, loaded or not: a loaded site gets each block at once, otherwise the
 * stock is taken now and kept in {@link #pending} until the chunk loads. What could not be had or put down goes to
 * {@link #shortfalls}; at the end it goes into a tip with the conditions researchers cannot meet.
 */
public final class ExperimentPreparation {
    public static final Codec<ExperimentPreparation> CODEC = CompoundTag.CODEC.xmap(ExperimentPreparation::read, ExperimentPreparation::write);

    /**
     * 已领、还没放下的东西。 / Stock taken for a unit and not yet put down.
     */
    public record Pending(int unit, ItemStack stack) {
    }

    /**
     * 一项缺口：缺什么、缺多少。{@code kind} 为 {@code building_block}、{@code door}、{@code bench}、{@code block}（附方框要求
     * 的序号）、{@code item}（附材料序号）或 {@code blocked}（格子被别的东西占着）。
     * A shortfall: what was missing and how many. {@code index} is the space block's or material's index, else -1.
     */
    public record Shortfall(String kind, int index, int count) {
    }

    /**
     * 布置结束后给发起玩家的消息，玩家不在线时存着，下次登录时发出。
     * The word a finished or stopped preparation leaves for the player who asked, kept until they are online.
     *
     * @param kind  {@code ready}、{@code partial}，或 {@code stopped.} 加原因 / {@code ready}, {@code partial}, or
     *              {@code stopped.} and why
     * @param title 实验名的翻译键 / the experiment title's translation key
     * @param lines 还需要玩家处理的 / what is left for the player
     */
    public record Notice(UUID player, String kind, String title, BlockPos pos, List<Line> lines) {
        public Notice {
            pos = pos.immutable();
            lines = List.copyOf(lines);
        }

        CompoundTag write() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("player", player);
            tag.putString("kind", kind);
            tag.putString("title", title);
            tag.putLong("pos", pos.asLong());
            tag.put("lines", new ExperimentReport(lines).write());
            return tag;
        }

        static Notice read(CompoundTag tag) {
            return new Notice(tag.hasUUID("player") ? tag.getUUID("player") : new UUID(0, 0), tag.getString("kind"),
                    tag.getString("title"), BlockPos.of(tag.getLong("pos")), ExperimentReport.read(tag.getCompound("lines")).lines());
        }
    }

    public static final Codec<Notice> NOTICE_CODEC = CompoundTag.CODEC.xmap(Notice::read, Notice::write);

    final ResourceKey<Level> dimension;
    final BlockPos pos;
    final UUID tableId, run, requester;
    final String requirement;
    /** The experiment title's translation key, for a tip written after the requirement is gone. */
    final String title;
    /** The experiment's site box, so the index entry stands without the definition after a restart. */
    final Optional<ExperimentSite.Box> box;
    /** The post the institute fills while researchers prepare the table, see {@link #crew}. */
    final ProjectRequirement.Researchers crew;
    final List<ExperimentSitePlan.Unit> units;
    /** The failing conditions researchers cannot meet, as the plan found them. */
    final ExperimentReport manual;
    /** A player's authorization follows the same batch through construction and operation. */
    UUID authorization;
    /** Only a controlled apparatus needs a copy of its materialized site plan at handoff. */
    boolean surveyed;
    /** Only cells confirmed on an actual chunk departure can be adopted while construction is still in progress. */
    final java.util.Map<BlockPos, CompoundTag> departedDevices = new java.util.HashMap<>();
    Direction orientation = Direction.NORTH;
    int cursor, work, done;
    final List<Pending> pending;
    final List<Shortfall> shortfalls;
    /** Why the work is held up, a researcher state or {@code standby}; empty while researchers work. */
    String reason;
    /** Every unit has been worked through; what is pending still waits for the chunk. */
    boolean finished;
    /**
     * 最近用的建材：仓库里还有就接着用它，一面墙不会东一块西一块。 / The building block used last: while the warehouse has it
     * the next floor and wall cells take it too, so a wall comes out of one material.
     */
    ItemStack building = ItemStack.EMPTY;
    /** Ticks in a row a pending unit waited for someone standing in its cell; not saved. */
    transient int stalled;
    /** Resume the bounded landing pass here. Pending items retain their original order in storage. */
    transient int landingCursor;
    transient boolean passWaited;
    private Optional<net.minecraft.resources.ResourceLocation> blastPrototype = Optional.empty();
    /** The chunks the site and its shell lie in, worked out once; not saved. */
    private transient long[] chunks;

    ExperimentPreparation(ResourceKey<Level> dimension, BlockPos pos, UUID tableId, UUID run, String requirement, UUID requester,
                          String title, Optional<ExperimentSite.Box> box, ProjectRequirement.Researchers crew,
                          List<ExperimentSitePlan.Unit> units, ExperimentReport manual, int cursor, int work, int done,
                          List<Pending> pending, List<Shortfall> shortfalls, String reason, boolean finished) {
        this.dimension = dimension;
        this.pos = pos.immutable();
        this.tableId = tableId;
        this.run = run;
        this.requirement = requirement;
        this.requester = requester;
        this.title = title;
        this.box = box;
        this.crew = crew;
        this.units = List.copyOf(units);
        this.manual = manual;
        this.cursor = cursor;
        this.work = work;
        this.done = done;
        this.pending = new ArrayList<>(pending);
        this.shortfalls = new ArrayList<>(shortfalls);
        this.reason = reason;
        this.finished = finished;
    }

    static ExperimentPreparation start(ResourceKey<Level> dimension, BlockPos pos, UUID tableId, UUID run, String requirement,
                                       UUID requester, ProjectRequirement definition, ExperimentSitePlan.Plan plan) {
        var preparation = new ExperimentPreparation(dimension, pos, tableId, run, requirement, requester, definition.title(),
                definition.space().site().map(site -> ExperimentSite.Box.of(pos, site)), crew(definition), plan.units(),
                new ExperimentReport(plan.manual()), 0, 0, 0, List.of(), List.of(), "", false);
        preparation.blastPrototype = definition.apparatus().flatMap(ProjectRequirement.Apparatus::blastPrototypeItem);
        return preparation;
    }

    boolean matchesPrototype(ProjectRequirement definition) {
        return blastPrototype.equals(definition.apparatus().flatMap(ProjectRequirement.Apparatus::blastPrototypeItem));
    }

    public ExperimentTableIndex.Key key() {
        return new ExperimentTableIndex.Key(dimension, pos);
    }

    public BlockPos pos() {
        return pos;
    }

    public UUID tableId() {
        return tableId;
    }

    public UUID run() {
        return run;
    }

    public String requirement() {
        return requirement;
    }

    public UUID requester() {
        return requester;
    }

    public String title() {
        return title;
    }

    public List<ExperimentSitePlan.Unit> units() {
        return units;
    }

    public int cursor() {
        return cursor;
    }

    /** Units worked through so far, whether put down, already in place, pending or short. */
    public int done() {
        return done;
    }

    public int total() {
        return units.size();
    }

    public List<Pending> pending() {
        return List.copyOf(pending);
    }

    public List<Shortfall> shortfalls() {
        return List.copyOf(shortfalls);
    }

    public ExperimentReport manual() {
        return manual;
    }

    public String reason() {
        return reason;
    }

    public boolean finished() {
        return finished;
    }

    public Optional<ExperimentSite.Box> box() {
        return box;
    }

    /**
     * 场地连同外壳所在的区块是否都已加载：都加载时研究员当场放下，否则先领料、等加载时放。
     * Whether every chunk of the site and its shell is loaded: researchers put things down at once then, and otherwise
     * take the stock and put it down once it loads.
     */
    boolean siteLoaded(Level level) {
        if (chunks == null) {
            int minX = pos.getX(), maxX = minX, minZ = pos.getZ(), maxZ = minZ;
            for (var unit : units) {
                minX = Math.min(minX, unit.pos().getX());
                maxX = Math.max(maxX, unit.pos().getX());
                minZ = Math.min(minZ, unit.pos().getZ());
                maxZ = Math.max(maxZ, unit.pos().getZ());
            }
            if (box.isPresent()) {
                minX = Math.min(minX, box.get().minX() - 1);
                maxX = Math.max(maxX, box.get().maxX() + 1);
                minZ = Math.min(minZ, box.get().minZ() - 1);
                maxZ = Math.max(maxZ, box.get().maxZ() + 1);
            }
            List<Long> found = new ArrayList<>();
            for (int cx = minX >> 4; cx <= maxX >> 4; cx++)
                for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) found.add(net.minecraft.world.level.ChunkPos.asLong(cx, cz));
            chunks = found.stream().mapToLong(Long::longValue).toArray();
        }
        for (long chunk : chunks)
            if (!level.hasChunk(net.minecraft.world.level.ChunkPos.getX(chunk), net.minecraft.world.level.ChunkPos.getZ(chunk)))
                return false;
        return true;
    }

    /** Whether a bench is still to be put down, here or once the site loads. */
    boolean benchAhead() {
        for (int i = cursor; i < units.size(); i++) if (units.get(i).kind() == ExperimentSitePlan.Kind.BENCH) return true;
        for (var item : pending) if (units.get(item.unit()).kind() == ExperimentSitePlan.Kind.BENCH) return true;
        return false;
    }

    /**
     * 研究员接下来要放方块的格子：研究员站位时避开它们。
     * The cells blocks are still to go into, which researchers keep clear of when they take their places.
     */
    java.util.Set<BlockPos> ahead() {
        java.util.Set<BlockPos> cells = new java.util.HashSet<>();
        for (int i = cursor; i < units.size(); i++)
            if (units.get(i).kind() != ExperimentSitePlan.Kind.ITEM) cells.add(units.get(i).pos());
        for (var item : pending) {
            var unit = units.get(item.unit());
            if (unit.kind() != ExperimentSitePlan.Kind.ITEM) cells.add(unit.pos());
        }
        return cells;
    }

    /**
     * 缺口写成检查行，供实验台界面和 Tip 用。 / The shortfalls as checklist lines, for the table screen and the tip.
     */
    List<Line> shortfallLines(ProjectRequirement definition) {
        List<Line> lines = new ArrayList<>();
        for (var shortfall : shortfalls) {
            List<Arg> args = new ArrayList<>();
            String kind = shortfall.kind();
            if (kind.equals("apparatus") && definition.apparatus().isPresent() && shortfall.index() >= 0
                    && shortfall.index() < definition.apparatus().get().placements().size()) {
                args.add(Arg.item(definition.apparatus().get().placements().get(shortfall.index()).item()));
                kind = "item";
            } else if (kind.equals("block") && shortfall.index() >= 0 && shortfall.index() < definition.space().blocks().size())
                args.add(ExperimentSite.blockName(definition.space().blocks().get(shortfall.index())));
            else if ((kind.equals("item") || kind.equals("no_bench")) && shortfall.index() >= 0
                    && shortfall.index() < definition.materials().size())
                args.add(ExperimentBenches.name(definition.materials().get(shortfall.index())));
            else if (kind.equals("block") || kind.equals("item") || kind.equals("no_bench")) continue;
            args.add(Arg.text(shortfall.count()));
            lines.add(new Line("prepare.short." + kind, args, false, Tier.BASE));
        }
        return lines;
    }
    /** Adds to the shortfall of the same kind, so the tip lists each want once. */
    void shortOf(String kind, int index, int count) {
        if (count <= 0) return;
        for (int i = 0; i < shortfalls.size(); i++) {
            var known = shortfalls.get(i);
            if (known.kind().equals(kind) && known.index() == index) {
                shortfalls.set(i, new Shortfall(kind, index, known.count() + count));
                return;
            }
        }
        shortfalls.add(new Shortfall(kind, index, count));
    }

    /**
     * 布置期间这张实验台挂出的岗位：实验本身要研究员时沿用它的岗位，人员不必换；不要研究员时挂 1 人的岗位。
     * 无论岗位上有几人，只有 1 人进场布置，速度也不随人数变化（{@link ExperimentPreparations#HANDS}）。
     * <p>
     * The post the table puts up while it is prepared: the experiment's own post when it asks for researchers, so
     * nobody changes places, otherwise a post for one. However many hold it, one of them prepares the site, and the
     * pace does not depend on how many ({@link ExperimentPreparations#HANDS}).
     */
    static ProjectRequirement.Researchers crew(ProjectRequirement definition) {
        return definition.space().researchers()
                .map(need -> new ProjectRequirement.Researchers(Math.max(1, need.count()), need.education()))
                .orElse(ExperimentPreparations.HANDS);
    }

    CompoundTag write() {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", dimension.location().toString());
        tag.putLong("pos", pos.asLong());
        tag.putUUID("table_id", tableId);
        if (authorization != null) {
            tag.putUUID("authorization", authorization);
            tag.putBoolean("surveyed", surveyed);
            tag.putInt("orientation", orientation.get3DDataValue());
            if (!departedDevices.isEmpty()) {
                ListTag devices = new ListTag();
                departedDevices.forEach((pos, observation) -> {
                    CompoundTag entry = observation.copy();
                    entry.putLong("pos", pos.asLong());
                    devices.add(entry);
                });
                tag.put("surveyed_devices", devices);
            }
        }
        tag.putUUID("run", run);
        tag.putString("requirement", requirement);
        tag.putUUID("requester", requester);
        tag.putString("title", title);
        blastPrototype.ifPresent(item -> tag.putString("blast_prototype", item.toString()));
        box.ifPresent(value -> {
            tag.putInt("box_radius", value.radius());
            tag.putInt("box_height", value.height());
        });
        tag.putInt("crew_count", crew.count());
        tag.putInt("crew_education", crew.education());
        ListTag list = new ListTag();
        for (var unit : units) list.add(unit.write());
        tag.put("units", list);
        tag.put("manual", manual.write());
        tag.putInt("cursor", cursor);
        tag.putInt("work", work);
        tag.putInt("done", done);
        ListTag held = new ListTag();
        for (var item : pending) {
            CompoundTag entry = item.stack().save(new CompoundTag());
            entry.putInt("unit", item.unit());
            held.add(entry);
        }
        tag.put("pending", held);
        ListTag shorts = new ListTag();
        for (var shortfall : shortfalls) {
            CompoundTag entry = new CompoundTag();
            entry.putString("kind", shortfall.kind());
            entry.putInt("index", shortfall.index());
            entry.putInt("count", shortfall.count());
            shorts.add(entry);
        }
        tag.put("shortfalls", shorts);
        tag.putString("reason", reason);
        tag.putBoolean("finished", finished);
        if (!building.isEmpty()) tag.put("building", building.save(new CompoundTag()));
        return tag;
    }

    static ExperimentPreparation read(CompoundTag tag) {
        List<ExperimentSitePlan.Unit> units = new ArrayList<>();
        for (Tag raw : tag.getList("units", Tag.TAG_COMPOUND)) ExperimentSitePlan.Unit.read((CompoundTag) raw).ifPresent(units::add);
        List<Pending> pending = new ArrayList<>();
        for (Tag raw : tag.getList("pending", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            ItemStack stack = ItemStack.of(entry);
            if (!stack.isEmpty()) pending.add(new Pending(entry.getInt("unit"), stack));
        }
        List<Shortfall> shortfalls = new ArrayList<>();
        for (Tag raw : tag.getList("shortfalls", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) raw;
            shortfalls.add(new Shortfall(entry.getString("kind"), entry.getInt("index"), entry.getInt("count")));
        }
        UUID none = new UUID(0, 0);
        BlockPos pos = BlockPos.of(tag.getLong("pos"));
        Optional<ExperimentSite.Box> box = tag.contains("box_radius")
                ? Optional.of(new ExperimentSite.Box(pos, tag.getInt("box_radius"), tag.getInt("box_height"))) : Optional.empty();
        var crew = new ProjectRequirement.Researchers(Math.max(1, tag.contains("crew_count") ? tag.getInt("crew_count") : 1),
                tag.getInt("crew_education"));
        // Units past the list, from a damaged save, are dropped rather than read out of bounds.
        pending.removeIf(item -> item.unit() < 0 || item.unit() >= units.size());
        var read = new ExperimentPreparation(ResourceKey.create(Registries.DIMENSION, new ResourceLocation(tag.getString("dimension"))),
                pos, tag.hasUUID("table_id") ? tag.getUUID("table_id") : none,
                tag.hasUUID("run") ? tag.getUUID("run") : none, tag.getString("requirement"),
                tag.hasUUID("requester") ? tag.getUUID("requester") : none, tag.getString("title"), box, crew, units,
                ExperimentReport.read(tag.getCompound("manual")), Math.min(tag.getInt("cursor"), units.size()), tag.getInt("work"),
                Math.min(tag.getInt("done"), units.size()), pending, shortfalls, tag.getString("reason"), tag.getBoolean("finished"));
        if (tag.hasUUID("authorization")) {
            read.authorization = tag.getUUID("authorization");
            read.surveyed = tag.getBoolean("surveyed");
            read.orientation = Direction.from3DDataValue(tag.getInt("orientation"));
            for (var entry : tag.getList("surveyed_devices", Tag.TAG_COMPOUND)) {
                var device = (CompoundTag) entry;
                read.departedDevices.put(BlockPos.of(device.getLong("pos")), device);
            }
        }
        read.building = ItemStack.of(tag.getCompound("building"));
        read.blastPrototype = Optional.ofNullable(net.minecraft.resources.ResourceLocation.tryParse(tag.getString("blast_prototype")))
                .filter(item -> tag.contains("blast_prototype"));
        return read;
    }

    /**
     * 札记、研究所与空间互斥看到的这张实验台：准备中，研究员在场布置；进度按单元计。
     * The table as the journal, the institute and the space check see it while prepared: preparing, with researchers on
     * site; progress counts units.
     */
    ExperimentTableIndex.Entry entry() {
        return new ExperimentTableIndex.Entry(dimension, pos, run, requirement, ExperimentTableBlockEntity.Status.PREPARING,
                done, units.size(), reason.isEmpty() ? "preparing" : reason, box, Optional.of(crew), 0, true);
    }

    static Direction facing(BlockPos table, net.minecraft.world.phys.Vec3 player) {
        double dx = player.x - (table.getX() + 0.5), dz = player.z - (table.getZ() + 0.5);
        return Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST) : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
    }
}
