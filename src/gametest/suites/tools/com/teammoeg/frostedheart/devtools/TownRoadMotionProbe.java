package com.teammoeg.frostedheart.devtools;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.town.citizen.FakeCitizenEntity;
import com.teammoeg.frostedheart.content.town.citizen.client.CitizenRenderCoordinator;
import com.teammoeg.frostedheart.content.town.citizen.client.ClientCitizen;
import com.teammoeg.frostedheart.content.town.citizen.client.ClientCitizenCache;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Development-only frame trace of drawn resident positions, for walking jitter checks:
 * {@code roads motion <ticks> [label]}. Every rendered frame it writes, for residents within {@value #RANGE}
 * blocks of the camera, the detailed proxy's interpolated render position (what vanilla draws), the shared
 * presentation position (CPU batch and Flywheel), and the presentation position sampled on world time, which is
 * what the CPU batch renderer drew before 2026-12-01. Rows go to {@code <gameDir>/agent/motion-<label>.csv}.
 */
@Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT)
public final class TownRoadMotionProbe {
    private static final double RANGE = 40;
    private static PrintWriter out;
    private static Path file;
    private static int remainingTicks;
    private static long rows, frames;
    private static CompletableFuture<Map<String, Object>> pending;

    private TownRoadMotionProbe() {
    }

    static CompletableFuture<Map<String, Object>> run(Minecraft mc, String action) {
        var result = new CompletableFuture<Map<String, Object>>();
        try {
            if (pending != null) throw new IllegalStateException("a motion trace is already running");
            String[] words = action.trim().split("\\s+");
            int ticks = Integer.parseInt(words[1]);
            String label = words.length > 2 ? words[2] : "trace";
            Path directory = mc.gameDirectory.toPath().resolve("agent");
            Files.createDirectories(directory);
            file = directory.resolve("motion-" + label + ".csv");
            out = new PrintWriter(Files.newBufferedWriter(file));
            out.println("frame,nanos,partial,gameTime,id,state,road,detailed,detX,detY,detZ,presX,presY,presZ,worldX,worldY,worldZ");
            remainingTicks = ticks;
            rows = 0;
            frames = 0;
            pending = result;
        } catch (IOException | RuntimeException failure) {
            result.completeExceptionally(failure);
        }
        return result;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || pending == null || --remainingTicks > 0) return;
        out.close();
        var result = pending;
        pending = null;
        result.complete(Map.of("file", file.toString(), "rows", rows, "frames", frames,
                "backend", CitizenRenderCoordinator.backendName()));
    }

    @SubscribeEvent
    public static void frame(RenderLevelStageEvent event) {
        if (pending == null || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        long gameTime = mc.level.getGameTime();
        double worldClock = (gameTime + partial) / 20.0;
        Vec3 camera = event.getCamera().getPosition();
        Map<Integer, FakeCitizenEntity> detailed = new HashMap<>();
        for (Entity entity : mc.level.entitiesForRendering())
            if (entity instanceof FakeCitizenEntity proxy) detailed.put(proxy.getCitizenId(), proxy);
        long nanos = System.nanoTime();
        frames++;
        for (ClientCitizen citizen : ClientCitizenCache.values()) {
            double[] presented = citizen.presentationPos().clone();
            double dx = presented[0] - camera.x, dz = presented[2] - camera.z;
            if (dx * dx + dz * dz > RANGE * RANGE) continue;
            double[] world = citizen.presentationPos(worldClock).clone();
            FakeCitizenEntity proxy = detailed.get(citizen.id);
            Vec3 drawn = proxy == null ? null : proxy.getPosition(partial);
            out.print(String.format(Locale.ROOT, "%d,%d,%.4f,%d,%d,%d,%b,%b,", frames, nanos, partial, gameTime,
                    citizen.id, citizen.state, citizen.hasRoadPresentation(), drawn != null));
            out.print(drawn == null ? ",,," : String.format(Locale.ROOT, "%.5f,%.5f,%.5f,", drawn.x, drawn.y, drawn.z));
            out.println(String.format(Locale.ROOT, "%.5f,%.5f,%.5f,%.5f,%.5f,%.5f",
                    presented[0], presented[1], presented[2], world[0], world[1], world[2]));
            rows++;
        }
    }
}
