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

import com.mojang.authlib.GameProfile;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRMain;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Material;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Result;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Site;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Space;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenches;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenches.Found;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenches.Plan;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenches.Problem;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenches.Role;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Arg;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport.Line;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSite;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 实验桌与标签显示：标签名用具体成员，桌子的数量与分配，锁。
 * <p>
 * Experiment benches and tag display: tag names by their members, how many benches an experiment needs and which
 * ones it takes, and bench locks.
 */
@GameTestHolder(FRMain.MODID)
@PrefixGameTestTemplate(false)
public final class ExperimentBenchGameTests {
    private ExperimentBenchGameTests() {
    }

    private static String key(Component component) {
        return component.getContents() instanceof TranslatableContents translatable ? translatable.getKey() : component.getString();
    }

    @GameTest(template = "experiment_site_empty")
    public static void tagNamesUseTheirMembers(GameTestHelper helper) {
        // An item tag without its own translation (the server has no mod or pack language) reads by its members.
        Arg planks = Arg.tag("item", "minecraft:planks");
        helper.assertTrue(planks.members().size() > 1 && planks.cycles(), "planks has several members: " + planks.members().size());
        helper.assertTrue(key(planks.component()).equals("gui.frostedresearch.experiment.tag.members"),
                "the fixed text names a member and a count, got " + key(planks.component()));
        helper.assertTrue(!key(planks.component(0)).equals(key(planks.component(1))) && key(planks.component(0)).startsWith("block.minecraft."),
                "a screen cycles member names: " + key(planks.component(0)) + " then " + key(planks.component(1)));
        helper.assertTrue(planks.icons().size() == planks.members().size(), "every plank has an icon");

        Arg logs = Arg.tag("block", "minecraft:logs");
        helper.assertTrue(logs.members().size() > 1 && !logs.icons().isEmpty(), "block tags show their blocks' items");
        Arg skeletons = Arg.tag("entity_type", "minecraft:skeletons");
        helper.assertTrue(skeletons.members().size() > 1 && !skeletons.icons().isEmpty(), "entity tags show spawn eggs");
        // Forge loads the mods' English text on the server too, so a tag with a translation keeps it.
        Arg forests = Arg.tag("worldgen.biome", "minecraft:is_forest");
        helper.assertTrue(forests.members().size() > 1 && key(forests.members().get(0).name()).startsWith("biome.minecraft."),
                "biome tags list biome names: " + forests.members().size());
        helper.assertTrue(key(forests.component()).equals("tag.worldgen.biome.minecraft.is_forest")
                && key(forests.component(1)).equals("tag.worldgen.biome.minecraft.is_forest"), "a translated tag keeps its name while its icons cycle");

        Arg clay = Arg.item(new ResourceLocation("minecraft:clay_ball"));
        helper.assertTrue(key(clay.component()).equals("item.minecraft.clay_ball") && !clay.cycles()
                && clay.icons().size() == 1 && clay.icons().get(0).is(Items.CLAY_BALL), "one item is named and drawn as itself");
        Arg water = Arg.block(new ResourceLocation("minecraft:water"));
        helper.assertTrue(water.icons().size() == 1 && water.icons().get(0).is(Items.WATER_BUCKET), "a fluid block is drawn as its bucket");
        Arg pick = Arg.tool("prospector_pick");
        helper.assertTrue(pick.members().size() >= 3 && key(pick.component()).equals("knowledge.frostedresearch.tool_action.prospector_pick"),
                "a tool action keeps its name and cycles every tool that can do it: " + pick.members().size());

        Arg nothing = Arg.tag("item", "frostedresearch:no_such_tag");
        helper.assertTrue(nothing.component().getString().equals("#frostedresearch:no_such_tag") && nothing.members().isEmpty(),
                "only an empty tag falls back to its id");
        helper.succeed();
    }

