package com.teammoeg.frostedresearch.knowledge.definition;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.teammoeg.chorda.io.CodecUtil;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

import java.util.Optional;

/** Datapack predicates evaluated together before the clicked block can consume its input or tool. */
public record BlockInteraction(ExtraCodecs.TagOrElementLocation block, Optional<Ingredient> held,
                               Optional<Ingredient> contains, Optional<Boolean> sneaking) {
    public static final Codec<BlockInteraction> CODEC = RecordCodecBuilder.create(i -> i.group(
        ExtraCodecs.TAG_OR_ELEMENT_ID.fieldOf("block").forGetter(BlockInteraction::block),
        KnowledgeKey.strictOptionalField(CodecUtil.INGREDIENT_CODEC, "held").forGetter(BlockInteraction::held),
        KnowledgeKey.strictOptionalField(CodecUtil.INGREDIENT_CODEC, "contains").forGetter(BlockInteraction::contains),
        KnowledgeKey.strictOptionalField(Codec.BOOL, "sneaking").forGetter(BlockInteraction::sneaking)
    ).apply(i, BlockInteraction::new));

    /** Only consult the unsided item handler when a matching target and tool require a material. */
    public boolean matches(ServerPlayer player, BlockPos pos, BlockState state, ItemStack stack) {
        boolean target = block.tag() ? state.is(TagKey.create(Registries.BLOCK, block.id()))
            : block.id().equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
        if (!target || sneaking.isPresent() && sneaking.get() != player.isShiftKeyDown()
                || held.isPresent() && (stack.isEmpty() || !held.get().test(stack))) return false;
        if (contains.isEmpty()) return true;
        var entity = player.serverLevel().getBlockEntity(pos);
        return entity != null && entity.getCapability(ForgeCapabilities.ITEM_HANDLER)
            .map(items -> containsItem(items, contains.get())).orElse(false);
    }

    private static boolean containsItem(IItemHandler items, Ingredient ingredient) {
        for (int slot = 0; slot < items.getSlots(); slot++) {
            ItemStack stack = items.getStackInSlot(slot);
            if (!stack.isEmpty() && ingredient.test(stack)) return true;
        }
        return false;
    }
}
