package com.teammoeg.frostedheart.content.assembly;

import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.content.assembly.AssemblyPlan.Part;
import com.teammoeg.frostedheart.content.assembly.AssemblyPlan.Stage;
import com.teammoeg.frostedresearch.ResearchHooks;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.knowledge.experiment.SteamTrial;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Original stacks stay in escrow until the last operation. No ticking inventory or automation capability. */
public final class AssemblyTableEntity extends BlockEntity {
    private record Work(ItemStack stack, int steps) {}
    private final Map<Integer, Work> work = new HashMap<>();
    private ResourceLocation route;
    private UUID team;
    private ItemStack output = ItemStack.EMPTY;
    private UUID confirming;
    private long confirmUntil;
    private int lastCell = -1;
    private long lastAction;
    private AssemblyPlan cachedPlan;
    private List<Recipe<?>> candidates;

    /** LevelChunk retains client block entities on a same-block transition. A separated plate has no workpiece. */
    @Override
    public void setBlockState(BlockState state) {
        super.setBlockState(state);
        if (level != null && level.isClientSide && state.getValue(AssemblyTableBlock.SLOT) != 4)
            level.removeBlockEntity(worldPosition);
    }

    public AssemblyTableEntity(BlockPos pos, BlockState state) {
        super(FHBlockEntityTypes.ASSEMBLY_TABLE.get(), pos, state);
    }

    AssemblyPlan plan() {
        return route == null ? null : AssemblyPlan.find(level.getRecipeManager(), route);
    }

    /**
     * The plate beside a shared piston rod selects the metal. Recompute from the actual inputs after
     * a withdrawal, a save reload or a recipe reload, so a partially built engine never needs a second id.
     */
    List<Recipe<?>> matching(AssemblyPlan plan) {
        if (plan != cachedPlan) {
            candidates = plan.recipes().map(level.getRecipeManager()::byKey).<Recipe<?>>flatMap(Optional::stream)
                    .filter(plan::covers)
                    .filter(recipe -> !recipe.getResultItem(level.registryAccess()).isEmpty())
                    .filter(this::matchesInputs).toList();
            cachedPlan = plan;
        }
        return candidates;
    }

    /** Only materials on the table disambiguate a layout. Holding a plate or unlocking a design does not. */
    public Recipe<?> uniqueRecipe() {
        var plan = plan();
        if (plan == null) return null;
        var recipes = matching(plan);
        return recipes.size() == 1 ? recipes.get(0) : null;
    }

    /** An empty slot or a part that must wait for another group has no tool prompt. */
    public AssemblyPlan.Tool nextTool(int slot) {
        var plan = plan();
        if (plan == null) return null;
        int index = stageIndex(plan);
        if (index >= plan.stages().size()) return null;
        var stage = plan.stages().get(index);
        var part = stage.at(slot);
        if (part == null || input(part).isEmpty() || installed(part) || prerequisite(stage, part) != null) return null;
        return part.tools().get(steps(part));
    }

    private boolean matchesInputs(Recipe<?> recipe) {
        var ingredients = recipe.getIngredients();
        for (var entry : work.entrySet()) {
            int cell = entry.getKey();
            if (cell < 0 || cell >= ingredients.size() || !ingredients.get(cell).test(entry.getValue().stack)) return false;
        }
        return true;
    }

    /** Prefer a permitted recipe when only the shared core has been placed. */
    private Recipe<?> select(Player player, List<Recipe<?>> recipes, Part input) {
        Recipe<?> locked = null;
        for (var recipe : recipes) {
            if (input != null && !recipe.getIngredients().get(input.cell()).test(player.getMainHandItem())) continue;
            if (ResearchHooks.canUseRecipe(player, recipe)) return recipe;
            locked = recipe;
        }
        if (locked != null) message(player, "locked", locked.getResultItem(level.registryAccess()).getHoverName());
        return null;
    }

    ItemStack output() { return output; }

