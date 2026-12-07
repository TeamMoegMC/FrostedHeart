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
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 实验桌：一项实验要摆几张桌子，以及世界里哪些桌子供哪样材料、哪些留给产物。
 * <p>
 * 桌数只看定义：每样材料 ⌈数量 ÷ 一组上限⌉ 张（工具一样一张）；产物的组数是每种产物 ⌈数量 ÷ 一组上限⌉ 的和；
 * 完成后会用完的材料桌可以放产物，不够的再要空桌。分配是确定的：材料按 物品 → 标签 → 工具 的顺序挑桌子，
 * 一样材料先挑正好能用完的桌子（越满越先），凑不出时挑多出最少的；产物按定义顺序先放进用完后空出的桌子，再放空桌。
 * <p>
 * Experiment benches: how many an experiment asks for, and which benches in the world supply which material and which
 * stay empty for products. The count reads the definition alone: each material takes ⌈count ÷ stack size⌉ benches
 * (a tool one each), the products ⌈count ÷ stack size⌉ stacks each, and benches emptied by used-up materials take
 * products before extra empty benches are asked for. The allocation is deterministic: materials pick benches item,
 * then tag, then tool; a material first takes benches it uses up exactly (fuller first), then the smallest overflow;
 * products go in definition order onto emptied benches first, then onto empty ones.
 */
public final class ExperimentBenches {
    /**
     * Benches this far outside the box are found too, only to say that they do not count.
     */
    public static final int NEAR = 2;

    private ExperimentBenches() {
    }

    // ---- What a definition asks for -------------------------------------------------------------------------------

    /**
     * 一项实验要摆的桌数。标签里各物品一组上限不同时是一个范围。
     * The benches an experiment asks for; a range when a tag's members stack differently.
     *
     * @param extraMin 其中放产物的空桌，最少 / of which empty benches for products, at least
     * @param extraMax 其中放产物的空桌，最多 / and at most
     */
    public record Count(int min, int max, int extraMin, int extraMax) {
        public static final Count NONE = new Count(0, 0, 0, 0);

        public boolean any() {
            return max > 0;
        }

        public Arg total() {
            return Arg.text(range(min, max));
        }

        public Arg extra() {
            return Arg.text(range(extraMin, extraMax));
        }
    }

    private static String range(int min, int max) {
        return min == max ? String.valueOf(min) : min + "–" + max;
    }

    public static Count count(ProjectRequirement definition) {
        int benches = 0, benchesMax = 0, used = 0, usedMax = 0;
        for (var material : definition.materials()) {
            int[] sizes = stackSizes(material);
            int lo = Mth.positiveCeilDiv(material.count(), sizes[1]), hi = Mth.positiveCeilDiv(material.count(), sizes[0]);
            benches += lo;
            benchesMax += hi;
            if (!material.returnOnComplete()) {
                used += lo;
                usedMax += hi;
            }
        }
        int products = 0;
        for (var product : definition.results()) products += stacksOf(product);
        // More benches for a used-up material free more benches for products, so the totals rise together.
        int extraAtFew = Math.max(0, products - used), extraAtMany = Math.max(0, products - usedMax);
        return new Count(benches + extraAtFew, benchesMax + extraAtMany, extraAtMany, extraAtFew);
    }

    /**
     * 读取定义时的下限：那时标签还没绑定成员，标签按每组 64 个算。 / The least benches an experiment can need, for load-time
     * checks: tags are not bound while definitions load, so a tag reads as stacks of 64.
     */
    public static int atLeast(ProjectRequirement definition) {
        int benches = 0, used = 0;
        for (var material : definition.materials()) {
            int size = material.item().map(ForgeRegistries.ITEMS::getValue).map(item -> new ItemStack(item).getMaxStackSize())
                    .orElse(material.tag().isPresent() ? 64 : 1);
            int need = Mth.positiveCeilDiv(Math.max(1, material.count()), Math.max(1, size));
            benches += need;
            if (!material.returnOnComplete()) used += need;
        }
        int products = 0;
        for (var product : definition.results()) products += stacksOf(product);
        return benches + Math.max(0, products - used);
    }

