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

import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 研究员布置实验空间的施工单：根据实验台选用的实验和场地现状，算出要放的方块与物品，以及研究员做不到、要玩家处理的条件。
 * 只读世界，不改动。顺序是地板、墙和屋顶、门、实验桌、方框要求的方块、实验桌上的物品，放物品时桌子已经在了。
 * 墙、屋顶和门沿用研究员委托（提交 {@code c424c3444} 的 {@code ExperimentWorkOrder.room}）的做法：方框外加一圈，只往空气或
 * 可替换的格子里放，已经能挡住的格子不动。
 * <p>
 * The work list researchers follow to prepare an experiment site: the blocks and items to put down for the experiment
 * the table has chosen, and the conditions researchers cannot meet and the player has to. It only reads the world.
 * Floor, walls and roof, door, benches, the blocks the space asks for, then the items on the benches, so benches stand
 * before anything goes on them. Walls, roof and door follow the research commission's room (commit {@code c424c3444},
 * {@code ExperimentWorkOrder.room}): a shell one block outside the box, placed only into air or replaceable cells,
 * leaving cells that already close the room alone.
 */
public final class ExperimentSitePlan {
    /** Researcher work for one unit, in ticks of their shift. */
    public static final int UNIT_TICKS = 40;

    private ExperimentSitePlan() {
    }

    public enum Kind {FLOOR, WALL, DOOR, BENCH, BLOCK, ITEM, APPARATUS}

    /**
     * 一个单元：放一个方块，或往一张实验桌上放一份材料。
     * One unit: a block to put down, or one material's load for one bench.
     *
     * @param pos    方块的位置；物品单元不用 / where the block goes; unused for an item
     * @param facing 门朝向的一侧（门开在这一侧的墙上） / for a door, the wall side it opens on
     * @param index  方框要求的方块或材料在定义里的序号 / the space block's or material's index in the definition
     * @param count  物品单元的数量 / how many items an item unit puts down
     */
    public record Unit(Kind kind, BlockPos pos, Direction facing, int index, int count) {
        static Unit block(Kind kind, BlockPos pos) {
            return new Unit(kind, pos.immutable(), Direction.NORTH, -1, 1);
        }

        CompoundTag write() {
            CompoundTag tag = new CompoundTag();
            tag.putString("kind", kind.name());
            tag.putLong("pos", pos.asLong());
            tag.putInt("facing", facing.get3DDataValue());
            tag.putInt("index", index);
            tag.putInt("count", count);
            return tag;
        }

        static Optional<Unit> read(CompoundTag tag) {
            try {
                return Optional.of(new Unit(Kind.valueOf(tag.getString("kind")), BlockPos.of(tag.getLong("pos")),
                        Direction.from3DDataValue(tag.getInt("facing")), tag.getInt("index"), Math.max(1, tag.getInt("count"))));
            } catch (IllegalArgumentException unknown) {
                return Optional.empty();
            }
        }
    }

    /**
     * @param units  研究员要做的，按顺序 / what researchers do, in order
     * @param manual 研究员做不到、要玩家处理的条件 / the failing conditions researchers cannot meet
     */
    public record Plan(List<Unit> units, List<Line> manual) {
        public Plan {
            units = List.copyOf(units);
            manual = List.copyOf(manual);
        }
    }

    /** Line keys a preparation takes care of; every other failing line is the player's. */
    private static final Set<String> HANDLED = Set.of("site.floor", "site.leaky", "site.too_large", "site.block");

    /**
     * 算出施工单。{@code door} 是门开的那一侧，通常朝着发起的玩家。
     * The work list for the table's chosen experiment; {@code door} is the wall side the door opens on, normally
     * towards the player who asked.
     */
    public static Plan plan(ServerLevel level, BlockPos table, ProjectRequirement definition, Direction door) {
        var space = definition.space();
        if (space.site().isEmpty()) return new Plan(List.of(), List.of());
        var box = ExperimentSite.Box.of(table, space.site().get());
        var scan = ExperimentSite.scan(level, table, space, Optional.empty());
        List<Line> manual = new ArrayList<>();
        for (Line line : scan.lines())
            if (!line.ok() && line.key().equals("site.unloaded")) return new Plan(List.of(), List.of(line));
        List<Unit> units = new ArrayList<>();
        Set<BlockPos> reserved = new HashSet<>();

        // The floor: holes are filled; a floor cell holding something else is the player's to clear.
        boolean blockedFloor = false;
        for (int x = box.minX(); x <= box.maxX(); x++)
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                BlockPos floor = new BlockPos(x, box.floorY(), z);
                if (floorSatisfied(level, floor)) continue;
                if (replaceable(level, floor)) units.add(Unit.block(Kind.FLOOR, floor));
                else blockedFloor = true;
            }
        if (blockedFloor) scan.lines().stream().filter(line -> line.key().equals("site.floor")).findFirst().ifPresent(manual::add);

        // Walls, roof and a door when the experiment wants a closed room and the site is not one yet.
        boolean enclose = space.exposure() == ProjectRequirement.Exposure.ENCLOSED && scan.lines().stream()
                .anyMatch(line -> !line.ok() && (line.key().equals("site.leaky") || line.key().equals("site.too_large")));
        if (enclose) shell(level, box, door, units, reserved);