    ItemStack input(Part part) {
        Work value = work.get(part.cell());
        return value == null ? ItemStack.EMPTY : value.stack;
    }

    int steps(Part part) {
        Work value = work.get(part.cell());
        return value == null ? 0 : value.steps;
    }

    boolean installed(Part part) { return steps(part) >= part.tools().size(); }

    /** Derive the active stage from paid parts, so saving mid-step needs no extra stage counter. */
    int stageIndex(AssemblyPlan plan) {
        for (int i = 0; i < plan.stages().size(); i++)
            for (Part part : plan.stages().get(i).parts())
                if (!installed(part)) return i;
        return plan.stages().size();
    }

    Part prerequisite(Stage stage, Part target) {
        for (Part part : stage.parts())
            if (part.order() < target.order() && !installed(part)) return part;
        return null;
    }

    float animation(Part part, long tick, float partialTick) {
        return lastCell == part.cell() ? net.minecraft.util.Mth.clamp((tick - lastAction + partialTick) / 5f, 0, 1) : 1;
    }

    private void message(Player player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("assembly.frostedheart." + key, args), true);
    }

    /** Called on the logical server only, for one physical plate. */
    void interact(Player player, int slot) {
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() && slot == 4 && !output.isEmpty()) {
            player.getInventory().placeItemBackInInventory(output);
            clear();
            sync();
            return;
        }
        if (!output.isEmpty()) {
            message(player, "take");
            return;
        }
        if (route == null) {
            if (slot == 4 && !held.isEmpty()) {
                for (var entry : level.getRecipeManager().getAllRecipesFor(AssemblyPlan.TYPE.get().type())) {
                    AssemblyPlan plan = entry.getData();
                    var recipes = matching(plan);
                    if (recipes.isEmpty()) continue;
                    Part core = plan.stages().get(0).at(4);
                    if (recipes.stream().noneMatch(r -> r.getIngredients().get(core.cell()).test(held))) continue;
                    if (select(player, recipes, core) == null) return;
                    route = entry.getId();
                    team = ResearchDataAPI.getData(player).team().getId();
                    place(player, core);
                    return;
                }
            }
            if (!held.isEmpty()) message(player, "start");
            return;
        }

        if (!ResearchDataAPI.getData(player).team().getId().equals(team)) {
            message(player, "team");
            return;
        }
        if (slot == 4 && held.isEmpty() && player.isShiftKeyDown()) {
            if (player.getUUID().equals(confirming) && level.getGameTime() <= confirmUntil) {
                for (Work w : work.values()) player.getInventory().placeItemBackInInventory(w.stack);
                clear();
                sync();
            } else {
                confirming = player.getUUID();
                confirmUntil = level.getGameTime() + 60;
                message(player, "confirm");
            }
            return;
        }

        AssemblyPlan plan = plan();
        if (plan == null || matching(plan).isEmpty() || stageIndex(plan) == plan.stages().size()) {
            message(player, "reset");
            return;
        }
        Stage stage = plan.stages().get(stageIndex(plan));
        Part part = stage.at(slot);
        if (part == null || installed(part)) {
            message(player, "stage", Component.translatable("assembly.frostedheart." + stage.name()));
            return;
        }
        if (held.isEmpty() && !input(part).isEmpty()) {
            if (slot == 4 && work.size() > 1) {
                message(player, "reset");
                return;
            }
            player.getInventory().placeItemBackInInventory(work.remove(part.cell()).stack);
            if (slot == 4) clear();
            sync();
            return;
        }
        var recipes = matching(plan);
        if (input(part).isEmpty()) {
            if (recipes.stream().noneMatch(r -> r.getIngredients().get(part.cell()).test(held))) {
                message(player, "stage", Component.translatable("assembly.frostedheart." + stage.name()));
            } else if (select(player, recipes, part) != null) place(player, part);
            return;
        }
        var recipe = select(player, recipes, null);
        if (recipe == null) return;
        if (prerequisite(stage, part) != null) {
            message(player, "first", Component.translatable("assembly.frostedheart.part." + prerequisite(stage, part).model()));
            return;
        }
        var tool = part.tools().get(steps(part));
        if (!tool.accepts(held)) {
            message(player, "tool", tool.name());
            return;
        }
        boolean hammer = tool.hammer();
        held.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(net.minecraft.world.InteractionHand.MAIN_HAND));
        work.put(part.cell(), new Work(input(part), steps(part) + 1));
        BlockPos at = position(part);
        sound(at, hammer ? SoundEvents.ANVIL_PLACE : SoundEvents.IRON_TRAPDOOR_CLOSE, hammer ? 1.45f : 1.65f);
        ((ServerLevel) level).sendParticles(hammer ? ParticleTypes.CRIT : ParticleTypes.WAX_OFF,
                at.getX() + .5, at.getY() + 1.15, at.getZ() + .5, 5, .12, .04, .12, .03);
        lastCell = part.cell();
        lastAction = level.getGameTime();
        if (installed(part)) {
            int next = stageIndex(plan);
            if (next == plan.stages().size()) {
                ItemStack result = recipe.getResultItem(level.registryAccess()).copy();
                output = SteamTrial.crafted((ServerLevel) level, team, result);
                work.clear();
                route = null;
                team = null;
                sound(worldPosition, SoundEvents.ANVIL_USE, 1.2f);
                message(player, "take");
            } else if (plan.stages().get(next) != stage) {
                sound(worldPosition, SoundEvents.PISTON_CONTRACT, 1.5f);
                message(player, "stage", Component.translatable("assembly.frostedheart." + plan.stages().get(next).name()));
            }
        }
        sync();
    }

    private BlockPos position(Part part) {
        return worldPosition.offset(AssemblyTableBlock.offset(part.slot()));
    }

    private void place(Player player, Part part) {
        ItemStack hand = player.getMainHandItem();
        work.put(part.cell(), new Work(hand.copyWithCount(1), 0));
        if (!player.getAbilities().instabuild) hand.shrink(1);
        sound(position(part), SoundEvents.METAL_PLACE, 1.2f);
        sync();
    }

    private void sound(BlockPos pos, net.minecraft.sounds.SoundEvent event, float pitch) {
        level.playSound(null, pos, event, SoundSource.BLOCKS, .55f, pitch);
    }

    private void sync() {
        cachedPlan = null;
        confirming = null;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    private void clear() {
        cachedPlan = null;
        route = null;
        team = null;
        work.clear();
        output = ItemStack.EMPTY;
        lastCell = -1;
    }

    void dropWork() {
        for (Work w : work.values()) Block.popResource(level, worldPosition, w.stack);
        Block.popResource(level, worldPosition, output);
        clear();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (route != null) {
            tag.putString("Route", route.toString());
            tag.putUUID("Team", team);
            ListTag parts = new ListTag();
            work.forEach((cell, w) -> {
                CompoundTag p = w.stack.save(new CompoundTag());
                p.putInt("Cell", cell);
                p.putInt("Steps", w.steps);
                parts.add(p);
            });
            tag.put("Parts", parts);
        }
        if (!output.isEmpty()) tag.put("Output", output.save(new CompoundTag()));
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        clear();
        if (tag.contains("Route")) {
            route = ResourceLocation.tryParse(tag.getString("Route"));
            team = tag.getUUID("Team");
            for (Tag element : tag.getList("Parts", Tag.TAG_COMPOUND)) {
                CompoundTag p = (CompoundTag) element;
                work.put(p.getInt("Cell"), new Work(ItemStack.of(p), p.getInt("Steps")));
            }
        }
        if (tag.contains("Output")) output = ItemStack.of(tag.getCompound("Output"));
        if (tag.contains("LastCell")) {
            lastCell = tag.getInt("LastCell");
            lastAction = tag.getLong("LastAction");
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = saveWithoutMetadata();
        tag.putInt("LastCell", lastCell);
        tag.putLong("LastAction", lastAction);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(1, 1, 1);
    }
}
