package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.teammoeg.frostedheart.content.handheld.firearms.greybox.client.GreyboxVisuals;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.client.GreyboxClient;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.MissingMappingsEvent;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

/** Handheld firearm with a fixed action profile and per-stack ammunition. */
@Mod.EventBusSubscriber(modid = FHMain.MODID)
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
    final Profile profile;

    public GreyboxItem(Properties properties, Profile profile) {
        super(properties.stacksTo(1));
        this.profile = profile;
    }

    /** Preserve inventory stacks and their existing state when opening a former prototype world. */
    @SubscribeEvent
    public static void remapManualPrototype(MissingMappingsEvent event) {
        for (var mapping : event.getMappings(ForgeRegistries.Keys.ITEMS, FHMain.MODID)) {
            if (mapping.getKey().getPath().equals("firearm_greybox_manual")) mapping.remap(FHItems.BOLT_ACTION_RIFLE.get());
        }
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
        return state == null ? profile.initialUnits : Math.max(0, Math.min(capacity(), state.getInt(UNITS)));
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

    /** Identifies items using the registered rifle settings. */
    public boolean isBoltAction() {
        return profile == Profile.MANUAL;
    }

    public int profileCode() {
        return profile.ordinal();
    }

    public int capacity() {
        return profile == Profile.MANUAL && FHConfig.SERVER_CONFIG.isLoaded()
                ? FHConfig.SERVER.BOLT_ACTION_RIFLE.capacity.get() : profile.capacity;
    }

    /** Vanilla offers the targeted block or entity the click before falling back to the held rifle. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || (player.isSecondaryUseActive() && !player.getOffhandItem().isEmpty())) {
            return InteractionResultHolder.pass(stack);
        }
        if (level.isClientSide) GreyboxClient.beginAim(stack);
        return InteractionResultHolder.consume(stack);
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
