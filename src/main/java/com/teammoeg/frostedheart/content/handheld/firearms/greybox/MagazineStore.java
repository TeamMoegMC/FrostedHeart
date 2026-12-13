package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

/** Inventory and persistence for the actual magazine installed in a weapon stack. */
final class MagazineStore {
    private static final String INSTALLED = "installed_magazine";

    private MagazineStore() {}

    /** One chamber plus the installed item's own capacity. Empty magazine wells hold only the chamber. */
    static int capacity(ItemStack stack) {
        if (!hasMagazine(stack)) return 1;
        var id = ResourceLocation.tryParse(stack.getTag().getCompound(INSTALLED).getString("id"));
        return id != null && ForgeRegistries.ITEMS.getValue(id) instanceof MagazineItem magazine ? 1 + magazine.capacity() : 1;
    }

    /** The nested compound is the installed magazine's original serialized item, including all custom data. */
    static boolean hasMagazine(ItemStack gun) {
        return gun.getTag() != null && gun.getTag().contains(INSTALLED, Tag.TAG_COMPOUND);
    }

    static ItemStack magazineCopy(ItemStack gun) {
        return hasMagazine(gun) ? ItemStack.of(gun.getTag().getCompound(INSTALLED)) : ItemStack.EMPTY;
    }

    static void install(ItemStack gun, ItemStack replacement) {
        if (replacement.isEmpty()) gun.removeTagKey(INSTALLED);
        else {
            gun.getOrCreateTag().put(INSTALLED, replacement.save(new CompoundTag()));
            GreyboxItem.markDetachable(gun);
        }
    }

    static CompoundTag contents(ItemStack gun) {
        return gun.getTag().getCompound(INSTALLED).getCompound("tag");
    }
}
