package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.teammoeg.frostedheart.content.handheld.firearms.greybox.client.GreyboxVisuals;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.client.GreyboxClient;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.WeaponDefinitions.Store;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.WeaponDefinitions.Cycle;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

/** Handheld firearm with a fixed action profile and per-stack ammunition. */
public class GreyboxItem extends Item {
    public enum Profile {
        MANUAL(Store.FIXED, 3, 0, 1),
        CHARGE(Store.ENERGY, 6, 6, 2);

        final Store store;

        final int capacity;
        final int initialUnits;
        final int cost;

        Profile(Store store, int capacity, int initialUnits, int cost) {
            this.store = store;
            this.capacity = capacity;
            this.initialUnits = initialUnits;
            this.cost = cost;
        }
    }

    static final String STATE = "frostedheart:firearm_greybox";
    private static final String ID = "id";
    private static final String UNITS = "units";
    static final String CHAMBERED = "chambered";
    private static final String DETACHABLE = "detachable_store";
    private static final String AUTOMATIC = "automatic_cycle";
    private static final String NEEDS_CYCLE = "needs_cycle";
    final Profile profile;
    final ReloadMechanism reloadMechanism;
    final WeaponTrigger trigger;

    public GreyboxItem(Properties properties) {
        this(properties, Profile.MANUAL);
    }

    public GreyboxItem(Properties properties, Profile profile) {
        this(properties, profile, profile == Profile.MANUAL ? LooseRoundReload::start : context -> null);
    }

    /** Assign an item-specific reload rule while reusing the held sessions and phase clock. */
    public GreyboxItem(Properties properties, Profile profile, ReloadMechanism reloadMechanism) {
        this(properties, profile, profile == Profile.CHARGE ? WeaponTrigger.CHARGED : WeaponTrigger.SEMI, reloadMechanism);
    }

    /** Combines independent input and supply rules without registering another server controller. */
    public GreyboxItem(Properties properties, Profile profile, WeaponTrigger trigger, ReloadMechanism reloadMechanism) {
        super(properties.stacksTo(1));
        this.trigger = java.util.Objects.requireNonNull(trigger);
        this.profile = profile;
        this.reloadMechanism = java.util.Objects.requireNonNull(reloadMechanism);
    }

    @Nullable
    public static UUID identity(ItemStack stack) {
        CompoundTag state = stack.getTagElement(STATE);
        return state != null && state.hasUUID(ID) ? state.getUUID(ID) : null;
    }

    /** Matches an equipped stack to a known session without decoding a temporary UUID. */
    public static boolean hasIdentity(ItemStack stack, UUID expected) {
        CompoundTag state = stack.getTagElement(STATE);
        if (state == null || !(state.get(ID) instanceof IntArrayTag tag) || tag.size() != 4) return false;
        int[] words = tag.getAsIntArray();
        // Minecraft stores each UUID long as two high-word-first integers.
        long high = expected.getMostSignificantBits();
        long low = expected.getLeastSignificantBits();
        return words[0] == (int) (high >>> 32) && words[1] == (int) high
                && words[2] == (int) (low >>> 32) && words[3] == (int) low;
    }

    /** Assign a new identity to an independently held creative copy. Other NBT belongs to the copied item. */
    UUID renewIdentity(ItemStack stack) {
        UUID id = UUID.randomUUID();
        stack.getOrCreateTagElement(STATE).putUUID(ID, id);
        return id;
    }

    /** Called only when the server binds the real, held item. UI and tooltips never create a tag. */
    UUID bindIdentity(ItemStack stack) {
        return bindIdentity(stack, WeaponDefinitions.forItem(this));
    }

    UUID bindIdentity(ItemStack stack, WeaponDefinitions.Model model) {
        CompoundTag state = stack.getOrCreateTagElement(STATE);
        if (!state.hasUUID(ID)) state.putUUID(ID, UUID.randomUUID());
        if (!state.contains(UNITS)) state.putInt(UNITS, profile.initialUnits);
        applyDefinition(stack, model);
        if (profile.store != Store.ENERGY && !state.contains(CHAMBERED)) {
            state.putBoolean(CHAMBERED, profile.initialUnits > 0);
        }
        return state.getUUID(ID);
    }

