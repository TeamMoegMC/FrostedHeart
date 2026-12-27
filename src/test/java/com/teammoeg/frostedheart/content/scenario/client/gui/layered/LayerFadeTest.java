package com.teammoeg.frostedheart.content.scenario.client.gui.layered;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.teammoeg.frostedheart.content.scenario.client.gui.layered.gl.GLLayerContent;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.gl.GLShapeContent;
import com.teammoeg.chorda.math.Rect;
import net.minecraft.client.gui.GuiGraphics;

/** Sample one pixel per comic panel without opening a window or uploading textures. */
public class LayerFadeTest {
    private static class Canvas extends GuiGraphics {
        final float[] pixels = new float[4];
        final MemoryBuffer buffer = new MemoryBuffer();

        Canvas() { super(null, null); }
        @Override public int guiWidth() { return 2048; }
        @Override public int guiHeight() { return 1152; }
        @Override public void enableScissor(int x, int y, int right, int bottom) {}
        @Override public void disableScissor() {}

        @Override public void fill(int x, int y, int right, int bottom, int color) {
            var matrix = pose().last().pose();
            float alpha = (color >>> 24) / 255f;
            float value = (color & 255) / 255f;
            for (int i = 0; i < pixels.length; i++) {
                int px = (i % 2) * 1024 + 512, py = (i / 2) * 576 + 288;
                if (px >= matrix.m30() && px < matrix.m30() + matrix.m00()
                        && py >= matrix.m31() && py < matrix.m31() + matrix.m11())
                    pixels[i] += alpha * (value - pixels[i]);
            }
        }
    }

    /** Model the color attachment and source-over blend without a graphics driver. */
    private static class MemoryBuffer extends FadeBuffer {
        float[] captured;

        @Override void capture(RenderParams params, List<GLLayerContent> previous) {
            float[] pixels = ((Canvas) params.graphics).pixels;
            float[] backdrop = pixels.clone();
            LayerManager.draw(previous, params);
            captured = pixels.clone();
            System.arraycopy(backdrop, 0, pixels, 0, pixels.length);
        }

        @Override void overlay(RenderParams params, float weight) {
            float[] pixels = ((Canvas) params.graphics).pixels;
            for (int i = 0; i < pixels.length; i++) pixels[i] += (captured[i] - pixels[i]) * weight;
        }
    }

    /** A white page over black, revealed one panel at a time as in the prologue. */
    public static void main(String[] args) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var canvas = new Canvas();
        List<GLLayerContent> page = new ArrayList<>();
        page.add(new GLShapeContent(new Rect(0, 0, 2048, 1152), 0xff000000, -1));
        page.add(new GLShapeContent(new Rect(0, 0, 2048, 1152), 0xffffffff, 0));
        for (int i = 1; i < 4; i++)
            page.add(new GLShapeContent(new Rect((i % 2) * 1024, (i / 2) * 576, 1024, 576), 0xff000000, 0));
        for (int panel = 1; panel < 4; panel++) {
            var before = List.copyOf(page);
            page.remove(2);
            for (int tick = 0; tick <= 20; tick++) {
                float p = tick / 20f;
                check(canvas, before, page, Transition.fadeout, p, panel, p);
                check(canvas, page, before, Transition.fadein, p, panel, 1 - p);
            }
        }
        if (canvas.buffer.captured != null) throw new AssertionError("single mask used an offscreen pass");
        var full = new Rect(0, 0, 2048, 1152);
        var black = new GLShapeContent(full, 0xff000000, 0);
        var white = new GLShapeContent(full, 0xffffffff, 0);
        var half = new GLShapeContent(full, 0x80ffffff, 0);
        var replacement = new GLShapeContent(full, 0xff000000, 0);
        checkPictures(canvas, List.of(white, black), List.of(white, replacement));
        checkPictures(canvas, List.of(white), List.of(new GLShapeContent(full, 0xffffffff, 0)));
        checkPictures(canvas, List.of(black), List.of(black, white, replacement));
        checkPictures(canvas, List.of(black, white, replacement), List.of(black));
        checkPictures(canvas, List.of(half), List.of(half));
        checkPictures(canvas, List.of(white), List.of(half));
        checkPictures(canvas, List.of(half), List.of(white));
        checkPictures(canvas, List.of(white, black), List.of(black, white));
        checkPictures(canvas, List.of(), List.of(white, black));
        checkPictures(canvas, List.of(white, black), List.of());
    }

    private static float endpoint(Canvas canvas, List<GLLayerContent> layers) {
        Arrays.fill(canvas.pixels, 0.25f);
        LayerManager.draw(layers, new RenderParams(canvas, 0));
        return canvas.pixels[0];
    }

    /** Compare every frame to the two pictures drawn independently over the same gray backdrop. */
    private static void checkPictures(Canvas canvas, List<GLLayerContent> before, List<GLLayerContent> after) {
        float start = endpoint(canvas, before), end = endpoint(canvas, after);
        for (var fade : List.of(Transition.fadein, Transition.fadeout, Transition.crossfade)) {
            for (int tick = 0; tick <= 20; tick++) {
                float progress = tick / 20f;
                Arrays.fill(canvas.pixels, 0.25f);
                LayerManager.drawTransition(before, after, fade, new RenderParams(canvas, 0), progress, canvas.buffer);
                float expected = start + progress * (end - start);
                if (Math.abs(canvas.pixels[0] - expected) > 1f / 255)
                    throw new AssertionError(fade + " at " + progress + " expected " + expected + " got " + canvas.pixels[0]);
            }
        }
    }

    private static void check(Canvas canvas, List<GLLayerContent> before, List<GLLayerContent> after,
                              Transition fade, float progress, int panel, float brightness) {
        LayerManager.drawTransition(before, after, fade, new RenderParams(canvas, 0), progress, canvas.buffer);
        for (int i = canvas.pixels.length - 1; i >= 0; i--) {
            float expected = i < panel ? 1 : i == panel ? brightness : 0;
            if (Math.abs(canvas.pixels[i] - expected) > 1f / 255)
                throw new AssertionError(fade + " at " + progress + " panel " + i
                        + " expected " + expected + " got " + canvas.pixels[i]);
        }
    }
}
