/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedresearch.blocks;

import com.teammoeg.frostedresearch.knowledge.KnowledgeGuidance;
import com.teammoeg.frostedresearch.knowledge.KnowledgeRuntime;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.experiment.DeskAssignments;
import com.teammoeg.frostedresearch.knowledge.experiment.ResearchSampleBinding;
import com.teammoeg.frostedresearch.mixinutil.IOwnerTile;
import com.teammoeg.frostedresearch.knowledge.game.AirflowGame;
import com.teammoeg.frostedresearch.knowledge.game.FoldlineGame;
import com.teammoeg.frostedresearch.knowledge.game.DraftingSheet;
import com.teammoeg.frostedresearch.knowledge.game.DeskDrawing;
import com.teammoeg.frostedresearch.knowledge.game.NestingGame;
import com.teammoeg.frostedresearch.knowledge.game.CylinderGame;
import net.minecraft.resources.ResourceLocation;
import java.util.function.LongFunction;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.UUID;

import com.teammoeg.chorda.block.entity.CBlockEntity;
import com.teammoeg.chorda.client.ClientUtils;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.util.CUtils;
import com.teammoeg.frostedresearch.Lang;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.gui.drawdesk.DrawDeskContainer;
import com.teammoeg.frostedresearch.gui.drawdesk.game.CardPos;
import com.teammoeg.frostedresearch.gui.drawdesk.game.GenerateInfo;
import com.teammoeg.frostedresearch.gui.drawdesk.game.ResearchGame;
import com.teammoeg.frostedresearch.recipe.InspireRecipe;
import com.teammoeg.frostedresearch.recipe.ResearchPaperRecipe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.items.ItemStackHandler;

public class DrawingDeskTileEntity extends CBlockEntity implements MenuProvider {
    public static final int INK_SLOT = 2;
    public static final int PAPER_SLOT = 1;
    public static final int EXAMINE_SLOT = 0;
    protected ItemStackHandler inventory = new ItemStackHandler(3) {

        @Override
        public boolean isItemValid(int slot, ItemStack item) {
            if (slot == EXAMINE_SLOT)
                return true;
            else if (slot == INK_SLOT)
                return item.getItem() instanceof IPen && ((IPen) item.getItem()).canUse(null, item, 1);
            else if (slot == PAPER_SLOT)
                return com.teammoeg.frostedresearch.knowledge.item.ResearchNotes.isBlank(item)
                        || CUtils.filterRecipes(getLevel().getRecipeManager(), ResearchPaperRecipe.TYPE).stream().anyMatch(r -> r.paper.test(item));
            else
                return false;
        }
    };
    ResearchGame game = new ResearchGame();
    private AirflowGame airflow = new AirflowGame();
    private ResearchSampleBinding airflowTarget;
    public CompoundTag airflowView() { return airflow.view(); }
    public boolean startAirflow(ServerPlayer player,UUID run,String task) {
        var service=com.teammoeg.frostedresearch.knowledge.KnowledgeService.forPlayer(player);
        if(service.minigameLevel(run,task,AirflowGame.ID).isEmpty()) return false;
        var target=new ResearchSampleBinding(service.teamId(),run,task,AirflowGame.ID);
        if(!target.equals(airflowTarget)) { airflowTarget=target;airflow.reset();setChanged(); }
        if(service.state().research().get(run).stageState().completedTasks().contains(task) && !airflow.won()) {
            airflow = AirflowGame.solution();setChanged();
        }
        return true;
    }
    public boolean editAirflow(ServerPlayer player,UUID run,String task,
            java.util.List<com.teammoeg.frostedresearch.knowledge.game.AirflowGame.Stroke> strokes,boolean reset) {
        var service=com.teammoeg.frostedresearch.knowledge.KnowledgeService.forPlayer(player);
        if(airflowTarget==null || !airflowTarget.team().equals(service.teamId()) || !airflowTarget.run().equals(run)
            || !airflowTarget.requirement().equals(task) || service.minigameLevel(run,task,airflowTarget.experiment()).isEmpty()) return false;
        var record=service.state().research().get(run);
        if(record.stageState().completedTasks().contains(task)) return false;
        boolean changed=reset;
        if(reset) airflow.reset();
        else changed=airflow.dig(strokes);
        if(!changed) return false;
        if(airflow.won()) manualWin(service,run,task,airflowTarget.experiment());
        setChanged();return true;
    }
    private CompoundTag foldlineDrafts = new CompoundTag();