        // Everything else that fails is for the player: light, temperature, biome, creatures, a crowded or covered site.
        for (Line line : scan.lines())
            if (!line.ok() && !HANDLED.contains(line.key()) && line.tier() != ExperimentReport.Tier.BENCH) manual.add(line);

        definition.apparatus().ifPresent(rig -> {
            var rotation = rotation(door);
            for (int i = 0; i < rig.placements().size(); i++) {
                var part = rig.placements().get(i);
                BlockPos at = table.offset(part.offset().rotate(rotation));
                if (!reserved.add(at) || !box.contains(at)) {
                    manual.add(new Line("prepare.short.blocked", List.of(ExperimentReport.Arg.text(1)), false, ExperimentReport.Tier.BASE));
                    continue;
                }
                if (!ResearchRig.matchesDevice(part.state().rotate(rotation), level.getBlockState(at)))
                    units.add(new Unit(Kind.APPARATUS, at, door, i, 1));
            }
        });
        // Free floor cells inside the box: not beside the table, nor in front of the door.
        List<BlockPos> free = freeCells(level, box, units, reserved);

        // The benches the experiment needs, nearest the table first.
        var found = ExperimentBenches.find(level, box);
        var benchPlan = ExperimentBenches.plan(definition, found);
        int[] supplied = new int[definition.materials().size()];
        for (var use : benchPlan.uses())
            if (use.role() == ExperimentBenches.Role.MATERIAL && use.material() >= 0 && use.material() < supplied.length)
                supplied[use.material()] += use.supply();
        int benches = benchesShort(definition, found, benchPlan);
        free.sort(Comparator.comparingInt((BlockPos pos) -> chebyshev(pos, table)).thenComparingLong(BlockPos::asLong));
        for (int i = 0; i < benches && !free.isEmpty(); i++) units.add(Unit.block(Kind.BENCH, free.remove(0)));

        // The blocks the space asks for, in the corners.
        free.sort(Comparator.comparingInt((BlockPos pos) -> -chebyshev(pos, table)).thenComparingLong(BlockPos::asLong));
        for (int i = 0; i < space.blocks().size(); i++) {
            var wanted = space.blocks().get(i);
            int missing = wanted.count() - count(level, box, wanted);
            for (int n = 0; n < missing && !free.isEmpty(); n++) {
                BlockPos pos = free.remove(0);
                units.add(new Unit(Kind.BLOCK, pos, Direction.NORTH, i, 1));
            }
        }

