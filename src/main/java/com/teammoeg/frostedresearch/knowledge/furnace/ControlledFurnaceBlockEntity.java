package com.teammoeg.frostedresearch.knowledge.furnace;

import com.teammoeg.chorda.block.entity.CBlockEntity;
import com.teammoeg.chorda.block.entity.CTickableBlockEntity;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.api.KnowledgeDataAPI;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.items.ItemStackHandler;

public final class ControlledFurnaceBlockEntity extends CBlockEntity implements CTickableBlockEntity, MenuProvider {
    public static final int SAMPLE_SLOTS = 6;
    public static final int FUEL_SLOT = SAMPLE_SLOTS;
    public static final int SLOT_COUNT = SAMPLE_SLOTS + 1;
    public static final int MIN_TEMPERATURE = 400;
    public static final int MAX_TEMPERATURE = 1400;
    public static final int MAX_TIMER_SECONDS = 24 * 60 * 60;
    private static final int TICKS_PER_SECOND = 20;
    private static final ResourceLocation FIRING_METHOD = new ResourceLocation("the_winter_rescue", "controlled_firing_method");

    /** One eligible sample from the last completed firing batch. Durations are actual fueled game ticks. */
    private record Trial(ItemStack input, ItemStack output, int temperature, long ticks) {
        boolean demonstratesDuration(Trial other) {
            return temperature == other.temperature && ticks != other.ticks
                    && ItemStack.isSameItemSameTags(input, other.input)
                    && !ItemStack.isSameItemSameTags(output, other.output);
        }

        CompoundTag save() {
            var tag = new CompoundTag();
            tag.put("input", input.save(new CompoundTag()));
            tag.put("output", output.save(new CompoundTag()));
            tag.putInt("temperature", temperature);
            tag.putLong("ticks", ticks);
            return tag;
        }
    }

    private record Firing(int slot, int duration, int durationMax, ItemStack product) {
        boolean matches(long elapsed) {
            return ControlledFiringRecipe.matchesDuration(elapsed, duration, durationMax);
        }
    }

