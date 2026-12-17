package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The researcher's side of a field trial. Uses the drawing displayed at the desk.
 * Each part stays either in the warehouse, held here, or installed in the world.
 * Existing player blocks may be used in place, but are never taken as stock.
 */
final class StaffedCircuit {
    private final Map<BlockPos, ItemStack> placed = new LinkedHashMap<>();
    private final List<ItemStack> held = new ArrayList<>();
    private String fault = "";
    private int assembled;

    String fault() { return fault; }

    void write(CompoundTag tag) {
        var installed = new ListTag();
        placed.forEach((pos, stack) -> {
            var entry = stack.save(new CompoundTag());
            entry.putLong("pos", pos.asLong());
            installed.add(entry);
        });
        tag.put("circuit_parts", installed);
        var stock = new ListTag();
        for (var stack : held) stock.add(stack.save(new CompoundTag()));
        tag.put("circuit_held", stock);
        tag.putInt("circuit_layout", assembled);
    }

    void read(CompoundTag tag) {
        for (var item : tag.getList("circuit_parts", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag)item;
            placed.put(BlockPos.of(entry.getLong("pos")), ItemStack.of(entry));
        }
        for (var item : tag.getList("circuit_held", Tag.TAG_COMPOUND)) held.add(ItemStack.of((CompoundTag)item));
        assembled = tag.getInt("circuit_layout");
    }

    /** Leave the table at the center of a 9x9 site, with the entire circuit on its near side. */
    static BlockPos position(BlockPos table, Rotation rotation, int x, int z) {
        return table.offset(new BlockPos(x - 4, 0, z + 1).rotate(rotation));
    }

    private static Item part(String kind) {
        return switch (kind) {
            case "a", "b" -> Items.LEVER;
            case "stone" -> Items.STONE;
            case "lamp" -> Items.REDSTONE_LAMP;
            case "torch" -> Items.REDSTONE_TORCH;
            case "dust" -> Items.REDSTONE;
            default -> Items.AIR;
        };
    }

