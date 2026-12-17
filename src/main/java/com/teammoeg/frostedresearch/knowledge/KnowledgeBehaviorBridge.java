package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.definition.BlockInteraction;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationSampling;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Collects server-side player actions for datapack-defined idea acquisition. */
@Mod.EventBusSubscriber(modid = FRMain.MODID)
public final class KnowledgeBehaviorBridge {
    private static final ResourceLocation COLD_AFTER_COPPER = new ResourceLocation("frostedheart", "cold_after_copper");
    private static final ResourceLocation COPPER_ADVANCEMENT = new ResourceLocation("create", "copper");
    private static final ResourceLocation WATER_COLLECTED = new ResourceLocation("frostedresearch", "water_collected");
    private static final ResourceLocation WATER_POURED = new ResourceLocation("frostedresearch", "water_poured");
    private record Use(Use parent, List<IdeaAcquisitionService.Signal> signals, Optional<Set<BlockInteraction>> filters,
                       int heldWater, int targetWater) {}
    private static final ThreadLocal<Use> USE = new ThreadLocal<>();

    /** Capture the tool and loaded-material matches before block use, even if that action consumes them. */
    public static void beginUse(ServerPlayer player, BlockPos pos, ItemStack stack) {
        int water = tracksWater(player) ? waterAmount(stack) : 0;
        int target = water > 0 && player.isCreative() ? storedWater(player, pos) : 0;
        USE.set(new Use(USE.get(), new ArrayList<>(), matchInteraction(IdeaAcquisitionService.BLOCK_INTERACTED, player, pos, stack), water, target));
    }

    private static boolean tracksWater(ServerPlayer player) {
        return !(player instanceof FakePlayer) && !player.isSpectator() && interested(WATER_POURED);
    }