    /** The open paper identifies the game the player has actually loaded at this desk. */
    public boolean hasPaper(KnowledgeService service, UUID run, String task, ResourceLocation game) {
        if (AirflowGame.ID.equals(game))
            return new ResearchSampleBinding(service.teamId(), run, task, game).equals(airflowTarget);
        return game.toString().equals(foldlineDrafts.getCompound(run.toString()).getCompound(task).getString("game"));
    }

    /** Prepare the solution off the live board. Only file it after a successful win. */
    private Runnable solution(UUID run, String task, ResourceLocation id, int difficulty) {
        var paper = foldlineDrafts.getCompound(run.toString()).getCompound(task);
        if (AirflowGame.ID.equals(id)) {
            var solution = AirflowGame.solution();
            return solution.won() ? () -> airflow = solution : null;
        }
        if (CylinderGame.ID.equals(id)) {
            var board = CylinderGame.load(paper.getCompound("cylinder"));
            return board.completeCycle() ? () -> paper.put("cylinder", board.save()) : null;
        }
        if (DraftingSheet.matches(id)) return () -> paper.putBoolean("autoDrawn", true);
        boolean mirrors = FoldlineGame.ID.equals(id);
        long seed = paper.getLong("seed");
        DeskDrawing board = mirrors ? new FoldlineGame(difficulty, seed) : new NestingGame(NestingGame.FILL.equals(id), seed);
        String field = mirrors ? "mirrors" : "pieces";
        String layout = board.solved(paper.getString(field)) ? paper.getString(field) : board.solution();
        return board.solved(layout) ? () -> paper.putString(field, layout) : null;
    }

    /** Settle the menu's personal-energy offer without changing the paper if the task already closed. */
    public boolean finishAutoGame(KnowledgeService service, UUID run, String task, ResourceLocation id, int difficulty) {
        var file = solution(run, task, id, difficulty);
        if (file == null || !service.recordMinigameWin(run, task, id).succeeded()) return false;
        file.run();
        setChanged();
        return true;
    }

    private boolean manualWin(KnowledgeService service, UUID run, String task, ResourceLocation id) {
        if (!service.recordMinigameWin(run, task, id).succeeded()) return false;
        withdrawAssignment(service, run, task);
        return true;
    }

    /** A teammate can finish a task manually from a different drawing desk. Release its post immediately. */
    private void withdrawAssignment(KnowledgeService service, UUID run, String task) {
        if (!(level instanceof ServerLevel world) || CTeamDataManager.INSTANCE == null) return;
        var team = CTeamDataManager.INSTANCE.findByHolderId(service.teamId());
        if (team == null) return;
        DeskAssignments.find(team, run, task).ifPresent(job -> {
            var origin = world.getServer().getLevel(job.dimension());
            if (origin != null) DeskAssignments.cancel(team, origin, job.pos(), run, task);
        });
    }