    /**
     * The smallest and largest stack size among the items a material accepts; 64 for a tag with no members yet.
     */
    private static int[] stackSizes(ProjectRequirement.Material material) {
        if (material.item().isPresent()) {
            Item item = ForgeRegistries.ITEMS.getValue(material.item().get());
            int size = item == null || item == Items.AIR ? 64 : new ItemStack(item).getMaxStackSize();
            return new int[]{size, size};
        }
        List<TagMembers.Member> members = material.tag().map(tag -> TagMembers.of("item", tag))
                .orElseGet(() -> material.toolAction().map(TagMembers::tool).orElse(List.of()));
        int min = Integer.MAX_VALUE, max = 0;
        for (var member : members) {
            if (member.icon().isEmpty() || !material.matches(member.icon())) continue;
            int size = member.icon().getMaxStackSize();
            min = Math.min(min, size);
            max = Math.max(max, size);
        }
        if (max == 0) return material.tag().isPresent() ? new int[]{64, 64} : new int[]{1, 1};
        return new int[]{min, max};
    }

    /**
     * The product stacks of an experiment, in definition order, each product split into full stacks.
     */
    public static List<ItemStack> productStacks(ProjectRequirement definition) {
        List<ItemStack> stacks = new ArrayList<>();
        for (var product : definition.results()) {
            ItemStack whole = product.stack();
            int left = whole.isEmpty() ? 0 : product.count(), size = Math.max(1, whole.getMaxStackSize());
            while (left > 0) {
                int take = Math.min(left, size);
                stacks.add(whole.copyWithCount(take));
                left -= take;
            }
        }
        return stacks;
    }

    /**
     * How many stacks each product takes, in definition order; none for an item that is not registered.
     */
    private static int stacksOf(ProjectRequirement.Result product) {
        ItemStack whole = product.stack();
        return whole.isEmpty() ? 0 : Mth.positiveCeilDiv(Math.max(1, product.count()), Math.max(1, whole.getMaxStackSize()));
    }

    /**
     * The material by item id, tool action or tag, so screens can show icons for it.
     */
    public static Arg name(ProjectRequirement.Material material) {
        return material.item().map(Arg::item)
                .orElseGet(() -> material.toolAction().map(Arg::tool)
                        .orElseGet(() -> Arg.tag("item", material.tag().map(Object::toString).orElse("?"))));
    }