    private static int waterAmount(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        if (stack.is(Items.WATER_BUCKET)) return 1000;
        return stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM)
                .map(KnowledgeBehaviorBridge::waterAmount).orElse(0);
    }

    private static int waterAmount(IFluidHandler handler) {
        int amount = 0;
        for (int i = 0; i < handler.getTanks(); i++) {
            var fluid = handler.getFluidInTank(i);
            if (fluid.getFluid() == Fluids.WATER) amount += fluid.getAmount();
        }
        return amount;
    }

    /** Creative players keep their bucket, so check the receiving tank or cauldron instead. */
    private static int storedWater(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        var state = level.getBlockState(pos);
        if (state.is(Blocks.WATER_CAULDRON)) return state.getValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL);
        var entity = level.getBlockEntity(pos);
        return entity == null ? 0 : entity.getCapability(ForgeCapabilities.FLUID_HANDLER)
                .map(KnowledgeBehaviorBridge::waterAmount).orElse(0);
    }

    /** An entire bucket moved into an inventory is still full. Require the container back in hand. */
    private static boolean drained(int before, ItemStack after) {
        return before > 0 && (after.is(Items.BUCKET) || after.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).isPresent())
                && waterAmount(after) < before;
    }

    /** Free pouring uses Item.use, while filling a machine or cauldron goes through useItemOn. */
    public static void successfulUse(ServerPlayer player, InteractionHand hand, ItemStack before) {
        if (before.isEmpty()) return;
        boolean used = interested(IdeaAcquisitionService.ITEM_USED);
        boolean poured = tracksWater(player) && (player.isCreative()
                ? (before.is(Items.WATER_BUCKET) || before.getItem() instanceof com.teammoeg.frostedheart.content.utility.CeramicBucket)
                    && waterAmount(before) > 0
                : drained(waterAmount(before), player.getItemInHand(hand)));
        if (!used && !poured) return;
        var signals = new ArrayList<IdeaAcquisitionService.Signal>(2);
        if (used) signals.add(new IdeaAcquisitionService.Signal(IdeaAcquisitionService.ITEM_USED, ItemRetrieval.behaviorSample(player, before)));
        if (poured) signals.add(new IdeaAcquisitionService.Signal(WATER_POURED, Optional.empty()));
        IdeaAcquisitionService.fire(KnowledgeService.forPlayer(player), signals, player.getRandom()::nextDouble);
    }

    private static Optional<Set<BlockInteraction>> matchInteraction(ResourceLocation event, ServerPlayer player, BlockPos pos, ItemStack stack) {
        var filters = KnowledgeDefinitions.current().interactionFilters(event);
        if (filters.isEmpty()) return Optional.empty();
        var state = player.serverLevel().getBlockState(pos);
        Set<BlockInteraction> matched = new HashSet<>();
        for (var filter : filters) {
            if (filter.isPresent() && !(player instanceof FakePlayer) && !player.isSpectator()
                    && filter.get().matches(player, pos, state, stack)) matched.add(filter.get());
        }
        return matched.isEmpty() && !filters.contains(Optional.empty()) ? Optional.empty() : Optional.of(matched);
    }

    private static IdeaAcquisitionService.Signal blockSignal(ResourceLocation event, ServerPlayer player, BlockPos pos, Set<BlockInteraction> filters) {
        return new IdeaAcquisitionService.Signal(event, Optional.of(KnowledgeElement.observation(ObservationSampling.block(player, pos))), filters);
    }

    /** Sample one main-hand strike before the block's attack handler changes its inventory. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void attackBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START || event.getUseBlock() == Event.Result.DENY
                || !(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer || player.isSpectator()) return;
        BlockPos pos = event.getPos();
        matchInteraction(IdeaAcquisitionService.BLOCK_ATTACKED, player, pos, event.getItemStack()).ifPresent(filters ->
            IdeaAcquisitionService.fire(KnowledgeService.forPlayer(player),
                List.of(blockSignal(IdeaAcquisitionService.BLOCK_ATTACKED, player, pos, filters)), player.getRandom()::nextDouble));
    }

    public static void itemUsed(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty() || !interested(IdeaAcquisitionService.ITEM_USED)) return;
        var signal = new IdeaAcquisitionService.Signal(IdeaAcquisitionService.ITEM_USED, ItemRetrieval.behaviorSample(player, stack));
        if (USE.get() != null) USE.get().signals().add(signal);
        else IdeaAcquisitionService.fire(KnowledgeService.forPlayer(player), List.of(signal), player.getRandom()::nextDouble);
    }
    /** Dispatch item and accepted block use as one operation, preserving the post-use block observation. */
    public static void finishUse(ServerPlayer player, BlockPos pos, InteractionHand hand, boolean accepted) {
        var use = USE.get();
        if (use == null) return;
        if (use.parent() == null) USE.remove(); else USE.set(use.parent());
        if (accepted && use.heldWater() > 0 && (player.isCreative()
                ? storedWater(player, pos) > use.targetWater() : drained(use.heldWater(), player.getItemInHand(hand))))
            use.signals().add(new IdeaAcquisitionService.Signal(WATER_POURED, Optional.empty()));
        if (accepted) use.filters().ifPresent(filters ->
            use.signals().add(blockSignal(IdeaAcquisitionService.BLOCK_INTERACTED, player, pos, filters)));
        if (!use.signals().isEmpty()) IdeaAcquisitionService.fire(KnowledgeService.forPlayer(player), use.signals(), player.getRandom()::nextDouble);
    }
    public static boolean interested(net.minecraft.resources.ResourceLocation event) {
        return !com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.current().behaviorIdeas(event).isEmpty();
    }
    public static void bucketFilled(ServerPlayer player, ItemStack filled) {
        if (player instanceof FakePlayer || !interested(WATER_COLLECTED)) return;
        if (waterAmount(filled) > 0) {
            IdeaAcquisitionService.emit(player, WATER_COLLECTED, Optional.empty());
        }
    }
    public static void coldAfterCopper(ServerPlayer player) {
        if (!interested(COLD_AFTER_COPPER)) return;
        var advancement = player.server.getAdvancements().getAdvancement(COPPER_ADVANCEMENT);
        if (advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone()) {
            IdeaAcquisitionService.emit(player, COLD_AFTER_COPPER, Optional.empty());
        }
    }
    @SubscribeEvent
    public static void pickup(PlayerEvent.ItemPickupEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) obtained(player, List.of(event.getStack()));
    }

    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> SANDPAPER =
            net.minecraft.tags.ItemTags.create(new ResourceLocation("create", "sandpaper"));
    private static final Map<ServerPlayer, List<ItemStack>> POLISHING = new WeakHashMap<>();

    /** Create returns hand-polished items directly to the inventory, outside a menu or pickup. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void polishing(LivingEntityUseItemEvent.Tick event) {
        if (event.getDuration() == 1 && event.getEntity() instanceof ServerPlayer player
                && !(player instanceof FakePlayer) && event.getItem().is(SANDPAPER)
                && interested(IdeaAcquisitionService.ITEM_OBTAINED))
            POLISHING.put(player, owned(player, player.containerMenu.getCarried()));
    }

    /** Only report products actually added in the final tick. Exclude the changed tool itself. */
    @SubscribeEvent
    public static void polished(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var before = POLISHING.remove(player);
        if (before != null && event.getItem().is(SANDPAPER)) {
            var products = gained(before, owned(player, player.containerMenu.getCarried()));
            products.removeIf(stack -> stack.is(SANDPAPER));
            obtained(player, products);
        }
    }
    /** Aggregate player-owned inventory AND cursor. Moving stacks within that ownership is not acquisition. */
    public static List<ItemStack> owned(Player player, ItemStack carried) {
        List<ItemStack> list = new ArrayList<>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) add(list, player.getInventory().getItem(i));
        // Crafting inputs already belong to the player. Returning them to the cursor is not acquisition.
        Set<net.minecraft.world.Container> crafting = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var menu : List.of(player.inventoryMenu, player.containerMenu))
            for (var slot : menu.slots) if (slot.container instanceof net.minecraft.world.inventory.CraftingContainer && crafting.add(slot.container))
                for (int i = 0; i < slot.container.getContainerSize(); i++) add(list, slot.container.getItem(i));
        add(list, carried); return list;
    }
    private static void add(List<ItemStack> list, ItemStack stack) {
        if (stack.isEmpty()) return;
        for (ItemStack old : list) if (ItemStack.isSameItemSameTags(old, stack)) { old.grow(stack.getCount()); return; }
        list.add(stack.copy());
    }
    public static List<ItemStack> gained(List<ItemStack> before, List<ItemStack> after) {
        List<ItemStack> result = new ArrayList<>();
        for (ItemStack stack : after) {
            int old = before.stream().filter(s -> ItemStack.isSameItemSameTags(s, stack)).mapToInt(ItemStack::getCount).sum();
            if (stack.getCount() > old) { ItemStack gain = stack.copy(); gain.setCount(stack.getCount() - old); result.add(gain); }
        }
        return result;
    }
    public static void obtained(ServerPlayer player, List<ItemStack> gains) {
        if (!interested(IdeaAcquisitionService.ITEM_OBTAINED)) return;
        List<IdeaAcquisitionService.Signal> signals = gains.stream().filter(s -> !s.isEmpty())
            .map(s -> new IdeaAcquisitionService.Signal(IdeaAcquisitionService.ITEM_OBTAINED, ItemRetrieval.behaviorSample(player, s))).toList();
        if (!signals.isEmpty()) IdeaAcquisitionService.fire(KnowledgeService.forPlayer(player), signals, player.getRandom()::nextDouble);
    }
}