    public CompoundTag draftAction(KnowledgeService service, UUID run, String task, Action action,
                                   String revision, String layout) {
        var game = service.minigameId(run, task).filter(DraftingSheet::matches);
        if (game.isEmpty()) return new CompoundTag();
        ResourceLocation id = game.get();
        var resource = new ResourceLocation(id.getNamespace(), id.getPath() + ".json");
        var tasks = foldlineDrafts.getCompound(run.toString());
        var paper = tasks.getCompound(task);
        try (var reader = getLevel().getServer().getResourceManager().openAsReader(resource)) {
            var definition = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
            var sheet = DraftingSheet.read(definition);
            if (!paper.getString("game").equals(id.toString())) {
                if (action != Action.OPEN_DRAFT) return new CompoundTag();
                paper = new CompoundTag();
                paper.putString("game", id.toString());
                paper.putString("ink", "[]");
                tasks.put(task, paper);
                foldlineDrafts.put(run.toString(), tasks);
                setChanged();
            }
            boolean done = service.state().research().get(run).stageState().completedTasks().contains(task);
            int version = paper.getInt("revision");

            if (!done && revision.equals(Integer.toString(version))) {
                if (action == Action.EDIT_DRAFT) {
                    DraftingSheet.curves(com.google.gson.JsonParser.parseString(layout).getAsJsonArray());
                    paper.putString("ink", layout);

                } else if (action == Action.CHECK_DRAFT) {
                    var ink = DraftingSheet.curves(com.google.gson.JsonParser.parseString(paper.getString("ink")).getAsJsonArray());
                    if (sheet.gaps(ink).isEmpty()) {
                        done = manualWin(service,run,task,id);
                    }
                }
                if (action != Action.OPEN_DRAFT) {
                    paper.putInt("revision", version+1);
                    setChanged();
                }
            }
            var view = paper.copy();
            if (action == Action.OPEN_DRAFT) view.putString("sheet", definition.toString());
            view.putBoolean("done", done);
            // A teammate or the institute may have completed this drawing while this desk was unloaded.
            if (done && (paper.getBoolean("autoDrawn") || !sheet.gaps(DraftingSheet.curves(
                    com.google.gson.JsonParser.parseString(paper.getString("ink")).getAsJsonArray())).isEmpty()))
                view.putString("ink", DraftingSheet.encode(sheet.targets()));
            return view;
        } catch (java.io.IOException | RuntimeException e) {
            com.teammoeg.frostedresearch.FRMain.LOGGER.warn("Cannot read draft {} for {}", resource, task, e);
            return new CompoundTag();
        }
    }

    public CompoundTag foldlineAction(ServerPlayer player, UUID run, String task, Action action,
                                      String expected, String layout) {
        var service = KnowledgeService.forPlayer(player);
        var level = service.minigameLevel(run, task, FoldlineGame.ID);
        if (level.isEmpty()) return new CompoundTag();
        return drawingAction(service, player, run, task, action, expected, layout, FoldlineGame.ID,
                level.getAsInt(), "mirrors", seed -> new FoldlineGame(level.getAsInt(), seed));
    }