    private static Arg item(ItemStack stack) {
        return Arg.item(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    /**
     * 只看定义的说明行：要摆几张桌子、每样材料完成后用掉还是留下、产物。供还没检查过这项实验的实验台和札记用，各行都算满足。
     * Lines read from the definition alone, for a table that has not checked the experiment yet and for the journal:
     * the benches to set out, whether each material is used up or stays, and the products. Every line holds.
     */
    public static List<Line> needs(ProjectRequirement definition) {
        List<Line> lines = new ArrayList<>();
        Count count = count(definition);
        if (!count.any()) return lines;
        lines.add(count.extraMax() > 0 ? new Line("need.bench.extra", List.of(count.total(), count.extra()), true)
                : new Line("need.bench", List.of(count.total()), true));
        for (var material : definition.materials())
            lines.add(new Line(material.returnOnComplete() ? "need.bench.material.returned" : "need.bench.material",
                    List.of(name(material), Arg.text(material.count())), true));
        for (var product : definition.results())
            lines.add(new Line("need.bench.product", List.of(Arg.item(product.item()), Arg.text(product.count())), true));
        return lines;
    }

    // ---- What is in the world -------------------------------------------------------------------------------------

    /**
     * Why a bench near the box does not count.
     */
    public enum Problem {
        NONE,
        /**
         * Outside the box, the floor layer included.
         */
        OUTSIDE,
        /**
         * Something other than air stands on it.
         */
        BLOCKED,
        /**
         * Another table's run holds it.
         */
        HELD
    }

    /**
     * A bench in or near the box, with what lies on it.
     */
    public record Found(BlockPos pos, ItemStack stack, Problem problem) {
    }

    /**
     * 方框内和方框外 {@link #NEAR} 格内的实验桌，按离实验台的远近排好。只查已加载区块里的方块实体，不逐格扫描。
     * The benches in the box and up to {@link #NEAR} blocks around it, nearest the table first. Reads the block
     * entities of loaded chunks rather than every cell.
     */
    public static List<Found> find(Level level, ExperimentSite.Box box) {
        List<Found> found = new ArrayList<>();
        for (int cx = (box.minX() - NEAR) >> 4; cx <= (box.maxX() + NEAR) >> 4; cx++)
            for (int cz = (box.minZ() - NEAR) >> 4; cz <= (box.maxZ() + NEAR) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                LevelChunk chunk = level.getChunk(cx, cz);
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (!(entity instanceof ExperimentBenchBlockEntity bench) || entity.isRemoved() || !box.near(entity.getBlockPos(), NEAR))
                        continue;
                    BlockPos pos = entity.getBlockPos();
                    Problem problem = !box.contains(pos) ? Problem.OUTSIDE
                            : bench.lockedByOther(box.table()) ? Problem.HELD
                            : !level.getBlockState(pos.above()).isAir() ? Problem.BLOCKED : Problem.NONE;
                    found.add(new Found(pos.immutable(), bench.stack().copy(), problem));
                }
            }
        found.sort(Comparator.<Found>comparingDouble(bench -> bench.pos().distSqr(box.table())).thenComparingLong(bench -> bench.pos().asLong()));
        return found;
    }

    // ---- Which bench does what ------------------------------------------------------------------------------------

    /**
     * What a bench is for in a plan.
     */
    public enum Role {
        /**
         * Supplies a material.
         */
        MATERIAL,
        /**
         * Stays empty for a product.
         */
        PRODUCT,
        /**
         * Empty and not needed.
         */
        SPARE,
        /**
         * Holds something no material takes.
         */
        UNUSED,
        OUTSIDE,
        BLOCKED,
        HELD,
        /**
         * A bench the running experiment holds is gone.
         */
        MISSING
    }

    /**
     * 一张桌子在分配里的用途。
     * One bench's part in a plan.
     *
     * @param material 供的材料在定义里的序号，否则 -1 / the index of the material it supplies, or -1
     * @param supply   它为这样材料提供的数量 / how much of the material it supplies
     * @param consumes 完成时是否用掉这些 / whether the run uses those up when it finishes
     * @param product  完成时放上的产物组序号，否则 -1 / the index of the product stack it takes at completion, or -1
     * @param output   完成时放上的产物 / the product stack it takes at completion, or empty
     */
    public record Use(BlockPos pos, Role role, ItemStack stack, int material, int supply, boolean consumes, int product,
                      ItemStack output) {
        /**
         * Whether the run holds this bench, so it is locked while the run lasts.
         */
        public boolean held() {
            return role == Role.MATERIAL || role == Role.PRODUCT;
        }

        /**
         * Whether the run uses up everything on this bench, leaving it empty for a product.
         */
        public boolean freed() {
            return role == Role.MATERIAL && consumes && supply >= stack.getCount();
        }

        private Use withProduct(int index, ItemStack product) {
            return new Use(pos, role, stack, material, supply, consumes, index, product);
        }

        /**
         * A held bench as the table saves it; what lies on the bench is the bench's own to save.
         */
        public CompoundTag write() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("pos", pos.asLong());
            tag.putString("role", role.name());
            tag.putInt("material", material);
            tag.putInt("supply", supply);
            tag.putBoolean("consumes", consumes);
            tag.putInt("product", product);
            if (!output.isEmpty()) tag.put("output", output.save(new CompoundTag()));
            return tag;
        }

        public static Optional<Use> read(CompoundTag tag) {
            try {
                return Optional.of(new Use(BlockPos.of(tag.getLong("pos")), Role.valueOf(tag.getString("role")), ItemStack.EMPTY,
                        tag.getInt("material"), tag.getInt("supply"), tag.getBoolean("consumes"), tag.getInt("product"),
                        tag.contains("output", Tag.TAG_COMPOUND) ? ItemStack.of(tag.getCompound("output")) : ItemStack.EMPTY));
            } catch (IllegalArgumentException unknown) {
                return Optional.empty();
            }
        }

        public static ListTag write(List<Use> uses) {
            ListTag list = new ListTag();
            for (Use use : uses) list.add(use.write());
            return list;
        }

        public static List<Use> read(ListTag list) {
            List<Use> uses = new ArrayList<>();
            for (Tag raw : list) read((CompoundTag) raw).filter(Use::held).ifPresent(uses::add);
            return uses;
        }
    }

