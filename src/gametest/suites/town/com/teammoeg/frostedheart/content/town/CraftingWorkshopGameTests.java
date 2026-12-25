package com.teammoeg.frostedheart.content.town;

import java.util.*;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.bootstrap.common.*;
import com.teammoeg.frostedheart.content.town.building.*;
import com.teammoeg.frostedheart.content.town.buildings.workshop.*;
import com.teammoeg.frostedheart.content.town.pattern.*;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedheart.content.town.resource.*;
import com.teammoeg.frostedheart.item.townmanager.view.TownHallPresenter;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.*;

/** Concrete crafting-workshop core, room scans, native town staffing/storage and real pattern production. */
@GameTestHolder("frostedheart_crafting_workshop")
@PrefixGameTestTemplate(false)
public final class CraftingWorkshopGameTests {
    private record Fixture(TeamDataHolder holder, TeamTownData data, TeamTown town, BlockPos origin,
                           CraftingWorkshopBlockEntity core, CraftingWorkshopBuilding building) {}
    private static Fixture fixture(GameTestHelper h, String name, int tables) {
        TeamDataHolder holder = TownBuildingGameTests.newTeam(h, name);
        BlockPos origin = h.absolutePos(new BlockPos(2, 2, 2));
        TownBuildingGameTests.buildEnclosedRoom(h, origin);
        if (tables > 0) h.getLevel().setBlockAndUpdate(origin.offset(2, 1, 2), Blocks.CRAFTING_TABLE.defaultBlockState());
        if (tables > 1) h.getLevel().setBlockAndUpdate(origin.offset(4, 1, 4), Blocks.CRAFTING_TABLE.defaultBlockState());
        var core = (CraftingWorkshopBlockEntity) TownBuildingGameTests.placeCore(h, holder, origin.offset(3, 0, 3), FHBlocks.CRAFTING_WORKSHOP.get());
        var building = core.getBuilding().orElseThrow(); core.refresh_safe(building); building.setConnectivityWorkable(true);
        var data = holder.getData(FHSpecialDataTypes.TOWN_DATA);
        return new Fixture(holder, data, data.createTeamTown(), origin, core, building);
    }
    private static Resident worker(Fixture fixture, int index) {
        var resident = new Resident("Craft", "Worker" + index, UUID.randomUUID(), Resident.AGE_ADULT, 0);
        resident.setHealth(80); resident.setMental(80); resident.setHousePos(fixture.origin.offset(20, 0, 0));
        fixture.data.residents.put(resident.getUUID(), resident); return resident;
    }
    private static ItemStack pattern(GameTestHelper h, String typeName, Item item) {
        ResourceLocation type = new ResourceLocation("minecraft", typeName);
        List<ItemStack> inputs = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY)); inputs.set(0, new ItemStack(item));
        var result = PatternTypes.simulate(type, h.getLevel(), inputs).orElseThrow();
        CompoundTag data = new CompoundTag(); data.putInt("Version", 1); data.putString("Type", type.toString()); data.putString("Recipe", result.recipe().toString());
        ListTag ingredients = new ListTag(), outputs = new ListTag();
        for (ItemStack stack : inputs) { CompoundTag input = new CompoundTag(); input.put("Stack", stack.save(new CompoundTag())); ingredients.add(input); }
        result.outputs().forEach(stack -> outputs.add(stack.save(new CompoundTag())));
        data.put("Inputs", ingredients); data.put("Outputs", outputs);
        ItemStack pattern = new ItemStack(FHItems.TOWN_PATTERN.get()); pattern.getOrCreateTag().put(PatternItem.DATA, data); return pattern;
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void roomWorkbenchesDefineSeatsAndUpdateAfterRemoval(GameTestHelper h) {
        var f = fixture(h, "crafting-room-seats", 2);
        h.getLevel().setBlockAndUpdate(f.origin.offset(8, 1, 3), Blocks.CRAFTING_TABLE.defaultBlockState());
        f.core.refresh_safe(f.building);
        h.assertTrue(f.building.isStructureValid() && f.building.getWorkbenches() == 2 && f.building.getMaxResidents() == 2,
            "Room tables must provide two seats without counting the core or outdoor table");
        Resident a = worker(f, 0), b = worker(f, 1); f.building.addResident(a); f.building.addResident(b);
        h.assertTrue(f.building.availableWorkers(f.town) == 2, "Two occupied seats must supply two threads");
        h.getLevel().setBlockAndUpdate(f.origin.offset(4, 1, 4), Blocks.AIR.defaultBlockState()); f.core.refresh_safe(f.building);
        h.assertTrue(f.building.getMaxResidents() == 1 && f.building.availableWorkers(f.town) == 1, "Removed table did not immediately cap threads");
        h.getLevel().setBlockAndUpdate(f.origin.offset(2, 1, 2), Blocks.AIR.defaultBlockState()); f.core.refresh_safe(f.building);
        h.assertTrue(f.building.getMaxResidents() == 0 && !f.building.isBuildingWorkable() && f.building.availableWorkers(f.town) == 0,
            "Room without tables still produces"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void townStaffingFillsOnlyWorkbenchSeats(GameTestHelper h) {
        var f = fixture(h, "crafting-town-staffing", 2);
        worker(f, 0); worker(f, 1); worker(f, 2);
        f.data.prepareAssignments(); f.data.setStaffingTarget(f.core.getBlockPos(), 2); TownAssignments.assignWork(f.data);
        h.assertTrue(f.data.getStaffingPlan().entries().stream().anyMatch(e -> e.building().equals(f.core.getBlockPos())), "Workshop missing from staffing plan");
        h.assertTrue(f.building.getResidentsID().size() == 2 && f.building.availableWorkers(f.town) == 2, "Staffing exceeded or failed to fill two seats");
        h.assertTrue(f.data.residents.values().stream().filter(r -> f.core.getBlockPos().equals(r.getWorkPos())).count() == 2, "Resident work positions not synchronized");
        f.building.getResidents(f.town).forEach(r -> r.setHealth(0));
        h.assertTrue(f.building.availableWorkers(f.town) == 0, "Ineligible residents supplied threads"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void staffedCoreCraftsThroughBaseAndRoadLossStopsIt(GameTestHelper h) {
        var f = fixture(h, "crafting-core-production", 1);
        var resources = f.town.getResourceHolder(); try (var fixtureTx = resources.openTransaction()) {
            resources.insert(VirtualResourceType.MAX_CAPACITY.generateAttribute(0), 64);
            resources.insert(new ItemStack(Items.OAK_LOG), 4, false, true);
            fixtureTx.commit();
        }
        var installed = pattern(h, "crafting", Items.OAK_LOG); f.core.workshop().patterns().setStackInSlot(0, installed);
        WorkshopGameTests.enable(f.core.workshop());
        for (int i = 0; i < 20; i++) f.core.tick();
        h.assertTrue(resources.get(new ItemStack(Items.OAK_PLANKS)) == 0, "Empty seat supplied free work");
        Resident resident = worker(f, 0); f.building.addResident(resident);
        f.core.tick(); h.assertTrue(f.core.workshop().recipe(0).threads() == 1 && f.core.workshop().recipe(0).progress() == 1, "One resident must supply exactly one thread");
        for (int i = 0; i < 19; i++) f.core.tick();
        h.assertTrue(resources.get(new ItemStack(Items.OAK_PLANKS)) == 4 && resources.get(new ItemStack(Items.OAK_LOG)) == 3, "Concrete core did not craft using base/warehouse");
        f.building.setConnectivityWorkable(false); for (int i = 0; i < 20; i++) f.core.tick();
        h.assertTrue(resources.get(new ItemStack(Items.OAK_PLANKS)) == 4 && f.core.workshop().recipe(0).threads() == 0, "Road-ineligible core continued work");
        h.assertTrue(!f.building.work(f.town, h.getLevel()), "Daily settlement repeated tick production"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void rejectsCookingPatternsAndInjectedRecipeCannotRun(GameTestHelper h) {
        var f = fixture(h, "crafting-pattern-type", 1); f.building.addResident(worker(f, 0));
        var inventory = f.core.workshop().patterns();
        h.assertTrue(inventory.isItemValid(0, pattern(h, "crafting", Items.OAK_LOG)), "Crafting pattern rejected");
        for (String type : List.of("smelting", "blasting")) {
            ItemStack cooking = pattern(h, type, Items.IRON_ORE);
            h.assertTrue(!inventory.isItemValid(0, cooking) && !inventory.insertItem(0, cooking.copy(), false).isEmpty(), "Cooking pattern accepted by crafting slot");
            h.assertTrue(inventory.getStackInSlot(0).isEmpty(), "Rejected pattern consumed");
        }
        try (var fixtureTx = f.town.getResourceHolder().openTransaction()) {
            f.town.getResourceHolder().insert(VirtualResourceType.MAX_CAPACITY.generateAttribute(0), 64);
        f.town.getResourceHolder().insert(new ItemStack(Items.IRON_ORE), 1, false, true);
            fixtureTx.commit();
        }
        inventory.setStackInSlot(0, pattern(h, "smelting", Items.IRON_ORE));
        WorkshopGameTests.enable(f.core.workshop());
        for (int i = 0; i < 20; i++) f.core.tick();
        h.assertTrue(f.town.getResourceHolder().get(new ItemStack(Items.IRON_INGOT)) == 0 && f.town.getResourceHolder().get(new ItemStack(Items.IRON_ORE)) == 1, "Injected cooking pattern executed"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void buildingCodecsPreserveSeatsRosterAndManagementCard(GameTestHelper h) {
        var f = fixture(h, "crafting-building-codecs", 2); Resident resident = worker(f, 0); f.building.addResident(resident);
        var encoded = ITownBuilding.CODEC.encodeStart(NbtOps.INSTANCE, f.building).getOrThrow(false, s -> {});
        var decoded = (CraftingWorkshopBuilding) ITownBuilding.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow(false, s -> {});
        h.assertTrue(decoded.getWorkbenches() == 2 && decoded.getMaxResidents() == 2 && decoded.getResidentsID().contains(resident.getUUID())
            && decoded.availableWorkers(f.town) == 1, "Building dispatch codec lost workshop state");
        h.assertTrue(TownBuildingTypes.of(decoded).id().equals("craftingWorkshop"), "Native building persistence registration missing");
        var management = TeamTownData.MANAGEMENT_CODEC.encodeStart(NbtOps.INSTANCE, f.data).getOrThrow(false, s -> {});
        var restored = TeamTownData.MANAGEMENT_CODEC.parse(NbtOps.INSTANCE, management).getOrThrow(false, s -> {});
        h.assertTrue(restored.buildings.get(f.core.getBlockPos()) instanceof CraftingWorkshopBuilding, "Town management dropped workshop");
        var view = TownHallPresenter.present(new TownHallPresenter.Inputs(f.town, f.data, null, 0));
        h.assertTrue(view.buildings().stream().anyMatch(card -> card.pos().equals(f.core.getBlockPos()) && card.icon().is(Items.CRAFTING_TABLE)), "Workshop hidden from town cards"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void removalReturnsInstalledPatternsAndUnregistersCore(GameTestHelper h) {
        var f = fixture(h, "crafting-break-core", 1);
        var holder = f.town.getResourceHolder();
        try (var tx = holder.openTransaction()) {
            holder.insert(VirtualResourceType.MAX_CAPACITY.generateAttribute(0), 64);
            holder.insert(new ItemStack(Items.OAK_LOG), 1, false, true);
            tx.commit();
        }
        f.building.addResident(worker(f, 0));
        var slots = f.core.workshop().patterns();
        slots.setStackInSlot(0, pattern(h, "crafting", Items.OAK_LOG));
        WorkshopGameTests.enable(f.core.workshop());
        f.core.tick();
        h.assertTrue(holder.get(new ItemStack(Items.OAK_LOG)) == 0, "Core did not withdraw at start");
        var removed = slots.extractItem(0, 1, false);
        h.assertTrue(holder.get(new ItemStack(Items.OAK_LOG)) == 1, "Removing pattern did not refund");
        slots.setStackInSlot(0, removed);
        WorkshopGameTests.enable(f.core.workshop());
        f.core.tick();
        h.assertTrue(holder.get(new ItemStack(Items.OAK_LOG)) == 0, "Reinserted pattern did not start");
        h.getLevel().removeBlock(f.core.getBlockPos(), false);
        h.assertTrue(holder.get(new ItemStack(Items.OAK_LOG)) == 1 && holder.get(new ItemStack(Items.OAK_PLANKS)) == 0,
                "Breaking core must return only the original log");
        long drops = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(f.core.getBlockPos()).inflate(1))
            .stream().filter(e -> e.getItem().is(FHItems.TOWN_PATTERN.get())).mapToLong(e -> e.getItem().getCount()).sum();
        h.assertTrue(drops == 1 && f.core.workshop().patterns().getStackInSlot(0).isEmpty(), "Breaking core lost or duplicated pattern");
        h.assertTrue(f.town.getTownBuilding(f.core.getBlockPos()).isEmpty(), "Removed workshop still registered"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void fullWorkshopBreakReturnsOnlyCompletedOutputs(GameTestHelper h) {
        var f = fixture(h, "crafting-full-break", 1);
        var holder = f.town.getResourceHolder();
        try (var tx = holder.openTransaction()) {
            holder.insert(VirtualResourceType.MAX_CAPACITY.generateAttribute(0), 1);
            holder.insert(new ItemStack(Items.OAK_LOG), 1, false, true);
            tx.commit();
        }
        f.building.addResident(worker(f, 0));
        f.core.workshop().patterns().setStackInSlot(0, pattern(h, "crafting", Items.OAK_LOG));
        WorkshopGameTests.enable(f.core.workshop());
        for (int i = 0; i < 21; i++) f.core.tick();
        h.assertTrue(holder.get(new ItemStack(Items.OAK_PLANKS)) == 0, "Partial delivery before removal");
        var pos = f.core.getBlockPos();
        h.getLevel().removeBlock(pos, false);
        int dropped = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1)).stream()
                .filter(e -> e.getItem().is(Items.OAK_PLANKS)).mapToInt(e -> e.getItem().getCount()).sum();
        h.assertTrue(holder.get(new ItemStack(Items.OAK_LOG)) == 0
                && holder.get(new ItemStack(Items.OAK_PLANKS)) == 1 && dropped == 3, "Lost or duplicated finished batch");
        h.succeed();
    }
}