    /** Store the cylinder with the other drawings, keyed by research run and task. */
    public CompoundTag cylinderAction(ServerPlayer player, UUID run, String task, String gesture, String coordinates) {
        var service = KnowledgeService.forPlayer(player);
        if (service.minigameLevel(run, task, CylinderGame.ID).isEmpty()) return new CompoundTag();
        var tasks = foldlineDrafts.getCompound(run.toString());
        var paper = tasks.getCompound(task);
        var board = CylinderGame.load(paper.getCompound("cylinder"));
        boolean done = service.state().research().get(run).stageState().completedTasks().contains(task);
        if (done && board.phase() != CylinderGame.Phase.DONE) {
            board.completeCycle();
        } else if (!done && !gesture.isEmpty()) {
            String[] parts = coordinates.split(",", 2);
            if (parts.length != 2) return board.save();
            try {
                board.apply(gesture, Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
            } catch (NumberFormatException ignored) {
                return board.save();
            }
            if (board.phase() == CylinderGame.Phase.DONE)
                manualWin(service, run, task, CylinderGame.ID);
        } else if (CylinderGame.ID.toString().equals(paper.getString("game"))) return board.save();
        paper.putString("game", CylinderGame.ID.toString());
        paper.put("cylinder", board.save());
        tasks.put(task, paper);
        foldlineDrafts.put(run.toString(), tasks);
        setChanged();
        return board.save();
    }

    public CompoundTag nestingAction(ServerPlayer player, UUID run, String task, Action action, String expected, String layout) {
        var service = KnowledgeService.forPlayer(player);
        boolean fill = service.minigameLevel(run, task, NestingGame.FILL).isPresent();
        if (!fill && service.minigameLevel(run, task, NestingGame.PACK).isEmpty()) return new CompoundTag();
        return drawingAction(service, player, run, task, action, expected, layout, fill ? NestingGame.FILL : NestingGame.PACK,
                0, "pieces", seed -> new NestingGame(fill, seed));
    }

    private CompoundTag drawingAction(KnowledgeService service, ServerPlayer player, UUID run, String task,
                                      Action action, String expected, String layout, ResourceLocation gameId,
                                      int level, String field, LongFunction<DeskDrawing> factory) {
        String group = run.toString();
        CompoundTag tasks = foldlineDrafts.getCompound(group);
        CompoundTag paper = tasks.getCompound(task);
        boolean opening = action == Action.START_FOLDLINE || action == Action.START_NESTING;
        if (!paper.contains(field) || paper.getInt("level") != level ||
                !gameId.toString().equals(paper.contains("game") ? paper.getString("game") : FoldlineGame.ID.toString())) {
            if (!opening) return new CompoundTag();
            paper = new CompoundTag();
            paper.putString("game", gameId.toString());
            paper.putLong("seed", player.getRandom().nextLong());
            paper.putInt("level", level);
            tasks.put(task, paper);
            foldlineDrafts.put(group, tasks);
        }
        long seed = paper.getLong("seed");
        var board = factory.apply(seed);
        String current = paper.getString(field);
        boolean done = service.state().research().get(run).stageState().completedTasks().contains(task);
        // New papers and drafts whose layout no longer fits both need a starting layout.
        if (opening && !(done ? board.solved(current) : board.valid(current))) {
            current = done ? board.solution() : board.initialLayout();
            paper.putString(field, current);
            setChanged();
        }
        if (!done && !opening && expected.equals(seed + "/" + current)) {
            if ((action == Action.EDIT_FOLDLINE || action == Action.EDIT_NESTING) && board.valid(layout)) {
                paper.putString(field, layout);
                setChanged();
            } else if ((action == Action.STAMP_FOLDLINE || action == Action.STAMP_NESTING) && board.solved(current)) {
                done = manualWin(service, run, task, gameId);
            } else if (board.canReroll() && (action == Action.REROLL_FOLDLINE || action == Action.REROLL_NESTING)) {
                long next = player.getRandom().nextLong();
                var fresh = factory.apply(next);
                paper.putLong("seed", next);
                paper.putString(field, fresh.initialLayout());
                setChanged();
            }
        }
        CompoundTag view = paper.copy();
        view.putBoolean("done", done);
        return view;
    }

    /**
     * Uses up one piece of old machinery from the upper holder. The player gains experience, and while some idea is
     * still in reach the team's next hint comes up, as if someone had pondered.
     *
     * @return the hint step, which fails once there is nothing left to hint at; empty when the item teaches nothing
     */
    public Optional<KnowledgeGuidance.GuidanceResult> takeApart(ServerPlayer player) {
        ItemStack machinery = inventory.getStackInSlot(EXAMINE_SLOT);
        var worth = InspireRecipe.find(machinery);
        if (worth.isEmpty()) return Optional.empty();
        machinery.shrink(1);
        setChanged();
        syncData();
        player.giveExperiencePoints(worth.get().inspire);
        player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5F, 1.0F);
        return Optional.of(KnowledgeGuidance.advance(KnowledgeService.forPlayer(player), null, KnowledgeRuntime.day(player), null,
                new KnowledgeGuidance.Options(false, false, Integer.MAX_VALUE, true, false)));
    }

    private UUID calculationRun;
    private String calculationRequirement = "";
    private int calculationLevel = -1;
    /** Menu waits expire on reload. Only the live desk and its viewers need the current round number. */
    private int calculationRound;
    /** Player wins at handover, or -1 for a board under manual control. Saved across chunk unload. */
    private int townCalculationWins = -1;

    public int calculationRound() { return calculationRound; }

    /** The paid card board stays in place while researchers work, including while they are off shift. */
    public boolean isTownCalculating() { return townCalculationWins >= 0; }

