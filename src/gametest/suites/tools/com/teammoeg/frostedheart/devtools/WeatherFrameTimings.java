package com.teammoeg.frostedheart.devtools;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static org.lwjgl.opengl.GL33C.*;

/** Dev-bridge frame timing. Timestamp pairs are read after all measured frames have been submitted. */
@Mod.EventBusSubscriber(modid = "frostedheart", value = Dist.CLIENT)
public final class WeatherFrameTimings {
    private static int[] queries;
    private static long[] cpu;
    private static int frame;
    private static long start;
    private static boolean opaqueStage;
    private static Map<String, Object> result;

    static void begin(int count, boolean measureOpaqueStage) {
        opaqueStage = measureOpaqueStage;
        cpu = new long[count];
        queries = new int[count * 2];
        glGenQueries(queries);
        frame = 0;
        start = 0;
        result = null;
    }

    static Map<String, Object> result() { return result; }

    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent event) {
        if (queries == null) return;
        if (frame == cpu.length) {
            if (glGetQueryObjecti(queries[queries.length - 1], GL_QUERY_RESULT_AVAILABLE) == 0) return;
            long[] gpu = new long[frame];
            for (int i = 0; i < frame; i++) {
                gpu[i] = glGetQueryObjectui64(queries[2*i+1], GL_QUERY_RESULT) - glGetQueryObjectui64(queries[2*i], GL_QUERY_RESULT);
            }
            var window = Minecraft.getInstance().getWindow();
            result = new LinkedHashMap<>();
            result.put("renderer", glGetString(GL_RENDERER));
            result.put("size", new int[]{window.getWidth(), window.getHeight()});
            result.put("samples", frame);
            result.put("scope", opaqueStage ? "AFTER_BLOCK_ENTITIES" : "RenderTickEvent");
            result.put("gpuMs", percentiles(gpu));
            result.put("submitWallMs", percentiles(cpu));
            glDeleteQueries(queries);
            queries = null;
        } else if (!opaqueStage) {
            if (event.phase == TickEvent.Phase.START) startSample();
            else if (start != 0) endSample();
        }
    }

    /** Bracket the default pipeline's opaque-stage listeners, including the curtain. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeOpaqueStage(RenderLevelStageEvent event) {
        if (queries != null && opaqueStage && frame < cpu.length && event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) startSample();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterOpaqueStage(RenderLevelStageEvent event) {
        if (queries != null && opaqueStage && start != 0 && event.getStage() == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) endSample();
    }

    private static void startSample() {
        glQueryCounter(queries[2 * frame], GL_TIMESTAMP);
        start = System.nanoTime();
    }

    private static void endSample() {
        cpu[frame] = System.nanoTime() - start;
        glQueryCounter(queries[2 * frame + 1], GL_TIMESTAMP);
        frame++;
        start = 0;
    }

    private static Map<String, Double> percentiles(long[] samples) {
        Arrays.sort(samples);
        Map<String, Double> ms = new LinkedHashMap<>();
        for (int p : new int[]{50,95,99}) {
            int index = (samples.length * p + 99) / 100 - 1;
            ms.put("p" + p, samples[index] * 1.0e-6);
        }
        return ms;
    }
}