    /**
     * 世界里的桌子分给一项实验的结果：每张桌子的用途、给界面的说明行、桌上标签，以及能不能开始。
     * The benches of the world given out to one experiment: each bench's part, the lines for the screens, the labels
     * above the benches, and whether the experiment can start.
     */
    public record Plan(List<Use> uses, List<Line> lines, boolean ready) {
        public static final Plan NONE = new Plan(List.of(), List.of(), true);

        public Plan {
            uses = List.copyOf(uses);
            lines = List.copyOf(lines);
        }

        /**
         * The benches the run would hold.
         */
        public List<Use> held() {
            return uses.stream().filter(Use::held).toList();
        }

        public List<Mark> marks(ProjectRequirement definition) {
            List<Mark> marks = new ArrayList<>();
            for (Use use : uses) marks.add(new Mark(use.pos(), use.role(), label(definition, use)));
            return marks;
        }
    }

    /**
     * 世界里的一张桌子给客户端的样子：位置、用途和桌上方的一行字。
     * One bench as the client draws it: where it is, its part, and the line written above it.
     */
    public record Mark(BlockPos pos, Role role, Line label) {
        public CompoundTag write() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("pos", pos.asLong());
            tag.putString("role", role.name());
            tag.put("label", new ExperimentReport(List.of(label)).write());
            return tag;
        }

        public static Optional<Mark> read(CompoundTag tag) {
            try {
                var lines = ExperimentReport.read(tag.getCompound("label")).lines();
                return lines.isEmpty() ? Optional.empty()
                        : Optional.of(new Mark(BlockPos.of(tag.getLong("pos")), Role.valueOf(tag.getString("role")), lines.get(0)));
            } catch (IllegalArgumentException unknown) {
                return Optional.empty();
            }
        }

        public static ListTag write(List<Mark> marks) {
            ListTag list = new ListTag();
            for (Mark mark : marks) list.add(mark.write());
            return list;
        }