    /** Mirror these model choices through the ordinary item sync for client-side inspection. */
    boolean applyDefinition(ItemStack stack, WeaponDefinitions.Model model) {
        var state = stack.getOrCreateTagElement(STATE);
        boolean useMagazine = model.storeFor(this) == Store.DETACHABLE;
        // Changing storage while occupied would reinterpret the existing inventory. Keep it readable until emptied.
        boolean installed = MagazineStore.hasMagazine(stack);
        boolean priorStore = detachable(state) || installed;
        boolean occupied = installed || state.getInt(UNITS) > 0 || state.getBoolean(CHAMBERED);
        boolean actualStore = occupied ? priorStore : useMagazine;
        setFlag(state, DETACHABLE, actualStore);
        setFlag(state, AUTOMATIC, model.cycleFor(this) != Cycle.MANUAL);
        return actualStore == useMagazine;
    }

    private static void setFlag(CompoundTag state, String key, boolean value) {
        if (value) {
            if (!state.getBoolean(key)) state.putBoolean(key, true);
        } else state.remove(key);
    }

    /** An installed magazine is a persistent part of this stack's storage shape. */
    static void markDetachable(ItemStack stack) {
        setFlag(stack.getOrCreateTagElement(STATE), DETACHABLE, true);
    }

    private static boolean detachable(CompoundTag state) {
        return state != null && state.getBoolean(DETACHABLE);
    }

    /** Total owned supply, including the chamber. A lower capacity only limits future transfers. */
    public int units(ItemStack stack) {
        CompoundTag state = stack.getTagElement(STATE);
        if (detachable(state)) {
            int chamber = state != null && state.getBoolean(CHAMBERED) ? 1 : 0;
            return MagazineStore.hasMagazine(stack) ? chamber + RoundContents.count(MagazineStore.contents(stack)) : chamber;
        }
        return state == null ? profile.initialUnits : Math.max(0, state.getInt(UNITS));
    }

    /** Reads the explicit chamber fact without writing client-side NBT. */
    public boolean chambered(ItemStack stack) {
        CompoundTag state = stack.getTagElement(STATE);
        return state != null && state.getBoolean(CHAMBERED)
                && (detachable(state) || state.getInt(UNITS) > 0);
    }

    /** Identifier of the chambered supply, used by model-specific effects and inspection. */
    public String chamberSupply(ItemStack gun) {
        var state = gun.getTagElement(STATE);
        return state == null ? "" : state.getString("chamber_supply");
    }

    /** A cycle can be pending after a shot even when the store is empty. */
    public boolean needsCycle(ItemStack stack) {
        CompoundTag state = stack.getTagElement(STATE);
        return profile.store != Store.ENERGY && state != null && !state.getBoolean(AUTOMATIC)
                && !chambered(stack) && (state.getBoolean(NEEDS_CYCLE) || units(stack) > 0);
    }

    /** Consume one use. The action scheduler owns when the next unit moves into the chamber. */
    protected boolean spend(ItemStack stack) {
        var state = stack.getOrCreateTagElement(STATE);
        if (profile.store == Store.ENERGY) {
            int remaining = units(stack) - profile.cost;
            if (remaining < 0) return false;
            state.putInt(UNITS, remaining);
            return true;
        }
        if (!state.getBoolean(CHAMBERED)) return false;
        if (!detachable(state)) state.putInt(UNITS, Math.max(0, state.getInt(UNITS) - 1));
        state.remove("chamber_supply");
        state.putBoolean(CHAMBERED, false);
        if (!state.getBoolean(AUTOMATIC)) state.putBoolean(NEEDS_CYCLE, true);
        return true;
    }

    /** A feed changes ownership at its marker. Chambering happens separately at the closing marker. */
    protected void addToStore(ItemStack stack, int moved) {
        stack.getOrCreateTagElement(STATE).putInt(UNITS, units(stack) + moved);
    }

    /** Retain the identity of the inventory item committed by this transfer. */
    void addToStore(ItemStack stack, Item type, int moved) {
        var state = stack.getOrCreateTagElement(STATE);
        RoundContents.append(state, type, moved);
        addToStore(stack, moved);
    }

