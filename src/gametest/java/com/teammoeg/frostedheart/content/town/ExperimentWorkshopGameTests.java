package com.teammoeg.frostedheart.content.town;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.teammoeg.chorda.dataholders.team.AbstractTeam;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.dataholders.team.TeamsAPI;
import com.teammoeg.chorda.dataholders.team.TeamsAPIProvider;
import io.netty.channel.embedded.EmbeddedChannel;
import com.mojang.serialization.JsonOps;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.bootstrap.common.FHSpecialDataTypes;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.warehouse.WarehouseBuilding;
import net.minecraft.server.level.ServerLevel;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTableBlockEntity;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentTankBlock;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionMode;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionType;
import com.teammoeg.frostedheart.content.town.resource.action.TownResourceActions;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@GameTestHolder("frostedresearch_pump")
@PrefixGameTestTemplate(false)
public final class ExperimentWorkshopGameTests {
    @GameTest(template = "phase0a_empty", batch = "pump_workshop_live", timeoutTicks = 1350)
    public static void researchersConstructAndFileTheStandardExperiment(GameTestHelper h) {
        var level = h.getLevel();
        var owner = TownBuildingGameTests.newTeam(h, "pump-live");
        var data = owner.getData(FHSpecialDataTypes.TOWN_DATA);
        var workshop = data.experimentWorkshop();
        var previous = KnowledgeDefinitions.current();
        var projectId = new ResourceLocation("the_winter_rescue", "fluid_transport");
        var resultId = new ResourceLocation("frostedresearch_pump", "standard_pump_result");
        var project = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"title":"Standard pump","results":["frostedresearch_pump:standard_pump_result"],"stages":[
                    {"id":"pump_assembly","tasks":[{"requirement":{"id":"assemble_prototype_pump","type":"experiment","title":"Assemble","duration":200,"materials":[{"item":"minecraft:copper_ingot","count":1}],"result":{"item":"frostedresearch:prototype_pump"},"space":{"site":{"size":5,"height":5}}}}]},
                    {"id":"pumping","tasks":[{"requirement":{"id":"deliver_pumped_water","type":"experiment","title":"Deliver","measurement":{"type":"pump_delivery","target_mb":1000}}}]}
                ]}
                """)).getOrThrow(false, message -> { throw new IllegalStateException(message); });
        KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, Map.of(),
                Map.of(resultId, new ResultDefinition(new ResearchResult.Finding(resultId, List.of()), "Finding", "", List.of(), true)),
                Map.of(), Map.of(), Map.of(projectId, project), List.of()));
        long originalDay = level.getDayTime();
        var root = new BlockPos(520, 80, 520);
        int chunkX = root.getX() >> 4;
        int chunkZ = root.getZ() >> 4;
        try {
            level.setChunkForced(chunkX, chunkZ, true);
            level.getChunkAt(root);
            level.setDayTime(6000);
            registerLab(level, owner, root, 4);
            prepareResearchTown(h, owner, data, "Builder");
            data.prepareView(level, owner);
            var town = data.createTeamTown();
            var service = KnowledgeService.forTeam(owner, level.getGameTime());
            var run = service.creativeResearchRun(projectId).orElseThrow();
            workshop.start(level, service, Vec3.atCenterOf(root), service.openRun(projectId).orElseThrow());
            var order = workshop.currentOrder();
            h.assertTrue(order != null, "the registered table starts the order: " + workshop.display());
            for (int i = 0; i < order.pumpIndex(); i++) {
                if (!order.reused(i)) add(town, new ItemStack(order.layout.get(i).state().getBlock()));
            }
            add(town, new ItemStack(Items.COPPER_INGOT));
            add(town, new ItemStack(Items.WATER_BUCKET));
            h.startSequence().thenWaitUntil(() -> h.assertTrue(order.delivered == 420,
                    "researchers reach the handover point at 420 mB: " + workshop.display())).thenExecute(() -> {
                var operator = new Operator(h, owner);
                try {
                    operator.player.moveTo(Vec3.atCenterOf(root).x, root.getY(), Vec3.atCenterOf(root).z);
                    workshop.action(operator.player, 1);
                    h.assertTrue(operator.player.getUUID().equals(order.operator), "the player owns the same order after takeover");
                    var crank = order.crank();
                    var click = new PlayerInteractEvent.RightClickBlock(operator.player, InteractionHand.MAIN_HAND, crank,
                            new BlockHitResult(Vec3.atCenterOf(crank), Direction.UP, crank, false));
                    operator.player.moveTo(crank.getX() + 0.5, crank.getY(), crank.getZ() + 1.5);
                    ExperimentWorkshop.rightClick(click);
                    h.assertTrue(click.isCanceled(), "the bound Create crank submits a manual stroke");
                } catch (RuntimeException | Error failure) {
                    operator.close();
                    throw failure;
                }
                h.runAfterDelay(8, () -> {
                    try {
                        h.assertTrue(order.delivered == 500 && order.supply == 500 && order.receiver == 500,
                                "eight hand-cranked ticks continue from 420 mB, actual delivery=" + order.delivered);
                        workshop.action(operator.player, 2);
                        h.assertTrue(order.operator == null, "the same batch is returned to researchers");
                        level.setDayTime(13000);
                    } finally {
                        operator.close();
                        level.setChunkForced(chunkX, chunkZ, false);
                    }
                });
            }).thenWaitUntil(() -> {
                h.assertTrue(order.operator == null && order.delivered == 500
                                && level.getChunkSource().getChunkNow(chunkX, chunkZ) == null,
                        "the player has handed over and the site has unloaded at the shift boundary");
            }).thenExecute(() -> level.setDayTime(6000)).thenWaitUntil(() -> {
                h.assertTrue(order.complete, "the order must finish. Current status: " + workshop.display());
                h.assertTrue(level.getChunkSource().getChunkNow(chunkX, chunkZ) == null,
                        "the remote work site must genuinely be unloaded when the research completes");
                h.assertTrue(owner.getOnlineMembers().isEmpty(), "the team's work order completes with nobody online");
                var record = service.state().research().get(run);
                h.assertTrue(record.completed() && record.pumpReports().get("deliver_pumped_water").deliveredMb() == 1000,
                        "the original research run keeps a single report");
                h.assertTrue(!record.pumpReports().get("deliver_pumped_water").field() && order.supply == 0 && order.receiver == 1000,
                        "the standard order conserved one bucket");
                var stocks = town.getResourceHolder();
                var encoded = (CompoundTag) ExperimentWorkshop.CODEC.encodeStart(NbtOps.INSTANCE, workshop)
                        .getOrThrow(false, message -> { throw new IllegalStateException(message); });
                int heldBuckets = encoded.getList("refunds", Tag.TAG_COMPOUND).stream()
                        .map(tag -> ItemStack.of((CompoundTag) tag)).filter(stack -> stack.is(Items.BUCKET))
                        .mapToInt(ItemStack::getCount).sum();
                h.assertTrue(stocks.get(new ItemStack(Items.COPPER_INGOT)) == 0 && stocks.get(new ItemStack(Items.WATER_BUCKET)) == 0
                                && stocks.get(new ItemStack(Items.BUCKET)) + heldBuckets == 1,
                        "the order consumed copper and water and returned one bucket to the warehouse or its durable refunds: "
                                + stocks.getAllItems() + ", refunds=" + heldBuckets);
            }).thenExecute(() -> {
                level.setChunkForced(chunkX, chunkZ, true);
                level.getChunkAt(root);
            }).thenWaitUntil(() -> h.assertTrue(
                        level.getBlockEntity(order.pumpPos()) instanceof com.teammoeg.frostedresearch.knowledge.experiment.PrototypePumpBlockEntity,
                        "the paid installation appears at the reserved block after reload")).thenExecute(() -> {
                workshop.detach();
                level.setChunkForced(chunkX, chunkZ, false);
                level.setDayTime(originalDay);
                KnowledgeDefinitions.install(previous);
            }).thenSucceed();
        } catch (RuntimeException | Error failure) {
            level.setChunkForced(chunkX, chunkZ, false);
            workshop.detach();
            level.setDayTime(originalDay);
            KnowledgeDefinitions.install(previous);
            throw failure;
        }
    }

    @GameTest(template = "phase0a_empty", batch = "bench_commissions", timeoutTicks = 1550)
    public static void researchersCommissionTwoOrdinaryExperiments(GameTestHelper h) {
        var level = h.getLevel();
        var previous = KnowledgeDefinitions.current();
        var owner = TownBuildingGameTests.newTeam(h, "bench-commissions");
        var data = owner.getData(FHSpecialDataTypes.TOWN_DATA);
        var workshop = data.experimentWorkshop();
        var projectA = new ResourceLocation("frostedresearch_pump", "millstone_fixture");
        var projectB = new ResourceLocation("frostedresearch_pump", "mixer_fixture");
        var findingA = new ResourceLocation("frostedresearch_pump", "millstone_finding");
        var findingB = new ResourceLocation("frostedresearch_pump", "mixer_finding");
        var results = Map.of(findingA, new ResultDefinition(new ResearchResult.Finding(findingA, List.of()), "A", "", List.of(), true),
                findingB, new ResultDefinition(new ResearchResult.Finding(findingB, List.of()), "B", "", List.of(), true));
        KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, Map.of(), results, Map.of(), Map.of(),
                Map.of(projectA, benchProject(findingA, "create:millstone"), projectB, benchProject(findingB, "create:mechanical_mixer")), List.of()));
        long day = level.getDayTime();
        // Centre the independent lab in a loaded chunk, including the workspace margin.
        var root = new BlockPos(552, 80, 520);
        int chunkX = root.getX() >> 4;
        int chunkZ = root.getZ() >> 4;
        try {
            level.setChunkForced(chunkX, chunkZ, true);
            level.getChunkAt(root);
            level.setDayTime(6000);
            var warehouse = prepareResearchTown(h, owner, data, "Assembler");
            h.onEachTick(() -> {
                warehouse.setIsStructureValid(true);
                warehouse.setConnectivityWorkable(true);
                warehouse.setCapacity(1000);
                data.reloadMaxCapacity();
            });
            data.prepareView(level, owner);
            registerLab(level, owner, root, 3);
            var town = data.createTeamTown();
            var service = KnowledgeService.forTeam(owner, level.getGameTime());
            var runA = service.creativeResearchRun(projectA).orElseThrow();
            var runB = service.creativeResearchRun(projectB).orElseThrow();
            var millstone = new ItemStack(com.simibubi.create.AllBlocks.MILLSTONE.get());
            var mixer = new ItemStack(com.simibubi.create.AllBlocks.MECHANICAL_MIXER.get());
            var input = new ItemStack(Items.COPPER_INGOT);
            add(town, new ItemStack(Items.COBBLESTONE, 192));
            add(town, new ItemStack(Items.OAK_DOOR));
            add(town, new ItemStack(FRContents.Blocks.EXPERIMENT_BENCH.get()));
            var wallCell = root.offset(3, 0, -3);
            level.setBlockAndUpdate(wallCell.below(), Blocks.DIRT.defaultBlockState());
            level.setBlockAndUpdate(wallCell, Blocks.GRASS.defaultBlockState());
            h.assertTrue(level.getBlockState(wallCell).is(Blocks.GRASS) && level.getBlockState(wallCell).canBeReplaced(),
                    "the first wall cell contains replaceable grass");
            workshop.start(level, service, Vec3.atCenterOf(root), service.state().research().get(runA));
            h.assertTrue(workshop.currentOrder() == null && level.getBlockState(wallCell).is(Blocks.GRASS),
                    "planning must preserve an occupied wall cell even when Minecraft allows replacing it");
            level.setBlockAndUpdate(wallCell, Blocks.AIR.defaultBlockState());
            workshop.start(level, service, Vec3.atCenterOf(root), service.state().research().get(runA));
            var started = workshop.currentOrder();
            h.assertTrue(started != null, "registered table accepts a data-defined assembly: " + workshop.display());
            h.assertTrue(started.layout.get(0).pos().equals(wallCell), "the grass will block the first pending construction unit");
            level.setBlockAndUpdate(wallCell, Blocks.GRASS.defaultBlockState());
            h.startSequence().thenWaitUntil(() -> h.assertTrue(started.issue.equals("site_blocked"),
                            "construction reports a wall cell occupied after commissioning: " + workshop.display()))
                    .thenExecute(() -> {
                        h.assertTrue(level.getBlockState(wallCell).is(Blocks.GRASS) && started.paid.isEmpty(),
                                "the town preserves the grass and does not pay for the blocked wall unit");
                        level.setBlockAndUpdate(wallCell, Blocks.AIR.defaultBlockState());
                    }).thenWaitUntil(() -> h.assertTrue(workshop.currentOrder().issue.equals("missing_assembly"), "missing stock pauses assembly: " + workshop.display()))
                    .thenExecute(() -> add(town, input.copy())).thenWaitUntil(() -> h.assertTrue(service.state().research().get(runA).completed(), "first experiment finalized"))
                    .thenExecute(() -> {
                        var order = workshop.currentOrder();
                        h.assertTrue(!order.layout.isEmpty() && !order.worldPending, "ordinary construction is present before settlement");
                        h.assertTrue(order.layout.stream().anyMatch(cell -> cell.state().is(FRContents.Blocks.EXPERIMENT_BENCH.get())
                                && level.getBlockState(cell.pos()).is(FRContents.Blocks.EXPERIMENT_BENCH.get())), "the researchers placed a real experiment bench");
                        h.assertTrue(settledCount(town, workshop, millstone) == 1 && town.getResourceHolder().get(input) == 0, "first experiment delivers once");
                        h.assertTrue(workshop.release(level.getServer()), "completed assembly releases the table");
                        add(town, input.copy());
                        workshop.start(level, service, Vec3.atCenterOf(root), service.state().research().get(runB));
                        h.assertTrue(workshop.currentOrder() != null && workshop.currentOrder().layout.isEmpty(), "second project reuses the built room and bench");
                    }).thenWaitUntil(() -> h.assertTrue(service.state().research().get(runB).completed(),
                            "second experiment uses the same commission: " + workshop.display()))
                    .thenExecute(() -> {
                        h.assertTrue(settledCount(town, workshop, millstone) == 1 && settledCount(town, workshop, mixer) == 1
                                && town.getResourceHolder().get(input) == 0, "both products and materials settle exactly once");
                        workshop.detach();
                        level.setChunkForced(chunkX, chunkZ, false);
                        level.setDayTime(day);
                        KnowledgeDefinitions.install(previous);
                    }).thenSucceed();
        } catch (RuntimeException | Error failure) {
            workshop.detach();
            level.setChunkForced(chunkX, chunkZ, false);
            level.setDayTime(day);
            KnowledgeDefinitions.install(previous);
            throw failure;
        }
    }

    /** Furnishes the institute, resident home and warehouse shared by both live commission tests. */
    private static WarehouseBuilding prepareResearchTown(GameTestHelper h, TeamDataHolder owner, TeamTownData data,
                                                         String researcherName) {
        var level = h.getLevel();
        var core = ResearchInstituteGameTests.furnishedInstitute(h, owner, h.absolutePos(new BlockPos(2, 3, 2)));
        var institute = core.getBuilding().orElseThrow();
        core.refresh_safe(institute);
        Runnable keepInstituteWorkable = () -> {
            institute.setAverageLight(15);
            institute.setTemperature(40);
            institute.setConnectivityWorkable(true);
        };
        keepInstituteWorkable.run();
        // Normal rescans replace fixture temperature and light during the test.
        h.onEachTick(keepInstituteWorkable);
        var researcher = ResearchInstituteGameTests.researcher(researcherName, 60, 1);
        data.residents.put(researcher.getUUID(), researcher);
        institute.addResident(researcher);
        var homeOrigin = h.absolutePos(new BlockPos(2, 3, 12));
        TownBuildingGameTests.buildEnclosedRoom(h, homeOrigin);
        var bed = homeOrigin.offset(2, 1, 3);
        var bedState = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH);
        level.setBlockAndUpdate(bed, bedState.setValue(BedBlock.PART, BedPart.FOOT));
        level.setBlockAndUpdate(bed.south(), bedState.setValue(BedBlock.PART, BedPart.HEAD));
        var home = (HouseBlockEntity) TownBuildingGameTests.placeCore(h, owner, homeOrigin.offset(3, 0, 3), FHBlocks.HOUSE.get());
        var housing = home.getBuilding().orElseThrow();
        home.refresh_safe(housing);
        housing.addResident(researcher);
        var warehouseOrigin = h.absolutePos(new BlockPos(12, 3, 2));
        TownBuildingGameTests.buildEnclosedRoom(h, warehouseOrigin);
        var warehouseCore = (WarehouseBlockEntity) TownBuildingGameTests.placeCore(h, owner,
                warehouseOrigin.offset(3, 0, 3), FHBlocks.WAREHOUSE.get());
        var warehouse = warehouseCore.getBuilding().orElseThrow();
        warehouseCore.refresh_safe(warehouse);
        warehouse.setConnectivityWorkable(true);
        h.assertTrue(institute.isBuildingWorkable() && institute.eligibleResearchers(data.createTeamTown()).contains(researcher),
                "a qualified researcher must be available before assigning the order");
        return warehouse;
    }

    /** Gives a commission its real main table on a flat, clear site. */
    private static void registerLab(ServerLevel level, TeamDataHolder owner, BlockPos root, int radius) {
        for (BlockPos pos : BlockPos.betweenClosed(root.offset(-radius, -1, -radius), root.offset(radius, 5, radius))) {
            level.setBlockAndUpdate(pos, pos.getY() == root.getY() - 1 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
        level.setBlockAndUpdate(root, FRContents.Blocks.EXPERIMENT_TABLE.get().defaultBlockState());
        var table = (ExperimentTableBlockEntity) level.getBlockEntity(root);
        IOwnerTile.trySetOwner(table, owner.getId());
        ExperimentWorkshop.register(level, table, owner);
    }

    private static double settledCount(TeamTown town, ExperimentWorkshop workshop, ItemStack target) {
        var encoded = (CompoundTag) ExperimentWorkshop.CODEC.encodeStart(NbtOps.INSTANCE, workshop)
                .getOrThrow(false, message -> { throw new IllegalStateException(message); });
        int pending = encoded.getList("refunds", Tag.TAG_COMPOUND).stream().map(tag -> ItemStack.of((CompoundTag) tag))
                .filter(stack -> ItemStack.isSameItemSameTags(stack, target)).mapToInt(ItemStack::getCount).sum();
        return town.getResourceHolder().get(target) + pending;
    }

    private static ProjectDefinition benchProject(ResourceLocation finding, String product) {
        return ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"title":"Assembly","results":["%s"],"requirements":[
                    {"id":"assembly","type":"experiment","title":"Assembly","duration":20,
                    "space":{"site":{"size":5,"height":5},"exposure":"enclosed"},"materials":[{"item":"minecraft:copper_ingot"}],"result":{"item":"%s"}}
                ]}
                """.formatted(finding, product))).getOrThrow(false, message -> { throw new IllegalStateException(message); });
    }

    /** An actual logged-in player routed to the test team for the takeover interval. */
    private static final class Operator implements AutoCloseable {
        final ServerPlayer player;
        private final TeamsAPIProvider previous = TeamsAPI.getAPI();
        private final EmbeddedChannel channel;

        Operator(GameTestHelper helper, TeamDataHolder owner) {
            var level = helper.getLevel();
            var server = level.getServer();
            player = new ServerPlayer(server, level, new GameProfile(UUID.randomUUID(), "pump-operator"));
            var connection = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(connection);
            connection.setProtocol(ConnectionProtocol.PLAY);
            TeamsAPI.register(new TeamsAPIProvider() {
                public AbstractTeam getTeamByPlayer(ServerPlayer actor) {
                    return actor == player ? owner.getTeam() : previous.getTeamByPlayer(actor);
                }
                public AbstractTeam getTeamByUuid(UUID id) { return previous.getTeamByUuid(id); }
                public String getProviderName() { return previous.getProviderName(); }
            });
            try {
                server.getPlayerList().placeNewPlayer(connection, player);
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        @Override public void close() {
            if (player.server.getPlayerList().getPlayer(player.getUUID()) == player) {
                player.server.getPlayerList().remove(player);
            }
            TeamsAPI.register(previous);
            channel.finishAndReleaseAll();
        }
    }

    private static void add(TeamTown town, ItemStack stack) {
        if (!town.getActionExecutorHandler().execute(new TownResourceActions.ItemStackAction(stack,
                ResourceActionType.ADD, ResourceActionMode.ATTEMPT)).allModified()) {
            throw new IllegalStateException("Fixture warehouse rejected " + stack);
        }
    }

    @GameTest(template = "phase0a_empty", batch = "pump_workshop")
    public static void repairedTableRetainsPaidWorkAndWater(GameTestHelper h) {
        var level = h.getLevel();
        var owner = TownBuildingGameTests.newTeam(h, "pump-workshop");
        var data = owner.getData(FHSpecialDataTypes.TOWN_DATA);
        var workshop = data.experimentWorkshop();
        var previous = KnowledgeDefinitions.current();
        var projectId = new ResourceLocation("the_winter_rescue", "fluid_transport");
        var resultId = new ResourceLocation("frostedresearch_pump", "workshop_finding");
        var project = ProjectDefinition.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"title":"Pump fixture","results":["frostedresearch_pump:workshop_finding"],"stages":[
                    {"id":"pump_assembly","tasks":[{"requirement":{"id":"assemble_prototype_pump","type":"experiment","title":"Assemble","duration":200,"result":{"item":"frostedresearch:prototype_pump"}}}]},
                    {"id":"pumping","tasks":[{"requirement":{"id":"deliver_pumped_water","type":"experiment","title":"Deliver","measurement":{"type":"pump_delivery","target_mb":1000}}}]}
                ]}
                """)).getOrThrow(false, message -> {});
        KnowledgeDefinitions.install(new KnowledgeDefinitions.Snapshot(0, Map.of(),
                Map.of(resultId, new ResultDefinition(new ResearchResult.Finding(resultId, List.of()), "Finding", "", List.of(), true)),
                Map.of(), Map.of(), Map.of(projectId, project), List.of()));
        var root = h.absolutePos(new BlockPos(7, 3, 7));
        try {
            var service = KnowledgeService.forTeam(owner, level.getGameTime());
            service.creativeResearchRun(projectId).orElseThrow();
            workshop.start(level, service, Vec3.atCenterOf(root), service.openRun(projectId).orElseThrow());
            h.assertTrue(workshop.currentOrder() == null, "no main table means no order");
            registerLab(level, owner, root, 4);
            var tableState = level.getBlockState(root);
            workshop.start(level, service, Vec3.atCenterOf(root), service.openRun(projectId).orElseThrow());
            var order = workshop.currentOrder();
            h.assertTrue(order != null && ExperimentWorkshop.occupies(level, order.footprint()), "the real registered table starts and reserves the footprint: " + workshop.display());
            order.supply = 1000;
            h.assertTrue(order.send(42, 1000) == 420, "researcher sends the first part");
            level.removeBlock(root, false);
            workshop.tick(level);
            h.assertTrue(order.issue.equals("table_missing") && order.delivered == 420, "demolition pauses the same batch");
            var nbt = TeamTownData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow(false, message -> { throw new IllegalStateException(message); });
            var restored = TeamTownData.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow(false, message -> { throw new IllegalStateException(message); }).experimentWorkshop().currentOrder();
            h.assertTrue(restored != null && restored.batch.equals(order.batch) && restored.receiver == 420 && restored.supply == 580,
                    "construction batch and water quantities survive the town codec");

            level.setBlockAndUpdate(root, tableState);
            var replacementTable = (ExperimentTableBlockEntity) level.getBlockEntity(root);
            IOwnerTile.trySetOwner(replacementTable, owner.getId());
            ExperimentWorkshop.register(level, replacementTable, owner);
            workshop.tick(level);
            h.assertTrue(order.issue.equals("table_missing"), "replacing the block alone still requires confirmation");
            workshop.rebind(level.getServer());
            workshop.tick(level);
            h.assertTrue(order.tableId.equals(replacementTable.workshopId()) && !order.issue.equals("table_missing")
                            && order.delivered == 420 && order.receiver == 420,
                    "confirming the replacement reopens the same batch without resetting the measured water");

            // Simulate the floor and two installed tanks from this batch. The installed pump was removed and lost.
            int pumpIndex = order.pumpIndex();
            var pump = order.layout.get(pumpIndex);
            order.paid.add(pumpIndex);
            ExperimentConstructionReceipts.set(level.getChunkAt(pump.pos()), owner.getId(), order.batch, pumpIndex);
            level.setBlockAndUpdate(order.source(), FRContents.Blocks.EXPERIMENT_TANK.get().defaultBlockState());
            level.setBlockAndUpdate(order.sink(), FRContents.Blocks.EXPERIMENT_TANK.get().defaultBlockState());
            var source = (ExperimentTankBlock.Entity) level.getBlockEntity(order.source());
            var sink = (ExperimentTankBlock.Entity) level.getBlockEntity(order.sink());
            var run = order.run;
            h.assertTrue(service.recordExperiment(run, "assemble_prototype_pump").succeeded(),
                    "the assembly was accepted before the order was cancelled");
            workshop.cancel();
            h.assertTrue(workshop.release(level.getServer()), "the abandoned order settles on the loaded site");
            h.assertTrue(source.storedWater() == 580 && sink.storedWater() == 420,
                    "settlement transfers the existing tank quantities back to the world");
            var encoded = (CompoundTag) ExperimentWorkshop.CODEC.encodeStart(NbtOps.INSTANCE, workshop).result().orElseThrow();
            h.assertTrue(encoded.getList("refunds", Tag.TAG_COMPOUND).isEmpty() &&
                            data.createTeamTown().getResourceHolder().get(new ItemStack(FRContents.Items.PROTOTYPE_PUMP.get())) == 0,
                    "the installed pump is not refunded a second time after it is lost");

            // An empty receiver lets the same team commission the assembled design again.
            sink.restoreWater(0);
            workshop.start(level, service, Vec3.atCenterOf(root), service.openRun(projectId).orElseThrow());
            var replacement = workshop.currentOrder();
            h.assertTrue(replacement != null && replacement.run.equals(run) && !replacement.batch.equals(order.batch)
                            && replacement.delivered == 0 && service.experimentRequirement(run, "deliver_pumped_water").isPresent(),
                    "recommissioning keeps the accepted assembly and starts a fresh delivery batch at zero");
            h.succeed();
        } finally {
            if (workshop.currentOrder() != null && workshop.currentOrder().active()) workshop.cancel();
            workshop.detach();
            KnowledgeDefinitions.install(previous);
        }
    }
}
