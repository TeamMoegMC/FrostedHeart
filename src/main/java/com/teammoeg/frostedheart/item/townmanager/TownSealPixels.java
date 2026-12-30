/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.item.townmanager;

import static com.teammoeg.frostedheart.content.town.TeamTownData.SEAL_BITS;
import static com.teammoeg.frostedheart.content.town.TeamTownData.SEAL_SIZE;

import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.BitSet;
import java.util.concurrent.ThreadLocalRandom;

import javax.imageio.ImageIO;

/** Client-side operations on a seal draft. The input mask remains available for undo. */
final class TownSealPixels {
    private static final int FRAME_WIDTH = 4;

    private TownSealPixels() {
    }

    /** Overlay a solid square border without sampling the weathered name stamp. */
    static BitSet framed(BitSet source) {
        BitSet result = (BitSet) source.clone();
        result.set(0, FRAME_WIDTH * SEAL_SIZE);
        result.set(SEAL_BITS - FRAME_WIDTH * SEAL_SIZE, SEAL_BITS);
        for (int y = FRAME_WIDTH; y < SEAL_SIZE - FRAME_WIDTH; y++) {
            int start = y * SEAL_SIZE;
            result.set(start, start + FRAME_WIDTH);
            result.set(start + SEAL_SIZE - FRAME_WIDTH, start + SEAL_SIZE);
        }
        return result;
    }

    record ImportedImage(BufferedImage image, int initialThreshold) {}

    /** Fit the entire image onto a transparent square once, before interactive threshold adjustments. */
    static ImportedImage fit(InputStream stream) throws IOException {
        BufferedImage source = ImageIO.read(stream);
        if (source == null) throw new IOException("Unreadable seal image");
        double scale = (double) SEAL_SIZE / Math.max(source.getWidth(), source.getHeight());
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage result = new BufferedImage(SEAL_SIZE, SEAL_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = result.createGraphics();
        try {
            Image image = source.getScaledInstance(width, height, Image.SCALE_AREA_AVERAGING);
            graphics.drawImage(image, (SEAL_SIZE - width) / 2, (SEAL_SIZE - height) / 2, null);
        } finally {
            graphics.dispose();
        }
        return new ImportedImage(result, initialThreshold(source));
    }

    /** Use 90% of the original image's mean gray on white, excluding padding added by the editor. */
    private static int initialThreshold(BufferedImage source) {
        int[] row = new int[source.getWidth()];
        long sum = 0;
        for (int y = 0; y < source.getHeight(); y++) {
            source.getRGB(0, y, row.length, 1, row, 0, row.length);
            for (int color : row) sum += 255 * 255 - coverage(color, false);
        }
        double mean = sum / (255.0 * row.length * source.getHeight());
        return Math.max(1, (int) Math.round(mean * 0.9));
    }

    private static int coverage(int color, boolean invert) {
        int luma = (299 * (color >> 16 & 255) + 587 * (color >> 8 & 255) + 114 * (color & 255) + 500) / 1000;
        return (color >>> 24) * (invert ? luma : 255 - luma);
    }

    /** Invert luminance before compositing over white, so transparent pixels always stay blank. */
    static BitSet threshold(BufferedImage image, int threshold, boolean invert) {
        BitSet result = new BitSet(SEAL_BITS);
        for (int i = 0; i < SEAL_BITS; i++) {
            int color = image.getRGB(i % SEAL_SIZE, i / SEAL_SIZE);
            if (coverage(color, invert) > (255 - threshold) * 255) result.set(i);
        }
        return result;
    }

    /**
     * Sample exactly {@code count} distinct cells without shuffling an index array.
     * Test against the original mask so holes cannot propagate within one pass.
     */
    static BitSet weathered(BitSet source, int count) {
        BitSet result = (BitSet) source.clone();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; count > 0 && i < SEAL_BITS; i++) {
            if (random.nextInt(SEAL_BITS - i) >= count) continue;
            count--;
            if (!source.get(i)) continue;
            int x = i % SEAL_SIZE, y = i / SEAL_SIZE;
            int ink = 0;
            // Outside the canvas is uninked paper. Exclude the centre from the eight neighbours.
            for (int row = Math.max(0, y - 1); row <= Math.min(SEAL_SIZE - 1, y + 1); row++) {
                for (int col = Math.max(0, x - 1); col <= Math.min(SEAL_SIZE - 1, x + 1); col++) {
                    int neighbour = row * SEAL_SIZE + col;
                    if (neighbour != i && source.get(neighbour)) ink++;
                }
            }
            if (ink >= 3 && 8 - ink >= 3) result.clear(i);
        }
        return result;
    }
}
