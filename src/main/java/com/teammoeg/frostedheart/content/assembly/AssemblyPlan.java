package com.teammoeg.frostedheart.content.assembly;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.recipe.CodecRecipeSerializer;
import com.teammoeg.chorda.recipe.DataContainerRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraftforge.registries.RegistryObject;

import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** A hand route addresses the original shaped recipe's cells, including its empty corners.
 * A nonempty cell is paid for exactly once, with the original tag alternatives and output. */
public record AssemblyPlan(ResourceLocation mechanical, List<Stage> stages, Map<ResourceLocation, String> variants) {
    public static RegistryObject<CodecRecipeSerializer<AssemblyPlan>> TYPE;
    public static final Codec<AssemblyPlan> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.fieldOf("mechanical").forGetter(AssemblyPlan::mechanical),
            Stage.CODEC.listOf().fieldOf("stages").forGetter(AssemblyPlan::stages),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.STRING).optionalFieldOf("variants", Map.of()).forGetter(AssemblyPlan::variants)
    ).apply(i, AssemblyPlan::new));

    public AssemblyPlan(ResourceLocation mechanical, List<Stage> stages) {
        this(mechanical, stages, Map.of());
    }

    /** Resolve each material against its own mechanical recipe and research permission. */
    public Stream<ResourceLocation> recipes() {
        return Stream.concat(Stream.of(mechanical), variants.keySet().stream());
    }

    /** Slots run from top left to bottom right when standing at the front. */
    public record Stage(String name, List<Part> parts) {
        static final Codec<Stage> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Stage::name),
                Part.CODEC.listOf().fieldOf("parts").forGetter(Stage::parts)
        ).apply(i, Stage::new));

        public Part at(int slot) {
            for (Part part : parts) if (part.slot == slot) return part;
            return null;
        }
    }

    /** Equal order permits interleaving. Each tool advances only the targeted cell. */
    public record Part(int slot, int cell, String model, List<ResourceLocation> tools, int order, int yaw) {
        static final Codec<Part> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 8).fieldOf("slot").forGetter(Part::slot),
                Codec.intRange(0, 255).fieldOf("cell").forGetter(Part::cell),
                Codec.STRING.fieldOf("model").forGetter(Part::model),
                ResourceLocation.CODEC.listOf().fieldOf("tools").forGetter(Part::tools),
                Codec.INT.optionalFieldOf("order", 0).forGetter(Part::order),
                Codec.INT.optionalFieldOf("yaw", 0).forGetter(Part::yaw)
        ).apply(i, Part::new));
    }

    /** Resolves after datapack reload, when the companion mechanical recipes are available. */
    public static AssemblyPlan find(RecipeManager manager, ResourceLocation id) {
        var recipe = manager.byKey(id).orElse(null);
        return recipe instanceof DataContainerRecipe<?> data && data.getData() instanceof AssemblyPlan plan ? plan : null;
    }

    public boolean covers(Recipe<?> recipe) {
        var inputs = recipe.getIngredients();
        BitSet needed = new BitSet();
        for (int i = 0; i < inputs.size(); i++) if (!inputs.get(i).isEmpty()) needed.set(i);
        if (stages.isEmpty() || stages.get(0).at(4) == null) return false;
        for (int i = 0; i < stages.size(); i++) {
            int slots = 0;
            for (Part part : stages.get(i).parts) {
                int bit = 1 << part.slot;
                if (!needed.get(part.cell) || part.tools.isEmpty() || (slots & bit) != 0 || i > 0 && part.slot == 4)
                    return false;
                needed.clear(part.cell);
                slots |= bit;
            }
            if (slots == 0) return false;
        }
        return needed.isEmpty();
    }
}
