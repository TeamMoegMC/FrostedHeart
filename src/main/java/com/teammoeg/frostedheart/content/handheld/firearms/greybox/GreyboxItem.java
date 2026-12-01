package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.teammoeg.frostedheart.content.handheld.firearms.greybox.client.GreyboxVisuals;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

/** Two placeholder item identities; the immutable profile belongs to the registered item, not its tag. */
public final class GreyboxItem extends Item {
    public enum Profile {
        MANUAL(3, 0, 1),
        CHARGE(6, 6, 2);

        final int capacity;
        final int initialUnits;
        final int cost;

        Profile(int capacity, int initialUnits, int cost) {
            this.capacity = capacity;
            this.initialUnits = initialUnits;
            this.cost = cost;
        }
    }

    private static final String STATE = "frostedheart:firearm_greybox";
    private static final String ID = "id";
    private static final String UNITS = "units";
    private static final String NEEDS_CYCLE = "needs_cycle";
    private static RegistryObject<GreyboxItem> manual;
    private static RegistryObject<GreyboxItem> charge;

    final Profile profile;

    private GreyboxItem(Profile profile) {
        super(new Item.Properties().stacksTo(1));
        this.profile = profile;
    }

    public static void register(DeferredRegister<Item> items) {
        manual = items.register("firearm_greybox_manual", () -> new GreyboxItem(Profile.MANUAL));
        charge = items.register("firearm_greybox_charge", () -> new GreyboxItem(Profile.CHARGE));
    }

    static GreyboxItem of(Profile profile) {
        return (profile == Profile.MANUAL ? manual : charge).get();
    }

    @Nullable
    public static UUID identity(ItemStack stack) {
        CompoundTag state = stack.getTagElement(STATE);
        return state != null && state.hasUUID(ID) ? state.getUUID(ID) : null;
    }

    /** Called only when the server binds the real, held item. UI and tooltips never create a tag. */
    UUID bindIdentity(ItemStack stack) {
        UUID id = identity(stack);
        if (id != null) return id;
        CompoundTag state = stack.getOrCreateTagElement(STATE);
        id = UUID.randomUUID();
        state.putUUID(ID, id);
        state.putInt(UNITS, profile.initialUnits);
        state.putBoolean(NEEDS_CYCLE, false);
        return id;
    }

    public int units(ItemStack stack) {
        CompoundTag state = stack.getTagElement(STATE);
        return state == null ? profile.initialUnits : Math.max(0, Math.min(profile.capacity, state.getInt(UNITS)));
    }

    public boolean needsCycle(ItemStack stack) {
        CompoundTag state = stack.getTagElement(STATE);
        return profile == Profile.MANUAL && state != null && state.getBoolean(NEEDS_CYCLE);
    }

    void writeUnits(ItemStack stack, int units) {
        stack.getOrCreateTagElement(STATE).putInt(UNITS, units);
    }

    void writeCycle(ItemStack stack, boolean required) {
        stack.getOrCreateTagElement(STATE).putBoolean(NEEDS_CYCLE, required);
    }

    public int profileCode() {
        return profile.ordinal();
    }

    public int capacity() {
        return profile.capacity;
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(GreyboxVisuals.extension());
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        UUID id = identity(oldStack);
        return slotChanged || oldStack.getItem() != newStack.getItem()
                || id == null || !id.equals(identity(newStack));
    }
}
