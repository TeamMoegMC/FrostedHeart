package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** One mechanism's compound on a persistent item. Immutable state definitions can be shared. */
public final class MechanismState {
    private final String key;

    public MechanismState(ResourceLocation id) { key = id.toString(); }

    /** Reads without allocating or writing item NBT. */
    @Nullable public CompoundTag read(ItemStack stack) { return stack.getTagElement(key); }

    /** Opens the mechanism's persistent data on the authoritative item. */
    public CompoundTag edit(ItemStack stack) { return stack.getOrCreateTagElement(key); }
}
