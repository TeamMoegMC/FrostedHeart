package com.teammoeg.frostedresearch.knowledge;

import com.google.gson.JsonParser;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.*;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.knowledge.definition.*;
import com.teammoeg.frostedresearch.knowledge.experiment.*;
import com.teammoeg.frostedresearch.knowledge.experiment.TrialKilnBlock.Phase;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationSampling;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraftforge.gametest.*;
import java.util.*;

@GameTestHolder("frostedresearch_m3")
@PrefixGameTestTemplate(false)
public final class TrialKilnGameTests {
    private static ResourceLocation id(String name) { return new ResourceLocation("example", name); }
    private static <T> T fixture(String kind, String name, Codec<T> codec) {
        try (var reader = new java.io.InputStreamReader(Objects.requireNonNull(TrialKilnGameTests.class.getResourceAsStream("/m3-fixtures/" + kind + "/" + name + ".json")), java.nio.charset.StandardCharsets.UTF_8)) {
            return codec.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow(false, error -> {});
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }
    private static void install() {
        var snapshot = new KnowledgeDefinitions.Snapshot(0,
            Map.of(id("trial_kiln"), fixture("ideas", "trial_kiln", IdeaDefinition.CODEC)),
            Map.of(id("trial_kiln_finding"), fixture("results", "trial_kiln_finding", ResultDefinition.CODEC)),
            Map.of(), Map.of(), Map.of(id("trial_kiln"), fixture("projects", "trial_kiln", ProjectDefinition.CODEC)), List.of());
        if (!KnowledgeDefinitions.validate(snapshot).isEmpty()) throw new IllegalStateException(KnowledgeDefinitions.validate(snapshot).toString());
        KnowledgeDefinitions.install(snapshot);
    }
    private static KnowledgeService service() { return new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 42, () -> {}); }
    private static final ResourceLocation FORMAL = new ResourceLocation("the_winter_rescue:earthen_smelter");
    private static void installFormal() {
        try (var reader = new java.io.InputStreamReader(Objects.requireNonNull(TrialKilnGameTests.class.getResourceAsStream(
                "/m3b-formal-fixtures/projects/earthen_smelter.json")), java.nio.charset.StandardCharsets.UTF_8)) {
            var formal = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow(false, error -> {});
            var original = KnowledgeDefinitions.current();
            // Keep the real formal conditions/tasks; a neutral Finding isolates experiment settlement from IE recipes.
            var project = new ProjectDefinition(formal.title(), formal.body(), List.of(id("trial_kiln_finding")), formal.requirements(), formal.access(), List.of(), formal.stages());
            KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0,
                Map.of(new ResourceLocation("the_winter_rescue:earthen_smelting"), original.ideas().get(id("trial_kiln"))),
                original.results(), Map.of(), Map.of(), Map.of(FORMAL, project), List.of()));
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
    }
    private static UUID beginFormal(KnowledgeService service, ServerPlayer player, BlockPos sandPos) {
        var source = new AcquisitionSource("test_external", Optional.empty(), 42);
        service.learn(KnowledgeElement.idea(new ResourceLocation("the_winter_rescue:earthen_smelting")), source, KnowledgeService.Grant.NORMAL);
        for (Item item : List.of(Items.RAW_COPPER, Items.CLAY_BALL))
            service.learn(ItemRetrieval.observe(player, new ItemStack(item)), source, KnowledgeService.Grant.NORMAL);
        service.learn(KnowledgeElement.observation(ObservationSampling.block(player, sandPos)), source, KnowledgeService.Grant.NORMAL);
        return service.startResearch(FORMAL).orElseThrow();
    }
    private static boolean taskMet(KnowledgeService service, UUID run, String task) {
        return service.requirementMet(service.state().research().get(run), KnowledgeDefinitions.current().projects().get(FORMAL).requirement(task).orElseThrow());
    }
    private static UUID begin(KnowledgeService service, ServerPlayer player) {
        var source = new AcquisitionSource("test_external", Optional.empty(), 42);
        service.learn(KnowledgeElement.idea(id("trial_kiln")), source, KnowledgeService.Grant.NORMAL);
        for (Item item : List.of(Items.CLAY_BALL, Items.SAND)) service.learn(ItemRetrieval.observe(player, new ItemStack(item)), source, KnowledgeService.Grant.NORMAL);
        return service.startResearch(id("trial_kiln")).orElseThrow();
    }
    private static TrialKilnBlockEntity kiln(GameTestHelper h, BlockPos local, TrialKilnVariant variant) {
        TrialKilnBlock block = FRContents.Blocks.FIRING_PROTOTYPE.get();
        h.setBlock(local, block.defaultBlockState().setValue(TrialKilnBlock.VARIANT, variant));
        return (TrialKilnBlockEntity) h.getBlockEntity(local);
    }
    private static void ticks(TrialKilnBlockEntity kiln, int count) {
        for (int i = 0; i < count; i++) TrialKilnBlockEntity.serverTick(kiln.getLevel(), kiln.getBlockPos(), kiln.getBlockState(), kiln);
    }
    private static int drops(GameTestHelper h, BlockPos local, Item item) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(local)).inflate(1)).stream()
            .filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
    }
    /** A survival player with its own team, standing in the test area until closed. */
    public static final class PlayerFixture implements AutoCloseable {
        public final ServerPlayer player;
        final io.netty.channel.embedded.EmbeddedChannel channel;
        public PlayerFixture(GameTestHelper h) {
            var server = h.getLevel().getServer(); player = new ServerPlayer(server, h.getLevel(), new GameProfile(UUID.randomUUID(), "m3-kiln"));
            var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
            channel = new io.netty.channel.embedded.EmbeddedChannel(connection); connection.setProtocol(net.minecraft.network.ConnectionProtocol.PLAY);
            server.getPlayerList().placeNewPlayer(connection, player); player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            var pos = h.absolutePos(new BlockPos(1, 2, 2)); player.teleportTo(h.getLevel(), pos.getX(), pos.getY(), pos.getZ(), Set.of(), 0, 0);
        }
        @Override public void close() { player.server.getPlayerList().remove(player); channel.finishAndReleaseAll(); }
    }

    @GameTest(batch = "m3_trial_kiln", template = "trial_kiln_empty", timeoutTicks = 40)
    public static void placingEachItemSetsSharedBlockAndBakedModelState(GameTestHelper h) {
        TrialKilnBlock shared = FRContents.Blocks.FIRING_PROTOTYPE.get();
        try (var actor = new PlayerFixture(h)) {
            for (TrialKilnVariant variant : TrialKilnVariant.values()) {
                BlockPos local = new BlockPos(1 + 2 * variant.ordinal(), 1, 1);
                ItemStack raw = variant.rawStack();
                Item rawItem = raw.getItem();
                BlockPos support = h.absolutePos(local.below());
                h.setBlock(local.below(), Blocks.STONE);
                actor.player.setItemInHand(InteractionHand.MAIN_HAND, raw);
                UseOnContext context = new UseOnContext(actor.player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(support), Direction.UP, support, false));
                h.assertTrue(raw.useOn(context).consumesAction() && h.getBlockState(local).is(shared),
                    "the normal item use entry point places the shared block");
                var kiln = (TrialKilnBlockEntity) h.getBlockEntity(local);
                h.assertTrue(kiln.getBlockState().getTicker(h.getLevel(), kiln.getType()) == null,
                    "a newly placed kiln does not register a ticker");
                h.assertTrue(kiln.variant() == variant
                    && shared.getCloneItemStack(h.getLevel(), kiln.getBlockPos(), kiln.getBlockState()).is(rawItem),
                    "placement and picking preserve the recipe-specific ratio");
                h.assertTrue(h.getBlockState(local).getValue(TrialKilnBlock.VARIANT) == variant
                    && h.getBlockState(local).getRenderShape() == RenderShape.MODEL
                    && !kiln.saveWithoutMetadata().contains("variant"),
                    "the recipe is a visible block property without a second, separately synced value");
            }
            h.assertTrue(shared.asItem() == FRContents.Items.TRIAL_KILN_BALANCED.get(), "the default block item is balanced");
            h.succeed();
        }
    }

    @GameTest(batch = "m3_trial_kiln", template = "trial_kiln_empty", timeoutTicks = 480)
    public static void threeMixturesUseRealTicksAndResumeSavedProgress(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current(); install(); var actor = new PlayerFixture(h);
        try {
            var service = KnowledgeService.forPlayer(actor.player); UUID run = begin(service, actor.player);
            List<BlockPos> positions = List.of(new BlockPos(1, 1, 1), new BlockPos(3, 1, 1), new BlockPos(5, 1, 1));
            List<TrialKilnVariant> variants = List.of(TrialKilnVariant.values());
            var fuels = List.of(List.of(new ItemStack(Items.STICK, 12)),
                List.of(new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.STICK, 4)),
                List.of(new ItemStack(Items.CHARCOAL, 2)));
            int[] left = {8, 3, 1};
            for (int i = 0; i < 3; i++) {
                var kiln = kiln(h, positions.get(i), variants.get(i));
                actor.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COBBLESTONE, 3));
                kiln.getBlockState().use(h.getLevel(), actor.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(kiln.getBlockPos()), Direction.UP, kiln.getBlockPos(), false));
                h.assertTrue(actor.player.getMainHandItem().getCount() == 3 && kiln.remaining() == 0, "a non-fuel item does not consume or start");
                var batch = fuels.get(i);
                for (int j = 0; j < batch.size(); j++) {
                    actor.player.setItemInHand(InteractionHand.MAIN_HAND, batch.get(j));
                    kiln.getBlockState().use(h.getLevel(), actor.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(kiln.getBlockPos()), Direction.UP, kiln.getBlockPos(), false));
                    boolean reached = j == batch.size() - 1;
                    h.assertTrue(actor.player.getMainHandItem().getCount() == (reached ? left[i] : 0)
                        && kiln.remaining() == (reached ? 400 : 0)
                        && kiln.getBlockState().getValue(TrialKilnBlock.PHASE) == (reached ? Phase.BURNING : Phase.RAW),
                        "one click only spends the fuel needed to meet the threshold, including mixed fuel");
                    h.assertTrue((kiln.getBlockState().getTicker(h.getLevel(), kiln.getType()) != null) == reached,
                        "only ignition enables the ticker");
                    if (!reached) {
                        h.assertTrue(kiln.binding().isEmpty() && kiln.fuelValue() > 0, "partial fuel waits for ignition");
                        BlockPos pos = kiln.getBlockPos();
                        BlockState state = kiln.getBlockState();
                        CompoundTag saved = kiln.saveWithFullMetadata();
                        long partialFuel = kiln.fuelValue();
                        h.getLevel().removeBlockEntity(pos);
                        kiln = (TrialKilnBlockEntity) BlockEntity.loadStatic(pos, state, saved);
                        h.getLevel().setBlockEntity(kiln);
                        h.assertTrue(kiln.fuelValue() == partialFuel, "partial fuel survives reloading the block entity");
                    }
                }
                h.assertTrue(kiln.binding().orElseThrow().run().equals(run) && kiln.fuelValue() == 0,
                    "ignition binds the run and spends the accumulated fuel");
            }
            h.runAfterDelay(180, () -> {
                try {
                    var old = (TrialKilnBlockEntity) h.getBlockEntity(positions.get(2)); int remaining = old.remaining();
                    CompoundTag saved = old.saveWithFullMetadata(); BlockState state = old.getBlockState();
                    h.getLevel().removeBlockEntity(old.getBlockPos());
                    var restored = (TrialKilnBlockEntity) BlockEntity.loadStatic(h.absolutePos(positions.get(2)), state, saved);
                    h.getLevel().setBlockEntity(restored);
                    h.assertTrue(remaining > 0 && remaining < 400 && restored.remaining() == remaining && restored.binding().equals(old.binding()), "actual BE NBT reconstruction retains remaining ticks and binding without catch-up");
                } catch (Throwable failure) { actor.close(); KnowledgeDefinitions.install(previous); throw failure; }
            });
            h.runAfterDelay(398, () -> h.assertTrue(h.getBlockState(positions.get(0)).getValue(TrialKilnBlock.PHASE) == Phase.HOT, "not done before 400 loaded ticks"));
            h.runAfterDelay(405, () -> {
                try {
                    for (int i = 0; i < 3; i++) {
                        var fired = h.getBlockState(positions.get(i));
                        h.assertTrue(fired.getValue(TrialKilnBlock.PHASE) == Phase.FINISHED
                            && fired.getValue(TrialKilnBlock.VARIANT) == variants.get(i),
                            "each ratio selects its own cooled model");
                    }
                    var good = (TrialKilnBlockEntity) h.getBlockEntity(positions.get(2));
                    h.assertTrue(good.getBlockState().getTicker(h.getLevel(), good.getType()) == null,
                        "the finished kiln no longer registers a ticker");
                    actor.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    good.getBlockState().use(h.getLevel(), actor.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(good.getBlockPos()), Direction.UP, good.getBlockPos(), false));
                    h.assertTrue(h.getBlockState(positions.get(2)).isAir() && good.settle().isEmpty(), "collect removes kiln and cannot settle again");
                    h.getLevel().destroyBlock(h.absolutePos(positions.get(0)), true, actor.player); h.getLevel().destroyBlock(h.absolutePos(positions.get(1)), true, actor.player);
                    h.assertTrue(drops(h, positions.get(0), FRContents.Items.CRACKED_TRIAL_KILN.get()) == 1 && drops(h, positions.get(1), FRContents.Items.CRACKED_TRIAL_KILN.get()) == 1, "finished destruction drops exactly one bad sample per kiln");
                    ItemStack sample = actor.player.getInventory().items.stream().filter(s -> s.is(FRContents.Items.FIRED_TRIAL_KILN.get())).findFirst().orElseThrow();
                    h.assertTrue(service.submitSample(run, "submit_intact", sample).succeeded() && sample.isEmpty(), "actual fired sample is consumed by its run");
                    h.assertTrue(service.finishResearch(run).stream().allMatch(KnowledgeService.OperationResult::succeeded), "normal task completion grants the finding");
                    h.succeed();
                } finally { actor.close(); KnowledgeDefinitions.install(previous); }
            });
        } catch (Throwable failure) { actor.close(); KnowledgeDefinitions.install(previous); throw failure; }
    }

    @GameTest(batch = "m3_trial_kiln", template = "trial_kiln_empty", timeoutTicks = 40)
    public static void breakResetSettlementAndFullInventoryDelivery(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current(); install();
        try (var actor = new PlayerFixture(h)) {
            var service = service();
            var grid = (net.minecraft.world.inventory.CraftingContainer) actor.player.inventoryMenu.getSlot(1).container;
            for (int clay : List.of(3, 1, 2)) {
                for (int i = 0; i < 4; i++) grid.setItem(i, new ItemStack(i < clay ? Items.CLAY_BALL : Items.SAND));
                var recipe = h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, h.getLevel()).orElseThrow();
                ItemStack output = recipe.assemble(grid, h.getLevel().registryAccess());
                Item expected = (clay == 3 ? TrialKilnVariant.CLAY_RICH : clay == 1 ? TrialKilnVariant.SAND_RICH : TrialKilnVariant.BALANCED).rawStack().getItem();
                h.assertTrue(grid.getContainerSize() == 4 && output.is(expected) && output.getCount() == 1, "native shapeless ratio fits personal 2x2 crafting");
            }
            var pos = new BlockPos(1, 1, 1); var kiln = kiln(h, pos, TrialKilnVariant.BALANCED);
            ItemStack fuel = new ItemStack(Items.LAVA_BUCKET);
            h.assertTrue(kiln.start(service, fuel) == TrialKilnBlockEntity.Start.STARTED
                && fuel.isEmpty() && drops(h, pos, Items.BUCKET) == 1, "a lava bucket fuels one trial and returns its empty bucket");
            ticks(kiln, 100);
            h.getLevel().destroyBlock(h.absolutePos(pos), true, actor.player);
            h.assertTrue(fuel.isEmpty() && drops(h, pos, FRContents.Items.TRIAL_KILN_BALANCED.get()) == 1 && drops(h, pos, Items.LAVA_BUCKET) == 0 && drops(h, pos, Items.BUCKET) == 1, "mid-firing destruction returns raw kiln once without fuel");
            h.assertTrue(kiln.settle().isEmpty(), "removal has settled the old device");
            var fresh = kiln(h, new BlockPos(4, 1, 1), TrialKilnVariant.BALANCED);
            h.assertTrue(fresh.remaining() == 0 && fresh.getBlockState().getValue(TrialKilnBlock.PHASE) == Phase.RAW, "newly placed raw kiln has no retained progress");
            fresh.start(service, new ItemStack(Items.CHARCOAL)); ticks(fresh, 400);
            for (int i = 0; i < actor.player.getInventory().getContainerSize(); i++) actor.player.getInventory().setItem(i, new ItemStack(Items.COBBLESTONE, 64));
            fresh.collect(actor.player);
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, actor.player.getBoundingBox().inflate(2)).stream().filter(e -> e.getItem().is(FRContents.Items.FIRED_TRIAL_KILN.get())).mapToInt(e -> e.getItem().getCount()).sum() == 1 && fresh.settle().isEmpty(), "shared collection delivery falls back to one drop when inventory is full");
            var raw = kiln(h, new BlockPos(7, 1, 1), TrialKilnVariant.CLAY_RICH);
            h.getLevel().destroyBlock(raw.getBlockPos(), true, actor.player);
            h.assertTrue(drops(h, new BlockPos(7, 1, 1), FRContents.Items.TRIAL_KILN_CLAY_RICH.get()) == 1, "unfired destruction returns its raw ratio");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    @GameTest(batch = "m3_trial_kiln", template = "trial_kiln_empty", timeoutTicks = 40)
    public static void realPlayerInventorySamplesAndDeskPriorityConsumeOnlyOnce(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current(); install();
        try (var actor = new PlayerFixture(h)) {
            for (int slot : new int[]{0, 9, 35}) {
                var service = service(); var run = begin(service, actor.player);
                var binding = service.sampleTargets(TrialKilnBlockEntity.EXPERIMENT).get(0);
                var good = FRContents.Items.FIRED_TRIAL_KILN.get().getDefaultInstance(); binding.write(good);
                var wrong = good.copy(); new ResearchSampleBinding(binding.team(), UUID.randomUUID(), binding.requirement(), binding.experiment()).write(wrong);
                var badDesk = FRContents.Items.CRACKED_TRIAL_KILN.get().getDefaultInstance(); binding.write(badDesk);
                actor.player.getInventory().clearContent();
                actor.player.getInventory().setItem(1, wrong);
                actor.player.getInventory().setItem(slot, good);
                var extra = good.copy(); actor.player.getInventory().setItem(slot == 35 ? 40 : 20, extra);
                h.assertTrue(service.submitSample(run, "submit_intact", badDesk, actor.player.getInventory().items).succeeded(), "actual hotbar/main inventory stack submits from slot " + slot);
                h.assertTrue(good.isEmpty() && extra.getCount() == 1 && wrong.getCount() == 1 && badDesk.getCount() == 1,
                        "only the first matching current-run sample is consumed; wrong desk and wrong-run items remain");
                h.assertTrue(service.submitSample(run, "submit_intact", badDesk, actor.player.getInventory().items).status() == KnowledgeService.Status.ALREADY_OWNED
                        && extra.getCount() == 1, "duplicate submission does not fall through and consume another sample");
            }
            var service = service(); var run = begin(service, actor.player); var binding = service.sampleTargets(TrialKilnBlockEntity.EXPERIMENT).get(0);
            var deskSample = FRContents.Items.FIRED_TRIAL_KILN.get().getDefaultInstance(); binding.write(deskSample);
            var carriedSample = deskSample.copy(); actor.player.getInventory().clearContent(); actor.player.getInventory().setItem(9, carriedSample);
            h.assertTrue(service.submitSample(run, "submit_intact", deskSample, actor.player.getInventory().items).succeeded()
                    && deskSample.isEmpty() && carriedSample.getCount() == 1, "a valid desk sample retains priority over the player's inventory");
            var missingService = service(); var missingRun = begin(missingService, actor.player);
            h.assertTrue(!missingService.submitSample(missingRun, "submit_intact", ItemStack.EMPTY, actor.player.getInventory().items).succeeded()
                    && carriedSample.getCount() == 1, "a leftover sample from another run is not consumed when no matching item exists");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    @GameTest(batch = "m3_trial_kiln", template = "trial_kiln_empty", timeoutTicks = 40)
    public static void sampleSubmissionBindsRunTeamAndRequirementAndRoundTrips(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current(); install();
        try (var actor = new PlayerFixture(h)) {
            var service = service(); UUID run = begin(service, actor.player);
            var binding = service.sampleTargets(TrialKilnBlockEntity.EXPERIMENT).get(0);
            ItemStack good = FRContents.Items.FIRED_TRIAL_KILN.get().getDefaultInstance(); binding.write(good);
            ItemStack bad = FRContents.Items.CRACKED_TRIAL_KILN.get().getDefaultInstance(); binding.write(bad);
            h.assertTrue(!service.submitSample(run, "submit_intact", bad).succeeded() && bad.getCount() == 1, "wrong physical sample is not consumed");
            ItemStack unbound = FRContents.Items.FIRED_TRIAL_KILN.get().getDefaultInstance();
            h.assertTrue(!service.submitSample(run, "submit_intact", unbound).succeeded() && unbound.getCount() == 1, "pre-study unbound sample does not qualify");
            for (var wrong : List.of(new ResearchSampleBinding(UUID.randomUUID(), run, binding.requirement(), binding.experiment()),
                    new ResearchSampleBinding(binding.team(), UUID.randomUUID(), binding.requirement(), binding.experiment()),
                    new ResearchSampleBinding(binding.team(), run, "other_task", binding.experiment()),
                    new ResearchSampleBinding(binding.team(), run, binding.requirement(), id("other_experiment")))) {
                var stack = good.copy(); wrong.write(stack);
                h.assertTrue(!service.submitSample(run, "submit_intact", stack).succeeded() && stack.getCount() == 1, "wrong binding never consumes");
            }
            h.setBlock(new BlockPos(1, 1, 1), FRContents.Blocks.DRAWING_DESK.get());
            var desk = (DrawingDeskTileEntity) h.getBlockEntity(new BlockPos(1, 1, 1));
            desk.getInventory().setStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT, good.copy());
            h.assertTrue(service.submitSample(run, "submit_intact", desk.getInventory().getStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT)).succeeded()
                && desk.getInventory().getStackInSlot(DrawingDeskTileEntity.EXAMINE_SLOT).isEmpty(), "submission consumes the desk's actual examination-slot stack");
            var repeat = good.copy(); h.assertTrue(service.submitSample(run, "submit_intact", repeat).status() == KnowledgeService.Status.ALREADY_OWNED && repeat.getCount() == 1, "repeat click does not consume again");
            var saved = service.state().write();
            h.assertTrue(saved.getInt("schema_version") == KnowledgeState.SCHEMA_VERSION, "writes the current knowledge schema");
            var restored = KnowledgeState.read(saved);
            h.assertTrue(restored.research().get(run).equals(service.state().research().get(run)),
                    "round trip preserves the sample receipt and prior progress");
            CompoundTag old = service.state().write(); old.putInt("schema_version", 3); old.getList("research", Tag.TAG_COMPOUND).getCompound(0).remove("samples");
            var legacy = KnowledgeState.read(old).research().get(run);
            h.assertTrue(legacy.samples().isEmpty() && legacy.origins().equals(service.state().research().get(run).origins()), "v3 missing sample progress defaults empty without dropping the run");
            service.abandonResearch(run); UUID next = service.startResearch(id("trial_kiln")).orElseThrow();
            h.assertTrue(!service.submitSample(next, "submit_intact", repeat).succeeded() && repeat.getCount() == 1, "old run sample cannot serve a restarted run");
            var definitions = KnowledgeDefinitions.current(); var projects = new HashMap<>(definitions.projects()); projects.put(id("second_trial"), projects.get(id("trial_kiln")));
            KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, definitions.ideas(), definitions.results(), definitions.links(), definitions.itemRetrievalRules(), projects, List.of()));
            service.startResearch(id("second_trial")).orElseThrow();
            var device = kiln(h, new BlockPos(4, 1, 1), TrialKilnVariant.BALANCED);
            ItemStack partial = new ItemStack(Items.STICK);
            h.assertTrue(device.start(service, partial) == TrialKilnBlockEntity.Start.FUEL_ADDED && partial.isEmpty(),
                "a partial charge can be added before choosing a target");
            long savedFuel = device.fuelValue();
            ItemStack fuel = new ItemStack(Items.STICK, 6);
            h.assertTrue(device.start(service, fuel) == TrialKilnBlockEntity.Start.CHOOSE_TARGET
                && fuel.getCount() == 6 && device.fuelValue() == savedFuel,
                "an ambiguous ignition leaves the entire new stack and the partial charge in place");
            var chosen = device.cycleTarget(service).orElseThrow();
            h.assertTrue(device.start(service, fuel) == TrialKilnBlockEntity.Start.STARTED && fuel.getCount() == 3 && device.binding().orElseThrow().equals(chosen), "empty-hand target choice binds the selected run");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    private static void inspectKiln(KnowledgeService service, ServerPlayer player, TrialKilnBlockEntity kiln) {
        var pos = kiln.getBlockPos();
        service.observeResearchTarget(player, ObservationSampling.block(player, pos), pos, ItemStack.EMPTY);
    }

    @GameTest(batch = "m3_trial_kiln", template = "trial_kiln_empty", timeoutTicks = 80)
    public static void inspectKilnsInPlaceAndKeepTheDisplayAfterCompletion(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current(); install(); installFormal();
        try (var actor = new PlayerFixture(h)) {
            var sandPos = new BlockPos(1, 1, 2);
            h.setBlock(sandPos, Blocks.SAND);
            var service = KnowledgeService.forPlayer(actor.player);
            var abandoned = beginFormal(service, actor.player, h.absolutePos(sandPos));
            var unbound = kiln(h, new BlockPos(1, 1, 3), TrialKilnVariant.CLAY_RICH);
            unbound.start(service, new ItemStack(Items.CHARCOAL));
            ticks(unbound, 400);
            enterFiring(h, service, abandoned);
            var old = kiln(h, new BlockPos(3, 1, 3), TrialKilnVariant.CLAY_RICH);
            old.start(service, new ItemStack(Items.CHARCOAL));
            ticks(old, 400);
            service.abandonResearch(abandoned);
            UUID run = service.startResearch(FORMAL).orElseThrow();
            enterFiring(h, service, run);
            inspectKiln(service, actor.player, unbound);
            inspectKiln(service, actor.player, old);
            h.assertTrue(!taskMet(service, run, "observe_clay_rich"), "unbound and abandoned trials cannot count");
            var kilns = new ArrayList<TrialKilnBlockEntity>();
            for (var variant : TrialKilnVariant.values()) {
                var kiln = kiln(h, new BlockPos(1 + variant.ordinal() * 2, 1, 1), variant);
                kilns.add(kiln);
                inspectKiln(service, actor.player, kiln);
                kiln.start(service, new ItemStack(Items.STICK, 4));
                String task = kiln.binding().orElseThrow().requirement();
                ticks(kiln, 199);
                h.assertTrue(kiln.getBlockState().getValue(TrialKilnBlock.PHASE) == Phase.BURNING, "first half");
                ticks(kiln, 1);
                h.assertTrue(kiln.getBlockState().getValue(TrialKilnBlock.PHASE) == Phase.HOT, "hot model at halfway");
                ticks(kiln, 199);
                inspectKiln(service, actor.player, kiln);
                h.assertTrue(!taskMet(service, run, task), "inspection during firing does not count");
                ticks(kiln, 1);
                inspectKiln(service, actor.player, kiln);
                inspectKiln(service, actor.player, kiln);
                h.assertTrue(taskMet(service, run, task)
                    && service.state().research().get(run).stageState().completedTasks().size() == kilns.size() + 1,
                    "inspections only credit the observed mixture once");
            }
            h.assertTrue(service.finishResearch(run).stream().allMatch(KnowledgeService.OperationResult::succeeded)
                && service.state().research().get(run).completed(), "finish without collecting any kiln");
            for (var kiln : kilns) {
                h.assertTrue(h.getLevel().getBlockEntity(kiln.getBlockPos()) == kiln && !kiln.firedSample().isEmpty()
                    && drops(h, h.relativePos(kiln.getBlockPos()), kiln.firedSample().getItem()) == 0,
                    "all three fired kilns remain on display without dropped items");
            }
            var first = kilns.get(0);
            first.collect(actor.player);
            h.assertTrue(first.settle().isEmpty() && actor.player.getInventory().countItem(FRContents.Items.CRACKED_TRIAL_KILN.get()) == 1,
                "later collection still pays out exactly once");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }

    private static void enterFiring(GameTestHelper h, KnowledgeService service, UUID run) {
        h.assertTrue(service.recordMinigameWin(run, "kiln_wall_drawing", new ResourceLocation("frostedresearch:nesting_fill")).succeeded()
            && service.advanceStage(run, "drawing").succeeded(), "enter the formal firing stage");
    }

    @GameTest(batch = "m3_trial_kiln", template = "trial_kiln_empty", timeoutTicks = 80)
    public static void threeFiredObservationsAreDistinctNonConsumingAndRunBound(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current(); install(); installFormal();
        try (var actor = new PlayerFixture(h)) {
            var sandPos = new BlockPos(1, 1, 2);
            h.setBlock(sandPos, Blocks.SAND);
            var service = KnowledgeService.forPlayer(actor.player);
            var run = beginFormal(service, actor.player, h.absolutePos(sandPos));
            var recipes = TrialKilnSamples.VARIANTS.stream()
                .map(variant -> new ResourceLocation("frostedresearch", "trial_kiln_" + variant)).toList();
            var team = com.teammoeg.chorda.dataholders.team.CTeamDataManager.get(actor.player);
            h.assertTrue(recipes.stream().noneMatch(id -> TechnologyAccessResolver.project(team).recipe(id).allowed())
                && !service.advanceStage(run, "drawing").succeeded(), "drawing gates all three recipes and stage advancement");
            var deskPos = new BlockPos(1, 1, 1);
            h.setBlock(deskPos, FRContents.Blocks.DRAWING_DESK.get());
            var desk = (com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity) h.getBlockEntity(deskPos);
            var task = "kiln_wall_drawing";
            var paper = desk.nestingAction(actor.player, run, task, Action.START_NESTING, "", "");
            var seed = paper.getLong("seed");
            var board = new com.teammoeg.frostedresearch.knowledge.game.NestingGame(true, seed);
            desk.nestingAction(actor.player, run, task, Action.EDIT_NESTING, seed + "/" + paper.getString("pieces"), board.solution);
            h.assertTrue(desk.nestingAction(actor.player, run, task, Action.STAMP_NESTING, seed + "/" + board.solution, "").getBoolean("done")
                && recipes.stream().allMatch(id -> TechnologyAccessResolver.project(team).recipe(id).allowed()),
                "stamping the wall unlocks every mixture");
            h.assertTrue(service.observationTargets(TrialKilnSamples.experiment("balanced")).isEmpty()
                && service.advanceStage(run, "drawing").succeeded(), "firing tasks open on entering the next stage");
            int archive = service.state().archive().entries().size();
            var variants = TrialKilnVariant.values();
            var samples = new ArrayList<ItemStack>();
            for (int i = 0; i < 3; i++) {
                var device = kiln(h, new BlockPos(1 + i * 2, 1, 1), variants[i]);
                h.assertTrue(device.start(service, new ItemStack(Items.CHARCOAL)) == TrialKilnBlockEntity.Start.STARTED,
                    "each mixture automatically selects only its observation task");
                ticks(device, 400);
                // Reconstruct the actual BE before collection, including the selected task and fired state.
                var saved = device.saveWithFullMetadata();
                var restored = (TrialKilnBlockEntity) BlockEntity.loadStatic(device.getBlockPos(), device.getBlockState(), saved);
                ItemStack sample = restored.settle(); samples.add(sample);
                h.assertTrue(TrialKilnSamples.variant(sample).equals(TrialKilnSamples.VARIANTS.get(i)), "collected mixture identity survives save/load");
                var binding = ResearchSampleBinding.read(sample).orElseThrow();
                h.assertTrue(binding.run().equals(run) && binding.experiment().equals(TrialKilnSamples.experiment(TrialKilnSamples.VARIANTS.get(i))), "sample has the correct run and mixture-specific experiment");
                h.assertTrue(!service.requirementsMet(run), "firing alone never replaces observation");
                var observation = ItemRetrieval.observe(actor.player, sample).observation().orElseThrow();
                var wrong = sample.copy(); new ResearchSampleBinding(binding.team(), UUID.randomUUID(), binding.requirement(), binding.experiment()).write(wrong);
                service.observeResearchTarget(actor.player, observation, null, wrong);
                h.assertTrue(!taskMet(service, run, binding.requirement()), "a different run's real sample cannot count");
                service.observeResearchTarget(actor.player, observation, null, sample);
                service.observeResearchTarget(actor.player, ItemRetrieval.observe(actor.player, sample).observation().orElseThrow(), null, sample);
                h.assertTrue(service.state().research().get(run).stageState().completedTasks().size() == i + 2 && sample.getCount() == 1,
                    "repeated observations count one mixture once and never consume it");
                if (i == 0) h.assertTrue(!taskMet(service, run, "observe_sand_rich"), "clay-rich cracked sample cannot stand in for sand-rich cracked sample");
            }
            h.assertTrue(service.state().archive().entries().size() == archive, "no manual archiving or automatic permanent learning is needed");
            var saved = KnowledgeState.read(service.state().write());
            h.assertTrue(saved.research().get(run).stageState().completedTasks().size() == 4 && service.requirementsMet(run), "all three observation credits persist and make research ready");
            h.assertTrue(service.finishResearch(run).stream().allMatch(KnowledgeService.OperationResult::succeeded)
                && service.state().research().get(run).completed() && samples.stream().allMatch(s -> s.getCount() == 1), "normal finish grants the result without consuming samples");
            service.initialize();
            h.assertTrue(service.state().research().get(run).completed(), "completed project stays completed after initialization");
            h.succeed();
        } finally { KnowledgeDefinitions.install(previous); }
    }
}
