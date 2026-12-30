package com.teammoeg.frostedresearch.knowledge.client.experiment;

import com.simibubi.create.CreateClient;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeClientState;
import com.teammoeg.frostedresearch.knowledge.client.ui.FieldTrialPage;
import com.teammoeg.frostedresearch.knowledge.experiment.CircuitQuestion;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Holding the notebook identifies the devices. Putting it away reveals one suggested action. */
@Mod.EventBusSubscriber(modid = FRMain.MODID, value = Dist.CLIENT)
public final class ExperimentNotebookOverlay {
    private static final String SLOT = "frostedresearch_notebook_";
    private static final int RANGE = 24;
    private static final List<String> ROLES = List.of("a", "b", "lamp", "source", "pump", "receiver", "inlet", "sensor", "basin", "fault");
    private static final Map<String, Mark> MARKS = new HashMap<>();

    private record Mark(BlockPos pos, Component title, int color, double height) {}
    private record Prompt(String role, Component text, int color) {}

    private ExperimentNotebookOverlay() {}

    /** Only the registered positions are read. Air and unloaded chunks never acquire an outline. */
    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var minecraft = Minecraft.getInstance();
        ExperimentSiteTip.tickFieldTip(minecraft);
        var player = minecraft.player;
        var level = minecraft.level;
        if (player == null || level == null || minecraft.screen != null || minecraft.options.hideGui) {
            clear();
            return;
        }
        var book = FRContents.Items.EXPERIMENT_NOTEBOOK.get();
        var stack = player.getMainHandItem().is(book) ? player.getMainHandItem() : player.getOffhandItem();
        var trials = KnowledgeClientState.fieldTrials();
        if (trials.isEmpty() && MARKS.isEmpty()) return;
        boolean holding = stack.is(book);
        var trial = holding ? (stack.hasTag() ? trials.getCompound(stack.getTag().getString("field_run")) : null)
                : nearest(trials, level, player.position());
        if (trial == null || !trial.getBoolean("active") || !level.dimension().location().toString().equals(trial.getString("dimension"))) {
            clear();
            return;
        }
        Prompt prompt = holding ? null : prompt(level, trial);
        if (!holding && prompt == null) {
            clear();
            return;
        }
        int question = trial.getInt("question");
        for (String role : ROLES) {
            if (holding && role.equals("fault")) { remove(role); continue; }
            var pos = trial.contains(role, Tag.TAG_LONG) ? BlockPos.of(trial.getLong(role)) : null;
            if (pos != null && (question > 1 || !role.equals("b")) && (prompt == null || prompt.role().equals(role))
                    && pos.closerToCenterThan(player.position(), RANGE) && level.hasChunkAt(pos)) {
                var state = level.getBlockState(pos);
                boolean valid = trial.contains("kind") ? role.equals("fault") || !state.isAir()
                        : state.is(role.equals("lamp") ? Blocks.REDSTONE_LAMP : Blocks.LEVER);
                if (valid) {
                    int color = switch (role) {
                        case "lamp", "pump" -> 0xFFCB63;
                        case "b", "receiver", "sensor" -> 0x98CEFF;
                        default -> 0x7AE4C5;
                    };
                    // Labels extend downward from their anchor. Leave room above the outline of a full block.
                    double height = switch (role) {
                        case "a" -> 1.1;
                        case "b", "pump", "sensor" -> 1.75;
                        default -> 1.42;
                    };
                    if (prompt != null) color = prompt.color();
                    var label = prompt != null ? prompt.text().copy().withStyle(ChatFormatting.BOLD) : FieldTrialPage.role(question, role);
                    MARKS.put(role, new Mark(pos, label, color, prompt != null ? 1.32 : height));
                    // The tip of the handle sticks out past the vanilla selection shape.
                    var shape = state.getShape(level, pos);
                    var box = (shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos))
                            .inflate(prompt != null && state.is(Blocks.LEVER) ? 0.12 : 0.02);
                    CreateClient.OUTLINER.showAABB(SLOT + role, box).colored(color)
                            .lineWidth(prompt != null ? 1 / 20F : 1 / 24F).disableLineNormals();
                    continue;
                }
            }
            remove(role);
        }
    }

    private static void remove(String role) {
        if (MARKS.remove(role) != null) CreateClient.OUTLINER.remove(SLOT + role);
    }

    private static void clear() {
        for (String id : MARKS.keySet()) CreateClient.OUTLINER.remove(SLOT + id);
        MARKS.clear();
    }

    /** Only one nearby manual trial can give instructions, even with several open projects. */
    @Nullable
    private static CompoundTag nearest(CompoundTag trials, ClientLevel level, Vec3 player) {
        CompoundTag nearest = null;
        double distance = RANGE * RANGE;
        for (String run : trials.getAllKeys()) {
            var trial = trials.getCompound(run);
            if (!trial.getBoolean("active") || trial.getBoolean("staffed")
                    || !level.dimension().location().toString().equals(trial.getString("dimension"))) continue;
            if (trial.contains("kind") && !trial.contains("fault", Tag.TAG_LONG)) continue;
            for (String role : ExperimentNotebookScreen.roles(trial)) {
                if (!trial.contains(role, Tag.TAG_LONG)) continue;
                double d = BlockPos.of(trial.getLong(role)).distToCenterSqr(player);
                if (d < distance) {
                    distance = d;
                    nearest = trial;
                }
            }
        }
        return nearest;
    }

    /** Read live switches, including a teammate's changes. A wrong baseline would fail before the first response. */
    @Nullable
    private static Prompt prompt(ClientLevel level, CompoundTag trial) {
        if (trial.contains("kind")) {
            if (!trial.contains("fault", Tag.TAG_LONG)) return null;
            String reason = trial.getString("reason");
            var pos = BlockPos.of(trial.getLong("fault"));
            if (!level.hasChunkAt(pos)) return null;
            if (reason.equals("heat_open") || reason.equals("heat_close")) {
                boolean open = level.getBlockState(pos)
                        .getOptionalValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN).orElse(false);
                if (open == reason.equals("heat_open")) return null;
            }
            return new Prompt("fault", FieldTrialPage.text("message." + reason),
                    reason.equals("heat_open") ? 0xFFDF53 : 0xFF9474);
        }
        if (trial.getBoolean("measuring")) return null;
        int question = trial.getInt("question");
        int input = 0;
        boolean lit = false;
        for (String role : ExperimentNotebookScreen.roles(question)) {
            if (!trial.contains(role, Tag.TAG_LONG)) return null;
            var pos = BlockPos.of(trial.getLong(role));
            if (!level.hasChunkAt(pos)) return null;
            var state = level.getBlockState(pos);
            if (role.equals("lamp")) {
                if (!state.is(Blocks.REDSTONE_LAMP)) return null;
                lit = state.getValue(RedstoneLampBlock.LIT);
            } else {
                if (!state.is(Blocks.LEVER)) return null;
                if (state.getValue(LeverBlock.POWERED)) input |= role.equals("a") ? 1 : 2;
            }
        }
        var rule = CircuitQuestion.of(question);
        if (rule.lit(input) != lit)
            return new Prompt("lamp", FieldTrialPage.text(lit ? "guide.dark" : "guide.lit"), 0xFF9474);
        String role = rule.nextLever(input, trial.getInt("verified"));
        var lever = level.getBlockState(BlockPos.of(trial.getLong(role)));
        boolean on = lever.getValue(LeverBlock.POWERED);
        String action = lever.getValue(LeverBlock.FACE) == AttachFace.WALL
                ? (on ? "guide.up" : "guide.down") : (on ? "guide.off" : "guide.on");
        return new Prompt(role, FieldTrialPage.text(action, FieldTrialPage.role(question, role)), 0xFFDF53);
    }

    /** Uses the same camera-facing label as the experiment table and benches. */
    @SubscribeEvent
    public static void labels(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || MARKS.isEmpty()) return;
        var minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.screen != null) return;
        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        var buffers = minecraft.renderBuffers().bufferSource();
        for (var mark : MARKS.values()) {
            var pos = mark.pos();
            pose.pushPose();
            pose.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
            WorldLabels.draw(pose, buffers, mark.title(), 0xFF000000 | mark.color(), LightTexture.FULL_BRIGHT,
                    mark.height(), Vec3.atCenterOf(pos));
            pose.popPose();
        }
    }
}
