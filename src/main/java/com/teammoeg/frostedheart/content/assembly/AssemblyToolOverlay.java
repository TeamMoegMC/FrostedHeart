package com.teammoeg.frostedheart.content.assembly;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A single screen-space hint stays clear of the crosshair even when looking straight down. */
@Mod.EventBusSubscriber(modid = "frostedheart", value = Dist.CLIENT)
public final class AssemblyToolOverlay {
    private AssemblyToolOverlay() {}

    @SubscribeEvent
    public static void afterCrosshair(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay() != VanillaGuiOverlay.CROSSHAIR.type()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.screen != null || mc.options.hideGui || mc.player == null || mc.player.isSpectator()
                || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        var state = mc.level.getBlockState(hit.getBlockPos());
        if (!(state.getBlock() instanceof AssemblyTableBlock)) return;
        int slot = state.getValue(AssemblyTableBlock.SLOT);
        if (slot == AssemblyTableBlock.SINGLE || !(mc.level.getBlockEntity(
                hit.getBlockPos().subtract(AssemblyTableBlock.offset(slot))) instanceof AssemblyTableEntity table)) return;
        var tool = table.nextTool(slot);
        if (tool == null) return;
        var graphics = event.getGuiGraphics();
        int x = graphics.guiWidth() / 2 + 14, y = graphics.guiHeight() / 2 - 24;
        graphics.fill(x - 2, y - 2, x + 18, y + 18, 0xb020211f);
        graphics.renderItem(tool.icon(), x, y);
    }
}
