package com.teammoeg.frostedheart.content.assembly;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.recipe.CodecRecipeSerializer;
import com.teammoeg.chorda.recipe.DataContainerRecipe;
import com.teammoeg.frostedheart.bootstrap.common.ToolCompat;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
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

    /**
     * A tool step accepts an item id or an item tag. Modular hammer heads supply their action
     * on the actual stack, so an unmodified modular handle must never count as a hammer.
     */
    public record Tool(ResourceLocation id, boolean tag) {
        private static final ResourceLocation HAMMERS = new ResourceLocation("frostedheart:assembly_hammers");
        private static final TagKey<Item> MODULAR_HAMMERS = TagKey.create(Registries.ITEM, new ResourceLocation("forge:hammers"));
        private static final ResourceLocation ICON = new ResourceLocation("immersiveengineering:hammer");
        static final Codec<Tool> CODEC = Codec.either(TagKey.hashedCodec(Registries.ITEM), ResourceLocation.CODEC)
                .xmap(value -> value.map(key -> new Tool(key.location(), true), item -> new Tool(item, false)),
                        tool -> tool.tag ? com.mojang.datafixers.util.Either.left(tool.key())
                                : com.mojang.datafixers.util.Either.right(tool.id));

        private TagKey<Item> key() { return TagKey.create(Registries.ITEM, id); }

        public boolean hammer() { return tag && HAMMERS.equals(id); }

        public boolean accepts(ItemStack stack) {
            return tag ? stack.is(key()) || hammer() && (stack.is(MODULAR_HAMMERS)
                    || stack.canPerformAction(ToolCompat.hammer))
                    : stack.is(BuiltInRegistries.ITEM.get(id));
        }

        public Ingredient ingredient() {
            return tag ? Ingredient.of(key()) : Ingredient.of(BuiltInRegistries.ITEM.get(id));
        }

        /** The engineer's hammer represents the action, even when another hammer is equipped. */
        public ItemStack icon() {
            if (!tag) return new ItemStack(BuiltInRegistries.ITEM.get(id));
            if (hammer() && BuiltInRegistries.ITEM.containsKey(ICON)) {
                ItemStack example = new ItemStack(BuiltInRegistries.ITEM.get(ICON));
                if (accepts(example)) return example;
            }
            var options = ingredient().getItems();
            return options.length == 0 ? ItemStack.EMPTY : options[0];
        }

        public Component name() {
            return hammer() ? Component.translatable("assembly.frostedheart.hammer") : icon().getHoverName();
        }
    }

    /** Equal order permits interleaving. Each tool advances only the targeted cell. */
    public record Part(int slot, int cell, String model, List<Tool> tools, int order, int yaw) {
        static final Codec<Part> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, 8).fieldOf("slot").forGetter(Part::slot),
                Codec.intRange(0, 255).fieldOf("cell").forGetter(Part::cell),
                Codec.STRING.fieldOf("model").forGetter(Part::model),
                Tool.CODEC.listOf().fieldOf("tools").forGetter(Part::tools),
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
