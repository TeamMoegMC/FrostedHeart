package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** An unstackable magazine. Its remaining units travel with the actual item and its other NBT. */
public final class MagazineItem extends Item {
    public MagazineItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    /** Maximum fill comes from this registered magazine's data definition. */
    public int capacity() { return WeaponDefinitions.magazine(this).capacity(); }

    public static int rounds(CompoundTag data) { return RoundContents.count(data); }

    /** Appends the exact accepted item type and returns the number transferred. */
    int add(CompoundTag data, Item type, int requested) {
        var definition = WeaponDefinitions.magazine(this);
        if (!definition.ammo().accepts(type)) return 0;
        int count = Math.min(requested, definition.capacity() - rounds(data));
        if (count <= 0) return 0;
        RoundContents.append(data, type, count);
        return count;
    }

    /** Use a loose magazine to top it up from the main inventory. */
    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack magazine = player.getItemInHand(hand);
        if (!level.isClientSide) {
            var tag = magazine.getOrCreateTag();
            int room = capacity() - rounds(tag);
            boolean changed = false;
            for (ItemStack source : player.getInventory().items) {
                if (room <= 0) break;
                int moved = add(tag, source.getItem(), Math.min(room, source.getCount()));
                if (moved == 0) continue;
                source.shrink(moved);
                room -= moved;
                changed = true;
            }
            if (changed) player.getInventory().setChanged();
        }
        return InteractionResultHolder.sidedSuccess(magazine, level.isClientSide);
    }
}