    private static InteractionResult use(ExperimentBenchBlockEntity bench, FakePlayer player, ItemStack held, boolean sneaking) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.setShiftKeyDown(sneaking);
        return bench.use(player, InteractionHand.MAIN_HAND);
    }

    @GameTest(template = "experiment_site_empty")
    public static void benchHoldsOneStackOfOneItem(GameTestHelper helper) {
        BlockPos at = new BlockPos(8, 1, 8);
        helper.setBlock(at, FRContents.Blocks.EXPERIMENT_BENCH.get());
        var bench = (ExperimentBenchBlockEntity) helper.getBlockEntity(at);
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "BenchTester"));

        ItemStack clay = new ItemStack(Items.CLAY_BALL, 10);
        use(bench, player, clay, false);
        helper.assertTrue(bench.stack().is(Items.CLAY_BALL) && bench.stack().getCount() == 10 && clay.isEmpty(), "the whole held stack goes on the bench");
        ItemStack more = new ItemStack(Items.CLAY_BALL, 60);
        use(bench, player, more, false);
        helper.assertTrue(bench.stack().getCount() == 64 && more.getCount() == 6, "the same item tops the bench up to one stack: " + bench.stack().getCount());
        use(bench, player, more, false);
        helper.assertTrue(bench.stack().getCount() == 64 && more.getCount() == 6, "a full bench takes no more");
        ItemStack dirt = new ItemStack(Items.DIRT, 5);
        use(bench, player, dirt, false);
        helper.assertTrue(bench.stack().is(Items.CLAY_BALL) && dirt.getCount() == 5, "a different item is refused, never swapped");
        ItemStack benchItem = new ItemStack(FRContents.Blocks.EXPERIMENT_BENCH.get());
        helper.assertTrue(use(bench, player, benchItem, false) == InteractionResult.PASS && benchItem.getCount() == 1,
                "holding a bench places a block beside it instead");

        use(bench, player, ItemStack.EMPTY, false);
        helper.assertTrue(bench.stack().isEmpty() && player.getMainHandItem().is(Items.CLAY_BALL) && player.getMainHandItem().getCount() == 64,
                "an empty hand takes the whole stack back");
        ItemStack few = new ItemStack(Items.CLAY_BALL, 5);
        use(bench, player, few, true);
        helper.assertTrue(bench.stack().getCount() == 1 && few.getCount() == 4, "sneaking puts one item");
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        use(bench, player, pick, false);
        helper.assertTrue(bench.stack().getCount() == 1, "a different item is refused on a part-filled bench too");

        // A table in an unloaded chunk keeps its lock; both ways are refused while it holds.
        UUID session = UUID.randomUUID();
        BlockPos far = helper.absolutePos(at).offset(40_000, 0, 0);
        bench.lock(far, session, ExperimentBenchBlockEntity.Kind.SUPPLY);
        use(bench, player, ItemStack.EMPTY, false);
        helper.assertTrue(bench.stack().getCount() == 1 && player.getMainHandItem().isEmpty(), "a locked material stays on the bench");
        ItemStack topUp = new ItemStack(Items.CLAY_BALL, 3);
        use(bench, player, topUp, false);
        helper.assertTrue(bench.stack().getCount() == 1 && topUp.getCount() == 3, "nothing goes on a locked bench either");
        helper.assertTrue(bench.lockKind() == ExperimentBenchBlockEntity.Kind.SUPPLY && bench.lockedByOther(helper.absolutePos(at)),
                "the lock stays while its table cannot be checked");
        bench.unlock(helper.absolutePos(at.east()), session);
        helper.assertTrue(bench.liveLock() != null, "only the locking table can unlock");

        // A loaded position without a table frees the bench at the next look.
        bench.lock(helper.absolutePos(at.east()), session, ExperimentBenchBlockEntity.Kind.PRODUCT);
        helper.assertTrue(bench.liveLock() == null && bench.lockKind() == null, "a lock without its table is dropped");
        use(bench, player, ItemStack.EMPTY, false);
        helper.assertTrue(bench.stack().isEmpty() && player.getMainHandItem().getCount() == 1, "a freed bench gives its item back");

        // A product only lands on an empty bench; a broken bench drops what it holds.
        helper.assertTrue(bench.receive(new ItemStack(Items.BRICK, 64)) && !bench.receive(new ItemStack(Items.FLOWER_POT)),
                "a product needs an empty bench");
        ItemStack used = bench.take(10);
        helper.assertTrue(used.getCount() == 10 && bench.stack().getCount() == 54, "a finished run takes what it used");
        helper.destroyBlock(at);
        helper.assertItemEntityCountIs(Items.BRICK, at, 2.0, 54);
        helper.succeed();
    }

    // ---- Bench counts and allocation ----------------------------------------------------------------------------

    private static final Space SITE = Space.NONE.withSite(Site.DEFAULT);

    private static ResourceLocation id(Item item) {
        return net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(item);
    }

    private static Material item(Item item, int count, boolean kept) {
        return new Material(Optional.of(id(item)), Optional.empty(), count, kept, Optional.empty());
    }

    private static Material tag(String tag, int count) {
        return new Material(Optional.empty(), Optional.of(new ResourceLocation(tag)), count, false, Optional.empty());
    }

    private static Result product(Item item, int count) {
        return new Result(id(item), count);
    }

    private static ProjectRequirement experiment(List<Material> materials, Result... products) {
        return ProjectRequirement.experiment("bench_test", "Bench test", 1, 200, materials, SITE).withResults(List.of(products));
    }

    private static Found bench(int x, Item item, int count) {
        return new Found(new BlockPos(x, 0, 0), item == null ? ItemStack.EMPTY : new ItemStack(item, count), Problem.NONE);
    }

    private static Line line(Plan plan, String key) {
        return plan.lines().stream().filter(line -> line.key().equals(key)).findFirst().orElseThrow(() -> new AssertionError("no " + key + ": " + plan.lines()));
    }

    private static ExperimentBenches.Use at(Plan plan, int x) {
        return plan.uses().stream().filter(use -> use.pos().getX() == x).findFirst().orElseThrow();
    }

    @GameTest(template = "experiment_site_empty")
    public static void benchCountReadsTheDefinition(GameTestHelper helper) {
        // Shears stay, paper is used up and its bench takes the book.
        var book = ExperimentBenches.count(experiment(List.of(item(Items.SHEARS, 1, true), item(Items.PAPER, 3, false)), product(Items.BOOK, 1)));
        helper.assertTrue(book.min() == 2 && book.max() == 2 && book.extraMax() == 0, "shears and paper take two benches, the book the paper's: " + book);
        // The clay's bench takes the bricks; the pot and the bowl each need an empty bench.
        var bricks = ExperimentBenches.count(experiment(List.of(item(Items.CLAY_BALL, 1, false)),
                product(Items.BRICK, 64), product(Items.FLOWER_POT, 1), product(Items.BOWL, 1)));
        helper.assertTrue(bricks.min() == 3 && bricks.max() == 3 && bricks.extraMin() == 2 && bricks.extraMax() == 2, "one clay bench and two empty ones: " + bricks);
        // Twenty pearls stack by 16, so they take two benches; a tool takes one and stays.
        var pearls = ExperimentBenches.count(experiment(List.of(item(Items.ENDER_PEARL, 20, false))));
        helper.assertTrue(pearls.min() == 2 && pearls.max() == 2, "twenty pearls take two benches: " + pearls);
        var pick = ExperimentBenches.count(experiment(List.of(new Material(Optional.empty(), Optional.empty(), 1, true, Optional.of("prospector_pick")))));
        helper.assertTrue(pick.min() == 1 && pick.max() == 1 && pick.extraMax() == 0, "a tool takes one bench: " + pick);
        // Books stack by 64, enchanted books by one: two of any of them take one or two benches.
        var books = ExperimentBenches.count(experiment(List.of(tag("minecraft:bookshelf_books", 2))));
        helper.assertTrue(books.min() == 1 && books.max() == 2 && books.total().value().equals("1–2"), "a tag of mixed stacks gives a range: " + books);
        helper.assertTrue(!ExperimentBenches.count(experiment(List.of())).any() && ExperimentBenches.plan(experiment(List.of()), List.of()).lines().isEmpty(),
                "an experiment without materials or products needs no bench");
        // A product with nothing used up asks for an empty bench of its own.
        var made = ExperimentBenches.count(experiment(List.of(), product(Items.BREAD, 3)));
        helper.assertTrue(made.min() == 1 && made.extraMax() == 1, "a product alone needs one empty bench: " + made);
        helper.succeed();
    }

    @GameTest(template = "experiment_site_empty")
    public static void allocationUsesUpWholeBenches(GameTestHelper helper) {
        var paper = experiment(List.of(item(Items.PAPER, 3, false)), product(Items.BOOK, 1));
        // The bench with exactly three empties for the book; the fuller one is left over.
        Plan exact = ExperimentBenches.plan(paper, List.of(bench(1, Items.PAPER, 5), bench(2, Items.PAPER, 3), bench(3, null, 0)));
        helper.assertTrue(exact.ready() && at(exact, 2).role() == Role.MATERIAL && at(exact, 2).freed() && at(exact, 2).product() == 0,
                "the bench used up whole takes the book: " + exact.uses());
        helper.assertTrue(at(exact, 1).role() == Role.UNUSED && at(exact, 3).role() == Role.SPARE, "the rest is left over or spare");
        helper.assertTrue(line(exact, "bench.product.freed").ok() && line(exact, "bench.material").args().get(1).value().equals("3"), "the lines say so: " + exact.lines());

        // Too much paper on the only bench: nothing is left empty for the book.
        Plan over = ExperimentBenches.plan(paper, List.of(bench(1, Items.PAPER, 5)));
        helper.assertTrue(!over.ready() && line(over, "bench.material").ok() && !line(over, "bench.product.short").ok()
                && line(over, "bench.hint.overfull").args().get(0).value().equals("1"), "an overfull bench leaves the book short: " + over.lines());
        Plan spare = ExperimentBenches.plan(paper, List.of(bench(1, Items.PAPER, 5), bench(2, null, 0)));
        helper.assertTrue(spare.ready() && at(spare, 2).role() == Role.PRODUCT, "an empty bench takes the book instead");

        // Twenty pearls: sixteen and four add up exactly; two full benches leave one partly used.
        var pearls = experiment(List.of(item(Items.ENDER_PEARL, 20, false)));
        Plan split = ExperimentBenches.plan(pearls, List.of(bench(1, Items.ENDER_PEARL, 16), bench(2, Items.ENDER_PEARL, 16), bench(3, Items.ENDER_PEARL, 4)));
        helper.assertTrue(split.ready() && at(split, 1).freed() && at(split, 3).freed() && at(split, 2).role() == Role.UNUSED,
                "the exact pair is used up: " + split.uses());
        Plan greedy = ExperimentBenches.plan(pearls, List.of(bench(1, Items.ENDER_PEARL, 16), bench(2, Items.ENDER_PEARL, 16)));
        helper.assertTrue(greedy.ready() && at(greedy, 1).freed() && !at(greedy, 2).freed() && at(greedy, 2).supply() == 4,
                "the second bench gives only what is missing: " + greedy.uses());
        Plan short_ = ExperimentBenches.plan(pearls, List.of(bench(1, Items.ENDER_PEARL, 16)));
        helper.assertTrue(!short_.ready() && line(short_, "bench.material").args().get(1).value().equals("16"), "sixteen of twenty is short");

        // An item picks before a tag, so the tag cannot take the only bench the item fits.
        var planks = experiment(List.of(tag("minecraft:planks", 1), item(Items.OAK_PLANKS, 1, false)));
        Plan specific = ExperimentBenches.plan(planks, List.of(bench(1, Items.OAK_PLANKS, 1), bench(2, Items.BIRCH_PLANKS, 1)));
        helper.assertTrue(specific.ready() && at(specific, 1).material() == 1 && at(specific, 2).material() == 0, "oak for the item, birch for the tag: " + specific.uses());

        // Products in order: the bricks on the clay's bench, then the pot and the bowl on empty ones.
        var clay = experiment(List.of(item(Items.CLAY_BALL, 1, false)), product(Items.BRICK, 64), product(Items.FLOWER_POT, 1), product(Items.BOWL, 1));
        Plan products = ExperimentBenches.plan(clay, List.of(bench(1, Items.CLAY_BALL, 1), bench(2, null, 0), bench(3, null, 0)));
        helper.assertTrue(products.ready() && at(products, 1).output().is(Items.BRICK) && at(products, 2).output().is(Items.FLOWER_POT)
                && at(products, 3).output().is(Items.BOWL), "products go onto emptied, then empty benches in order: " + products.uses());
        Plan missing = ExperimentBenches.plan(clay, List.of(bench(1, Items.CLAY_BALL, 1), bench(2, null, 0)));
        helper.assertTrue(!missing.ready() && line(missing, "bench.product.short").args().get(0).value().equals("minecraft:bowl"), "the last product lacks a bench");
        helper.assertTrue(missing.held().size() == 2, "the run would hold the clay's bench and the pot's");

        // A kept tool's bench is never emptied, so a product needs a bench of its own.
        var shears = experiment(List.of(item(Items.SHEARS, 1, true)), product(Items.STRING, 2));
        Plan kept = ExperimentBenches.plan(shears, List.of(bench(1, Items.SHEARS, 1), bench(2, null, 0)));
        helper.assertTrue(kept.ready() && !at(kept, 1).consumes() && at(kept, 2).role() == Role.PRODUCT, "the string goes on the empty bench");
        helper.succeed();
    }

    @GameTest(template = "experiment_site_empty")
    public static void onlyBenchesInsideWithAirAboveCount(GameTestHelper helper) {
        BlockPos table = new BlockPos(8, 2, 8);
        for (int x = 2; x <= 14; x++)
            for (int z = 2; z <= 14; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        var box = ExperimentSite.Box.of(helper.absolutePos(table), Site.DEFAULT);
        var benchBlock = FRContents.Blocks.EXPERIMENT_BENCH.get();
        helper.setBlock(table.east(), benchBlock);
        helper.setBlock(table.west(), benchBlock);
        helper.setBlock(table.west().above(), Blocks.STONE);
        helper.setBlock(table.east(3), benchBlock);
        helper.setBlock(table.south(5), benchBlock);
        List<Found> found = ExperimentBenches.find(helper.getLevel(), box);
        helper.assertTrue(found.size() == 3, "benches in the box and two blocks around it are found: " + found);
        helper.assertTrue(found.stream().anyMatch(bench -> bench.pos().equals(helper.absolutePos(table.east())) && bench.problem() == Problem.NONE),
                "the free bench counts: " + found);
        helper.assertTrue(found.stream().anyMatch(bench -> bench.pos().equals(helper.absolutePos(table.west())) && bench.problem() == Problem.BLOCKED),
                "a covered bench does not count");
        helper.assertTrue(found.stream().anyMatch(bench -> bench.pos().equals(helper.absolutePos(table.east(3))) && bench.problem() == Problem.OUTSIDE),
                "a bench just outside is found to say so");
        // A bench on the floor layer is outside the box too.
        helper.setBlock(new BlockPos(9, 1, 9), benchBlock);
        helper.assertTrue(ExperimentBenches.find(helper.getLevel(), box).stream()
                .anyMatch(bench -> bench.pos().equals(helper.absolutePos(new BlockPos(9, 1, 9))) && bench.problem() == Problem.OUTSIDE), "the floor layer is not inside");

        var plan = ExperimentBenches.plan(experiment(List.of(item(Items.PAPER, 1, false))), ExperimentBenches.find(helper.getLevel(), box));
        helper.assertTrue(line(plan, "bench.hint.outside").args().get(0).value().equals("2") && line(plan, "bench.hint.blocked").args().get(0).value().equals("1"),
                "the hints count the benches that do not count: " + plan.lines());
        // Benches take up room in the box but are not blocks the space asks for.
        var bench = (ExperimentBenchBlockEntity) helper.getBlockEntity(table.east());
        bench.setStack(new ItemStack(Items.PAPER));
        var ready = ExperimentBenches.plan(experiment(List.of(item(Items.PAPER, 1, false))), ExperimentBenches.find(helper.getLevel(), box));
        helper.assertTrue(ready.ready(), "the paper on the free bench is ready: " + ready.lines());
        helper.succeed();
    }

    @GameTest(template = "experiment_site_empty")
    public static void definitionsCheckBenchesAndProducts(GameTestHelper helper) {
        // One product reads and writes as an object, several as a list.
        var one = experiment(List.of(item(Items.PAPER, 1, false)), product(Items.BOOK, 1));
        var json = ProjectRequirement.CODEC.encodeStart(JsonOps.INSTANCE, one).result().orElseThrow().getAsJsonObject();
        helper.assertTrue(json.get("result").isJsonObject(), "a single product is an object: " + json.get("result"));
        var two = one.withResults(List.of(product(Items.BOOK, 1), product(Items.PAPER, 2)));
        JsonObject listed = ProjectRequirement.CODEC.encodeStart(JsonOps.INSTANCE, two).result().orElseThrow().getAsJsonObject();
        helper.assertTrue(listed.get("result").isJsonArray() && ProjectRequirement.CODEC.parse(JsonOps.INSTANCE, listed).result().orElseThrow().results().size() == 2,
                "several products are a list and read back: " + listed.get("result"));

        // Materials without a site get the default one.
        var bare = ProjectRequirement.experiment("bare", "Bare", 1, 200, List.of(item(Items.PAPER, 1, false)), Space.NONE);
        helper.assertTrue(bare.space().site().equals(Optional.of(Site.DEFAULT)), "a material needs a site to stand in: " + bare.space());
        var none = ProjectRequirement.experiment("none", "None", 1, 200, List.of(), Space.NONE);
        helper.assertTrue(none.space().site().isEmpty(), "an experiment without items keeps having no site");

        List<String> errors = new ArrayList<>();
        List<Material> many = new ArrayList<>();
        for (int i = 0; i < 17; i++) many.add(item(Items.PAPER, 1, false));
        experiment(many).validate(errors);
        helper.assertTrue(errors.stream().anyMatch(error -> error.contains("at most 16 materials")), "seventeen materials are too many: " + errors);
        errors.clear();
        experiment(List.of(item(Items.IRON_SWORD, 33, false))).validate(errors);
        helper.assertTrue(errors.stream().anyMatch(error -> error.contains("at most 32 experiment benches")), "33 unstackable swords need too many benches: " + errors);
        errors.clear();
        experiment(List.of(item(Items.IRON_SWORD, 32, false))).validate(errors);
        helper.assertTrue(errors.isEmpty(), "32 benches are allowed: " + errors);
        List<Result> products = new ArrayList<>();
        for (int i = 0; i < 17; i++) products.add(product(Items.BOOK, 1));
        experiment(List.of()).withResults(products).validate(errors);
        helper.assertTrue(errors.stream().anyMatch(error -> error.contains("at most 16 products")), "seventeen products are too many: " + errors);
        errors.clear();
        experiment(List.of(), product(Items.BOOK, 65)).validate(errors);
        helper.assertTrue(errors.stream().anyMatch(error -> error.contains("1 to 64")), "a product is at most 64: " + errors);
        errors.clear();
        var benchBlock = new ProjectRequirement.BlockCount(Optional.of(ProjectRequirement.EXPERIMENT_BENCH), Optional.empty(), 1);
        ProjectRequirement.experiment("blocks", "Blocks", 1, 200, List.of(),
                new Space(Optional.of(Site.DEFAULT), SITE.minOpenness(), SITE.exposure(), SITE.room(), SITE.temperature(), List.of(),
                        SITE.altitude(), SITE.light(), List.of(benchBlock), List.of(), Optional.empty())).validate(errors);
        helper.assertTrue(errors.stream().anyMatch(error -> error.contains("not as space blocks")), "a space cannot ask for benches as blocks: " + errors);
        helper.succeed();
    }
}
