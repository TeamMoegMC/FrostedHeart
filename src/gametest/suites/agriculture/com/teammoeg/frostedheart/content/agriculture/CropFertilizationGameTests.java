package com.teammoeg.frostedheart.content.agriculture;

import java.util.List;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_fertilizer")
@PrefixGameTestTemplate(false)
public class CropFertilizationGameTests {
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void independentRates(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 3, 2));
        var wheat = ((CropBlock) Blocks.WHEAT).getStateForAge(7);
        level.setBlock(pos.below(), Blocks.FARMLAND.defaultBlockState(), 18);
        level.setBlock(pos, wheat, 18);
        for (int speed : new int[]{-5, 5}) for (int rate : new int[]{-5, 0, 5}) {
            var genes = new net.minecraft.nbt.CompoundTag();
            genes.putInt(PlantGenes.SPEED, speed);
            genes.putInt(PlantGenes.YIELD, rate);
            var inherited = new net.minecraft.nbt.CompoundTag();
            PlantGenes.merge(inherited, genes);
            CropFertilization.plantGenes(level, pos, inherited);
            var drops = CropFertilization.harvest(level, pos, wheat, List.of(new ItemStack(Items.WHEAT, 10)));
            helper.assertTrue(drops.get(0).getCount() == 10 + rate, "speed must not change harvest");
            helper.assertTrue(CropFertilization.growthTime(level, pos, 6) == (speed > 0 ? 4 : 12),
                    "yield must not change duration");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void inheritedSeed(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(2, 3, 2));
        var state = Blocks.WHEAT.defaultBlockState();
        level.setBlock(pos.below(), Blocks.FARMLAND.defaultBlockState(), 18);
        level.setBlock(pos, state, 18);
        var genes = new net.minecraft.nbt.CompoundTag();
        genes.putInt(PlantGenes.COLD, 3);
        genes.putInt(PlantGenes.HEAT, 4);
        CropFertilization.plantGenes(level, pos, genes);
        var records = CropFertilization.records(level);
        records.add(pos, state, 0.5);
        var loaded = CropFertilization.Records.load(records.save(new net.minecraft.nbt.CompoundTag()));
        helper.assertTrue(PlantGenes.cold(loaded.genes(pos, state)) == 15
                && PlantGenes.heat(loaded.genes(pos, state)) == 20 && loaded.peek(pos, state) == 0.5,
                "genes and yield survive reload");
        var seeds = new ItemStack(Items.WHEAT_SEEDS);
        var grain = new ItemStack(Items.WHEAT);
        CropFertilization.harvest(level, pos, state, List.of(seeds, grain));
        helper.assertTrue(genes.equals(seeds.getTagElement(PlantGenes.KEY)) && !grain.hasTag(), "seed only");
        level.removeBlock(pos, false);
        level.setBlock(pos, state, 18);
        helper.assertTrue(records.genes(pos, state) == null, "replant clears genes");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void growthCreditAndLateApplication(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 3, 2));
        level.setBlock(pos.east(), Blocks.GLOWSTONE.defaultBlockState(), 18);
        helper.runAfterDelay(10, () -> {
        BlockState fertilizer = FHBlocks.FERTILIZED_FARMLAND.getDefaultState()
            .setValue(FertilizedDirt.FERTILIZER, Fertilizer.FertilizerType.INCREASING)
            .setValue(FertilizedDirt.STORAGE, 8).setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7);
        CropBlock wheat = (CropBlock) Blocks.WHEAT;
        level.setBlock(pos.below(), fertilizer, 18);
        level.setBlock(pos, wheat.getStateForAge(7), 18);
        helper.assertTrue(harvestCount(level, pos) == 7, "late fertilizer must not multiply mature crops");
        level.setBlock(pos, wheat.getStateForAge(0), 18);
        growToMaturity(level, pos);
        int count = harvestCount(level, pos);
        helper.assertTrue(count == 14, "full fertilized growth doubles yield; actual=" + count + ", crop=" + level.getBlockState(pos) + ", soil=" + level.getBlockState(pos.below()));
        helper.assertTrue(harvestCount(level, pos) == 14, "loot preview must not spend crop credit");
        var saved = level.getDataStorage().computeIfAbsent(CropFertilization.Records::load, CropFertilization.Records::new,
            "frostedheart_crop_fertilization").save(new net.minecraft.nbt.CompoundTag());
        helper.assertTrue(Math.abs(CropFertilization.Records.load(saved).peek(pos, level.getBlockState(pos)) - 1) < 0.000001,
            "growth credit survives NBT reload");
        level.setBlock(pos, wheat.getStateForAge(0), 18);
        level.setBlock(pos, wheat.getStateForAge(7), 18);
        helper.assertTrue(harvestCount(level, pos) == 7, "reset crop cannot reuse previous cycle credit");
        int storage = level.getBlockState(pos.below()).getValue(FertilizedDirt.STORAGE);
        CropFertilization.before(level, pos);
        CropFertilization.after(new BlockEvent.CropGrowEvent.Post(level, pos, level.getBlockState(pos), level.getBlockState(pos)));
        helper.assertTrue(level.getBlockState(pos.below()).getValue(FertilizedDirt.STORAGE) == storage, "no change consumes nothing");
        helper.succeed();
        });
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void verticalRootsAndCreateLoot(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 3, 2));
        level.setBlock(pos.below(), FHBlocks.FERTILIZED_DIRT.getDefaultState()
            .setValue(FertilizedDirt.FERTILIZER, Fertilizer.FertilizerType.INCREASING)
            .setValue(FertilizedDirt.STORAGE, 8), 18);
        level.setBlock(pos.below().east(), Blocks.WATER.defaultBlockState(), 18);
        level.setBlock(pos, Blocks.SUGAR_CANE.defaultBlockState(), 18);
        level.setBlock(pos.above(), Blocks.SUGAR_CANE.defaultBlockState(), 18);
        helper.assertTrue(CropFertilization.soil(level, pos.above()).equals(pos.below()), "cane top resolves soil");
        helper.assertTrue(level.getBlockState(pos).canSurvive(level, pos), "cane survives fertilized dirt");
        var hemp = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(new net.minecraft.resources.ResourceLocation("immersiveengineering", "hemp"));
        level.setBlock(pos.below(), FHBlocks.FERTILIZED_FARMLAND.getDefaultState(), 18);
        var hempCrop = (blusunrize.immersiveengineering.common.blocks.plant.HempBlock) hemp;
        level.setBlock(pos, hempCrop.getStateForAge(4), 18);
        level.setBlock(pos.above(), hempCrop.getStateForAge(4).setValue(blusunrize.immersiveengineering.common.blocks.plant.HempBlock.TOP, true), 18);
        helper.assertTrue(CropFertilization.soil(level, pos.above()).equals(pos.below()), "hemp upper resolves soil: " + level.getBlockState(pos) + " / " + level.getBlockState(pos.above()));
        level.setBlock(pos.east(), Blocks.GLOWSTONE.defaultBlockState(), 18);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.getMaxLocalRawBrightness(pos) >= 9,
                "provide growing light before placing wheat")).thenExecute(() -> {
            level.setBlock(pos.above(), Blocks.AIR.defaultBlockState(), 18);
            level.setBlock(pos.below(), FHBlocks.FERTILIZED_FARMLAND.getDefaultState()
                .setValue(FertilizedDirt.FERTILIZER, Fertilizer.FertilizerType.INCREASING)
                .setValue(FertilizedDirt.STORAGE, 8), 18);
            CropBlock wheat = (CropBlock) Blocks.WHEAT;
            level.setBlock(pos, wheat.getStateForAge(0), 18);
            growToMaturity(level, pos);
            // Wheat's mature loot always contains one wheat; the same helper is used by the harvester.
            java.util.List<ItemStack> drops = new java.util.ArrayList<>();
            com.simibubi.create.foundation.utility.BlockHelper.destroyBlockAs(level, pos, null, ItemStack.EMPTY, 1, drops::add);
            helper.assertTrue(drops.stream().filter(item -> item.is(Items.WHEAT)).mapToInt(ItemStack::getCount).sum() == 2,
                "Create receives growth-earned double wheat through common loot mixin");
        }).thenSucceed();
    }
    /** Exercises Create's harvest, seed reservation and replanting for consecutive crops. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void createConsecutiveHarvests(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(3, 3, 3));
        level.setBlock(pos.east(), Blocks.GLOWSTONE.defaultBlockState(), 18);
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(com.simibubi.create.infrastructure.config.AllConfigs.server().kinetics.harvesterReplants.get(),
                "scenario requires Create replanting enabled");
            level.setBlock(pos.below(), FHBlocks.FERTILIZED_FARMLAND.getDefaultState()
                .setValue(FertilizedDirt.FERTILIZER, Fertilizer.FertilizerType.INCREASING)
                .setValue(FertilizedDirt.STORAGE, 8)
                .setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7), 18);
            level.setBlock(pos, ((CropBlock) Blocks.WHEAT).getStateForAge(0), 18);
            List<ItemStack> collected = new java.util.ArrayList<>();
            var harvester = new com.simibubi.create.content.contraptions.actors.harvester.HarvesterMovementBehaviour() {
                @Override
                public void dropItem(com.simibubi.create.content.contraptions.behaviour.MovementContext context, ItemStack item) {
                    collected.add(item.copy());
                }
            };
            var context = new com.simibubi.create.content.contraptions.behaviour.MovementContext(level,
                new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo(
                    BlockPos.ZERO, com.simibubi.create.AllBlocks.MECHANICAL_HARVESTER.getDefaultState(), new net.minecraft.nbt.CompoundTag()), null);
            growToMaturity(level, pos);
            double credit = CropFertilization.records(level).peek(pos, level.getBlockState(pos));
            helper.assertTrue(Math.abs(credit - 1) < 1e-6, "before Create harvest credit=" + credit
                    + ", soil=" + level.getBlockState(pos.below()) + ", crop=" + level.getBlockState(pos));
            harvester.visitNewPosition(context, pos);
            checkCreateRound(helper, pos, collected, 2, "first fertilized harvest");
            level.setBlock(pos.below(), Blocks.FARMLAND.defaultBlockState()
                .setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7), 18);
            helper.runAfterDelay(2, () -> {
                collected.clear();
                growToMaturity(level, pos);
                harvester.visitNewPosition(context, pos);
                checkCreateRound(helper, pos, collected, 1, "second unfertilized harvest must not inherit first bonus");
                level.setBlock(pos.below(), FHBlocks.FERTILIZED_FARMLAND.getDefaultState()
                    .setValue(FertilizedDirt.FERTILIZER, Fertilizer.FertilizerType.INCREASING)
                    .setValue(FertilizedDirt.STORAGE, 8)
                    .setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7), 18);
                helper.runAfterDelay(2, () -> {
                    collected.clear();
                    growToMaturity(level, pos);
                    harvester.visitNewPosition(context, pos);
                    checkCreateRound(helper, pos, collected, 2, "third fertilized harvest earns new bonus");
                    helper.succeed();
                });
            });
        });
    }

    /** Verifies each grade and partial-cycle credit without stochastic item rounding. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void gradeAndPartialGrowthCalculation(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 3, 2)).atY(200);
        level.setBlock(pos.east(), Blocks.GLOWSTONE.defaultBlockState(), 18);
        helper.runAfterDelay(10, () -> {
            CropBlock wheat = (CropBlock) Blocks.WHEAT;
            for (var grade : Fertilizer.FertilizerGrade.values()) {
                var soil = FHBlocks.FERTILIZED_FARMLAND.getDefaultState()
                    .setValue(FertilizedDirt.FERTILIZER, Fertilizer.FertilizerType.INCREASING)
                    .setValue(FertilizedDirt.GRADE, grade).setValue(FertilizedDirt.STORAGE, 8)
                    .setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7);
                level.setBlock(pos.below(), soil, 18);
                level.setBlock(pos, wheat.getStateForAge(0), 18);
                growToMaturity(level, pos);
                int actual=harvestCount(level,pos);
                System.out.println("FERTILIZER_YIELD "+grade+" full="+actual+" soil="+level.getBlockState(pos.below())+" crop="+level.getBlockState(pos));
                helper.assertTrue(actual == 7 * (int) grade.productivity,
                    grade + " full-cycle yield");
                level.setBlock(pos, wheat.getStateForAge(0), 18);
                level.setBlock(pos, wheat.getStateForAge(4), 18);
                growToMaturity(level, pos);
                helper.assertTrue(harvestCount(level, pos) == 7 + 3 * ((int) grade.productivity - 1),
                    grade + " only final three fertilized stages earn credit");
            }
            helper.succeed();
        });
    }

    /** Checks charging probability separately from random growth and depletion cleanup. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void consumptionAcrossTypesAndGrades(GameTestHelper helper) {
        var level=helper.getLevel();
        var pos=helper.absolutePos(new BlockPos(2,3,2)).atY(200);
        CropBlock wheat=(CropBlock)Blocks.WHEAT;
        for(var type:Fertilizer.FertilizerType.values()) for(var grade:Fertilizer.FertilizerGrade.values()) {
            var soil=FHBlocks.FERTILIZED_FARMLAND.getDefaultState().setValue(FertilizedDirt.FERTILIZER,type)
                .setValue(FertilizedDirt.GRADE,grade).setValue(FertilizedDirt.STORAGE,8)
                .setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE,7);
            helper.assertTrue(soil.isFertile(level,pos.below()),"moist fertilized soil is fertile");
            helper.assertTrue(!soil.setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE,0).isFertile(level,pos.below()),"dry fertilized soil is not fertile");
            int charged=0;
            for(int trial=0;trial<1600;trial++) {
                level.setBlock(pos.below(),soil,18);
                level.setBlock(pos,wheat.getStateForAge(0),18);
                CropFertilization.before(level,pos);
                CropFertilization.after(new BlockEvent.CropGrowEvent.Post(level,pos,level.getBlockState(pos),level.getBlockState(pos)));
                helper.assertTrue(level.getBlockState(pos.below()).equals(soil),"unchanged crop is free");
                CropFertilization.before(level,pos);
                level.setBlock(pos,wheat.getStateForAge(1),18);
                CropFertilization.after(new BlockEvent.CropGrowEvent.Post(level,pos,wheat.getStateForAge(0),level.getBlockState(pos)));
                int remaining=level.getBlockState(pos.below()).getValue(FertilizedDirt.STORAGE);
                helper.assertTrue(remaining==7||remaining==8,"one growth spends at most one unit");
                charged+=8-remaining;
            }
            helper.assertTrue(charged>=140&&charged<=260,"1/8 consumption: "+type+"/"+grade+" charged="+charged);
            boolean depleted=false;
            for(int trial=0;trial<200&&!depleted;trial++) {
                level.setBlock(pos.below(),soil.setValue(FertilizedDirt.STORAGE,1),18);
                level.setBlock(pos,wheat.getStateForAge(0),18);
                CropFertilization.before(level,pos);
                level.setBlock(pos,wheat.getStateForAge(1),18);
                CropFertilization.after(new BlockEvent.CropGrowEvent.Post(level,pos,wheat.getStateForAge(0),level.getBlockState(pos)));
                depleted=level.getBlockState(pos.below()).is(Blocks.FARMLAND);
            }
            helper.assertTrue(depleted&&level.getBlockState(pos.below()).getValue(net.minecraft.world.level.block.FarmBlock.MOISTURE)==7,"depletion restores moist farmland");
            System.out.println("FERTILIZER_CONSUMPTION "+type+"/"+grade+" charged="+charged+"/1600");
        }
        helper.succeed();
    }

    private static void growToMaturity(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        CropBlock wheat = (CropBlock) Blocks.WHEAT;
        for (int age = wheat.getAge(level.getBlockState(pos)); age < wheat.getMaxAge(); age++) {
            BlockState old = level.getBlockState(pos);
            CropFertilization.before(level, pos);
            level.setBlock(pos, wheat.getStateForAge(age + 1), 18);
            CropFertilization.after(new BlockEvent.CropGrowEvent.Post(level, pos, old, level.getBlockState(pos)));
        }
    }

    private static void checkCreateRound(GameTestHelper helper, BlockPos pos, List<ItemStack> drops, int expected, String message) {
        int actual = drops.stream().filter(item -> item.is(Items.WHEAT)).mapToInt(ItemStack::getCount).sum();
        helper.assertTrue(actual == expected, message + "; expected=" + expected + ", actual=" + actual);
        BlockState replanted = helper.getLevel().getBlockState(pos);
        helper.assertTrue(replanted.is(Blocks.WHEAT) && ((CropBlock) Blocks.WHEAT).getAge(replanted) == 0,
            message + ": Create replants age zero");
        var records = helper.getLevel().getDataStorage().computeIfAbsent(CropFertilization.Records::load,
            CropFertilization.Records::new, "frostedheart_crop_fertilization");
        helper.assertTrue(records.peek(pos, replanted) == 0, message + ": previous growth credit cleared");
    }

    private static int harvestCount(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        return CropFertilization.harvest(level, pos, level.getBlockState(pos), List.of(new ItemStack(Items.WHEAT, 7)))
            .stream().mapToInt(ItemStack::getCount).sum();
    }
}