    /** Called after the institute has accepted this round. No paper or energy is spent here. */
    public void reserveCalculation(int wins) {
        townCalculationWins = wins;
        syncData();
    }

    /**
     * Mirror a team settlement on a loaded desk. The team clock already credited the win.
     * Cancelling a live round returns the same cards to the player.
     */
    public void finishTownWork(KnowledgeService service, UUID run, String task, boolean won) {
        if (isCalculating(run, task) && isTownCalculating()) {
            townCalculationWins = -1;
            if (!service.standby(run) && service.calculationLevel(run, task).isEmpty()) stopCalculation();
            else if (won) game.reset();
            syncData();
        } else if (won) {
            service.minigameId(run, task).filter(id -> hasPaper(service, run, task, id)).ifPresent(id -> {
                var file = solution(run, task, id, service.minigameLevel(run, task, id).orElse(0));
                if (file != null) {
                    file.run();
                    setChanged();
                }
            });
        }
    }

    private TeamDataHolder ownerTeam() {
        UUID owner = IOwnerTile.getOwner(this);
        return owner == null || CTeamDataManager.INSTANCE == null ? null : CTeamDataManager.INSTANCE.get(owner);
    }

    /**
     * A completed order may have left the team log while this chunk was absent. Never submit its board twice.
     * For the player's own calculation, take over the task's present level: the pack may have changed it since.
     */
    private void reconcileCalculation() {
        if (!hasCalculation() || !(level instanceof ServerLevel world)) return;
        var team = ownerTeam();
        if (team == null) return;
        var job = DeskAssignments.find(team, world, worldPosition).orElse(null);
        if (job != null && job.game() == null && isCalculating(job.run(), job.task())) {
            if (townCalculationWins != job.wins()) reserveCalculation(job.wins());
        } else if (isTownCalculating()) {
            var service = KnowledgeService.forTeam(team, world.getGameTime());
            var history = service.state().research().get(calculationRun);
            boolean won = history != null && history.calculations().getOrDefault(calculationRequirement,
                    java.util.List.of()).size() > townCalculationWins;
            finishTownWork(service, calculationRun, calculationRequirement, won);
        } else {
            KnowledgeService.forTeam(team, world.getGameTime()).calculationLevel(calculationRun, calculationRequirement).ifPresent(now -> {
                if (calculationLevel == now) return;
                calculationLevel = now;
                syncData();
            });
        }
    }

    @Override public void onLoad() {
        super.onLoad();
        reconcileCalculation();
    }

    /** Actual removal releases the institute post. Ordinary chunk unload keeps it running. */
    @Override public void onRemoved() {
        if (!(level instanceof ServerLevel world)) return;
        var team = ownerTeam();
        if (team != null) DeskAssignments.find(team, world, worldPosition).ifPresent(job ->
                DeskAssignments.cancel(team, world, worldPosition, job.run(), job.task()));
    }

    public DrawingDeskTileEntity(BlockPos pos, BlockState state) {
        super(FRContents.BlockEntityTypes.DRAWING_DESK.get(), pos, state);
    }


    private boolean damageInk(ServerPlayer spe, int val, int lvl) {
        ItemStack is = inventory.getStackInSlot(INK_SLOT);
        if (is.isEmpty() || !(is.getItem() instanceof IPen)) return false;
        IPen pen = (IPen) is.getItem();
        if (pen.getLevel(is, spe) < GenerateInfo.toolLevel(lvl)) return false;
        return pen.damage(spe, is, val);
    }


    public ResearchGame getGame() {
        return game;
    }


    public ItemStackHandler getInventory() {
        return inventory;
    }


