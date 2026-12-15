package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.steampowered.content.engine.SteamEngineTileEntity;
import com.teammoeg.steampowered.oldcreatestuff.OldEngineBlock;
import com.teammoeg.steampowered.oldcreatestuff.OldFlywheelBlock;
import com.teammoeg.steampowered.oldcreatestuff.OldFlywheelBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.ItemHandlerHelper;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Provenance travels with real Steam Powered blocks. The engine itself drives the wheel in both modes. */
public final class SteamTrial {
    public static final ResourceLocation ID = new ResourceLocation("frostedresearch:steam_trial");
    public static final ResourceLocation ENGINE = new ResourceLocation("steampowered:bronze_steam_engine");
    public static final ResourceLocation WHEEL = new ResourceLocation("steampowered:bronze_flywheel");
    public static final String KEY = "FrostedSteamTrial";

    private SteamTrial() {}

    private static boolean component(ResourceLocation item) {
        return ENGINE.equals(item) || WHEEL.equals(item);
    }

    /** Called once when a mechanical crafter or hand assembly table finishes its output. */
    public static ItemStack crafted(ServerLevel level, UUID owner, ItemStack output) {
        if (owner == null || output.isEmpty() || !component(BuiltInRegistries.ITEM.getKey(output.getItem()))) return output;
        var team = CTeamDataManager.INSTANCE.get(owner);
        if (team == null) return output;
        var service = KnowledgeService.forTeam(team, level.getGameTime());
        for (var run : service.state().research().values()) {
            if (!service.runActive(run) || run.stageState().completedTasks().contains("turn_flywheel")) continue;
            var recipeId = recipe(output);
            for (var visit : run.stageState().visits().values()) {
                if (!visit.ready() || !visit.temporaryRecipes().contains(recipeId)) continue;
                var binding = new ResearchSampleBinding(owner, run.id(), "turn_flywheel", ID);
                var copy = output.copy();
                stamp(copy, ResearchSampleBinding.CODEC.encodeStart(NbtOps.INSTANCE, binding).result().orElseThrow());
                return copy;
            }
        }
        return output;
    }

    private static ResourceLocation recipe(ItemStack stack) {
        return new ResourceLocation("the_winter_rescue", "mechanical_crafting/" + BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath());
    }

    private static void stamp(ItemStack stack, net.minecraft.nbt.Tag binding) {
        CompoundTag data = stack.getOrCreateTagElement("BlockEntityTag");
        var forge = data.getCompound("ForgeData");
        forge.put(KEY, binding.copy());
        data.put("ForgeData", forge);
    }

    /** BlockItem transfers ForgeData on normal placement. Researchers place blocks directly. */
    static void install(BlockEntity entity, ItemStack stack) {
        var tag = stack.getTagElement("BlockEntityTag");
        if (entity == null || tag == null || !tag.getCompound("ForgeData").contains(KEY)) return;
        entity.getPersistentData().put(KEY, tag.getCompound("ForgeData").get(KEY).copy());
        entity.setChanged();
    }

    static boolean usable(ItemStack stack, UUID team, UUID run) {
        if (!component(BuiltInRegistries.ITEM.getKey(stack.getItem()))) return true;
        var tag = stack.getTagElement("BlockEntityTag");
        return tag != null && read(tag.getCompound("ForgeData"))
                .filter(b -> b.team().equals(team) && b.run().equals(run)).isPresent();
    }

    private static Optional<ResearchSampleBinding> read(CompoundTag data) {
        if (!data.contains(KEY)) return Optional.empty();
        return ResearchSampleBinding.CODEC.parse(NbtOps.INSTANCE, data.get(KEY)).result()
                .filter(binding -> ID.equals(binding.experiment()));
    }

    /** Keep a trial pair usable after correcting its orientation with a wrench. */
    public static void preserve(BlockEntity entity, List<ItemStack> drops) {
        if (entity == null || !entity.getPersistentData().contains(KEY)) return;
        for (ItemStack drop : drops)
            if (drop.is(entity.getBlockState().getBlock().asItem()))
                stamp(drop, entity.getPersistentData().get(KEY));
    }

    private static void clear(BlockEntity entity) {
        entity.getPersistentData().remove(KEY);
        entity.setChanged();
    }