    private final ItemStackHandler inventory = new ItemStackHandler(SLOT_COUNT) {
        @Override public int getSlotLimit(int slot) { return slot == FUEL_SLOT ? 64 : 1; }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return slot == FUEL_SLOT ? accessAllowed() && isFuel(stack) : workSession == null && !running;
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return !accessAllowed() || slot < SAMPLE_SLOTS && (running || operated) ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
        }
        @Override protected void onContentsChanged(int slot) { setChanged(); }
    };
    private final List<ItemStack> migratedItems = new ArrayList<>();
    private List<Firing> firing = List.of();
    private List<Trial> previousTrials = List.of();
    private UUID team;
    private boolean running;
    private UUID workSession;
    private BlockPos workTable;
    private boolean operated;

    private long loadedAt;

    @Override public void onLoad() {
        super.onLoad();
        loadedAt = level.getGameTime();
    }

    /** First game tick this furnace was present for the current visit. */
    public long loadedAt() { return loadedAt; }

    public boolean accessAllowed() { return workSession == null || operated; }
    public UUID workSession() { return workSession; }
    public BlockPos workTable() { return workTable; }

    /** One physical specimen and its fueled time, transferred when the player hands back this firing. */
    public record Work(ItemStack sample, int heated, int fuel, boolean stopped) { }

    public void operate(UUID session, ItemStack sample, int setpoint, int ticks, int heated, int remainingFuel) {
        if (!reservedBy(session) || operated || sample.isEmpty()) return;
        inventory.setStackInSlot(0, sample);
        temperature = setpoint;
        elapsedTicks = heated;
        limitTicks = ticks;
        fuelTicks = fuelDuration = remainingFuel;
        firing = candidates();
        operated = true;
        running = true;
        update("running");
    }

    public Work handBack(UUID session) {
        if (!reservedBy(session) || !operated) throw new IllegalStateException("This furnace is not operated by that batch");
        var result = new Work(inventory.getStackInSlot(0).copy(), (int)elapsedTicks, fuelTicks, !running);
        inventory.setStackInSlot(0, ItemStack.EMPTY);
        firing = List.of();
        running = operated = false;
        fuelTicks = fuelDuration = 0;
        update("stopped");
        return result;
    }
    public boolean availableForWork(UUID owner) {
        if (workSession != null || running || fuelTicks > 0 || team != null && !team.equals(owner)) return false;
        for (int i = 0; i < SLOT_COUNT; i++) if (!inventory.getStackInSlot(i).isEmpty()) return false;
        return true;
    }
    public boolean reservedBy(UUID session) { return session.equals(workSession); }
    public void reserve(UUID owner, BlockPos table, UUID session) { team = owner; workTable = table; workSession = session; setChanged(); }
    public void release(UUID session) { if (reservedBy(session)) { workSession = null; workTable = null; operated = false; setChanged(); } }
    private int temperature = 1000;
    private long elapsedTicks;
    private int limitTicks;
    private int fuelTicks;
    private int fuelDuration;
    private String message = "idle";

    public ControlledFurnaceBlockEntity(BlockPos pos, BlockState state) {
        super(FRContents.BlockEntityTypes.CONTROLLED_FURNACE.get(), pos, state);
    }

    public ItemStackHandler inventory() { return inventory; }
    public UUID team() { return team; }
    public boolean running() { return running; }
    public int temperature() { return temperature; }
    public long elapsedSeconds() { return elapsedTicks / TICKS_PER_SECOND; }
    public boolean timed() { return limitTicks > 0; }
    public int timerSeconds() { return (int) Math.max(0, (limitTicks - elapsedTicks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND); }
    public String message() { return message; }
    public int fuelTicks() { return fuelTicks; }
    public int fuelDuration() { return fuelDuration; }

    public static boolean isFuel(ItemStack stack) {
        return burnTime(stack) > 0;
    }

    public static int burnTime(ItemStack stack) {
        return stack.isEmpty() ? 0 : ForgeHooks.getBurnTime(stack, RecipeType.SMELTING);
    }

    private boolean igniteFuel() {
        int duration = burnTime(inventory.getStackInSlot(FUEL_SLOT));
        if (duration <= 0) return false;

        ItemStack consumed = inventory.extractItem(FUEL_SLOT, 1, false);
        ItemStack remainder = consumed.getCraftingRemainingItem();
        if (!remainder.isEmpty()) {
            if (inventory.getStackInSlot(FUEL_SLOT).isEmpty()) inventory.setStackInSlot(FUEL_SLOT, remainder);
            else Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5,
                    worldPosition.getZ() + 0.5, remainder);
        }
        fuelTicks = fuelDuration = duration;
        return true;
    }

    public boolean claim(ServerPlayer player) {
        if (!accessAllowed()) return false;
        UUID current = CTeamDataManager.get(player).getId();
        if (team == null) {
            team = current;
            setChanged();
        }
        return team.equals(current);
    }

    public void start(int setTemperature, int seconds) {
        if (workSession != null || running || setTemperature < MIN_TEMPERATURE || setTemperature > MAX_TEMPERATURE
                || seconds < 0 || seconds > MAX_TIMER_SECONDS || level == null || level.isClientSide) return;
        temperature = setTemperature;
        List<Firing> results = candidates();
        boolean loaded = false;
        for (int slot = 0; slot < SAMPLE_SLOTS; slot++) loaded |= !inventory.getStackInSlot(slot).isEmpty();
        if (!loaded) {
            update("need_samples");
            return;
        }
        if (fuelTicks == 0 && !igniteFuel()) {
            update("need_fuel");
            return;
        }
        firing = results;
        elapsedTicks = 0;
        limitTicks = seconds * TICKS_PER_SECOND;
        running = true;
        update("running");
    }

    private List<Firing> candidates() {
        var recipes = level.getRecipeManager().getAllRecipesFor(FRContents.Recipes.CONTROLLED_FIRING.get()).stream()
                .sorted(Comparator.comparing(recipe -> recipe.id().toString())).toList();
        List<Firing> results = new ArrayList<>();
        for (int slot = 0; slot < SAMPLE_SLOTS; slot++) {
            ItemStack sample = inventory.getStackInSlot(slot);
            if (sample.isEmpty()) continue;
            for (var recipe : recipes) {
                if (recipe.matches(sample, temperature)) {
                    results.add(new Firing(slot, recipe.duration(), recipe.durationMax(), recipe.result()));
                }
            }
        }
        return results;
    }

    public void stop() {
        stop("stopped");
    }

    private void stop(String status) {
        if (!running) return;
        var research = operated || firing.isEmpty() || elapsedTicks <= 0 ? null : teamStudyingFiring();
        ItemStack[] inputs = research == null ? null : new ItemStack[SAMPLE_SLOTS];
        // A specimen is replaced at most once, by the first recipe that matches.
        boolean[] settled = new boolean[SAMPLE_SLOTS];
        for (Firing candidate : firing) {
            int slot = candidate.slot();
            if (inputs != null && inputs[slot] == null) inputs[slot] = inventory.getStackInSlot(slot);
            if (settled[slot] || !candidate.matches(elapsedTicks)) continue;
            inventory.setStackInSlot(slot, candidate.product());
            settled[slot] = true;
        }
        firing = List.of();
        running = false;
        if (research != null) recordTrialBatch(research, inputs);
        update(status);
    }

    /** Restore one paid bench trial and feed its real specimen pair into the usual comparison. */
    public void landTrial(UUID owner, ItemStack output, ItemStack input, int setpoint, long ticks, int residualFuel) {
        team = owner;
        inventory.setStackInSlot(0, output);
        temperature = setpoint;
        elapsedTicks = ticks;
        fuelDuration = fuelTicks = residualFuel;
        var research = input.isEmpty() ? null : teamStudyingFiring();
        if (research != null) {
            var inputs = new ItemStack[SAMPLE_SLOTS];
            inputs[0] = input;
            recordTrialBatch(research, inputs);
        }
        update("stopped");
    }

    private KnowledgeService teamStudyingFiring() {
        if (team == null) return null;
        var definition = KnowledgeDefinitions.current().results().get(FIRING_METHOD);
        if (definition == null || !definition.enabled() || !(definition.result() instanceof ResearchResult.Finding)) return null;
        var owner = KnowledgeDataAPI.getData(team).orElse(null);
        if (owner == null) return null;
        var research = KnowledgeService.forTeam(owner.team(), level.getGameTime());
        if (!research.isActive(KnowledgeKey.result(FIRING_METHOD))) return research;
        previousTrials = List.of();
        return null;
    }

    /** Compares consecutive eligible batches in this furnace, keeping only the last batch as a baseline. */
    private void recordTrialBatch(KnowledgeService research, ItemStack[] inputs) {
        List<Trial> trials = new ArrayList<>();
        for (int slot = 0; slot < SAMPLE_SLOTS; slot++) {
            if (inputs[slot] == null || inputs[slot].isEmpty()) continue;
            var trial = new Trial(inputs[slot], inventory.getStackInSlot(slot), temperature, elapsedTicks);
            if (previousTrials.stream().anyMatch(trial::demonstratesDuration)) {
                var result = research.produce(KnowledgeElement.result(FIRING_METHOD),
                        new AcquisitionSource("controlled_firing_comparison", Optional.empty(), level.getGameTime()));
                if (result.succeeded() || research.isActive(KnowledgeKey.result(FIRING_METHOD))) {
                    previousTrials = List.of();
                    return;
                }
            }
            trials.add(new Trial(trial.input().copy(), trial.output().copy(), trial.temperature(), trial.ticks()));
        }
        previousTrials = List.copyOf(trials);
    }

    @Override public void tick() {
        if (level == null) return;
        if (level.isClientSide) {
            if (fuelTicks > 0) fuelTicks--;
            return;
        }
        if (running && fuelTicks == 0 && !igniteFuel()) {
            stop("out_of_fuel");
            return;
        }
        if (fuelTicks == 0) return;
        fuelTicks--;
        setChanged();
        if (!running) {
            if (fuelTicks == 0) syncData();
            return;
        }

        elapsedTicks++;
        if (timed() && elapsedTicks >= limitTicks) stop();
        else if (fuelTicks == 0) {
            if (igniteFuel()) syncData();
            else stop("out_of_fuel");
        } else if (elapsedTicks % TICKS_PER_SECOND == 0) syncData();
    }

    private void update(String status) {
        message = status;
        setChanged();
        syncData();
    }

    /** Older furnaces can hold more items than the new specimen slots. */
    void returnMigratedItems(ServerPlayer player) {
        if (migratedItems.isEmpty()) return;
        migratedItems.forEach(stack -> player.getInventory().placeItemBackInInventory(stack));
        migratedItems.clear();
        setChanged();
    }

    public List<ItemStack> settle() {
        List<ItemStack> drops = new ArrayList<>(migratedItems);
        migratedItems.clear();
        for (int slot = 0; slot < SLOT_COUNT; slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (!stack.isEmpty()) drops.add(stack);
            inventory.setStackInSlot(slot, ItemStack.EMPTY);
        }
        firing = List.of();
        running = false;
        return drops;
    }

    @Override public void writeCustomNBT(CompoundTag data, boolean description) {
        if (workSession != null) {
            data.putUUID("work_session", workSession);
            data.putLong("work_table", workTable.asLong());
            data.putBoolean("operated", operated);
        }
        if (team != null) data.putUUID("team", team);
        data.putInt("temperature", temperature);
        data.putBoolean("running", running);
        data.putLong("elapsed_ticks", elapsedTicks);
        data.putInt("limit_ticks", limitTicks);
        data.putInt("fuel_ticks", fuelTicks);
        data.putInt("fuel_duration", fuelDuration);
        data.putString("message", message);
        if (description) return;
        data.put("specimen_inventory", inventory.serializeNBT());
        ListTag samples = new ListTag();
        for (Firing sample : firing) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("slot", sample.slot());
            entry.putInt("duration", sample.duration());
            entry.put("product", sample.product().save(new CompoundTag()));
            if (sample.durationMax() > 0) entry.putInt("duration_max", sample.durationMax());
            samples.add(entry);
        }
        data.put("firing", samples);
        if (!previousTrials.isEmpty()) {
            ListTag trials = new ListTag();
            previousTrials.forEach(trial -> trials.add(trial.save()));
            data.put("previous_trials", trials);
        }
        ListTag surplus = new ListTag();
        migratedItems.forEach(stack -> surplus.add(stack.save(new CompoundTag())));
        data.put("migrated_items", surplus);
    }

    @Override public void readCustomNBT(CompoundTag data, boolean description) {
        workSession = data.hasUUID("work_session") ? data.getUUID("work_session") : null;
        workTable = workSession == null ? null : BlockPos.of(data.getLong("work_table"));
        operated = workSession != null && data.getBoolean("operated");
        team = data.hasUUID("team") ? data.getUUID("team") : null;
        int savedTemperature = data.contains("temperature") ? data.getInt("temperature") : 1000;
        temperature = Math.max(MIN_TEMPERATURE, Math.min(MAX_TEMPERATURE, savedTemperature));
        running = data.getBoolean("running");
        elapsedTicks = data.getLong("elapsed_ticks");
        limitTicks = data.getInt("limit_ticks");
        fuelDuration = Math.max(0, data.getInt("fuel_duration"));
        fuelTicks = Math.max(0, Math.min(fuelDuration, data.getInt("fuel_ticks")));
        if (!description && running && data.contains("specimen_inventory") && !data.contains("fuel_ticks")) {
            // Runs saved before fuel timing had already consumed one charcoal at startup.
            fuelDuration = Math.max(0, burnTime(new ItemStack(Items.CHARCOAL)));
            fuelTicks = (int) Math.max(0, fuelDuration - elapsedTicks);
        }
        message = data.contains("message") ? data.getString("message") : "idle";
        if (description) return;
        firing = new ArrayList<>();
        previousTrials = List.of();
        migratedItems.clear();
        if (!data.contains("specimen_inventory")) {
            migrate(data);
            return;
        }
        inventory.deserializeNBT(data.getCompound("specimen_inventory"));
        for (Tag tag : data.getList("firing", Tag.TAG_COMPOUND)) {
            CompoundTag entry = (CompoundTag) tag;
            int slot = entry.getInt("slot");
            if (slot < 0 || slot >= SAMPLE_SLOTS) continue;
            int durationMax = entry.getInt("duration_max");
            firing.add(new Firing(slot, entry.getInt("duration"), durationMax, ItemStack.of(entry.getCompound("product"))));
            // Keep the promised outcome of runs already in progress when an old save is upgraded.
            if (durationMax > 0 && entry.contains("overfire_result", Tag.TAG_COMPOUND)) {
                firing.add(new Firing(slot, durationMax, 0, ItemStack.of(entry.getCompound("overfire_result"))));
            }
        }
        var trials = data.getList("previous_trials", Tag.TAG_COMPOUND);
        if (!trials.isEmpty()) {
            List<Trial> baseline = new ArrayList<>();
            for (int i = 0; i < Math.min(trials.size(), SAMPLE_SLOTS); i++) {
                var trial = trials.getCompound(i);
                var input = ItemStack.of(trial.getCompound("input"));
                var output = ItemStack.of(trial.getCompound("output"));
                long ticks = trial.getLong("ticks");
                if (!input.isEmpty() && !output.isEmpty() && ticks > 0)
                    baseline.add(new Trial(input, output, trial.getInt("temperature"), ticks));
            }
            previousTrials = List.copyOf(baseline);
        }
        for (Tag tag : data.getList("migrated_items", Tag.TAG_COMPOUND)) migratedItems.add(ItemStack.of((CompoundTag) tag));
    }

    private void migrate(CompoundTag data) {
        for (int slot = 0; slot < SLOT_COUNT; slot++) inventory.setStackInSlot(slot, ItemStack.EMPTY);
        running = false;
        message = "idle";
        ItemStackHandler old = new ItemStackHandler(3);
        if (data.contains("inventory")) old.deserializeNBT(data.getCompound("inventory"));
        ItemStack fuel = old.getStackInSlot(1);
        if (isFuel(fuel)) inventory.setStackInSlot(FUEL_SLOT, fuel);
        else if (!fuel.isEmpty()) migratedItems.add(fuel);
        int slot = 0;
        for (ItemStack stack : List.of(old.getStackInSlot(2), ItemStack.of(data.getCompound("pending")),
                ItemStack.of(data.getCompound("refund")), old.getStackInSlot(0))) {
            while (!stack.isEmpty() && slot < SAMPLE_SLOTS) inventory.setStackInSlot(slot++, stack.split(1));
            if (!stack.isEmpty()) migratedItems.add(stack);
        }
    }

    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new ControlledFurnaceMenu(id, inventory, this);
    }

    @Override public Component getDisplayName() { return Component.translatable("block.frostedresearch.controlled_furnace"); }
}