    /**
     * Starts a game for the calculation this desk was opened for, while the study still needs one.
     */
    public boolean initGame(ServerPlayer player) {
        if (isTownCalculating() || inventory.getStackInSlot(PAPER_SLOT).isEmpty()) return false;
        int lvl = gameLevel(player);
        if (lvl < 0) return false;
        Optional<ResearchPaperRecipe> pr = CUtils.filterRecipes(this.getLevel().getRecipeManager(), ResearchPaperRecipe.TYPE).stream().filter(r -> r.maxlevel >= GenerateInfo.toolLevel(lvl) && r.paper.test(inventory.getStackInSlot(PAPER_SLOT))).findAny();
        if (!pr.isPresent()) return false;
        if (!damageInk(player, 5, lvl)) return false;
        inventory.getStackInSlot(PAPER_SLOT).shrink(1);
        game.init(GenerateInfo.all[lvl], new Random());
        game.setLvl(lvl);
        calculationRound++;
        return true;
    }

    private int gameLevel(ServerPlayer player) {
        if (calculationRun == null) return -1;
        OptionalInt level = com.teammoeg.frostedresearch.knowledge.KnowledgeService.forPlayer(player)
                .calculationLevel(calculationRun, calculationRequirement);
        if (level.isPresent()) return calculationLevel = level.getAsInt();
        clearCalculation();
        return -1;
    }

    /**
     * Points the next games at a knowledge research calculation. Any unfinished game is discarded.
     */
    public void setCalculation(UUID run, String requirement, int level) {
        calculationRun = run;
        calculationRequirement = requirement;
        calculationLevel = level;
        game.reset();
    }

    /**
     * Clears the desk's calculation and discards any unfinished game.
     */
    public void stopCalculation() {
        clearCalculation();
        game.reset();
    }

    private void clearCalculation() {
        calculationRun = null;
        calculationRequirement = "";
        calculationLevel = -1;
        townCalculationWins = -1;
    }

    public boolean hasCalculation() {
        return calculationRun != null;
    }

    public UUID calculationRun() {
        return calculationRun;
    }

    public String calculationRequirement() {
        return calculationRequirement;
    }

    public boolean isCalculating(UUID run, String requirement) {
        return run != null && run.equals(calculationRun) && requirement.equals(calculationRequirement);
    }

    /** Whether the calculation on this desk is beyond a charcoal pencil and a stone slab. */
    @OnlyIn(Dist.CLIENT)
    public boolean needsFineTools() {
        return GenerateInfo.toolLevel(calculationLevel) > 0;
    }

    /** Whether the pen on the desk writes finely enough for this calculation, however little is left in it. */
    @OnlyIn(Dist.CLIENT)
    public boolean hasFittingPen() {
        ItemStack is = inventory.getStackInSlot(INK_SLOT);
        return is.getItem() instanceof IPen pen && pen.getLevel(is, ClientUtils.getPlayer()) >= GenerateInfo.toolLevel(calculationLevel);
    }

    @OnlyIn(Dist.CLIENT)
    public boolean isInkSatisfied(int val) {
        ItemStack is = inventory.getStackInSlot(INK_SLOT);
        return hasFittingPen() && ((IPen) is.getItem()).canUse(ClientUtils.getPlayer(), is, val);
    }

    @OnlyIn(Dist.CLIENT)
    public boolean isPaperSatisfied() {
        ItemStack is = inventory.getStackInSlot(PAPER_SLOT);
        if (is.isEmpty()) return false;
        return CUtils.filterRecipes(this.getLevel().getRecipeManager(), ResearchPaperRecipe.TYPE).stream()
                .anyMatch(r -> r.maxlevel >= GenerateInfo.toolLevel(calculationLevel) && r.paper.test(is));
    }


    @Override
    public void readCustomNBT(CompoundTag nbt, boolean descPacket) {
        if (!descPacket) foldlineDrafts = nbt.getCompound("foldline_drafts");
        if(nbt.contains("airflow_game")) airflow.load(nbt.getCompound("airflow_game"));
        airflowTarget=nbt.contains("airflow_target") ? com.teammoeg.frostedresearch.knowledge.experiment.ResearchSampleBinding.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE,nbt.get("airflow_target")).result().orElse(null) : null;
        if (descPacket) calculationRound = nbt.getInt("calculation_round");
        if (nbt.hasUUID("calculation_run")) {
            calculationRun = nbt.getUUID("calculation_run");
            calculationRequirement = nbt.getString("calculation_requirement");
            townCalculationWins = nbt.contains("town_calculation_wins") ? nbt.getInt("town_calculation_wins") : -1;
            calculationLevel = nbt.contains("calculation_numbers") ? nbt.getInt("calculation_numbers")
                    : GenerateInfo.fromLegacyLevel(nbt.getInt("calculation_level"));
        } else clearCalculation();
        // Loading the cards refreshes the client UI, which needs the updated target and round.
        if (nbt.contains("gamedata")) game.load(nbt.getCompound("gamedata"));
        
