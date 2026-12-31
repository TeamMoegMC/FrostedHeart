package com.teammoeg.frostedresearch.knowledge.experiment;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.kinetics.mixer.MixingRecipe;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import com.simibubi.create.content.processing.recipe.HeatCondition;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedresearch.FRMain;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** One registered basin, first over a campfire and then over a fuelled burner. Never remove the test batch. */
public final class BasinHeatTrial {
    public static final ResourceLocation CAMPFIRE = FRMain.rl("basin_campfire");
    public static final ResourceLocation BURNER = FRMain.rl("basin_burner");
    static final int SECONDS = 5;
    private final boolean campfire;
    private long started = -1;
    private long lastCheck = -1;
    private boolean recipeMatches;
    private int seconds;
    private Item soil, additive;
    private int soilCount, additiveCount;
    private boolean processed;

    BasinHeatTrial(ResourceLocation experiment) { campfire = CAMPFIRE.equals(experiment); }

    public static boolean supports(ResourceLocation experiment) {
        return CAMPFIRE.equals(experiment) || BURNER.equals(experiment);
    }

    String kind() { return campfire ? "basin_fire" : "basin_burner"; }
    int progress() { return campfire ? seconds : processed ? 1 : 0; }
    int target() { return campfire ? SECONDS : 1; }

    void interrupt() {
        started = lastCheck = -1;
        seconds = 0;
        processed = false;
        soil = additive = null;
    }

    private String pause(String reason) {
        interrupt();
        return reason;
    }

    /** Sample the real input slots, never the output which a chute can drain in the very same tick. */
    String sample(ServerLevel level, BlockPos pos) {
        long now = level.getGameTime();
        if (!level.isPositionEntityTicking(pos) || !(level.getBlockEntity(pos) instanceof BasinBlockEntity basin))
            return pause("unloaded");
        if (!(level.getBlockEntity(pos.above(2)) instanceof MechanicalMixerBlockEntity mixer)) return pause("basin_mixer");
        if (mixer.getSpeed() == 0 || !mixer.isSpeedRequirementFulfilled()) return pause("basin_speed");
        var source = level.getBlockState(pos.below());
        boolean hot = HeatCondition.HEATED.testBlazeBurner(BasinBlockEntity.getHeatLevelOf(source));
        if (campfire) {
            if (!(source.getBlock() instanceof CampfireBlock) || !source.getValue(BlockStateProperties.LIT) || hot)
                return pause("basin_campfire");
            if (mixer.running) return pause("basin_busy");
        } else if (!AllBlocks.BLAZE_BURNER.has(source) || !hot) return pause("basin_fuel");

        var input = basin.getInputInventory();
        if (!campfire && soil != null) {
            if (mixer.processingTicks <= 0 && input.countItem(soil) < soilCount && input.countItem(additive) < additiveCount) {
                processed = true;
                return "";
            }
            if (mixer.running && mixer.processingTicks > 0) return "basin_mixing";
            interrupt();
        }

        ItemStack frozen = ItemStack.EMPTY, organic = ItemStack.EMPTY;
        for (int slot = 0; slot < input.getSlots(); slot++) {
            var stack = input.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            if (stack.is(FHBlocks.DIRT_PERMAFROST.asItem()) || stack.is(FHBlocks.COARSE_DIRT_PERMAFROST.asItem())
                    || stack.is(FHBlocks.MUD_PERMAFROST.asItem()) || stack.is(FHBlocks.ROOTED_DIRT_PERMAFROST.asItem()))
                frozen = stack;
            else if (stack.is(FHItems.BIOMASS.get()) || stack.is(FHItems.PEAT.get())) organic = stack;
            else return pause("basin_extra");
        }
        if (frozen.isEmpty()) return pause("basin_soil");
        if (organic.isEmpty()) return pause("basin_organic");
        if (lastCheck < 0 || now - lastCheck >= 20 || (!campfire && mixer.processingTicks > 0)) {
            recipeMatches = matches(basin, frozen, organic);
            lastCheck = now;
        }
        if (!recipeMatches) {
            started = -1;
            seconds = 0;
            return "basin_filter";
        }
        if (campfire) {
            if (started < 0) started = now;
            seconds = (int)((now - started) / 20);
            return "";
        }
        if (!mixer.running || mixer.processingTicks <= 0) return "basin_wait";
        soil = frozen.getItem();
        additive = organic.getItem();
        soilCount = input.countItem(soil);
        additiveCount = input.countItem(additive);
        return "basin_mixing";
    }

    /** Use the pack's current mixing recipes, including the root-soil variant and either organic additive. */
    private static boolean matches(BasinBlockEntity basin, ItemStack frozen, ItemStack organic) {
        RecipeType<MixingRecipe> type = AllRecipeTypes.MIXING.getType();
        for (var recipe : basin.getLevel().getRecipeManager().getAllRecipesFor(type)) {
            var inputs = recipe.getIngredients();
            if (recipe.getRequiredHeat() != HeatCondition.HEATED || inputs.size() != 2
                    || !recipe.getFluidIngredients().isEmpty()
                    || inputs.stream().noneMatch(i -> i.test(frozen)) || inputs.stream().noneMatch(i -> i.test(organic))) continue;
            if (BasinHeating.matchesWithoutHeat(basin, recipe)) return true;
        }
        return false;
    }
}
