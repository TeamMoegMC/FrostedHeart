package com.teammoeg.frostedheart.content.world;

import java.util.function.Supplier;
import java.util.Random;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * All templates share one site layout. Weight controls the relative share of sites.
 * Radii and inclusive heights are in blocks. Secondary ore chance is 1 / secondaryRarity.
 * The dedicated marker must have the primary ore's appearance and drops.
 */
public record OreSeam(String id, Supplier<Block> marker,
                      Supplier<? extends Block> primaryOre, Supplier<? extends Block> secondaryOre,
                      long salt, int weight, int majorRadius, int minorRadius,
                      int minY, int maxY, int innerThickness, int secondaryRarity) {
    // Calibrated for a mean nearest-neighbor distance of approximately 2000 blocks.
    static final int CELL_SIZE = 2672;
    static final int MARGIN = 500;

    public OreSeam {
        if (weight < 1 || minorRadius < 1 || majorRadius < minorRadius
                || majorRadius > MARGIN || minY > maxY
                || secondaryRarity < 3 || innerThickness < 1 || innerThickness > 4)
            throw new IllegalArgumentException("Invalid ore seam parameters for " + id);
    }

    /** Resolve mod ores only after block registration has finished. */
    public Block primary() { return primaryOre.get(); }
    public Block secondary() { return secondaryOre.get(); }

    /** A site is independent of the template list and of chunk generation order. */
    record Site(int x, int z, long seed) {
        OreSeam select(List<OreSeam> templates) {
            long total = 0;
            for (var template : templates) total += template.weight;
            long draw = new SplittableRandom(seed).nextLong(total);
            for (var template : templates) {
                draw -= template.weight;
                if (draw < 0) return template;
            }
            throw new IllegalStateException("Missing ore seam template");
        }
    }

    /** Opposite margins give adjacent cells a minimum center separation of 1000 blocks. */
    static Site site(long seed, int gx, int gz) {
        var random = new SplittableRandom(seed + gx * 341873128712L + gz * 132897987541L + 0x741be91L);
        int width = CELL_SIZE - 2 * MARGIN;
        return new Site(gx * CELL_SIZE + MARGIN + random.nextInt(width),
                gz * CELL_SIZE + MARGIN + random.nextInt(width), random.nextLong());
    }

    /** All POIs of a lens share this cell key in the town reserve ledger. */
    public static ChunkPos reserveKey(BlockPos marker) {
        return new ChunkPos(Math.floorDiv(marker.getX(), CELL_SIZE), Math.floorDiv(marker.getZ(), CELL_SIZE));
    }

    /** Horizontal offset from the observer to a planned seam center, in blocks. */
    public record Bearing(int dx, int dz) {
        public double distance() {
            return Math.hypot(dx, dz);
        }
    }

    /** Query the same cells as world generation without loading or generating any chunks. */
    public static Optional<Bearing> nearest(long seed, int x, int z, int range) {
        Bearing best = null;
        long limit = (long) range * range;
        for (int gx = Math.floorDiv(x - range, CELL_SIZE); gx <= Math.floorDiv(x + range, CELL_SIZE); gx++) {
            for (int gz = Math.floorDiv(z - range, CELL_SIZE); gz <= Math.floorDiv(z + range, CELL_SIZE); gz++) {
                Site site = site(seed, gx, gz);
                int dx = site.x - x, dz = site.z - z;
                long squared = (long) dx * dx + (long) dz * dz;
                if (squared <= limit) {
                    best = new Bearing(dx, dz);
                    limit = squared - 1;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    /** Chunk-aligned cells contain the entire lens, so no neighbor chunk needs loading. */
    public static boolean place(long seed, ChunkAccess chunk, List<OreSeam> templates) {
        if (templates.isEmpty()) return false;
        var bounds = chunk.getPos();
        int x0 = bounds.getMinBlockX(), z0 = bounds.getMinBlockZ();
        var site = site(seed, Math.floorDiv(x0, CELL_SIZE), Math.floorDiv(z0, CELL_SIZE));
        int distance = Math.max(Math.abs(x0 + 8 - site.x), Math.abs(z0 + 8 - site.z));
        if (distance > MARGIN + 8) return false;
        var seam = site.select(templates);
        return distance <= seam.majorRadius + 8 && seam.write(chunk, x0, z0, site);
    }

    private boolean write(ChunkAccess chunk, int x0, int z0, Site site) {
        int cx = site.x, cz = site.z;
        var random = new Random(site.seed ^ salt);
        int cy = minY + random.nextInt(maxY - minY + 1);
        double angle = random.nextDouble() * Math.PI;
        double cos = Math.cos(angle), sin = Math.sin(angle);
        random.setSeed(random.nextLong() ^ x0 * 73428767L ^ z0 * 912931L);
        Block primary = primary(), secondary = secondary();
        var pos = new BlockPos.MutableBlockPos();
        BlockPos anchor = null;
        int count = 0;
        for (int x = x0; x < x0 + 16; x++) {
            for (int z = z0; z < z0 + 16; z++) {
                double u = ((x - cx) * cos + (z - cz) * sin) / majorRadius;
                double v = ((z - cz) * cos - (x - cx) * sin) / minorRadius;
                double radius = u * u + v * v;
                if (radius > 1) continue;
                int y = cy + (int) Math.round(6 * u + 2 * Math.sin(5 * v));
                int thickness = radius < .45 ? innerThickness : 1;
                for (int i = 0; i < thickness; i++) {
                    pos.set(x, y + i, z);
                    var state = chunk.getBlockState(pos);
                    if (!state.is(BlockTags.BASE_STONE_OVERWORLD) || state.hasBlockEntity()
                            || !state.getFluidState().isEmpty()) continue;
                    // Reserve one stone for the POI. Write each eligible position exactly once.
                    BlockPos target = pos;
                    if (random.nextInt(++count) == 0) {
                        target = anchor;
                        anchor = pos.immutable();
                        if (target == null) continue;
                    }
                    var ore = random.nextInt(secondaryRarity) == 0 ? secondary : primary;
                    chunk.setBlockState(target, ore.defaultBlockState(), false);
                }
            }
        }
        if (anchor != null)
            chunk.setBlockState(anchor, marker.get().defaultBlockState(), false);
        return anchor != null;
    }
}
