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

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Exposure;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Space;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Tier;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 实验场地：以实验台为中心的方框，以及对它的一次检查。检查只读世界、不保存状态，结果同时给实验台判定、
 * 给预览中的客户端画边界和问题格。
 * <p>
 * The experiment site: the box centred on the table and one check of it. A check only reads the world; its result
 * both decides the table's state and lets a previewing client draw the box and its problem cells.
 */
public final class ExperimentSite {
    /**
     * Leak and found-block positions a check keeps for drawing.
     */
    public static final int MAX_LEAKS = 16, MAX_FOUND = 64;
    private static final Direction[] FLOOD = Direction.values();

    private ExperimentSite() {
    }

    /**
     * 方框的位置：底面是实验台脚下那一层，内部从实验台所在层向上 {@code height} 层。
     * The box: its floor is the layer under the table and its interior the {@code height} layers from the table up.
     */
    public record Box(BlockPos table, int radius, int height) {
        public static Box of(BlockPos table, ProjectRequirement.Site site) {
            return new Box(table.immutable(), site.radius(), site.height());
        }

        public int size() {
            return radius * 2 + 1;
        }

        public int minX() {
            return table.getX() - radius;
        }

        public int maxX() {
            return table.getX() + radius;
        }

        public int minZ() {
            return table.getZ() - radius;
        }

        public int maxZ() {
            return table.getZ() + radius;
        }

        public int floorY() {
            return table.getY() - 1;
        }

        public int bottom() {
            return table.getY();
        }

        public int top() {
            return table.getY() + height - 1;
        }

        public boolean contains(BlockPos pos) {
            return pos.getX() >= minX() && pos.getX() <= maxX() && pos.getZ() >= minZ() && pos.getZ() <= maxZ()
                    && pos.getY() >= bottom() && pos.getY() <= top();
        }

        /**
         * Whether two boxes share a cell; the floor layers do not count, as no one works there.
         */
        public boolean intersects(Box other) {
            return minX() <= other.maxX() && other.minX() <= maxX() && minZ() <= other.maxZ() && other.minZ() <= maxZ()
                    && bottom() <= other.top() && other.bottom() <= top();
        }

        /**
         * Whether a position lies in the box or within {@code margin} blocks of it, the floor layer included.
         */
        public boolean near(BlockPos pos, int margin) {
            return pos.getX() >= minX() - margin && pos.getX() <= maxX() + margin && pos.getZ() >= minZ() - margin && pos.getZ() <= maxZ() + margin
                    && pos.getY() >= floorY() - margin && pos.getY() <= top() + 1 + margin;
        }

        /**
         * Index of a column in the box, for the cell bit sets.
         */
        public int column(int x, int z) {
            return (x - minX()) * size() + (z - minZ());
        }

        /**
         * The interior, the space a player and researchers stand in.
         */
        public AABB interior() {
            return new AABB(minX(), bottom(), minZ(), maxX() + 1, top() + 1, maxZ() + 1);
        }

        public CompoundTag write() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("table", table.asLong());
            tag.putInt("radius", radius);
            tag.putInt("height", height);
            return tag;
        }