    /** Use the same wire connection calculation as a player placing dust. */
    static BlockState state(ServerLevel level, BlockPos pos, Rotation rotation, String kind) {
        return switch (kind) {
            case "a", "b" -> Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.WALL)
                    .setValue(LeverBlock.FACING, rotation.rotate(Direction.WEST));
            case "torch" -> Blocks.REDSTONE_WALL_TORCH.defaultBlockState()
                    .setValue(RedstoneWallTorchBlock.FACING, rotation.rotate(Direction.EAST));
            case "stone" -> Blocks.STONE.defaultBlockState();
            case "lamp" -> Blocks.REDSTONE_LAMP.defaultBlockState();
            case "dust" -> Blocks.REDSTONE_WIRE.getStateForPlacement(new DirectionalPlaceContext(
                    level, pos, Direction.DOWN, new ItemStack(Items.REDSTONE), Direction.UP));
            default -> Blocks.AIR.defaultBlockState();
        };
    }

    private static boolean matches(BlockState actual, String kind, Rotation rotation) {
        return switch (kind) {
            case "a", "b" -> actual.is(Blocks.LEVER) && actual.getValue(LeverBlock.FACE) == AttachFace.WALL
                    && actual.getValue(LeverBlock.FACING) == rotation.rotate(Direction.WEST);
            case "torch" -> actual.is(Blocks.REDSTONE_WALL_TORCH)
                    && actual.getValue(RedstoneWallTorchBlock.FACING) == rotation.rotate(Direction.EAST);
            case "stone" -> actual.is(Blocks.STONE);
            case "lamp" -> actual.is(Blocks.REDSTONE_LAMP);
            case "dust" -> actual.is(Blocks.REDSTONE_WIRE);
            default -> actual.isAir();
        };
    }

    /** Called by the staffed work clock. Signal timing is handled separately on every server tick. */
    String advance(ServerLevel level, TeamDataHolder team, ExperimentRun run, Rotation rotation) {
        var trial = FieldExperiments.trial(team, run);
        if (trial == null || !FieldExperiments.take(team, run, false, level.getGameTime())) return "unavailable";
        int prior = switch (trial.question) { case 1 -> 0; case 2 -> 2; default -> 6; };
        run.progress = (prior + Integer.bitCount(trial.verified)) * 20;
        fault = "";
        if (!level.isPositionEntityTicking(run.pos)) return "circuit_unloaded";
        var needed = new LinkedHashMap<BlockPos, String>();
        var endpoints = new LinkedHashMap<String, BlockPos>();
        for (int z = 0; z < 3; z++) for (int x = 0; x < 8; x++) {
            String kind = trial.rule().cell(x, z);
            var pos = position(run.pos, rotation, x, z);
            if (!level.isPositionEntityTicking(pos)) return "circuit_unloaded";
            if (trial.needs(kind)) endpoints.put(kind, pos);
            var actual = level.getBlockState(pos);
            if (matches(actual, kind, rotation)) continue;
            var previous = placed.get(pos);
            if (previous != null && !previous.is(actual.getBlock().asItem())) {
                placed.remove(pos);
                ExperimentRunClock.changed(team);
                previous = null;
            }
            if (!actual.isAir() && previous == null) {
                fault = pos.toShortString();
                return "rig_obstructed";
            }
            needed.put(pos, kind);
        }
        if (!needed.isEmpty()) {
            String reason = build(level, team, run, trial, rotation, needed);
            if (!reason.isEmpty()) return reason;
        } else FieldExperiments.shortfalls(team, trial, Map.of());
        FieldExperiments.connect(level, team, trial, endpoints);
        if (assembled != trial.question || !needed.isEmpty()) {
            assembled = trial.question;
            ExperimentRunClock.changed(team);
            return ""; // Let scheduled torch and lamp ticks settle before throwing the first switch.
        }
        return FieldExperiments.operate(level, team, trial) ? "" : "circuit_unloaded";
    }

    private String build(ServerLevel level, TeamDataHolder team, ExperimentRun run, CircuitTrial trial,
                         Rotation rotation, Map<BlockPos, String> needed) {
        assembled = 0;
        for (var pos : needed.keySet()) if (placed.containsKey(pos)) reclaim(level, pos);
        var wanted = new LinkedHashMap<Item, Integer>();
        for (String kind : needed.values()) if (!kind.isEmpty()) wanted.merge(part(kind), 1, Integer::sum);
        for (var stack : held) wanted.computeIfPresent(stack.getItem(), (item, n) -> n - stack.getCount());
        var missing = new LinkedHashMap<Item, Integer>();
        wanted.forEach((item, count) -> {
            if (count <= 0) return;
            var stock = ExperimentSiteSupply.take(team, stack -> stack.is(item), count);
            if (!stock.isEmpty()) {
                held.add(stock);
                ExperimentRunClock.changed(team);
            }
            if (stock.getCount() < count) missing.put(item, count - stock.getCount());
        });
        FieldExperiments.shortfalls(team, trial, missing);
        if (!missing.isEmpty()) return "rig_stock";
        // Place supports before wall-mounted parts. Wire goes down last, with real neighbor updates.
        for (String kind : List.of("stone", "lamp", "a", "b", "torch", "dust")) {
            for (var entry : needed.entrySet()) {
                if (!entry.getValue().equals(kind)) continue;
                var pos = entry.getKey();
                var state = state(level, pos, rotation, kind);
                if (!level.getBlockState(pos).isAir() || !state.canSurvive(level, pos) || !level.setBlockAndUpdate(pos, state)) {
                    fault = pos.toShortString();
                    return "rig_obstructed";
                }
                var stock = held.stream().filter(s -> s.is(part(kind))).findFirst().orElseThrow();
                placed.put(pos, stock.split(1));
                if (stock.isEmpty()) held.remove(stock);
                ExperimentRunClock.changed(team);
            }
        }
        return "";
    }

    private void reclaim(ServerLevel level, BlockPos pos) {
        var stack = placed.remove(pos);
        if (stack.is(level.getBlockState(pos).getBlock().asItem()) && level.removeBlock(pos, false)) held.add(stack);
    }

    /** Do not break a support until its wall components can be collected. Never force-load the site. */
    boolean recover(ServerLevel level, TeamDataHolder team, ExperimentRun run) {
        FieldExperiments.release(team, run, level.getGameTime());
        if (placed.keySet().stream().anyMatch(pos -> !level.hasChunkAt(pos))) return false;
        var order = new ArrayList<>(placed.keySet());
        order.sort(java.util.Comparator.comparing(pos -> placed.get(pos).is(Items.STONE)));
        for (var pos : order) reclaim(level, pos);
        for (var stack : held) ExperimentPreparations.giveBack(team, level, run.pos, stack);
        held.clear();
        ExperimentRunClock.changed(team);
        return true;
    }
}
