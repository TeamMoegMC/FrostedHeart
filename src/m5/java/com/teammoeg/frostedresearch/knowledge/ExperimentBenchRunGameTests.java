package com.teammoeg.frostedresearch.knowledge;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedresearch.knowledge.definition.IdeaDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;

import static com.teammoeg.frostedresearch.knowledge.MergedResearchRunGameTests.*;
import static com.teammoeg.frostedresearch.knowledge.MergedRunDeviceGameTests.bench;
import static com.teammoeg.frostedresearch.knowledge.MergedRunDeviceGameTests.table;

/**
 * 实验台与实验桌一起运行：锁定、按顺序放产物、拆桌暂停、拆台解锁、旧存档交还，以及进行中的实验空间不许重叠。
 * <p>
 * Tables running with benches: locks, products placed in order, a broken bench pausing a run, a broken table freeing
 * its benches, items from old saves handed back once, and started experiment spaces that may not overlap.
 */
@GameTestHolder("frostedresearch_m6_devices")
@PrefixGameTestTemplate(false)
public final class ExperimentBenchRunGameTests {
    private ExperimentBenchRunGameTests() {
    }

    /** The merged study with experiments of its own in the early stage; the run ids and stage names stay the same. */
    static void installBenches() {
        var project = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"title":"Bench study","results":["m6_test:result"],"stages":[
                  {"id":"early","title":"Prepare","tasks":[
                    {"requirement":{"id":"first","type":"calculation","level":1}},
                    {"optional":true,"requirement":{"id":"bench_products","title":"Products","type":"experiment","duration":20,
                      "materials":[{"item":"minecraft:clay_ball"}],
                      "result":[{"item":"minecraft:brick","count":64},{"item":"minecraft:flower_pot"},{"item":"minecraft:bowl"}]}},
                    {"optional":true,"requirement":{"id":"bench_tool","title":"Tool","type":"experiment","duration":600,
                      "materials":[{"item":"minecraft:shears","return_on_complete":true}],"result":{"item":"minecraft:string","count":2}}},
                    {"optional":true,"requirement":{"id":"bench_plain","title":"Plain","type":"experiment","duration":600,
                      "materials":[{"item":"minecraft:clay_ball"}]}}
                  ]},
                  {"id":"late","title":"Fire","tasks":[{"requirement":{"id":"finish","type":"calculation","level":1}}]}
                ]}
                """)).getOrThrow(false, error -> {
        });
        var defs = new KnowledgeDefinitions.Snapshot(0,
                Map.of(IDEA, new IdeaDefinition("Idea", "", List.of(), List.of(PROJECT), true)),
                Map.of(RESULT, new ResultDefinition(new ResearchResult.Design(RESULT, List.of(new ResourceLocation("minecraft:oak_planks"))), "Result", "", List.of(), true)),
                Map.of(), Map.of(), Map.of(PROJECT, project), List.of());
        if (!KnowledgeDefinitions.validate(defs).isEmpty()) throw new IllegalStateException(KnowledgeDefinitions.validate(defs).toString());
        KnowledgeDefinitions.install(defs);
    }

    /** A team with the early research run open. */
    static void open(ControlledFurnaceGameTests.Actor actor) {
        var service = actor.service();
        service.learn(com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement.idea(IDEA), SOURCE,
                com.teammoeg.frostedresearch.knowledge.KnowledgeService.Grant.NORMAL);
        service.state().recordResearch(record(EARLY, 10, false));
    }

    private static void use(ControlledFurnaceGameTests.Actor actor, ExperimentBenchBlockEntity bench, ItemStack held) {
        actor.player.setItemInHand(InteractionHand.MAIN_HAND, held);
        bench.use(actor.player, InteractionHand.MAIN_HAND);
    }

    @GameTest(batch = "bench_run_products", template = "trial_kiln_empty", timeoutTicks = 120)
    public static void productsLandOnEmptiedThenEmptyBenchesInOrder(GameTestHelper h) {
        var scope = new ControlledFurnaceGameTests.Scope();
        try {
            installBenches();
            var actor = scope.actor(h);
            open(actor);
            var table = table(h, actor, new BlockPos(3, 1, 3));
            var clay = bench(h, new BlockPos(2, 1, 5), new ItemStack(Items.CLAY_BALL));
            var pot = bench(h, new BlockPos(3, 1, 5), ItemStack.EMPTY);
            var bowl = bench(h, new BlockPos(4, 1, 5), ItemStack.EMPTY);
            h.assertTrue(table.select(actor.player, EARLY, "bench_products") && table.start(actor.player), "one clay and two empty benches are enough");
            h.assertTrue(clay.lockKind() == ExperimentBenchBlockEntity.Kind.SUPPLY && pot.lockKind() == ExperimentBenchBlockEntity.Kind.PRODUCT
                    && bowl.lockKind() == ExperimentBenchBlockEntity.Kind.PRODUCT, "the clay supplies, the empty benches wait for products");
            use(actor, clay, ItemStack.EMPTY);
            h.assertTrue(clay.stack().is(Items.CLAY_BALL) && actor.player.getMainHandItem().isEmpty(), "a locked material cannot be taken");
            ItemStack dirt = new ItemStack(Items.DIRT, 3);
            use(actor, pot, dirt);
            h.assertTrue(pot.stack().isEmpty() && dirt.getCount() == 3, "nothing goes on a bench kept for a product");
            h.runAfterDelay(50, () -> ControlledFurnaceGameTests.guard(scope, () -> {
                try {
                    h.assertTrue(table.completed() == 1, "the run finished");
                    h.assertTrue(clay.stack().is(Items.BRICK) && clay.stack().getCount() == 64, "the bricks take the clay's emptied bench: " + clay.stack());
                    h.assertTrue(pot.stack().is(Items.FLOWER_POT) && bowl.stack().is(Items.BOWL), "the pot and the bowl take the empty benches nearest first");
                    h.assertTrue(clay.lockKind() == null && pot.lockKind() == null && bowl.lockKind() == null, "every bench is free again");
                    h.succeed();
                } finally {
                    scope.close();
                }
            }));
        } catch (RuntimeException | Error e) {
            scope.close();
            throw e;
        }
    }

    @GameTest(batch = "bench_run_pause", template = "trial_kiln_empty", timeoutTicks = 200)
    public static void aBrokenBenchPausesUntilAnotherDoes(GameTestHelper h) {
        var scope = new ControlledFurnaceGameTests.Scope();
        try {
            installBenches();
            var actor = scope.actor(h);
            open(actor);
            var table = table(h, actor, new BlockPos(3, 1, 3));
            var shears = bench(h, new BlockPos(2, 1, 5), new ItemStack(Items.SHEARS));
            bench(h, new BlockPos(3, 1, 5), ItemStack.EMPTY);
            h.assertTrue(table.select(actor.player, EARLY, "bench_tool") && table.start(actor.player), "the tool and an empty bench start the run");
            h.runAfterDelay(25, () -> ControlledFurnaceGameTests.guard(scope, () -> {
                int progress = table.progress();
                h.assertTrue(progress > 0 && table.status() == ExperimentTableBlockEntity.Status.RUNNING, "the run makes progress");
                h.setBlock(new BlockPos(3, 1, 5), Blocks.AIR);
                h.runAfterDelay(25, () -> ControlledFurnaceGameTests.guard(scope, () -> {
                    h.assertTrue(table.status() == ExperimentTableBlockEntity.Status.PAUSED && table.reason().equals("bench.product.short")
                            && table.progress() == progress, "without the string's bench the run pauses and keeps its progress: " + table.reason());
                    var replacement = bench(h, new BlockPos(4, 1, 5), ItemStack.EMPTY);
                    h.runAfterDelay(25, () -> ControlledFurnaceGameTests.guard(scope, () -> {
                        h.assertTrue(table.status() == ExperimentTableBlockEntity.Status.RUNNING && table.progress() > progress
                                && replacement.lockKind() == ExperimentBenchBlockEntity.Kind.PRODUCT, "a new empty bench takes over and the run resumes");
                        h.assertTrue(shears.lockKind() == ExperimentBenchBlockEntity.Kind.SUPPLY, "the tool stays locked throughout");
                        table.stop(actor.player);
                        try {
                            h.assertTrue(shears.lockKind() == null && replacement.lockKind() == null && shears.stack().is(Items.SHEARS)
                                    && table.progress() == 0, "stopping frees both benches and uses up nothing");
                            h.succeed();
                        } finally {
                            scope.close();
                        }
                    }));
                }));
            }));
        } catch (RuntimeException | Error e) {
            scope.close();
            throw e;
        }
    }

    @GameTest(batch = "bench_run_break", template = "trial_kiln_empty", timeoutTicks = 60)
    public static void breakingTheTableFreesItsBenches(GameTestHelper h) {
        try (var scope = new ControlledFurnaceGameTests.Scope()) {
            installBenches();
            var actor = scope.actor(h);
            open(actor);
            var table = table(h, actor, new BlockPos(3, 1, 3));
            var shears = bench(h, new BlockPos(2, 1, 5), new ItemStack(Items.SHEARS));
            var string = bench(h, new BlockPos(3, 1, 5), ItemStack.EMPTY);
            h.assertTrue(table.select(actor.player, EARLY, "bench_tool") && table.start(actor.player), "the run starts");
            h.assertTrue(shears.lockKind() != null && string.lockKind() != null, "both benches are locked");
            h.setBlock(new BlockPos(3, 1, 3), Blocks.AIR);
            h.assertTrue(shears.lockKind() == null && string.lockKind() == null && shears.stack().is(Items.SHEARS),
                    "a broken table frees its benches with everything on them");
            h.succeed();
        }
    }

    @GameTest(batch = "bench_run_legacy", template = "trial_kiln_empty", timeoutTicks = 60)
    public static void slotsOfAnOldTableComeBackOnce(GameTestHelper h) {
        try (var scope = new ControlledFurnaceGameTests.Scope()) {
            installBenches();
            var actor = scope.actor(h);
            open(actor);
            var table = table(h, actor, new BlockPos(3, 1, 3));
            // A table saved with slots: three clay waiting, two bottles to collect, a run that had taken the shears.
            CompoundTag old = table.saveWithFullMetadata();
            old.put("inventory", slots(new ItemStack(Items.CLAY_BALL, 3)));
            old.put("outputs", slots(new ItemStack(Items.GLASS_BOTTLE, 2)));
            ListTag spent = new ListTag();
            spent.add(new ItemStack(Items.SHEARS).save(new CompoundTag()));
            old.put("spent", spent);
            old.put("pending", slots(new ItemStack(Items.STRING, 2)));
            old.putUUID("run", EARLY);
            old.putString("requirement", "bench_tool");
            old.putString("status", "RUNNING");
            old.putInt("progress", 300);
            table.load(old);
            h.assertTrue(table.status() == ExperimentTableBlockEntity.Status.PREPARING && table.progress() == 0,
                    "an old run starts over from the benches");
            h.assertTrue(table.legacyItems().size() == 3, "the clay, the bottles and the taken shears wait; the unearned string does not: " + table.legacyItems());
            table.handBack(actor.player);
            var inventory = actor.player.getInventory();
            h.assertTrue(inventory.countItem(Items.CLAY_BALL) == 3 && inventory.countItem(Items.GLASS_BOTTLE) == 2 && inventory.countItem(Items.SHEARS) == 1
                    && inventory.countItem(Items.STRING) == 0, "the next teammate gets them back");
            table.handBack(actor.player);
            h.assertTrue(inventory.countItem(Items.CLAY_BALL) == 3 && table.legacyItems().isEmpty(), "only once");
            CompoundTag saved = table.saveWithFullMetadata();
            h.assertTrue(!saved.contains("inventory") && !saved.contains("legacy_items"), "the table saves no slots any more");
            h.succeed();
        }
    }

    private static CompoundTag slots(ItemStack stack) {
        CompoundTag handler = new CompoundTag();
        ListTag items = new ListTag();
        CompoundTag item = stack.save(new CompoundTag());
        item.putInt("Slot", 0);
        items.add(item);
        handler.put("Items", items);
        handler.putInt("Size", 3);
        return handler;
    }

    @GameTest(batch = "bench_run_overlap", template = "trial_kiln_empty", timeoutTicks = 60)
    public static void aStartedSpaceIsTheTeamsOwnUntilItEnds(GameTestHelper h) {
        try (var scope = new ControlledFurnaceGameTests.Scope()) {
            installBenches();
            var actor = scope.actor(h);
            open(actor);
            // Two boxes sharing x 3 to 5; each table's clay lies on its own side.
            var first = table(h, actor, new BlockPos(3, 1, 3));
            var second = table(h, actor, new BlockPos(5, 1, 3));
            bench(h, new BlockPos(1, 1, 4), new ItemStack(Items.CLAY_BALL));
            bench(h, new BlockPos(7, 1, 4), new ItemStack(Items.CLAY_BALL));
            h.assertTrue(first.select(actor.player, EARLY, "bench_plain") && second.select(actor.player, EARLY, "bench_plain"), "both tables choose it");
            h.assertTrue(first.report().lines().stream().noneMatch(line -> line.key().equals("site.occupied"))
                    && second.report().lines().stream().noneMatch(line -> line.key().equals("site.occupied")), "two preparing tables may overlap");
            h.assertTrue(first.start(actor.player), "the first to start takes the space");
            h.assertTrue(!second.start(actor.player) && second.report().lines().stream().anyMatch(line -> line.key().equals("site.occupied") && !line.ok()
                    && line.args().get(0).value().equals(first.getBlockPos().getX() + ", " + first.getBlockPos().getY() + ", " + first.getBlockPos().getZ())),
                    "the second sees the space taken by the first: " + second.report().lines());
            first.stop(actor.player);
            h.assertTrue(second.start(actor.player), "once the first stops the second may start");
            h.assertTrue(!first.start(actor.player), "and now the first waits");
            h.succeed();
        }
    }

    @GameTest(batch = "bench_run_overlap_teams", template = "trial_kiln_empty", timeoutTicks = 60)
    public static void anotherTeamCannotStartInAStartedSpace(GameTestHelper h) {
        try (var scope = new ControlledFurnaceGameTests.Scope()) {
            installBenches();
            var ours = scope.actor(h);
            var theirs = scope.actor(h);
            h.assertTrue(!ours.team.getId().equals(theirs.team.getId()), "two teams");
            open(ours);
            open(theirs);
            var first = table(h, ours, new BlockPos(3, 1, 3));
            var second = table(h, theirs, new BlockPos(5, 1, 3));
            bench(h, new BlockPos(1, 1, 4), new ItemStack(Items.CLAY_BALL));
            bench(h, new BlockPos(7, 1, 4), new ItemStack(Items.CLAY_BALL));
            h.assertTrue(first.select(ours.player, EARLY, "bench_plain") && second.select(theirs.player, EARLY, "bench_plain"), "each team chooses its own");
            h.assertTrue(first.start(ours.player) && !second.start(theirs.player), "a started space bars the other team too");
            first.stop(ours.player);
            h.assertTrue(second.start(theirs.player), "until the run there ends");
            h.succeed();
        }
    }
}