        if (!descPacket) {
        	if(nbt.contains("Items")) {
        		NonNullList<ItemStack> invlist=NonNullList.withSize(3,ItemStack.EMPTY);
        		
        		ContainerHelper.loadAllItems(nbt, invlist);
        		for(int i=0;i<invlist.size();i++) {
        			inventory.setStackInSlot(i, invlist.get(i));
        		}
        	}else {
        		inventory.deserializeNBT(nbt.getCompound("inv"));
        	}
        }


    }

    public boolean tryCombine(ServerPlayer player, CardPos cp1, CardPos cp2) {
        if (isTownCalculating()) return false;
        // Testing shortcut: a player allowed to cheat finishes a running game by clicking its final card.
        if (cp2 == null && ResearchGame.FINAL_CARD.equals(cp1) && player.hasPermissions(2))
            return game.forceWin();
        ItemStack is = inventory.getStackInSlot(INK_SLOT);
        if (is.isEmpty() || !(is.getItem() instanceof IPen)) return false;
        IPen pen = (IPen) is.getItem();
        if (pen.getLevel(is, player) < GenerateInfo.toolLevel(game.getLvl()))
            return false;
        return pen.tryDamage(player, is, 1, () -> {
            if (game.tryCombine(cp1, cp2)) {
                return true;
            }
            return false;
        });
    }

    /** Submit one paid-for board through the normal player-win counter, retaining any remaining work. */
    public boolean finishCalculation(KnowledgeService service) {
        if (calculationRun == null || isTownCalculating()) return false;
        boolean won = service.recordCalculation(calculationRun, calculationRequirement, game.getLvl()).succeeded();
        if (won) withdrawAssignment(service, calculationRun, calculationRequirement);
        if (service.calculationLevel(calculationRun, calculationRequirement).isEmpty()) clearCalculation();
        game.reset();
        return won;
    }

    public void updateGame(ServerPlayer player) {
        if (!game.isFinished()) return;
        if (calculationRun != null) finishCalculation(KnowledgeService.forPlayer(player));
        else game.reset();
    }

    @Override
    public void writeCustomNBT(CompoundTag nbt, boolean descPacket) {
        if (!descPacket && !foldlineDrafts.isEmpty()) nbt.put("foldline_drafts", foldlineDrafts.copy());
        nbt.put("airflow_game",airflow.save());
        if(airflowTarget!=null) nbt.put("airflow_target",com.teammoeg.frostedresearch.knowledge.experiment.ResearchSampleBinding.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE,airflowTarget).result().orElseThrow());
        nbt.put("gamedata", game.serialize());
        if (descPacket) nbt.putInt("calculation_round", calculationRound);
        if (calculationRun != null) {
            nbt.putUUID("calculation_run", calculationRun);
            nbt.putString("calculation_requirement", calculationRequirement);
            nbt.putInt("calculation_numbers", calculationLevel);
            if (isTownCalculating()) nbt.putInt("town_calculation_wins", townCalculationWins);
        }
        if (!descPacket) {

            nbt.put("inv", inventory.serializeNBT());
        }
    }

    @Override
    public AbstractContainerMenu createMenu(int pContainerId, Inventory pPlayerInventory, Player pPlayer) {
        reconcileCalculation();
        return new DrawDeskContainer(pContainerId, pPlayerInventory, this);
    }


    @Override
    public Component getDisplayName() {
        return Lang.translate("gui","draw_desk");
    }

}