        public static List<Mark> read(ListTag list) {
            List<Mark> marks = new ArrayList<>();
            for (Tag raw : list) read((CompoundTag) raw).ifPresent(marks::add);
            return marks;
        }
    }

    /**
     * 把找到的桌子分给一项实验。没有材料也没有产物时什么也不要。
     * Gives the found benches out to one experiment; one with no materials and no products needs none.
     */
    public static Plan plan(ProjectRequirement definition, List<Found> found) {
        List<ProjectRequirement.Material> materials = definition.materials();
        List<ItemStack> outputs = productStacks(definition);
        if (materials.isEmpty() && outputs.isEmpty()) return Plan.NONE;

        Map<BlockPos, Use> taken = new LinkedHashMap<>();
        List<Found> free = new ArrayList<>();
        for (Found bench : found) if (bench.problem() == Problem.NONE) free.add(bench);

        // Specific materials choose first, so a tag or a tool action does not take the only bench an item needs.
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < materials.size(); i++) order.add(i);
        order.sort(Comparator.comparingInt(i -> materials.get(i).item().isPresent() ? 0 : materials.get(i).tag().isPresent() ? 1 : 2));
        for (int index : order) {
            var material = materials.get(index);
            List<Found> matching = new ArrayList<>();
            for (Found bench : free)
                if (!taken.containsKey(bench.pos()) && material.matches(bench.stack())) matching.add(bench);
            int need = material.count();
            for (Found bench : choose(matching, need)) {
                int supply = Math.min(need, bench.stack().getCount());
                need -= supply;
                taken.put(bench.pos(), new Use(bench.pos(), Role.MATERIAL, bench.stack(), index, supply, !material.returnOnComplete(), -1, ItemStack.EMPTY));
            }
        }

        // Products go onto benches their materials leave empty, then onto empty benches nobody needs.
        List<BlockPos> freed = new ArrayList<>();
        for (Use use : taken.values()) if (use.freed()) freed.add(use.pos());
        List<Found> empty = new ArrayList<>();
        for (Found bench : free) if (!taken.containsKey(bench.pos()) && bench.stack().isEmpty()) empty.add(bench);
        int nextFreed = 0, nextEmpty = 0;
        for (int i = 0; i < outputs.size(); i++) {
            if (nextFreed < freed.size()) {
                BlockPos pos = freed.get(nextFreed++);
                taken.put(pos, taken.get(pos).withProduct(i, outputs.get(i)));
            } else if (nextEmpty < empty.size()) {
                Found bench = empty.get(nextEmpty++);
                taken.put(bench.pos(), new Use(bench.pos(), Role.PRODUCT, ItemStack.EMPTY, -1, 0, false, i, outputs.get(i)));
            }
        }
        Count count = count(definition);
        return finish(definition, found, taken, count.extraMax() > 0 ? new Line("bench.need.extra", List.of(count.total(), count.extra()), true)
                : new Line("bench.need", List.of(count.total()), true));
    }

    /**
     * 运行中的实验核对它持有的桌子。
     * The benches a running experiment holds, checked again.
     *
     * @param plan  给界面的分配 / the plan for the screens
     * @param holds 往后持有的桌子：没变就是原来那些，能用别的桌子重新分好时换成新的 / the benches to hold from now on: the
     *              same ones while they stand, new ones when the old fail and other benches can do
     */
    public record Held(Plan plan, List<Use> holds) {
    }

    /**
     * 持有的桌子都在、材料都够、留给产物的仍空着，就照旧；否则看能不能用方框里别的桌子重新分好，不能就保留原来的，
     * 由不满足的行让实验暂停。
     * <p>
     * While every held bench stands with its material and the product benches stay empty, nothing changes. Otherwise the
     * benches of the box are given out again; if that does not work out either the old holds stay, and the failing lines
     * pause the run. A held bench in an unloaded chunk counts as it was left: nothing there can change it.
     *
     * @param loaded 位置所在区块是否已加载 / whether a position's chunk is loaded
     */
    public static Held hold(ProjectRequirement definition, List<Use> holds, List<Found> found, java.util.function.Predicate<BlockPos> loaded) {
        Map<BlockPos, Found> at = new LinkedHashMap<>();
        for (Found bench : found) at.put(bench.pos(), bench);
        Map<BlockPos, Use> taken = new LinkedHashMap<>();
        boolean intact = true;
        for (Use use : holds) {
            if (!at.containsKey(use.pos()) && !loaded.test(use.pos())) {
                taken.put(use.pos(), use);
                continue;
            }
            Found bench = at.get(use.pos());
            boolean ok = bench != null && bench.problem() == Problem.NONE;
            if (ok && use.role() == Role.MATERIAL) {
                var material = use.material() < definition.materials().size() ? definition.materials().get(use.material()) : null;
                ok = material != null && material.matches(bench.stack()) && bench.stack().getCount() >= use.supply();
            } else if (ok) ok = bench.stack().isEmpty();
            if (!ok) intact = false;
            else
                taken.put(use.pos(), new Use(use.pos(), use.role(), bench.stack(), use.material(), use.supply(), use.consumes(), use.product(), use.output()));
        }
        if (intact)
            return new Held(finish(definition, found, taken, new Line("bench.locked", List.of(Arg.text(holds.size())), true)), holds);
        Plan again = plan(definition, found);
        if (again.ready()) return new Held(again, again.held());
        // Show what is missing, and where the held benches stood.
        List<Use> uses = new ArrayList<>(again.uses());
        for (Use use : holds)
            if (!at.containsKey(use.pos()))
                uses.add(new Use(use.pos(), Role.MISSING, ItemStack.EMPTY, use.material(), use.supply(), use.consumes(), use.product(), use.output()));
        return new Held(new Plan(uses, again.lines(), false), holds);
    }

    /**
     * Roles for the benches nobody takes, and the lines: the header, a line per material and product, the hints.
     */
    private static Plan finish(ProjectRequirement definition, List<Found> found, Map<BlockPos, Use> taken, Line header) {
        List<ProjectRequirement.Material> materials = definition.materials();
        int[] have = new int[materials.size()];
        int[] placedOn = new int[productStacks(definition).size()];
        for (Use use : taken.values()) {
            if (use.role() == Role.MATERIAL && use.material() >= 0 && use.material() < have.length)
                have[use.material()] += use.supply();
            if (use.product() >= 0 && use.product() < placedOn.length)
                placedOn[use.product()] = use.role() == Role.MATERIAL ? 1 : 2;
        }
        List<Use> uses = new ArrayList<>();
        int outside = 0, blocked = 0, held = 0, unused = 0;
        for (Found bench : found) {
            Use use = taken.get(bench.pos());
            if (use == null) {
                Role role = switch (bench.problem()) {
                    case OUTSIDE -> Role.OUTSIDE;
                    case BLOCKED -> Role.BLOCKED;
                    case HELD -> Role.HELD;
                    case NONE -> bench.stack().isEmpty() ? Role.SPARE : Role.UNUSED;
                };
                switch (role) {
                    case OUTSIDE -> outside++;
                    case BLOCKED -> blocked++;
                    case HELD -> held++;
                    case UNUSED -> unused++;
                    default -> {
                    }
                }
                use = new Use(bench.pos(), role, bench.stack(), -1, 0, false, -1, ItemStack.EMPTY);
            }
            uses.add(use);
        }

        List<Line> lines = new ArrayList<>();
        lines.add(header);
        boolean ready = true;
        for (int i = 0; i < materials.size(); i++) {
            var material = materials.get(i);
            int got = Math.min(have[i], material.count());
            boolean ok = got >= material.count();
            ready &= ok;
            lines.add(new Line(material.returnOnComplete() ? "bench.material.returned" : "bench.material",
                    List.of(name(material), Arg.text(got), Arg.text(material.count())), ok));
        }
        boolean productsShort = false;
        int first = 0;
        for (var product : definition.results()) {
            int stacks = stacksOf(product), placed = 0, freedFrom = -1;
            boolean allFreed = true;
            for (int k = first; k < first + stacks; k++) {
                if (placedOn[k] > 0) placed++;
                if (placedOn[k] != 1) allFreed = false;
                else if (freedFrom < 0) freedFrom = materialOn(taken, k);
            }
            first += stacks;
            if (stacks == 0) continue;
            Arg item = Arg.item(product.item()), amount = Arg.text(product.count());
            if (placed < stacks) {
                ready = false;
                productsShort = true;
                lines.add(new Line("bench.product.short", List.of(item, amount, Arg.text(stacks - placed)), false));
            } else if (stacks > 1)
                lines.add(new Line("bench.product.stacks", List.of(item, amount, Arg.text(stacks)), true));
            else if (allFreed && freedFrom >= 0)
                lines.add(new Line("bench.product.freed", List.of(item, amount, name(materials.get(freedFrom))), true));
            else lines.add(new Line("bench.product.empty", List.of(item, amount), true));
        }
        int overfull = 0;
        for (Use use : taken.values()) if (use.role() == Role.MATERIAL && use.consumes() && !use.freed()) overfull++;
        if (outside > 0) lines.add(new Line("bench.hint.outside", List.of(Arg.text(outside)), true));
        if (blocked > 0) lines.add(new Line("bench.hint.blocked", List.of(Arg.text(blocked)), true));
        if (held > 0) lines.add(new Line("bench.hint.held", List.of(Arg.text(held)), true));
        if (unused > 0) lines.add(new Line("bench.hint.unused", List.of(Arg.text(unused)), true));
        if (productsShort && overfull > 0)
            lines.add(new Line("bench.hint.overfull", List.of(Arg.text(overfull)), true));
        return new Plan(uses, lines, ready);
    }

    private static int materialOn(Map<BlockPos, Use> taken, int product) {
        for (Use use : taken.values())
            if (use.product() == product && use.role() == Role.MATERIAL) return use.material();
        return -1;
    }

    /**
     * 一样材料挑哪些桌子：能正好凑够就用最少的桌子正好凑够（同样多时挑更满、更近的），这些桌子完成后都会空出来；
     * 凑不出就先挑能整桌用完的最满的一张，再挑多出最少的一张，直到够数。{@code matching} 已按远近排好。
     * <p>
     * Which benches one material takes. If some benches add up to the count exactly, the fewest of them that do,
     * preferring fuller and nearer ones; all of them are left empty at completion. Otherwise, one by one, the fullest
     * bench that it uses up whole, else the one with the smallest overflow, until the count is met. {@code matching}
     * comes nearest first.
     */
    static List<Found> choose(List<Found> matching, int count) {
        List<Found> order = new ArrayList<>(matching);
        order.sort(Comparator.comparingInt((Found bench) -> -bench.stack().getCount()));
        int n = order.size();
        final int none = Integer.MAX_VALUE / 2;
        // fewest[i][s]: the fewest benches from order[i..] that add up to exactly s.
        int[][] fewest = new int[n + 1][count + 1];
        java.util.Arrays.fill(fewest[n], none);
        fewest[n][0] = 0;
        for (int i = n - 1; i >= 0; i--) {
            int size = order.get(i).stack().getCount();
            for (int s = 0; s <= count; s++) {
                fewest[i][s] = fewest[i + 1][s];
                if (size <= s && fewest[i + 1][s - size] + 1 < fewest[i][s]) fewest[i][s] = fewest[i + 1][s - size] + 1;
            }
        }
        List<Found> chosen = new ArrayList<>();
        if (fewest[0][count] < none) {
            for (int i = 0, s = count; i < n && s > 0; i++) {
                int size = order.get(i).stack().getCount();
                if (size <= s && fewest[i + 1][s - size] + 1 == fewest[i][s]) {
                    chosen.add(order.get(i));
                    s -= size;
                }
            }
            return chosen;
        }
        Set<Found> left = new HashSet<>(order);
        int need = count;
        while (need > 0 && !left.isEmpty()) {
            Found pick = null;
            for (Found bench : order)
                if (left.contains(bench) && bench.stack().getCount() <= need) {
                    pick = bench;
                    break;
                }
            if (pick == null) {
                // None is used up whole: the smallest overflow, the nearest of equals.
                for (Found bench : order)
                    if (left.contains(bench) && (pick == null || bench.stack().getCount() < pick.stack().getCount()))
                        pick = bench;
            }
            left.remove(pick);
            chosen.add(pick);
            need -= Math.min(need, pick.stack().getCount());
        }
        return chosen;
    }

    /**
     * The line written above a bench in a site preview.
     */
    private static Line label(ProjectRequirement definition, Use use) {
        return switch (use.role()) {
            case MATERIAL -> {
                Arg material = name(definition.materials().get(use.material()));
                if (!use.consumes()) yield new Line("bench.label.kept", List.of(material), true);
                if (!use.freed()) yield new Line("bench.label.overfull", List.of(material, Arg.text(use.supply()),
                        Arg.text(use.stack().getCount() - use.supply())), true);
                yield use.output().isEmpty() ? new Line("bench.label.material", List.of(material, Arg.text(use.supply())), true)
                        : new Line("bench.label.material.then", List.of(material, Arg.text(use.supply()), item(use.output()),
                        Arg.text(use.output().getCount())), true);
            }
            case PRODUCT ->
                    new Line("bench.label.product", List.of(item(use.output()), Arg.text(use.output().getCount())), true);
            case SPARE -> new Line("bench.label.spare", List.of(), true);
            case UNUSED -> new Line("bench.label.unused", List.of(item(use.stack())), true);
            case OUTSIDE -> new Line("bench.label.outside", List.of(), false);
            case BLOCKED -> new Line("bench.label.blocked", List.of(), false);
            case HELD -> new Line("bench.label.held", List.of(), false);
            case MISSING -> new Line("bench.label.missing", List.of(), false);
        };
    }

    /**
     * The mark of a bench a running experiment holds that is no longer there.
     */
    public static Mark missing(BlockPos pos) {
        return new Mark(pos, Role.MISSING, new Line("bench.label.missing", List.of(), false));
    }
}
