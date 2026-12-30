package com.teammoeg.frostedresearch.knowledge.experiment;

import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.kinetics.mixer.CompactingRecipe;
import com.simibubi.create.content.kinetics.mixer.MechanicalMixerBlockEntity;
import com.simibubi.create.content.kinetics.mixer.MixingRecipe;
import com.simibubi.create.content.kinetics.press.MechanicalPressBlockEntity;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import com.simibubi.create.content.processing.recipe.HeatCondition;
import com.simibubi.create.content.processing.recipe.ProcessingOutput;
import com.simibubi.create.content.processing.recipe.ProcessingRecipeBuilder;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.AccessSource;
import com.teammoeg.frostedresearch.knowledge.IdeaAcquisitionService;
import com.teammoeg.frostedresearch.knowledge.TechnologyAccessProjection;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/** Heat-blind copies are for display and simulated matching only. Never install them in a recipe manager. */
@Mod.EventBusSubscriber(modid = FRMain.MODID)
public final class BasinHeating {
    public static final ResourceLocation BURNER_RECIPE = new ResourceLocation("the_winter_rescue", "mechanical_crafting/blaze_burner");
    public static final ResourceLocation EVENT = FRMain.rl("basin_needs_heat");
    // Server thread only. Replacing the recipe set on reload also replaces the cache keys.
    private static final Map<BasinRecipe, BasinRecipe> PROBES = new WeakHashMap<>();

    private BasinHeating() {}

    /** A temporary permit allows the trial item, but only a permanent design reveals the heat requirement. */
    public static boolean concealHeat(TechnologyAccessProjection access) {
        var burner = access.recipe(BURNER_RECIPE);
        return burner.managed() && burner.sources().stream().allMatch(AccessSource.TemporaryResearchSource.class::isInstance);
    }

    /** Preserve the complete recipe, including fluid-only results and chance outputs, under a separate display id. */
    public static BasinRecipe unheated(BasinRecipe recipe) {
        var id = recipe.getId();
        var displayId = FRMain.rl("basin_preview/" + id.getNamespace() + "/" + id.getPath());
        ProcessingRecipeBuilder<? extends BasinRecipe> builder = recipe instanceof MixingRecipe
                ? new ProcessingRecipeBuilder<>(MixingRecipe::new, displayId)
                : new ProcessingRecipeBuilder<>(CompactingRecipe::new, displayId);
        var outputs = NonNullList.<ProcessingOutput>create();
        outputs.addAll(recipe.getRollableResults());
        return builder.withItemIngredients(recipe.getIngredients()).withItemOutputs(outputs)
                .withFluidIngredients(recipe.getFluidIngredients()).withFluidOutputs(recipe.getFluidResults())
                .duration(recipe.getProcessingDuration()).requiresHeat(HeatCondition.NONE).build();
    }

    /** Check the original basin filter, counts, tank contents and output space without consuming ingredients. */
    static boolean matchesWithoutHeat(BasinBlockEntity basin, BasinRecipe recipe) {
        return BasinRecipe.match(basin, PROBES.computeIfAbsent(recipe, BasinHeating::unheated));
    }

    /** Inspect the basin before Create returns its solids to the player. Never consume or cancel the interaction. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRetrieval(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer || player.isSpectator()
                || event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()
                || event.getUseBlock() == Event.Result.DENY || (player.isSecondaryUseActive() && !player.getOffhandItem().isEmpty())
                || !(event.getLevel().getBlockEntity(event.getPos()) instanceof BasinBlockEntity basin)) return;
        if (missingHeat(basin)) IdeaAcquisitionService.emit(player, EVENT, Optional.empty());
    }

    /** A stopped drive, wrong machine or a currently processable ordinary recipe is not evidence of missing heat. */
    public static boolean missingHeat(BasinBlockEntity basin) {
        var level = basin.getLevel();
        var pos = basin.getBlockPos();
        if (level == null || basin.getInputInventory().isEmpty() || !basin.canContinueProcessing()
                || HeatCondition.HEATED.testBlazeBurner(BasinBlockEntity.getHeatLevelOf(level.getBlockState(pos.below())))) return false;
        var machine = level.getBlockEntity(pos.above(2));
        RecipeType<BasinRecipe> type;
        if (machine instanceof MechanicalMixerBlockEntity mixer && !mixer.running
                && mixer.getSpeed() != 0 && mixer.isSpeedRequirementFulfilled()) {
            type = AllRecipeTypes.MIXING.getType();
        } else if (machine instanceof MechanicalPressBlockEntity press && !press.getPressingBehaviour().running
                && press.getSpeed() != 0 && press.isSpeedRequirementFulfilled()) {
            type = AllRecipeTypes.COMPACTING.getType();
        } else return false;
        boolean found = false;
        for (var recipe : level.getRecipeManager().getAllRecipesFor(type)) {
            if (recipe.getRequiredHeat() == HeatCondition.NONE && BasinRecipe.match(basin, recipe)) return false;
            if (!found && recipe.getRequiredHeat() == HeatCondition.HEATED && matchesWithoutHeat(basin, recipe)) found = true;
        }
        return found;
    }
}
