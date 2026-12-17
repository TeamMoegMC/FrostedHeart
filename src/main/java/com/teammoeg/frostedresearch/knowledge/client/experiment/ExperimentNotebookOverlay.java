package com.teammoeg.frostedresearch.knowledge.client.experiment;

import com.simibubi.create.CreateClient;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeClientState;
import com.teammoeg.frostedresearch.knowledge.client.ui.FieldTrialPage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/** Shows the roles of the real, nearby endpoints while a selected notebook is held in either hand. */
@Mod.EventBusSubscriber(modid = FRMain.MODID, value = Dist.CLIENT)
public final class ExperimentNotebookOverlay {
    private static final String SLOT = "frostedresearch_notebook_";
    private static final Map<String, Mark> MARKS = new HashMap<>();

    private record Mark(BlockPos pos, Component title, int color, double height) {}

    private ExperimentNotebookOverlay() {}

    /** Only the registered positions are read. Air and unloaded chunks never acquire an outline. */
    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var minecraft = Minecraft.getInstance();
        ExperimentSiteTip.tickFieldTip(minecraft);
        var player = minecraft.player;
        var level = minecraft.level;
        if (player == null || level == null) {
            MARKS.clear();
            return;
        }
        var book = FRContents.Items.EXPERIMENT_NOTEBOOK.get();
        var stack = player.getMainHandItem().is(book) ? player.getMainHandItem() : player.getOffhandItem();
        var tag = stack.is(book) ? stack.getTag() : null;
        if (tag == null && MARKS.isEmpty()) return;
        var trial = tag == null ? null : KnowledgeClientState.fieldTrials().getCompound(tag.getString("field_run"));
        if (trial == null || !trial.getBoolean("active") || !level.dimension().location().toString().equals(trial.getString("dimension"))) {
            for (String id : MARKS.keySet()) CreateClient.OUTLINER.remove(SLOT + id);
            MARKS.clear();
            return;
        }
        int question = trial.getInt("question");
        for (String role : ExperimentNotebookScreen.roles(3)) {
            var pos = trial.contains(role, Tag.TAG_LONG) ? BlockPos.of(trial.getLong(role)) : null;
            if (pos != null && (question > 1 || !role.equals("b")) && pos.closerToCenterThan(player.position(), 24)
                    && level.hasChunkAt(pos)) {
                var state = level.getBlockState(pos);
                if (state.is(role.equals("lamp") ? Blocks.REDSTONE_LAMP : Blocks.LEVER)) {
                    int color = role.equals("lamp") ? 0xFFCB63 : role.equals("b") ? 0x98CEFF : 0x7AE4C5;
                    double height = role.equals("lamp") ? 1.42 : role.equals("b") ? 1.75 : 1.1;
                    MARKS.put(role, new Mark(pos, FieldTrialPage.role(question, role), color, height));
                    var box = state.getShape(level, pos).bounds().move(pos).inflate(0.02);
                    CreateClient.OUTLINER.showAABB(SLOT + role, box).colored(color).lineWidth(1 / 24F).disableLineNormals();
                    continue;
                }
            }
            if (MARKS.remove(role) != null) CreateClient.OUTLINER.remove(SLOT + role);
        }
    }

    /** Uses the same camera-facing label as the experiment table and benches. */
    @SubscribeEvent
    public static void labels(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || MARKS.isEmpty()) return;
        var minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui) return;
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
