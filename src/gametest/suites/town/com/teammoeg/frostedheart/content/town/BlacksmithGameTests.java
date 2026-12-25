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

/** Real blacksmith cores with shared staffing, type-specific machine capacity and existing workshop storage. */
@GameTestHolder("frostedheart_blacksmith")
@PrefixGameTestTemplate(false)
public final class BlacksmithGameTests {
    private record Fixture(TeamTownData data, TeamTown town, BlockPos origin, BlacksmithBlockEntity core, BlacksmithBuilding building) {}
    private static Fixture fixture(GameTestHelper h,String name,int furnaces,int blasts) {
        TeamDataHolder holder=TownBuildingGameTests.newTeam(h,name);
        BlockPos origin=h.absolutePos(new BlockPos(2,2,2));TownBuildingGameTests.buildEnclosedRoom(h,origin);
        if(furnaces>0)h.getLevel().setBlockAndUpdate(origin.offset(2,1,2),Blocks.FURNACE.defaultBlockState());
        if(furnaces>1)h.getLevel().setBlockAndUpdate(origin.offset(4,1,2),Blocks.FURNACE.defaultBlockState());
        if(blasts>0)h.getLevel().setBlockAndUpdate(origin.offset(4,1,4),Blocks.BLAST_FURNACE.defaultBlockState());
        var core=(BlacksmithBlockEntity)TownBuildingGameTests.placeCore(h,holder,origin.offset(3,0,3),FHBlocks.BLACKSMITH.get());
        var building=core.getBuilding().orElseThrow();core.refresh_safe(building);building.setConnectivityWorkable(true);
        var data=holder.getData(FHSpecialDataTypes.TOWN_DATA);return new Fixture(data,data.createTeamTown(),origin,core,building);
    }
    private static Resident worker(Fixture f,int index) {
        var resident=new Resident("Smith","Worker"+index,UUID.randomUUID(),Resident.AGE_ADULT,0);
        resident.setHealth(80);resident.setMental(80);resident.setHousePos(f.origin.offset(20,0,0));f.data.residents.put(resident.getUUID(),resident);return resident;
    }
    private static ItemStack pattern(GameTestHelper h,String typeName,Item item) {
        ResourceLocation type=new ResourceLocation("minecraft",typeName);
        List<ItemStack> inputs=new ArrayList<>(Collections.nCopies(9,ItemStack.EMPTY));inputs.set(0,new ItemStack(item));
        var result=PatternTypes.simulate(type,h.getLevel(),inputs).orElseThrow();
        CompoundTag data=new CompoundTag();data.putInt("Version",1);data.putString("Type",type.toString());data.putString("Recipe",result.recipe().toString());
        ListTag ingredients=new ListTag(),outputs=new ListTag();
        for(ItemStack stack:inputs) { CompoundTag input=new CompoundTag();input.put("Stack",stack.save(new CompoundTag()));ingredients.add(input); }
        result.outputs().forEach(stack->outputs.add(stack.save(new CompoundTag())));data.put("Inputs",ingredients);data.put("Outputs",outputs);
        ItemStack pattern=new ItemStack(FHItems.TOWN_PATTERN.get());pattern.getOrCreateTag().put(PatternItem.DATA,data);return pattern;
    }
    private static void stock(Fixture f) {
        try (var fixtureTx = f.town.getResourceHolder().openTransaction()) {
            f.town.getResourceHolder().insert(VirtualResourceType.MAX_CAPACITY.generateAttribute(0),1000);
        f.town.getResourceHolder().insert(new ItemStack(Items.IRON_ORE), 100, false, true);
            f.town.getResourceHolder().insert(new ItemStack(Items.GOLD_ORE), 100, false, true);
            fixtureTx.commit();
        }
    }
    @GameTest(template="phase0a_empty",timeoutTicks=200)
    public static void scansBothFurnacesAndClampsRemovedSeats(GameTestHelper h) {
        var f=fixture(h,"smith-scan",2,1);
        h.assertTrue(f.building.isBuildingWorkable() && f.building.getFurnaces()==2 && f.building.getBlastFurnaces()==1 && f.building.getMaxResidents()==3,"Machine seats not scanned");
        for(int i=0;i<3;i++)f.building.addResident(worker(f,i));h.assertTrue(f.building.availableWorkers(f.town)==3,"Qualified workers not counted");
        h.getLevel().setBlockAndUpdate(f.origin.offset(4,1,4),Blocks.AIR.defaultBlockState());f.core.refresh_safe(f.building);
        h.assertTrue(f.building.getBlastFurnaces()==0 && f.building.getMaxResidents()==2 && f.building.availableWorkers(f.town)==2,"Removed blast furnace did not clamp seats");
        h.getLevel().setBlockAndUpdate(f.origin.offset(2,1,2),Blocks.AIR.defaultBlockState());h.getLevel().setBlockAndUpdate(f.origin.offset(4,1,2),Blocks.AIR.defaultBlockState());f.core.refresh_safe(f.building);
        h.assertTrue(!f.building.isBuildingWorkable() && f.building.getMaxResidents()==0,"Empty room remained productive");h.succeed();
    }
    @GameTest(template="phase0a_empty",timeoutTicks=200)
    public static void nativeStaffingSharesMachineSeats(GameTestHelper h) {
        var f=fixture(h,"smith-staff",1,1);for(int i=0;i<3;i++)worker(f,i);
        f.data.prepareAssignments();f.data.setStaffingTarget(f.core.getBlockPos(),2);TownAssignments.assignWork(f.data);
        h.assertTrue(f.data.getStaffingPlan().entries().stream().anyMatch(e->e.building().equals(f.core.getBlockPos())),"Blacksmith missing from staffing plan");
        h.assertTrue(f.building.getResidentsID().size()==2 && f.building.availableWorkers(f.town)==2,"Staffing exceeded two machine seats");
        f.building.getResidents(f.town).forEach(resident->resident.setHealth(0));h.assertTrue(f.building.availableWorkers(f.town)==0,"Unqualified residents supplied threads");h.succeed();
    }
    @GameTest(template="phase0a_empty",timeoutTicks=200)
    public static void mixedRecipesRespectTypeCapacityAndSharedWorkers(GameTestHelper h) {
        var f=fixture(h,"smith-production",1,1);stock(f);
        var patterns=f.core.workshop().patterns();patterns.setStackInSlot(0,pattern(h,"smelting",Items.IRON_ORE));patterns.setStackInSlot(1,pattern(h,"smelting",Items.GOLD_ORE));patterns.setStackInSlot(2,pattern(h,"blasting",Items.IRON_ORE));
        WorkshopGameTests.enable(f.core.workshop());
        f.core.tick();h.assertTrue(f.core.workshop().recipe(0).threads()==0,"Empty posts produced work");
        f.building.addResident(worker(f,0));f.building.addResident(worker(f,1));
        for(int i=0;i<20;i++)f.core.tick();
        h.assertTrue(f.town.getResourceHolder().get(new ItemStack(Items.IRON_ORE))==100,"Cooking without fuel");
        var holder = f.town.getResourceHolder();
        try (var fixtureTx = holder.openTransaction()) {
            holder.insert(new ItemStack(Items.CHARCOAL), 1, false, true);
            fixtureTx.commit();
        }
        holder.demands.set(com.teammoeg.frostedheart.content.town.resource.TownDemand.FUEL,
                java.util.List.of(new net.minecraft.resources.ResourceLocation("minecraft:coal"),
                        new net.minecraft.resources.ResourceLocation("minecraft:charcoal")));
        try (var fixtureTx = f.town.getResourceHolder().openTransaction()) {
            f.town.getResourceHolder().insert(new ItemStack(Items.COAL), 1, false, true);
            fixtureTx.commit();
        }
        f.core.tick();h.assertTrue(f.core.workshop().recipe(0).threads()==1 && f.core.workshop().recipe(1).threads()==0 && f.core.workshop().recipe(2).threads()==1,"One furnace supplied multiple smelting threads or stole blast capacity");
        for(int i=0;i<19;i++)f.core.tick();
        h.assertTrue(f.town.getResourceHolder().get(new ItemStack(Items.IRON_INGOT))==2 && f.town.getResourceHolder().get(new ItemStack(Items.IRON_ORE))==98,"Mixed cooking did not consume once per recipe");
        h.assertTrue(holder.get(new ItemStack(Items.CHARCOAL)) == 1, "Lower priority fuel consumed");
        h.assertTrue(f.town.getResourceHolder().get(new ItemStack(Items.COAL))==0,"Coal was not consumed");
        h.getLevel().setBlockAndUpdate(f.origin.offset(4,1,2),Blocks.FURNACE.defaultBlockState());f.core.refresh_safe(f.building);f.building.setConnectivityWorkable(true);f.building.addResident(worker(f,2));f.core.tick();
        h.assertTrue(f.core.workshop().recipe(0).threads()==1 && f.core.workshop().recipe(1).threads()==1 && f.core.workshop().recipe(2).threads()==1,"New furnace and worker did not add one thread");
        f.building.setConnectivityWorkable(false);f.core.tick();h.assertTrue(f.core.workshop().recipe(0).threads()==0 && f.core.workshop().recipe(2).threads()==0,"Road loss failed to stop work");
        h.assertTrue(!f.building.work(f.town,h.getLevel()),"Daily settlement repeated production");h.succeed();
    }
    @GameTest(template="phase0a_empty",timeoutTicks=200)
    public static void blastFurnaceCannotRunSmeltingWithoutFurnace(GameTestHelper h) {
        var f=fixture(h,"smith-blast-only",0,1);stock(f);f.building.addResident(worker(f,0));
        try (var fixtureTx = f.town.getResourceHolder().openTransaction()) {
            f.town.getResourceHolder().insert(new ItemStack(Items.CHARCOAL), 1, false, true);
            fixtureTx.commit();
        }
        f.core.workshop().patterns().setStackInSlot(0,pattern(h,"smelting",Items.IRON_ORE));f.core.workshop().patterns().setStackInSlot(1,pattern(h,"blasting",Items.IRON_ORE));
        WorkshopGameTests.enable(f.core.workshop());
        for(int i=0;i<20;i++)f.core.tick();
        h.assertTrue(f.core.workshop().recipe(0).threads()==0 && f.core.workshop().recipe(1).threads()==1 && f.town.getResourceHolder().get(new ItemStack(Items.IRON_INGOT))==1,"Blast furnace lent capacity to smelting");
        h.getLevel().setBlockAndUpdate(f.origin.offset(4,1,4),Blocks.AIR.defaultBlockState());f.core.refresh_safe(f.building);f.core.tick();
        h.assertTrue(f.core.workshop().recipe(1).threads()==0,"Removed machine still produced");h.succeed();
    }
    @GameTest(template="phase0a_empty",timeoutTicks=200)
    public static void acceptsCookingOnlyAndInjectedCraftingNeverExecutes(GameTestHelper h) {
        var f=fixture(h,"smith-patterns",1,1);f.building.addResident(worker(f,0));var slots=f.core.workshop().patterns();
        h.assertTrue(slots.isItemValid(0,pattern(h,"smelting",Items.IRON_ORE)) && slots.isItemValid(0,pattern(h,"blasting",Items.IRON_ORE)),"Cooking pattern rejected");
        var crafting=pattern(h,"crafting",Items.OAK_LOG);h.assertTrue(!slots.isItemValid(0,crafting) && !slots.insertItem(0,crafting,false).isEmpty(),"Crafting pattern accepted");
        try (var fixtureTx = f.town.getResourceHolder().openTransaction()) {
            f.town.getResourceHolder().insert(VirtualResourceType.MAX_CAPACITY.generateAttribute(0),100);
            f.town.getResourceHolder().insert(new ItemStack(Items.OAK_LOG), 1, false, true);
            fixtureTx.commit();
        }
        slots.setStackInSlot(0,crafting);for(int i=0;i<20;i++)f.core.tick();
        WorkshopGameTests.enable(f.core.workshop());
        h.assertTrue(f.town.getResourceHolder().get(new ItemStack(Items.OAK_LOG))==1 && f.town.getResourceHolder().get(new ItemStack(Items.OAK_PLANKS))==0,"Injected crafting ran");h.succeed();
    }
    @GameTest(template="phase0a_empty",timeoutTicks=200)
    public static void typeCapFairlySplitsMultiplePatternsWithoutOverallocating(GameTestHelper h) {
        var f=fixture(h,"smith-cap-split",2,1);stock(f);var engine=new WorkshopEngine(4,()->{});
        for(int i=0;i<3;i++)engine.patterns().setStackInSlot(i,pattern(h,"smelting",Items.IRON_ORE));engine.patterns().setStackInSlot(3,pattern(h,"blasting",Items.IRON_ORE));
        WorkshopGameTests.enable(engine);
        engine.tick(h.getLevel(),new TownWorkshopStock(f.town.getResourceHolder()),4,p->true,p->1000,p->p.type().getPath().equals("smelting")?2:1);
        h.assertTrue(engine.recipe(0).threads()==1 && engine.recipe(1).threads()==1 && engine.recipe(2).threads()==0 && engine.recipe(3).threads()==1,"Type budget not shared fairly or total exceeded machines");
        engine.tick(h.getLevel(),new TownWorkshopStock(f.town.getResourceHolder()),6,p->true,p->1000,p->p.type().getPath().equals("smelting")?5:1);
        h.assertTrue(engine.recipe(0).threads()==2 && engine.recipe(1).threads()==2 && engine.recipe(2).threads()==1 && engine.recipe(3).threads()==1,"Capped rounds lost available workforce");h.succeed();
    }
    @GameTest(template="phase0a_empty",timeoutTicks=200)
    public static void savesBothMachinesRosterAndTownManagementCard(GameTestHelper h) {
        var f=fixture(h,"smith-codec",2,1);var resident=worker(f,0);f.building.addResident(resident);
        var encoded=ITownBuilding.CODEC.encodeStart(NbtOps.INSTANCE,f.building).getOrThrow(false,s->{});
        var decoded=(BlacksmithBuilding)ITownBuilding.CODEC.parse(NbtOps.INSTANCE,encoded).getOrThrow(false,s->{});
        h.assertTrue(decoded.getFurnaces()==2 && decoded.getBlastFurnaces()==1 && decoded.getMaxResidents()==3 && decoded.getResidentsID().contains(resident.getUUID()),"Blacksmith codec lost state");
        h.assertTrue(TownBuildingTypes.of(decoded).id().equals("blacksmith"),"Native building type missing");
        var management=TeamTownData.MANAGEMENT_CODEC.encodeStart(NbtOps.INSTANCE,f.data).getOrThrow(false,s->{});
        var restored=TeamTownData.MANAGEMENT_CODEC.parse(NbtOps.INSTANCE,management).getOrThrow(false,s->{});
        h.assertTrue(restored.buildings.get(f.core.getBlockPos()) instanceof BlacksmithBuilding,"Management codec lost blacksmith");
        var view=TownHallPresenter.present(new TownHallPresenter.Inputs(f.town,f.data,null,0));
        h.assertTrue(view.buildings().stream().anyMatch(card->card.pos().equals(f.core.getBlockPos()) && card.icon().is(Items.BLAST_FURNACE)),"Blacksmith missing from management cards");h.succeed();
    }
    @GameTest(template="phase0a_empty",timeoutTicks=200)
    public static void breakingReturnsPatternsAndUnregistersBuilding(GameTestHelper h) {
        var f=fixture(h,"smith-break",1,0);f.core.workshop().patterns().setStackInSlot(0,pattern(h,"smelting",Items.IRON_ORE));
        WorkshopGameTests.enable(f.core.workshop());
        stock(f);
        var holder = f.town.getResourceHolder();
        try (var tx = holder.openTransaction()) {
            holder.insert(new ItemStack(Items.COAL), 1, false, true);
            tx.commit();
        }
        f.building.addResident(worker(f, 0));
        f.core.tick();
        h.assertTrue(holder.get(new ItemStack(Items.IRON_ORE)) == 99 && holder.get(new ItemStack(Items.COAL)) == 0,
                "Expected ore and fuel to be withdrawn at start");
        h.getLevel().removeBlock(f.core.getBlockPos(),false);
        h.assertTrue(holder.get(new ItemStack(Items.IRON_ORE)) == 100 && holder.get(new ItemStack(Items.COAL)) == 0
                && holder.get(new ItemStack(Items.IRON_INGOT)) == 0, "Wrong smith refund");
        long count=h.getLevel().getEntitiesOfClass(ItemEntity.class,new AABB(f.core.getBlockPos()).inflate(1)).stream().filter(e->e.getItem().is(FHItems.TOWN_PATTERN.get())).mapToLong(e->e.getItem().getCount()).sum();
        h.assertTrue(count==1 && f.town.getTownBuilding(f.core.getBlockPos()).isEmpty(),"Core removal lost pattern or left building registered");h.succeed();
    }
}