        public static Box read(CompoundTag tag) {
            return new Box(BlockPos.of(tag.getLong("table")), tag.getInt("radius"), tag.getInt("height"));
        }
    }

    /**
     * 供绘制的格子：不平的地面列、被遮挡的列、漏风点和已找到的所需方块。
     * Cells for drawing: uneven floor columns, covered columns, leaks and found required blocks.
     */
    public record Cells(BitSet badFloor, BitSet covered, List<BlockPos> leaks, List<BlockPos> found) {
        public static final Cells EMPTY = new Cells(new BitSet(), new BitSet(), List.of(), List.of());

        public Cells {
            leaks = List.copyOf(leaks);
            found = List.copyOf(found);
        }

        public CompoundTag write() {
            CompoundTag tag = new CompoundTag();
            tag.putLongArray("bad_floor", badFloor.toLongArray());
            tag.putLongArray("covered", covered.toLongArray());
            tag.put("leaks", positions(leaks));
            tag.put("found", positions(found));
            return tag;
        }

        public static Cells read(CompoundTag tag) {
            return new Cells(BitSet.valueOf(tag.getLongArray("bad_floor")), BitSet.valueOf(tag.getLongArray("covered")),
                    positions(tag.get("leaks")), positions(tag.get("found")));
        }

        private static Tag positions(List<BlockPos> list) {
            return new LongArrayTag(list.stream().mapToLong(BlockPos::asLong).toArray());
        }

        private static List<BlockPos> positions(Tag tag) {
            List<BlockPos> list = new ArrayList<>();
            if (tag instanceof LongArrayTag array)
                for (long value : array.getAsLongArray()) list.add(BlockPos.of(value));
            return list;
        }
    }

    /**
     * 一次检查：方框（若有场地）、逐项结果、供绘制的格子、实验桌各自的用途，以及与它重叠、正在进行的其他实验的方框。
     * One check: the box when there is a site, the condition lines, the cells to draw, what each bench is for, and the
     * boxes of running experiments elsewhere that overlap it.
     */
    public record Scan(Optional<Box> box, List<Line> lines, Cells cells, List<ExperimentBenches.Mark> benches,
                       List<Box> occupied) {
        public static final Scan NONE = new Scan(Optional.empty(), List.of(), Cells.EMPTY);
        /**
         * At most this many overlapping boxes are drawn.
         */
        public static final int MAX_OCCUPIED = 4;

        public Scan {
            lines = List.copyOf(lines);
            benches = List.copyOf(benches);
            occupied = List.copyOf(occupied.subList(0, Math.min(occupied.size(), MAX_OCCUPIED)));
        }

        public Scan(Optional<Box> box, List<Line> lines, Cells cells) {
            this(box, lines, cells, List.of(), List.of());
        }

        /**
         * 换上实验空间是否被占用的结论：去掉旧的那一行，有重叠时在最前面加上新的一行。
         * The same check with a new verdict on whether running experiments hold the space: the old line goes, and an
         * overlap puts its line first.
         */
        public Scan withOccupied(List<Box> others, Optional<Line> line) {
            List<Line> kept = new ArrayList<>();
            line.ifPresent(kept::add);
            for (Line old : lines) if (!old.key().equals("site.occupied")) kept.add(old);
            return new Scan(box, kept, cells, benches, others);
        }

        /**
         * 换上一次实验桌分配：去掉旧的实验桌各行与标记，接上新的。
         * The same check with a new bench plan: the old bench lines and marks give way to the new ones.
         */
        public Scan withBenches(List<Line> benchLines, List<ExperimentBenches.Mark> marks) {
            List<Line> kept = new ArrayList<>();
            for (Line line : lines) if (!line.key().startsWith("bench.")) kept.add(line);
            kept.addAll(benchLines);
            return new Scan(box, kept, cells, marks, occupied);
        }

        public ExperimentReport.Tone tone() {
            return ExperimentReport.tone(lines);
        }

        public CompoundTag write() {
            CompoundTag tag = new CompoundTag();
            box.ifPresent(value -> tag.put("box", value.write()));
            tag.put("report", new ExperimentReport(lines).write());
            tag.put("cells", cells.write());
            if (!benches.isEmpty()) tag.put("benches", ExperimentBenches.Mark.write(benches));
            if (!occupied.isEmpty()) {
                ListTag others = new ListTag();
                for (Box other : occupied) others.add(other.write());
                tag.put("occupied", others);
            }
            return tag;
        }

        public static Scan read(CompoundTag tag) {
            return new Scan(tag.contains("box") ? Optional.of(Box.read(tag.getCompound("box"))) : Optional.empty(),
                    ExperimentReport.read(tag.getCompound("report")).lines(), Cells.read(tag.getCompound("cells")),
                    ExperimentBenches.Mark.read(tag.getList("benches", Tag.TAG_COMPOUND)),
                    tag.getList("occupied", Tag.TAG_COMPOUND).stream().map(raw -> Box.read((CompoundTag) raw)).toList());
        }
    }

    /**
     * 不挡人、也不是液体的格子；空旷度、房间扫描和研究员站位都用它。
     * A cell a body can pass: no collision shape and no fluid. Openness, the room flood and researcher footing use it.
     */
    public static boolean passable(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty();
    }

    /**
     * 检查一项实验的空间。没有场地时只在实验台处读取温度、光照、群系与海拔；{@code staffing} 为空表示不要求研究员。
     * Checks one experiment's space. Without a site only temperature, light, biome and altitude are read at the table;
     * an empty {@code staffing} means the experiment asks for no researchers.
     */
    public static Scan scan(Level level, BlockPos table, Space space, Optional<Line> staffing) {
        if (!space.any()) return Scan.NONE;
        List<Line> lines = new ArrayList<>();
        if (space.site().isEmpty()) {
            weather(level, table, space, List.of(), lines);
            return new Scan(Optional.empty(), lines, Cells.EMPTY);
        }
        Box box = Box.of(table, space.site().get());
        if (!level.hasChunksAt(box.minX(), box.floorY(), box.minZ(), box.maxX(), box.top(), box.maxZ())) {
            lines.add(new Line("site.unloaded", List.of(), false, Tier.BASE));
            return new Scan(Optional.of(box), lines, Cells.EMPTY);
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        BitSet badFloor = new BitSet();
        int floorOk = 0;
        for (int x = box.minX(); x <= box.maxX(); x++)
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                cursor.set(x, box.floorY(), z);
                if (level.getBlockState(cursor).isFaceSturdy(level, cursor, Direction.UP)) floorOk++;
                else badFloor.set(box.column(x, z));
            }
        int area = box.size() * box.size();
        lines.add(new Line("site.floor", List.of(Arg.text(floorOk), Arg.text(area)), floorOk == area, Tier.BASE));

        int passable = 0, cells = area * box.height() - 1;
        List<BlockPos> standing = new ArrayList<>();
        for (int y = box.bottom(); y <= box.top(); y++)
            for (int x = box.minX(); x <= box.maxX(); x++)
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    cursor.set(x, y, z);
                    if (cursor.equals(table)) continue;
                    if (passable(level, cursor)) {
                        passable++;
                        if (y == box.bottom()) standing.add(cursor.immutable());
                    }
                }
        double openness = (double) passable / cells;
        lines.add(new Line("site.openness", List.of(Arg.text(percent(openness)), Arg.text(percent(space.minOpenness()))),
                openness + 1e-9 >= space.minOpenness(), Tier.BASE));

        List<BlockPos> leaks = new ArrayList<>();
        BitSet covered = new BitSet();
        if (space.exposure() == Exposure.ENCLOSED) room(level, box, space.room(), leaks, lines);
        else if (space.exposure() == Exposure.OPEN_AIR) {
            int count = 0;
            for (int x = box.minX(); x <= box.maxX(); x++)
                for (int z = box.minZ(); z <= box.maxZ(); z++)
                    if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) > box.top() + 1) {
                        covered.set(box.column(x, z));
                        count++;
                    }
            lines.add(count == 0 ? new Line("site.open_air", List.of(), true, Tier.SPECIAL)
                    : new Line("site.covered", List.of(Arg.text(count)), false, Tier.SPECIAL));
        }

        weather(level, table, space, sampleCells(box, standing), lines);

        List<BlockPos> found = new ArrayList<>();
        if (!space.blocks().isEmpty()) {
            int[] have = new int[space.blocks().size()];
            for (int y = box.floorY(); y <= box.top(); y++)
                for (int x = box.minX(); x <= box.maxX(); x++)
                    for (int z = box.minZ(); z <= box.maxZ(); z++) {
                        cursor.set(x, y, z);
                        if (cursor.equals(table)) continue;
                        BlockState state = level.getBlockState(cursor);
                        // Benches are counted from the materials and products; they only take up room here.
                        if (state.isAir() || state.getBlock() instanceof ExperimentBenchBlock) continue;
                        boolean any = false;
                        for (int i = 0; i < have.length; i++)
                            if (space.blocks().get(i).matches(state)) {
                                have[i]++;
                                any = true;
                            }
                        if (any && found.size() < MAX_FOUND) found.add(cursor.immutable());
                    }
            for (int i = 0; i < have.length; i++) {
                var block = space.blocks().get(i);
                // Never more than asked for: one tower is eighteen blocks, and "18/1" tells the player nothing.
                lines.add(new Line("site.block", List.of(blockName(block), Arg.text(Math.min(have[i], block.count())), Arg.text(block.count())),
                        have[i] >= block.count(), Tier.SPECIAL));
            }
        }
        if (!space.entities().isEmpty()) {
            List<Entity> living = level.getEntities((Entity) null, box.interior(),
                    entity -> entity instanceof LivingEntity && !(entity instanceof Player) && entity.isAlive());
            for (var wanted : space.entities()) {
                int have = (int) living.stream().filter(entity -> wanted.matches(entity.getType())).count();
                lines.add(new Line("site.entity", List.of(entityName(wanted), Arg.text(Math.min(have, wanted.count())), Arg.text(wanted.count())),
                        have >= wanted.count(), Tier.SPECIAL));
            }
        }
        staffing.ifPresent(lines::add);
        return new Scan(Optional.of(box), lines, new Cells(badFloor, covered, leaks, found));
    }

    /**
     * 场地要求的摘要，不读世界：在还没有实验台检查过这项实验时，让实验台和札记先说清要准备什么。各行都算满足，只作说明。
     * <p>
     * A summary of what the space asks for, read from the definition alone, so a table or the journal can say what to
     * prepare before any table has checked it. Every line counts as holding; they only explain.
     */
    public static List<Line> needs(Space space) {
        List<Line> lines = new ArrayList<>();
        space.site().ifPresent(site -> {
            lines.add(new Line("need.site", List.of(Arg.text(site.size()), Arg.text(site.height())), true, Tier.BASE));
            lines.add(new Line("need.openness", List.of(Arg.text(percent(space.minOpenness()))), true, Tier.BASE));
        });
        if (space.exposure() == Exposure.ENCLOSED) lines.add(new Line("need.enclosed", List.of(), true, Tier.SPECIAL));
        if (space.exposure() == Exposure.OPEN_AIR) lines.add(new Line("need.open_air", List.of(), true, Tier.SPECIAL));
        var room = space.room();
        if (room.maxArea() < ProjectRequirement.MAX_VOLUME || room.maxHeight() < ProjectRequirement.MAX_ROOM_HEIGHT)
            lines.add(new Line("need.room", List.of(Arg.text(room.maxArea()), Arg.text(room.maxHeight())), true, Tier.SPECIAL));
        if (room.minVolume() > 1 || room.maxVolume() < ProjectRequirement.MAX_VOLUME)
            lines.add(new Line("need.room.volume", List.of(Arg.text(range(room.minVolume(), room.maxVolume()))), true, Tier.SPECIAL));
        if (!space.temperature().any())
            lines.add(new Line("need.temperature", List.of(Arg.celsius(celsiusRange(space.temperature()))), true, Tier.SPECIAL));
        if (!space.light().any())
            lines.add(new Line("need.light", List.of(Arg.text(range(space.light(), value -> String.format(Locale.ROOT, "%.0f", value)))), true, Tier.SPECIAL));
        if (!space.biomes().isEmpty())
            lines.add(new Line("need.biome", List.of(Arg.biomes(space.biomes())), true, Tier.SPECIAL));
        if (!space.altitude().any())
            lines.add(new Line("need.altitude", List.of(Arg.text(range(space.altitude(), value -> String.format(Locale.ROOT, "%.0f", value)))), true, Tier.SPECIAL));
        for (var block : space.blocks())
            lines.add(new Line("need.block", List.of(blockName(block), Arg.text(block.count())), true, Tier.SPECIAL));
        for (var entity : space.entities())
            lines.add(new Line("need.entity", List.of(entityName(entity), Arg.text(entity.count())), true, Tier.SPECIAL));
        space.researchers().ifPresent(researchers -> lines.add(new Line("need.researchers",
                List.of(Arg.text(researchers.count()), Arg.education(researchers.education())), true, Tier.CREW)));
        return lines;
    }

    /**
     * 只重读温度、光照、群系、海拔与研究员，其余结果沿用上一次完整检查。运行中每次检查都调用，完整检查隔几次一做。
     * Re-reads temperature, light, biome, altitude and researchers and keeps the rest of the last full check; a
     * running table calls it on every check and runs the full check less often.
     */
    public static Scan refreshWeather(Level level, BlockPos table, Space space, Scan previous, Optional<Line> staffing) {
        if (!space.any()) return Scan.NONE;
        if (previous.box().isPresent() && !level.hasChunksAt(previous.box().get().minX(), previous.box().get().floorY(),
                previous.box().get().minZ(), previous.box().get().maxX(), previous.box().get().top(), previous.box().get().maxZ()))
            return previous;
        List<Line> before = new ArrayList<>(), after = new ArrayList<>(), weather = new ArrayList<>();
        for (Line line : previous.lines()) {
            if (line.tier() == Tier.CREW || WEATHER.contains(line.key())) continue;
            (line.key().equals("site.block") || line.key().equals("site.entity") ? after : before).add(line);
        }
        weather(level, table, space, previous.box().map(box -> sampleCells(box, bottomPassable(level, box))).orElse(List.of()), weather);
        List<Line> lines = new ArrayList<>(before);
        lines.addAll(weather);
        lines.addAll(after);
        staffing.ifPresent(lines::add);
        return new Scan(previous.box(), lines, previous.cells(), previous.benches(), previous.occupied());
    }

    private static final java.util.Set<String> WEATHER = java.util.Set.of("site.temperature", "site.light", "site.biome", "site.altitude");

    private static List<BlockPos> bottomPassable(Level level, Box box) {
        List<BlockPos> cells = new ArrayList<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++)
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                cursor.set(x, box.bottom(), z);
                if (!cursor.equals(box.table()) && passable(level, cursor)) cells.add(cursor.immutable());
            }
        return cells;
    }

    /**
     * 站立格：方框底层中脚下坚实、自身与头顶都可通行的格子，研究员在这些格子间走动。
     * Standing cells: bottom-layer cells with a sturdy floor and room for a body, where researchers walk.
     */
    public static List<BlockPos> standingCells(Level level, Box box) {
        List<BlockPos> cells = new ArrayList<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++)
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                cursor.set(x, box.bottom(), z);
                if (cursor.equals(box.table())) continue;
                BlockPos floor = cursor.below();
                if (level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP) && passable(level, cursor)
                        && passable(level, cursor.above()))
                    cells.add(cursor.immutable());
            }
        return cells;
    }

    /**
     * 从方框内的可通行格向外填充：通天或超出上限就不封闭，并记下漏风点；封闭时再核对房间上限。
     * Floods from the box's passable cells. Reaching the sky or the scan limit means not enclosed, and the leaks are
     * kept; an enclosed room is then held to its limits.
     */
    private static void room(Level level, Box box, ProjectRequirement.Room limits, List<BlockPos> leaks, List<Line> lines) {
        LongOpenHashSet visited = new LongOpenHashSet();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = box.bottom(); y <= box.top(); y++)
            for (int x = box.minX(); x <= box.maxX(); x++)
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    cursor.set(x, y, z);
                    if (!cursor.equals(box.table()) && passable(level, cursor) && visited.add(cursor.asLong()))
                        queue.enqueue(cursor.asLong());
                }
        LongOpenHashSet columns = new LongOpenHashSet();
        // One opening is one leak: leaks are counted by column and marked at the highest open cell, where the hole is.
        it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap leakColumns = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        boolean overflow = false;
        while (!queue.isEmpty()) {
            long key = queue.dequeueLong();
            int x = BlockPos.getX(key), y = BlockPos.getY(key), z = BlockPos.getZ(key);
            long column = ((long) x << 32) | (z & 0xffffffffL);
            columns.add(column);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            if (y >= level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z)) {
                // Open to the sky: a leak. The flood stops here instead of spreading into the open air beyond it.
                long marked = leakColumns.getOrDefault(column, Long.MIN_VALUE);
                if (marked == Long.MIN_VALUE || BlockPos.getY(marked) < y) leakColumns.put(column, key);
                if (leakColumns.size() >= MAX_LEAKS) break;
                continue;
            }
            for (Direction direction : FLOOD) {
                cursor.set(x + direction.getStepX(), y + direction.getStepY(), z + direction.getStepZ());
                long next = cursor.asLong();
                if (visited.contains(next)) continue;
                if (!level.isLoaded(cursor) || cursor.getY() >= level.getMaxBuildHeight() || cursor.getY() < level.getMinBuildHeight()) {
                    leakColumns.putIfAbsent(((long) cursor.getX() << 32) | (cursor.getZ() & 0xffffffffL), cursor.asLong());
                    continue;
                }
                if (!passable(level, cursor)) continue;
                if (visited.size() >= ProjectRequirement.MAX_VOLUME) {
                    overflow = true;
                    break;
                }
                visited.add(next);
                queue.enqueue(next);
            }
            if (overflow) break;
        }
        for (long cell : leakColumns.values()) if (leaks.size() < MAX_LEAKS) leaks.add(BlockPos.of(cell));
        if (!leaks.isEmpty()) {
            lines.add(new Line("site.leaky", List.of(Arg.text(leakColumns.size() >= MAX_LEAKS ? MAX_LEAKS + "+" : leakColumns.size())), false, Tier.SPECIAL));
            return;
        }
        if (overflow) {
            lines.add(new Line("site.too_large", List.of(Arg.text(ProjectRequirement.MAX_VOLUME)), false, Tier.SPECIAL));
            return;
        }
        lines.add(new Line("site.enclosed", List.of(), true, Tier.SPECIAL));
        int volume = visited.size(), area = columns.size(), height = maxY < minY ? 0 : maxY - minY + 1;
        if (limits.maxArea() < ProjectRequirement.MAX_VOLUME)
            lines.add(new Line("site.room.area", List.of(Arg.text(area), Arg.text(limits.maxArea())), area <= limits.maxArea(), Tier.SPECIAL));
        if (limits.maxHeight() < ProjectRequirement.MAX_ROOM_HEIGHT)
            lines.add(new Line("site.room.height", List.of(Arg.text(height), Arg.text(limits.maxHeight())), height <= limits.maxHeight(), Tier.SPECIAL));
        if (limits.minVolume() > 1 || limits.maxVolume() < ProjectRequirement.MAX_VOLUME)
            lines.add(new Line("site.room.volume", List.of(Arg.text(volume), Arg.text(range(limits.minVolume(), limits.maxVolume()))),
                    volume >= limits.minVolume() && volume <= limits.maxVolume(), Tier.SPECIAL));
    }

    /**
     * Up to nine standing cells spread over the box, or the cell above the table when none can be stood in.
     */
    private static List<BlockPos> sampleCells(Box box, List<BlockPos> standing) {
        int step = Math.max(1, box.radius() - 1);
        List<BlockPos> samples = new ArrayList<>();
        for (int dx = -step; dx <= step; dx += step)
            for (int dz = -step; dz <= step; dz += step) {
                BlockPos wanted = box.table().offset(dx, 0, dz);
                BlockPos near = null;
                int best = Integer.MAX_VALUE;
                for (BlockPos cell : standing) {
                    int distance = (int) cell.distManhattan(wanted);
                    if (distance < best) {
                        best = distance;
                        near = cell;
                    }
                }
                if (near != null && !samples.contains(near)) samples.add(near);
            }
        return samples;
    }

    /**
     * Temperature, light, biome and altitude: averaged over the samples, or read at the table without them.
     */
    private static void weather(Level level, BlockPos table, Space space, List<BlockPos> samples, List<Line> lines) {
        if (!space.temperature().any()) {
            double measured;
            if (samples.isEmpty()) measured = WorldTemperature.getTempAtBlock(level, table);
            else
                measured = samples.stream().mapToDouble(pos -> WorldTemperature.getTempAtBlock(level, pos)).average().orElse(Double.NaN);
            lines.add(new Line("site.temperature", List.of(Arg.celsius(Double.isFinite(measured) ? String.format(Locale.ROOT, "%.1f", measured) : "?"),
                    Arg.celsius(celsiusRange(space.temperature()))), space.temperature().contains(measured), Tier.SPECIAL));
        }
        if (!space.light().any()) {
            List<BlockPos> points = samples.isEmpty() ? List.of(table.above()) : samples;
            double measured = points.stream().mapToInt(level::getMaxLocalRawBrightness).average().orElse(0);
            lines.add(new Line("site.light", List.of(Arg.text(String.format(Locale.ROOT, "%.1f", measured)),
                    Arg.text(range(space.light(), value -> String.format(Locale.ROOT, "%.0f", value)))), space.light().contains(measured), Tier.SPECIAL));
        }
        if (!space.biomes().isEmpty()) {
            var biome = level.getBiome(table);
            String name = biome.unwrapKey().map(key -> "biome." + key.location().getNamespace() + "." + key.location().getPath()).orElse("");
            lines.add(new Line("site.biome", List.of(name.isEmpty() ? Arg.text("?") : Arg.key(name), Arg.biomes(space.biomes())),
                    space.biomeMatches(biome), Tier.SPECIAL));
        }
        if (!space.altitude().any())
            lines.add(new Line("site.altitude", List.of(Arg.text(table.getY()),
                    Arg.text(range(space.altitude(), value -> String.format(Locale.ROOT, "%.0f", value)))), space.altitude().contains(table.getY()), Tier.SPECIAL));
    }

    /**
     * The block by its id, so screens can show its icon, or its tag.
     */
    static Arg blockName(ProjectRequirement.BlockCount block) {
        return block.block().map(Arg::block).orElseGet(() -> Arg.tag("block", block.tag().map(Object::toString).orElse("?")));
    }

    private static Arg entityName(ProjectRequirement.EntityCount entity) {
        return entity.entity().map(Arg::entity).orElseGet(() -> Arg.tag("entity_type", entity.tag().map(Object::toString).orElse("?")));
    }

    static String percent(double share) {
        return String.format(Locale.ROOT, "%.0f", share * 100);
    }

    /**
     * A temperature bound for {@link Arg#celsius}: {@code min..max}, {@code min..} or {@code ..max}.
     */
    static String celsiusRange(ProjectRequirement.Bounds bounds) {
        return bounds.min().map(String::valueOf).orElse("") + ".." + bounds.max().map(String::valueOf).orElse("");
    }

    private static String range(int min, int max) {
        return min + "–" + max;
    }

    static String range(ProjectRequirement.Bounds bounds, java.util.function.DoubleFunction<String> format) {
        if (bounds.min().isPresent() && bounds.max().isPresent())
            return format.apply(bounds.min().get()) + "–" + format.apply(bounds.max().get());
        return bounds.min().map(min -> "≥ " + format.apply(min)).orElseGet(() -> "≤ " + format.apply(bounds.max().orElse(0.0)));
    }
}