    /** Move one unit into an empty chamber. The total supply stays unchanged. */
    protected void closeAction(ItemStack stack) {
        if (profile.store == Store.ENERGY) return;
        var state = stack.getOrCreateTagElement(STATE);
        state.remove(NEEDS_CYCLE);
        if (state.getBoolean(CHAMBERED)) return;
        if (detachable(state)) {
            if (!MagazineStore.hasMagazine(stack)) return;
            var contents = MagazineStore.contents(stack);
            if (RoundContents.count(contents) == 0) return;
            state.putString("chamber_supply", RoundContents.take(contents));
        } else {
            if (state.getInt(UNITS) <= 0) return;
            state.putString("chamber_supply", RoundContents.take(state));
        }
        state.putBoolean(CHAMBERED, true);
    }

    /** Current position of the removable magazine for the presentation selector. */
    public boolean missingMagazine(ItemStack stack) {
        return detachable(stack.getTagElement(STATE)) && !MagazineStore.hasMagazine(stack);
    }

    /** Reads the base pose from the saved item facts, including when a tracking client joins at idle. */
    public String idleSlot(ItemStack stack) {
        if (profile.store == Store.ENERGY) return "";
        if (missingMagazine(stack)) return chambered(stack) ? "idle.no_magazine.loaded" : "idle.no_magazine.empty";
        if (chambered(stack)) return "idle.loaded";
        return needsCycle(stack) ? "idle.waiting_cycle" : "idle.empty";
    }

    /** Selects the same chamber fact used by the owner readout and the authored inspection clip. */
    public Inspection inspection(ItemStack stack) {
        if (missingMagazine(stack)) return chambered(stack) ? Inspection.NO_MAG_LOADED : Inspection.NO_MAG_EMPTY;
        return chambered(stack) ? Inspection.LOADED : Inspection.EMPTY;
    }

    public enum Inspection {
        LOADED("inspect.loaded", "chamber_loaded", 1), EMPTY("inspect.empty", "chamber_empty", 0),
        NO_MAG_LOADED("inspect.no_magazine.loaded", "no_magazine_loaded", 1),
        NO_MAG_EMPTY("inspect.no_magazine.empty", "no_magazine_empty", 0);

        public final String slot;
        public final String translationKey;
        private final int chamberCount;

        Inspection(String slot, String label, int chamberCount) {
            this.slot = slot;
            this.translationKey = "hud.frostedheart.firearm." + label;
            this.chamberCount = chamberCount;
        }

        /** The chamber is included in the item's total count. */
        public int stored(int total) { return total - chamberCount; }
    }

    /** Creates the model's optional per-equip input handler. Called once per server equipment session. */
    @Nullable public HeldMechanism createHeldMechanism() {
        var cells = chargeChannels();
        return cells == null ? null : cells.new Held();
    }

    /** Optional independent charge controls for this model. */
    @Nullable public ChargeChannels chargeChannels() { return null; }

    /** Model-specific world feedback after one committed charge input. */
    public void onChargeCommitted(ReloadMechanism.Context context, boolean secondary) {}

    /** Whether this model binds the optional auxiliary and mode keys. */
    public boolean auxiliaryInputs() { return false; }

    public boolean usesRelease() { return auxiliaryInputs() || trigger.usesRelease(); }

    /** Returns whether this item uses the manual action profile. */
    public boolean isBoltAction() {
        return profile == Profile.MANUAL;
    }

    public int profileCode() {
        return profile.ordinal();
    }

    /** Server gameplay capacity for this concrete stack. */
    int capacity(ItemStack stack, WeaponDefinitions.Model model) {
        if (model.storeFor(this) == Store.DETACHABLE) return MagazineStore.capacity(stack);
        return model.capacity() > 0 ? model.capacity() : profile.capacity;
    }

    /** Vanilla offers the targeted block or entity the click before falling back to the held rifle. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || (player.isSecondaryUseActive() && !player.getOffhandItem().isEmpty())) {
            return InteractionResultHolder.pass(stack);
        }
        if (level.isClientSide) {
            // A consumed client use lowers the hand in the vanilla renderer. ADS owns this view transition.
            GreyboxClient.beginAim(stack);
            return InteractionResultHolder.pass(stack);
        }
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