    /** Called after the engine's server tick. A wheel driven from outside cannot finish the research. */
    public static void running(SteamEngineTileEntity engine) {
        if (engine.appliedSpeed == 0 || engine.appliedCapacity <= 0 || !(engine.getLevel() instanceof ServerLevel level)
                || !engine.getPersistentData().contains(KEY)) return;
        var facing = engine.getBlockState().getValue(OldEngineBlock.FACING);
        var at = engine.getBlockPos().relative(facing, 2);
        if (!level.hasChunkAt(at) || !(level.getBlockEntity(at) instanceof OldFlywheelBlockEntity wheel)
                || wheel.getSpeed() == 0 || wheel.getGeneratedSpeed() == 0
                || OldFlywheelBlock.getConnection(wheel.getBlockState()) != facing.getOpposite()) return;
        var proof = read(engine.getPersistentData()).orElse(null);
        if (proof == null || read(wheel.getPersistentData()).filter(proof::equals).isEmpty()) return;
        var team = CTeamDataManager.INSTANCE.get(proof.team());
        if (team == null) return;
        var service = KnowledgeService.forTeam(team, level.getGameTime());
        var run = service.state().research().get(proof.run());
        if (run == null || !run.open() || run.stageState().completedTasks().contains(proof.requirement())) {
            clear(engine);
            clear(wheel);
            return;
        }
        if (!service.observationTargets(ID).contains(proof)) return;
        for (var batch : ExperimentRunClock.runs(team)) {
            if (batch.run.equals(proof.run()) && batch.requirement.equals(proof.requirement())
                    && batch.outcome == ExperimentRun.Outcome.NONE && batch.rig.isPresent()
                    && level.dimension().equals(batch.dimension) && batch.rig.get().device().equals(engine.getBlockPos())) {
                batch.progress = batch.duration;
                ExperimentRunClock.changed(team);
                return;
            }
        }
        if (service.recordObservationTask(proof.run(), proof.requirement()).succeeded()) {
            clear(engine);
            clear(wheel);
        }
    }

    static boolean installed(BlockEntity entity, UUID team, UUID run) {
        return entity != null && read(entity.getPersistentData()).filter(b -> b.team().equals(team) && b.run().equals(run)).isPresent();
    }

    /** The attached flywheel changes its connection property and the boiler and burner can light up. */
    static boolean matches(BlockState intended, BlockState actual) {
        if (intended == actual) return true;
        // The heat rig checks flow direction, flame and valve state during operation.
        if (actual.is(intended.getBlock()) && (actual.getBlock() instanceof TrialExchangerBlock
                || actual.getBlock() instanceof com.teammoeg.steampowered.content.burner.CastIronBurnerBlock
                || actual.getBlock() instanceof com.teammoeg.frostedheart.content.climate.block.sensor.TemperatureSensorBlock
                || actual.getBlock() instanceof net.minecraft.world.level.block.CampfireBlock
                || actual.getBlock() instanceof com.simibubi.create.content.fluids.pipes.FluidPipeBlock)) return true;
        if (!actual.is(intended.getBlock()) || !"steampowered".equals(BuiltInRegistries.BLOCK.getKey(actual.getBlock()).getNamespace()))
            return false;
        if (actual.hasProperty(OldFlywheelBlock.CONNECTION))
            actual = actual.setValue(OldFlywheelBlock.CONNECTION, intended.getValue(OldFlywheelBlock.CONNECTION));
        if (actual.hasProperty(BlockStateProperties.LIT))
            actual = actual.setValue(BlockStateProperties.LIT, intended.getValue(BlockStateProperties.LIT));
        return actual == intended;
    }

    /** Supply the running apparatus through the same tanks and inventory that players use. */
    static String supply(ServerLevel level, TeamDataHolder team, ExperimentRun run, BlockPos boiler, BlockPos burner) {
        return supply(level, team, run, boiler, burner, 1);
    }

    /** Draw a new bucket only when both water and a usable dose of steam have run out. */
    static String supply(ServerLevel level, TeamDataHolder team, ExperimentRun run, BlockPos boiler, BlockPos burner, int dose) {
        if (!level.hasChunkAt(boiler) || !level.hasChunkAt(burner)) return "rig_delivery";
        var pot = level.getBlockEntity(boiler);
        var fire = level.getBlockEntity(burner);
        if (pot == null || fire == null) return "rig_obstructed";
        var tank = pot.getCapability(ForgeCapabilities.FLUID_HANDLER).resolve().orElse(null);
        var inventory = fire.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null);
        if (tank == null || inventory == null) return "rig_obstructed";
        if (tank.getFluidInTank(0).isEmpty() && tank.getFluidInTank(1).getAmount() < dose) {
            var water = new FluidStack(Fluids.WATER, 1000);
            if (tank.fill(water, FluidAction.SIMULATE) < 1000) return "rig_obstructed";
            var bucket = ExperimentSiteSupply.take(team, stack -> stack.is(Items.WATER_BUCKET), 1);
            if (bucket.isEmpty()) return "rig_water";
            tank.fill(water, FluidAction.EXECUTE);
            pot.setChanged();
            ExperimentPreparations.giveBack(team, level, run.pos, new ItemStack(Items.BUCKET));
        }
        if (!inventory.getStackInSlot(0).isEmpty() || fire.getBlockState().getValue(BlockStateProperties.LIT)) return "";
        var fuel = ExperimentSiteSupply.take(team, stack -> ForgeHooks.getBurnTime(stack, net.minecraft.world.item.crafting.RecipeType.SMELTING) > 0
                && ItemHandlerHelper.insertItem(inventory, stack.copyWithCount(1), true).isEmpty(), 1);
        if (fuel.isEmpty()) return "rig_fuel";
        var rest = ItemHandlerHelper.insertItem(inventory, fuel, false);
        if (!rest.isEmpty()) ExperimentPreparations.giveBack(team, level, run.pos, rest);
        fire.setChanged();
        return "";
    }
}