        // The materials still short, one bench load at a time.
        for (int i = 0; i < supplied.length; i++) {
            var material = definition.materials().get(i);
            int missing = material.count() - supplied[i];
            int load = Math.max(1, ExperimentBenches.stackSizes(material)[0]);
            while (missing > 0) {
                int count = Math.min(missing, load);
                units.add(new Unit(Kind.ITEM, table, Direction.NORTH, i, count));
                missing -= count;
            }
        }
        return new Plan(units, manual);
    }

    /** The wall ring one block outside the box, the roof above it, and a door on the {@code door} side. */
    private static void shell(ServerLevel level, ExperimentSite.Box box, Direction door, List<Unit> units, Set<BlockPos> reserved) {
        BlockPos table = box.table();
        int edge = box.radius() + 1;
        BlockPos doorway = table.relative(door, edge);
        boolean withDoor = replaceable(level, doorway) && replaceable(level, doorway.above());
        if (withDoor) {
            // The door needs firm ground, and the cells inside it stay free to walk in.
            BlockPos under = doorway.below();
            if (!floorSatisfied(level, under) && replaceable(level, under)) units.add(Unit.block(Kind.FLOOR, under));
            reserved.add(table.relative(door, box.radius()));
            reserved.add(table.relative(door, box.radius()).above());
        }
        for (int y = 0; y < box.height(); y++)
            for (int x = -edge; x <= edge; x++)
                for (int z = -edge; z <= edge; z++) {
                    if (Math.abs(x) != edge && Math.abs(z) != edge) continue;
                    BlockPos pos = table.offset(x, y, z);
                    if (withDoor && (pos.equals(doorway) || pos.equals(doorway.above()))) continue;
                    if (!wallSatisfied(level, pos) && replaceable(level, pos)) units.add(Unit.block(Kind.WALL, pos));
                }
        for (int x = -edge; x <= edge; x++)
            for (int z = -edge; z <= edge; z++) {
                BlockPos pos = table.offset(x, box.height(), z);
                if (!wallSatisfied(level, pos) && replaceable(level, pos)) units.add(Unit.block(Kind.WALL, pos));
            }
        if (withDoor) units.add(new Unit(Kind.DOOR, doorway, door, -1, 1));
    }

    /** Orient a south-door template, including all of its horizontal ports. */
    static net.minecraft.world.level.block.Rotation rotation(Direction door) {
        return switch (door) {
            case WEST -> net.minecraft.world.level.block.Rotation.CLOCKWISE_90;
            case NORTH -> net.minecraft.world.level.block.Rotation.CLOCKWISE_180;
            case EAST -> net.minecraft.world.level.block.Rotation.COUNTERCLOCKWISE_90;
            default -> net.minecraft.world.level.block.Rotation.NONE;
        };
    }

    private static List<BlockPos> freeCells(ServerLevel level, ExperimentSite.Box box, List<Unit> floors, Set<BlockPos> reserved) {
        Set<BlockPos> filled = new HashSet<>();
        for (Unit unit : floors) if (unit.kind() == Kind.FLOOR) filled.add(unit.pos());
        List<BlockPos> cells = new ArrayList<>();
        for (int x = box.minX(); x <= box.maxX(); x++)
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                BlockPos pos = new BlockPos(x, box.bottom(), z);
                if (pos.distManhattan(box.table()) <= 1 || reserved.contains(pos)) continue;
                boolean floor = floorSatisfied(level, pos.below()) || filled.contains(pos.below());
                if (floor && replaceable(level, pos) && ExperimentSite.passable(level, pos.above())) cells.add(pos);
            }
        return cells;
    }

    /**
     * 还要补几张实验桌：实验要的桌数，减去方框里能用的，即空着的，或放着这项实验材料的。
     * How many benches are still to come: what the experiment asks for, less the usable ones in the box, empty or
     * holding one of its materials.
     */
    static int benchesShort(Level level, ExperimentSite.Box box, ProjectRequirement definition) {
        var found = ExperimentBenches.find(level, box);
        return benchesShort(definition, found, ExperimentBenches.plan(definition, found));
    }

    private static int benchesShort(ProjectRequirement definition, List<ExperimentBenches.Found> found, ExperimentBenches.Plan plan) {
        Set<BlockPos> materialBenches = new HashSet<>();
        for (var use : plan.uses()) if (use.role() == ExperimentBenches.Role.MATERIAL) materialBenches.add(use.pos());
        long usable = found.stream().filter(bench -> bench.problem() == ExperimentBenches.Problem.NONE
                && (bench.stack().isEmpty() || materialBenches.contains(bench.pos()))).count();
        return (int) Math.max(0, ExperimentBenches.count(definition).max() - usable);
    }

    private static int chebyshev(BlockPos a, BlockPos b) {
        return Math.max(Math.abs(a.getX() - b.getX()), Math.abs(a.getZ() - b.getZ()));
    }

    /** The space's blocks of one kind already in the box and its floor layer, counted as the site check counts them. */
    static int count(Level level, ExperimentSite.Box box, ProjectRequirement.BlockCount wanted) {
        int have = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = box.floorY(); y <= box.top(); y++)
            for (int x = box.minX(); x <= box.maxX(); x++)
                for (int z = box.minZ(); z <= box.maxZ(); z++) {
                    cursor.set(x, y, z);
                    if (cursor.equals(box.table())) continue;
                    BlockState state = level.getBlockState(cursor);
                    if (!state.isAir() && !(state.getBlock() instanceof ExperimentBenchBlock) && wanted.matches(state)) have++;
                }
        return have;
    }

    // ---- What counts as done, what may be replaced, which stock fits ----------------------------------------------

    static boolean floorSatisfied(Level level, BlockPos pos) {
        return level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP);
    }

    /** A wall or roof cell is done once nothing can pass it, whatever the block. */
    static boolean wallSatisfied(Level level, BlockPos pos) {
        return !ExperimentSite.passable(level, pos);
    }

    /** Researchers put blocks only into air or what is replaced anyway, like grass or a snow layer, never into fluid. */
    static boolean replaceable(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty();
    }

    /**
     * 镇仓里能当建材的方块：完整碰撞箱、没有方块实体、不会掉落、不会自己消失，也不是这项实验要求放进方框的方块。
     * A stock item that may serve as a building block: a full collision box, no block entity, nothing that falls, decays
     * or melts, and not one of the blocks the experiment wants in its space.
     */
    static boolean buildingBlock(ItemStack stack, ProjectRequirement definition) {
        if (!(stack.getItem() instanceof BlockItem item)) return false;
        Block block = item.getBlock();
        BlockState state = block.defaultBlockState();
        if (!state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO) || state.hasBlockEntity()
                || block instanceof FallingBlock || block instanceof LeavesBlock || state.is(BlockTags.ICE)
                || block == Blocks.SNOW_BLOCK || block == Blocks.TNT || block instanceof ExperimentBenchBlock
                || block instanceof ExperimentTableBlock) return false;
        for (var wanted : definition.space().blocks()) if (wanted.matches(state)) return false;
        return true;
    }

    /** A door a player opens by hand; one that needs redstone would shut the player out. */
    static boolean handDoor(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof DoorBlock door && door.type().canOpenByHand();
    }

    static boolean bench(ItemStack stack) {
        return stack.is(FRContents.Blocks.EXPERIMENT_BENCH.get().asItem());
    }

    /** A stock item whose block is one the space asks for. */
    static boolean spaceBlock(ItemStack stack, ProjectRequirement.BlockCount wanted) {
        return stack.getItem() instanceof BlockItem item && wanted.matches(item.getBlock().defaultBlockState());
    }
}
