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

package com.teammoeg.frostedheart.content.climate.render.fog;

/**
 * Plain-Java math twin of the GPU nested world-anchored far-field snowfall shells in snow_far_cull.glsl,
 * snow_far_generate.glsl, snow_far_compact.glsl and snow_far_draw.glsl.
 * Beyond the near periodic flake box (halfSide), three nested cubic shells extend falling snow out to
 * min(8 * halfSide, fogFroxelRange, visibilityCutoff), using 8/16/32-block world cells for boxSide > 28 and
 * 4/8/16-block cells for compact cold-blizzard tiers (boxSide <= 28). Shell weights form an exact partition of unity
 * with the near box's edge fade and 15% complementary inter-shell crossfades. All shells preserve true physical flake
 * size (radiusScale = 1.0) so flakes match near snow 1:1 at the seam and shrink naturally with perspective down to
 * crisp sub-pixel streaks, with gentle per-shell cluster-energy caps preventing opaque distant confetti. World drift is
 * tracked in double precision modulo MAX_CELL_SIZE (32 blocks, an exact multiple of all cell sizes) with integer cell
 * carries so flake identities and world positions stay exact across wraps and far from the world origin.
 * Plain Java with no client types so GameTests can verify every formula directly.
 */
public final class SnowFarField {
    /**
     * Number of nested far-field shells around the near flake box.
     */
    public static final int SHELL_COUNT = 3;
    public static final int CELL_SIZE_COMPACT_0 = 4;
    public static final int CELL_SIZE_0 = 8;
    public static final int CELL_SIZE_1 = 16;
    public static final int CELL_SIZE_2 = 32;
    /**
     * Largest world cell side in blocks, evenly divisible by every shell cell size (4, 8, 16, 32).
     */
    public static final int MAX_CELL_SIZE = CELL_SIZE_2;
    /**
     * Near box side threshold at or below which compact 4/8/16-block cells keep cold-blizzard far snow dense.
     */
    public static final double COMPACT_CELL_BOX_SIDE = 28.0;
    /**
     * World cell side in blocks for each nested shell in standard (boxSide > 28) and compact (boxSide <= 28) modes.
     */
    public static final int[] CELL_SIZES = {CELL_SIZE_0, CELL_SIZE_1, CELL_SIZE_2};
    public static final int[] COMPACT_CELL_SIZES = {CELL_SIZE_COMPACT_0, CELL_SIZE_0, CELL_SIZE_1};
    /**
     * Maximum deterministic flakes expanded per cell-batch point in snow_far_generate.glsl.
     */
    public static final int BATCH_SIZE = 32;
    /**
     * Maximum batch points emitted for one surviving cell in snow_far_cull.glsl (5-bit batch field 0..31).
     */
    public static final int MAX_BATCHES_PER_CELL = 32;
    /**
     * Maximum flakes generated inside one world cell (BATCH_SIZE * MAX_BATCHES_PER_CELL).
     */
    public static final int MAX_FLAKES_PER_CELL = BATCH_SIZE * MAX_BATCHES_PER_CELL;
    /**
     * Transform feedback capacity in packed uint cell-batch keys emitted by Pass 1 across wind and vertical streams.
     */
    public static final int CELL_TF_CAPACITY = 65536;
    /**
     * Dimensions of farGenerateFramebuffer's 2D batch-tile atlas: each surviving 32-flake cell batch rasterizes into
     * an 8x4 tile (100% 2x2 pixel-quad utilization, zero wasted helper lanes), arranged TILES_PER_ROW across so
     * STRIP_ATLAS_STRIPS matches CELL_TF_CAPACITY with 1-to-1 non-overlapping mapping.
     */
    public static final int STRIP_ATLAS_WIDTH = 1024;
    public static final int STRIP_ATLAS_HEIGHT = 2048;
    public static final int BATCH_TILE_WIDTH = 8;
    public static final int BATCH_TILE_HEIGHT = 4;
    public static final int TILES_PER_ROW = STRIP_ATLAS_WIDTH / BATCH_TILE_WIDTH;
    public static final int STRIP_ATLAS_STRIPS = TILES_PER_ROW * (STRIP_ATLAS_HEIGHT / BATCH_TILE_HEIGHT);
    /**
     * Bit packing constants for Pass 2B's 1-uint visible texel coordinate (y << TEXEL_Y_SHIFT) | x.
     */
    public static final int TEXEL_Y_SHIFT = 10;
    public static final int TEXEL_X_MASK = STRIP_ATLAS_WIDTH - 1;
    public static final int TEXEL_Y_MASK = STRIP_ATLAS_HEIGHT - 1;
    /**
     * Transform feedback capacity in 1-uint visible far-flake texel entries emitted by Pass 2B, also used as the
     * visible pure-dot SSBO capacity on the OpenGL 4.3+ compute fast path.
     */
    public static final int VISIBLE_TF_CAPACITY = 524288;
    /**
     * OpenGL 4.3+ compute fast-path workgroup sizes, SSBO capacities, indirect control buffer offsets and bit-packing
     * constants shared by snow_far_cull.comp, snow_far_generate.comp and snow_far_draw_indirect.glsl.
     */
    public static final int COMPUTE_CULL_GROUP_SIZE = 64;
    public static final int COMPUTE_BATCHES_PER_GROUP = 2;
    public static final int COMPUTE_GENERATE_GROUP_SIZE = BATCH_SIZE * COMPUTE_BATCHES_PER_GROUP;
    public static final int COMPUTE_SHAPE_CAPACITY = 131072;
    public static final int COMPUTE_FLAKE_RECORD_BYTES = 32;
    public static final int COMPUTE_QUAD_VERTICES = 6;
    public static final int COMPUTE_CONTROL_INTS = 24;
    public static final long COMPUTE_DISPATCH_INDIRECT_OFFSET = 0L;
    public static final long COMPUTE_DOT_DRAW_OFFSET = 16L;
    public static final long COMPUTE_SHAPE_DRAW_OFFSET = 32L;
    public static final long COMPUTE_BEHIND_DOT_DRAW_OFFSET = 48L;
    public static final long COMPUTE_BEHIND_SHAPE_DRAW_OFFSET = 64L;
    public static final int COMPUTE_SHAPE_WEIGHT_MAX = 1023;
    public static final int COMPUTE_SHAPE_WEIGHT_SHIFT = 16;
    public static final int COMPUTE_SHAPE_INDEX_SHIFT = 26;
    public static final int COMPUTE_SHAPE_INDEX_MASK = 0x3F;
    public static final double COMPUTE_MIN_SHAPE_WEIGHT = 0.5 / COMPUTE_SHAPE_WEIGHT_MAX;
    /**
     * 16x16 and 64x64 Hi-Z depth tile pyramid constants shared by snow_depth_tiles.fsh, snow_far_cull.glsl,
     * snow_far_generate.glsl, snow_far_draw.glsl and snow_flakes_draw.glsl.
     */
    public static final int DEPTH_TILE_SHIFT = 4;
    public static final int DEPTH_TILE_SIZE = 1 << DEPTH_TILE_SHIFT;
    public static final int COARSE_DEPTH_TILE_SHIFT = 6;
    public static final int COARSE_DEPTH_TILE_SIZE = 1 << COARSE_DEPTH_TILE_SHIFT;
    public static final int DEPTH_TILE_MAX_COUNT = 8;
    public static final int CULL_DEPTH_TILE_MAX_COUNT = 128;
    public static final double DEPTH_CULL_MARGIN = 1.0e-5;
    /**
     * Drift stream constants packed into bit 31 of Pass 1's uint cell-batch key.
     */
    public static final int DRIFT_STREAM_WIND = 0;
    public static final int DRIFT_STREAM_VERTICAL = 1;
    /**
     * Number of sample points per horizontal axis used by Pass 1 to test a cell against FogCavityMap for the vertical
     * braked-cavity stream (early-exiting on the first braked column).
     */
    public static final int CAVITY_CULL_SAMPLES = 6;
    /**
     * Bias added to signed local cell offsets (-128..127) when packing a cell-batch key into one 32-bit uint.
     */
    public static final int CELL_COORD_BIAS = 128;
    /**
     * Stride packing shapeIndex (0..47) above dotAlpha (0..1) inside farDrawGeom0.w.
     */
    public static final double DRAW_SHAPE_STRIDE = 2.0;
    /**
     * Complementary crossfade share across inter-shell boundaries and the outer range cutoff.
     */
    public static final double INTER_SHELL_FADE_SHARE = 0.15;
    /**
     * Half-extent in blocks of the 3D SnowField cube used for far shelter before crossing over to FarHeights.
     */
    public static final double FIELD_RADIUS = SnowField.DEFAULT_SIZE * 0.5;
    /**
     * Width in blocks (56..64) over which far shelter blends from 3D SnowField to 2D FarHeights.
     */
    public static final double FIELD_CROSSFADE_WIDTH = 8.0;
    /**
     * Optical depth threshold (~ln(512)) past which open-air fog hides far flakes below LEAST_ALPHA.
     */
    public static final double VISIBILITY_CUTOFF_OPTICAL_DEPTH = 6.24;
    /**
     * Extra range margin in blocks added to the visibility cutoff while the camera stands under shelter so snow
     * outside distant cave mouths, archways and windows remains visible through clear interior air.
     */
    public static final double SHELTERED_EYE_RANGE_MARGIN = 64.0;
    /**
     * Exact LCM period in seconds for far-flake harmonic flutter (harmonics 2, 3, 4 -> periods 3.0, 2.0, 1.5 s) so
     * wrapping the flutter clock modulo this cycle never pops any flake phase.
     */
    public static final double FLUTTER_CYCLE_SECONDS = 6.0;
    /**
     * Displacement scale in seconds applied to the 1-tap Shell 0 SnowTurbulence vector.
     */
    public static final double TURBULENCE_DISP_SECONDS = 0.35;
    /**
     * Maximum Shell 0 turbulence displacement scale in blocks before multiplying by the unit-RMS turbulence sample.
     */
    public static final double TURBULENCE_MAX_DISP = 1.5;
    /**
     * Conservative peak multiplier for the unit-RMS baked SnowTurbulence vector used in culling and streak bounds.
     */
    public static final double TURBULENCE_PEAK_FACTOR = 4.5;
    /**
     * Base conservative padding in blocks around each cell AABB for flutter and cavity swirl.
     */
    public static final double CELL_BASE_PAD = 1.0;
    /**
     * Target frustum flake budget per shell before ground and shelter culling, giving Shell 0 near-1:1 physical flake
     * parity even at the blizzard cap while keeping outer shells dense across open views and cave mouths.
     */
    public static final double[] SHELL_FLAKE_BUDGETS = {196608.0, 114688.0, 65536.0};
    /**
     * Per-shell cap on cluster opacity boost so distant sub-pixel shells recover missing snow curtain extinction
     * without inflating physical flake size (radiusScale stays 1.0).
     */
    public static final double[] MAX_CLUSTER_ENERGIES = {1.5, 4.5, 6.0};
    /**
     * Soft peak-opacity ceiling applied only to cluster-boosted sub-pixel flakes so higher outer-shell clusterEnergy
     * restores distant curtain density without turning resolved clumps or distant specks into opaque foreground dots.
     */
    public static final double CLUSTER_ALPHA_CAP = 0.60;
    /**
     * Camera-orientation-invariant share of a cubic shell annulus visible inside a typical frustum.
     */
    public static final double ESTIMATED_FRUSTUM_SHARE = 0.18;
    /**
     * Cluster energy threshold above which Beer-Lambert soft saturation (1 - exp(-x)) prevents hard alpha clipping.
     */
    public static final double CLUSTER_SATURATION_THRESHOLD = 1.0001;
    /**
     * Sprite projection constants matching snow_flakes_draw.glsl and snow_far_draw.glsl.
     */
    public static final double NEAREST_W = 0.05;
    public static final double LEAST_RADIUS_PIXELS = 0.75;
    public static final double SPRITE_REACH = 1.5;
    public static final double PROFILE_INNER = 0.5;
    public static final double PROFILE_OUTER = 1.5;
    public static final double LEAST_ALPHA = 1.0 / 512.0;
    /**
     * Conservative per-channel visible contrast floor after fog attenuation (1 / 2048, under 1/8 of an 8-bit step),
     * matching FAR_VISIBLE_CONTRAST_THRESHOLD in snow_far_generate.comp and snow_far_generate.glsl.
     */
    public static final double VISIBLE_CONTRAST_THRESHOLD = 0.25 * LEAST_ALPHA;

    private SnowFarField() {
    }

    /**
     * World cell side in blocks for the given shell and active near boxSide: 4/8/16 on compact adaptive tiers
     * (boxSide <= 28) and 8/16/32 on full boxes (boxSide > 28).
     */
    public static int cellSize(int shell, double boxSide) {
        int clamped = Math.max(0, Math.min(SHELL_COUNT - 1, shell));
        return boxSide <= COMPACT_CELL_BOX_SIDE ? COMPACT_CELL_SIZES[clamped] : CELL_SIZES[clamped];
    }

    /**
     * Outer Chebyshev range in blocks covered by the far-field shells, clamped by 8 * halfSide, fogFroxelRange and the
     * fog visibility cutoff. Returns 0 when the near box already reaches past the effective visibility range.
     */
    public static double maxRange(double boxSide, double froxelRange, double eyeExtinction, boolean eyeSheltered) {
        return maxRange(boxSide, froxelRange, eyeExtinction, eyeSheltered, SHELL_COUNT);
    }

    /**
     * Outer Chebyshev range in blocks covered by at most maxShells nested far-field shells, clamped by
     * (1 << clampedShells) * halfSide, fogFroxelRange, and the fog visibility cutoff.
     */
    public static double maxRange(double boxSide, double froxelRange, double eyeExtinction, boolean eyeSheltered,
            int maxShells) {
        if (!(boxSide > 0.0) || !Double.isFinite(boxSide) || !(froxelRange > 0.0) || !Double.isFinite(froxelRange)
                || maxShells <= 0) {
            return 0.0;
        }
        int clampedShells = Math.min(SHELL_COUNT, maxShells);
        double halfSide = 0.5 * boxSide;
        double shellReach = (1 << clampedShells) * halfSide;
        double range = Math.min(shellReach, froxelRange);
        if (eyeExtinction > 0.0 && Double.isFinite(eyeExtinction)) {
            double visibilityCutoff = VISIBILITY_CUTOFF_OPTICAL_DEPTH / eyeExtinction
                    + (eyeSheltered ? SHELTERED_EYE_RANGE_MARGIN : 0.0);
            range = Math.min(range, visibilityCutoff);
        }
        if (!(range > halfSide)) {
            return 0.0;
        }
        return range;
    }

    /**
     * Inner Chebyshev distance in blocks where the given shell's weight begins rising above zero.
     */
    public static double shellInnerBound(int shell, double halfSide, double edgeFade) {
        if (shell <= 0) {
            return Math.max(0.0, halfSide - edgeFade);
        }
        if (shell == 1) {
            return 2.0 * halfSide * (1.0 - INTER_SHELL_FADE_SHARE);
        }
        return 4.0 * halfSide * (1.0 - INTER_SHELL_FADE_SHARE);
    }

    /**
     * Outer Chebyshev distance in blocks where the given shell's weight reaches zero, clamped to maxRange.
     */
    public static double shellOuterBound(int shell, double halfSide, double maxRange) {
        if (!(maxRange > halfSide)) {
            return 0.0;
        }
        double nominalOuter;
        if (shell <= 0) {
            nominalOuter = 2.0 * halfSide;
        } else if (shell == 1) {
            nominalOuter = 4.0 * halfSide;
        } else {
            nominalOuter = 8.0 * halfSide;
        }
        return Math.min(nominalOuter, maxRange);
    }

    /**
     * Whether the given shell spans a positive range inside maxRange and should run Pass 1 and Pass 2.
     */
    public static boolean isShellActive(int shell, double halfSide, double edgeFade, double maxRange) {
        return isShellActive(shell, halfSide, edgeFade, maxRange, SHELL_COUNT);
    }

    /**
     * Whether the given shell is within maxShells and spans a positive range inside maxRange.
     */
    public static boolean isShellActive(int shell, double halfSide, double edgeFade, double maxRange, int maxShells) {
        int clampedShells = Math.max(0, Math.min(SHELL_COUNT, maxShells));
        if (shell < 0 || shell >= clampedShells || !(maxRange > halfSide)) {
            return false;
        }
        return shellOuterBound(shell, halfSide, maxRange) > shellInnerBound(shell, halfSide, edgeFade);
    }

    /**
     * Near-box Chebyshev fade weight matching snowBoxWeight in snow_flake_look.fsh.
     */
    public static double nearBoxWeight(double boxDistance, double halfSide, double edgeFade) {
        return 1.0 - smoothstep(halfSide - edgeFade, halfSide, boxDistance);
    }

    /**
     * Smooth outer fade weight across the last INTER_SHELL_FADE_SHARE of maxRange, held at 1 inside halfSide so the
     * near-to-far seam always partitions unity cleanly.
     */
    public static double outerFadeWeight(double boxDistance, double halfSide, double maxRange) {
        if (!(maxRange > halfSide)) {
            return 0.0;
        }
        double fadeStart = Math.max(halfSide, maxRange * (1.0 - INTER_SHELL_FADE_SHARE));
        return 1.0 - smoothstep(fadeStart, maxRange, boxDistance);
    }

    /**
     * Shell blend weight at Chebyshev distance boxDistance from the camera, matching farShellWeight in
     * snow_far_generate.glsl. For all boxDistance up to max(halfSide, maxRange * (1 - INTER_SHELL_FADE_SHARE)),
     * nearBoxWeight + shellWeight(0) + shellWeight(1) + shellWeight(2) equals 1 identically.
     */
    public static double shellWeight(int shell, double boxDistance, double halfSide, double edgeFade, double maxRange) {
        return shellWeight(shell, boxDistance, halfSide, edgeFade, maxRange, SHELL_COUNT);
    }

    /**
     * Shell blend weight for at most maxShells active shells, keeping nearBoxWeight plus the active shell weights
     * identically equal to 1 up to max(halfSide, maxRange * (1 - INTER_SHELL_FADE_SHARE)) with a single outer fade.
     */
    public static double shellWeight(int shell, double boxDistance, double halfSide, double edgeFade, double maxRange,
            int maxShells) {
        int clampedShells = Math.max(0, Math.min(SHELL_COUNT, maxShells));
        if (shell < 0 || shell >= clampedShells || !(maxRange > halfSide)) {
            return 0.0;
        }
        double u0 = smoothstep(halfSide - edgeFade, halfSide, boxDistance);
        double r1 = 2.0 * halfSide;
        double u1 = smoothstep(r1 * (1.0 - INTER_SHELL_FADE_SHARE), r1, boxDistance);
        double r2 = 4.0 * halfSide;
        double u2 = smoothstep(r2 * (1.0 - INTER_SHELL_FADE_SHARE), r2, boxDistance);
        double outer = outerFadeWeight(boxDistance, halfSide, maxRange);
        if (shell == 0) {
            return clampedShells == 1 ? u0 * outer : u0 * (1.0 - u1) * outer;
        }
        if (shell == 1) {
            return clampedShells == 2 ? u1 * outer : u1 * (1.0 - u2) * outer;
        }
        return u2 * outer;
    }

    /**
     * Smooth fade of Shell 0's 1-tap SnowTurbulence displacement, full across the near-box seam and reaching 0 at
     * 2 * halfSide where Shell 1 takes over.
     */
    public static double shell0TurbulenceFade(double boxDistance, double halfSide) {
        return 1.0 - smoothstep(halfSide, 2.0 * halfSide, boxDistance);
    }

    /**
     * Conservative half-extent in cells along each axis needed to cover [-shellOuter, +shellOuter] with cellPad.
     */
    public static int gridHalf(double shellOuter, int cellSize, double cellPad) {
        if (!(shellOuter > 0.0) || cellSize <= 0) {
            return 0;
        }
        int needed = (int) Math.ceil((shellOuter + Math.max(0.0, cellPad)) / cellSize) + 1;
        return Math.max(1, Math.min(CELL_COORD_BIAS - 2, needed));
    }

    /**
     * Conservative flutter and cavity-swirl displacement bound in blocks around a far-field cell.
     */
    public static double cellFlutterPad(double flutterRadius, double cavitySwirl) {
        return Math.max(0.0, flutterRadius + Math.max(0.0, cavitySwirl))
                * SnowFlakes.LARGEST_FLUTTER_RADIUS_SHARE;
    }

    /**
     * Conservative peak Shell 0 turbulence displacement bound in blocks for the given shell and drift stream, which is
     * nonzero only for the wind-advected stream in Shell 0.
     */
    public static double cellTurbulenceMaxPad(int shell, int driftStream, double turbulenceStrength) {
        if (shell != 0 || driftStream != DRIFT_STREAM_WIND || !(turbulenceStrength > 0.0)
                || !Double.isFinite(turbulenceStrength)) {
            return 0.0;
        }
        return TURBULENCE_PEAK_FACTOR * Math.min(TURBULENCE_MAX_DISP, TURBULENCE_DISP_SECONDS * turbulenceStrength);
    }

    /**
     * Conservative padding in blocks around a cell whose closest unpadded point lies at Chebyshev distance
     * minUnpaddedBoxDistance from the camera, exploiting monotonicity of shell0TurbulenceFade.
     */
    public static double cellPadAtDistance(int shell, int driftStream, double minUnpaddedBoxDistance, double halfSide,
            double flutterRadius, double cavitySwirl, double turbulenceStrength) {
        double flutterPad = cellFlutterPad(flutterRadius, cavitySwirl);
        double turbMaxPad = cellTurbulenceMaxPad(shell, driftStream, turbulenceStrength);
        double turbPad = turbMaxPad > 0.0 ? turbMaxPad * shell0TurbulenceFade(minUnpaddedBoxDistance, halfSide) : 0.0;
        return Math.max(CELL_BASE_PAD, flutterPad + turbPad);
    }

    /**
     * Worst-case conservative padding in blocks around a wind-stream cell at the near-to-far seam.
     */
    public static double cellPad(int shell, double flutterRadius, double cavitySwirl, double turbulenceStrength) {
        double flutterPad = cellFlutterPad(flutterRadius, cavitySwirl);
        double turbPad = cellTurbulenceMaxPad(shell, DRIFT_STREAM_WIND, turbulenceStrength);
        return Math.max(CELL_BASE_PAD, flutterPad + turbPad);
    }

    /**
     * Packs a surviving cell offset (-128..127 per axis), shell index (0..2), batch index (0..31) and drift stream
     * (0 = wind, 1 = vertical) into one 32-bit unsigned int key matching snow_far_cull.glsl and snow_far_generate.glsl.
     */
    public static int packCellBatchKey(int localX, int localY, int localZ, int shell, int batchIndex, int driftStream) {
        int px = (localX + CELL_COORD_BIAS) & 0xFF;
        int py = (localY + CELL_COORD_BIAS) & 0xFF;
        int pz = (localZ + CELL_COORD_BIAS) & 0xFF;
        int ps = shell & 0x3;
        int pb = batchIndex & 0x1F;
        int pd = driftStream & 0x1;
        return px | (py << 8) | (pz << 16) | (ps << 24) | (pb << 26) | (pd << 31);
    }

    public static int packCellBatchKey(int localX, int localY, int localZ, int shell, int batchIndex) {
        return packCellBatchKey(localX, localY, localZ, shell, batchIndex, DRIFT_STREAM_WIND);
    }

    public static int unpackLocalX(int key) {
        return (key & 0xFF) - CELL_COORD_BIAS;
    }

    public static int unpackLocalY(int key) {
        return ((key >>> 8) & 0xFF) - CELL_COORD_BIAS;
    }

    public static int unpackLocalZ(int key) {
        return ((key >>> 16) & 0xFF) - CELL_COORD_BIAS;
    }

    public static int unpackShell(int key) {
        return (key >>> 24) & 0x3;
    }

    public static int unpackBatchIndex(int key) {
        return (key >>> 26) & 0x1F;
    }

    public static int unpackDriftStream(int key) {
        return (key >>> 31) & 0x1;
    }

    /**
     * Packs a strip-atlas texel coordinate (x in 0..1023, y in 0..2047) into one 32-bit unsigned int matching
     * snow_far_compact.glsl and snow_far_draw.glsl.
     */
    public static int packVisibleTexel(int x, int y) {
        return (x & TEXEL_X_MASK) | ((y & TEXEL_Y_MASK) << TEXEL_Y_SHIFT);
    }

    public static int unpackVisibleTexelX(int packed) {
        return packed & TEXEL_X_MASK;
    }

    public static int unpackVisibleTexelY(int packed) {
        return (packed >>> TEXEL_Y_SHIFT) & TEXEL_Y_MASK;
    }

    /**
     * Number of Pass 1 compute workgroups required to test cellCount cells in snow_far_cull.comp.
     */
    public static int computeCullGroupCount(int cellCount) {
        if (cellCount <= 0) {
            return 0;
        }
        return (cellCount + COMPUTE_CULL_GROUP_SIZE - 1) / COMPUTE_CULL_GROUP_SIZE;
    }

    /**
     * Number of Pass 2 compute workgroups needed for totalBatches surviving cell batches in snow_far_generate.comp,
     * capped at CELL_TF_CAPACITY so dispatchGroupsX never exceeds 32768 (within OpenGL 4.3's 65535 minimum limit).
     */
    public static int computeGenerateGroupCount(int totalBatches) {
        if (totalBatches <= 0) {
            return 0;
        }
        int capped = Math.min(totalBatches, CELL_TF_CAPACITY);
        return (capped + COMPUTE_BATCHES_PER_GROUP - 1) / COMPUTE_BATCHES_PER_GROUP;
    }

    /**
     * Packs an IEEE 754 half-float dotAlpha bit pattern (bits 0..15), a 10-bit normalized shapeWeight (bits 16..25)
     * and a 6-bit crystal shapeIndex (bits 26..31) into one uint matching snow_far_generate.comp and
     * snow_far_draw_indirect.glsl.
     */
    public static int packShapeMeta(int halfDotAlphaBits, double shapeWeight, int shapeIndex) {
        int lowHalf = halfDotAlphaBits & 0xFFFF;
        int quantizedWeight = (int) Math.round(clampUnit(shapeWeight) * COMPUTE_SHAPE_WEIGHT_MAX);
        int clampedShape = Math.max(0, Math.min(COMPUTE_SHAPE_INDEX_MASK, shapeIndex));
        return lowHalf | ((quantizedWeight & COMPUTE_SHAPE_WEIGHT_MAX) << COMPUTE_SHAPE_WEIGHT_SHIFT)
                | ((clampedShape & COMPUTE_SHAPE_INDEX_MASK) << COMPUTE_SHAPE_INDEX_SHIFT);
    }

    public static int unpackShapeDotAlphaBits(int packed) {
        return packed & 0xFFFF;
    }

    public static double unpackShapeWeight(int packed) {
        return ((packed >>> COMPUTE_SHAPE_WEIGHT_SHIFT) & COMPUTE_SHAPE_WEIGHT_MAX)
                / (double) COMPUTE_SHAPE_WEIGHT_MAX;
    }

    public static int unpackShapeIndex(int packed) {
        return (packed >>> COMPUTE_SHAPE_INDEX_SHIFT) & COMPUTE_SHAPE_INDEX_MASK;
    }

    /**
     * Quarter-resolution intermediate Hi-Z dimension (ceil(source / 4)), at least 1.
     */
    public static int depthQuarterDimension(int sourceDimension) {
        return Math.max(1, (sourceDimension + 3) / 4);
    }

    /**
     * Final 16x16 Hi-Z tile dimension (ceil(source / 16)), at least 1.
     */
    public static int depthTileDimension(int sourceDimension) {
        return Math.max(1, (sourceDimension + DEPTH_TILE_SIZE - 1) / DEPTH_TILE_SIZE);
    }

    /**
     * Coarse 64x64 Hi-Z tile dimension (ceil(source / 64)) for Pass 1 cell culling, at least 1.
     */
    public static int depthCoarseDimension(int sourceDimension) {
        return Math.max(1, (sourceDimension + COARSE_DEPTH_TILE_SIZE - 1) / COARSE_DEPTH_TILE_SIZE);
    }

    /**
     * Partition-of-unity crossfade weight between the wind-advected open-air drift stream (0) and the purely vertical
     * braked-cavity drift stream (1), matching snow_far_generate.glsl.
     */
    public static double driftStreamWeight(int driftStream, boolean hasCavityMap, double cavityOpen) {
        if (!hasCavityMap) {
            return driftStream == DRIFT_STREAM_WIND ? 1.0 : 0.0;
        }
        double clampedOpen = clampUnit(cavityOpen);
        return driftStream == DRIFT_STREAM_WIND ? clampedOpen : 1.0 - clampedOpen;
    }

    /**
     * Downward advection speed in blocks per second for the vertical braked-cavity drift stream, matching near-field
     * cavity downdraft at CAVITY_WIND_FLOOR.
     */
    public static double cavityVerticalFallSpeed(double flakeFallSpeed, double windSpeed, double cavityDowndraft) {
        double base = flakeFallSpeed > 0.0 && Double.isFinite(flakeFallSpeed) ? flakeFallSpeed : 0.0;
        double downdraft = 0.0;
        if (windSpeed > SnowLee.MINIMUM_WIND_SPEED && Double.isFinite(windSpeed) && cavityDowndraft > 0.0
                && Double.isFinite(cavityDowndraft)) {
            downdraft = windSpeed * Math.min(1.0, cavityDowndraft) * (1.0 - SnowLee.CAVITY_WIND_FLOOR);
        }
        return base + downdraft;
    }

    /**
     * Conservative shell-annulus exclusion test matching snow_far_cull.glsl: returns true only when every point inside
     * the padded cell AABB lies strictly inside shellInner or strictly outside shellOuter in Chebyshev distance.
     */
    public static boolean isCellOutsideShellAnnulus(double cellMinX, double cellMinY, double cellMinZ,
            double cellSize, double cellPad, double shellInner, double shellOuter) {
        double pad = Math.max(0.0, cellPad);
        double minX = cellMinX - pad;
        double minY = cellMinY - pad;
        double minZ = cellMinZ - pad;
        double maxX = cellMinX + cellSize + pad;
        double maxY = cellMinY + cellSize + pad;
        double maxZ = cellMinZ + cellSize + pad;
        double farthestX = Math.max(Math.abs(minX), Math.abs(maxX));
        double farthestY = Math.max(Math.abs(minY), Math.abs(maxY));
        double farthestZ = Math.max(Math.abs(minZ), Math.abs(maxZ));
        double maxBoxDist = Math.max(farthestX, Math.max(farthestY, farthestZ));
        if (maxBoxDist <= shellInner) {
            return true;
        }
        double nearestX = Math.abs(clampRange(0.0, minX, maxX));
        double nearestY = Math.abs(clampRange(0.0, minY, maxY));
        double nearestZ = Math.abs(clampRange(0.0, minZ, maxZ));
        double minBoxDist = Math.max(nearestX, Math.max(nearestY, nearestZ));
        return minBoxDist >= shellOuter;
    }

    /**
     * Computes true-perspective LOD parameters for one shell: keeps radiusScale at 1.0 so far flakes match near snow
     * 1:1 in physical size and shrink naturally with distance, caps per-cell counts within the shell's frustum budget,
     * and gently boosts clusterEnergy (capped by MAX_CLUSTER_ENERGIES) without making distant flakes opaque or huge.
     * Allocates nothing.
     */
    public static void computeShellLod(int shell, double nearDensity, double flakeSize, double halfSide,
            double edgeFade, double maxRange, ShellLod out) {
        computeShellLod(shell, nearDensity, flakeSize, halfSide, edgeFade, maxRange, SHELL_COUNT, 1.0, out);
    }

    /**
     * Computes true-perspective LOD parameters for one shell with at most maxShells active shells and the shell's
     * flake budget multiplied by budgetScale. Allocates nothing.
     */
    public static void computeShellLod(int shell, double nearDensity, double flakeSize, double halfSide,
            double edgeFade, double maxRange, int maxShells, double budgetScale, ShellLod out) {
        if (shell < 0 || shell >= SHELL_COUNT || !(nearDensity > 0.0) || !Double.isFinite(nearDensity)
                || !(flakeSize > 0.0) || !Double.isFinite(flakeSize)
                || !(budgetScale > 0.0) || !Double.isFinite(budgetScale)
                || !isShellActive(shell, halfSide, edgeFade, maxRange, maxShells)) {
            out.cellSize = CELL_SIZES[Math.max(0, Math.min(SHELL_COUNT - 1, shell))];
            out.radiusScale = 1.0;
            out.flakesPerCell = 0.0;
            out.clusterEnergy = 1.0;
            out.batchCount = 0;
            return;
        }
        int cellSize = cellSize(shell, 2.0 * halfSide);
        double cellVolume = (double) cellSize * cellSize * cellSize;
        double inner = shellInnerBound(shell, halfSide, edgeFade);
        double outer = shellOuterBound(shell, halfSide, maxRange);
        double annulusVolume = Math.max(cellVolume, Math.pow(2.0 * outer, 3.0) - Math.pow(2.0 * inner, 3.0));
        double estimatedVisibleCells = Math.max(1.0, ESTIMATED_FRUSTUM_SHARE * annulusVolume / cellVolume);
        double scaledBudget = SHELL_FLAKE_BUDGETS[shell] * budgetScale;
        double maxPerCell = Math.min(MAX_FLAKES_PER_CELL, scaledBudget / estimatedVisibleCells);
        double nearEquivPerCell = nearDensity * cellVolume;
        double flakesPerCell = Math.min(maxPerCell, nearEquivPerCell);
        if (!(flakesPerCell > 0.0)) {
            out.cellSize = cellSize;
            out.radiusScale = 1.0;
            out.flakesPerCell = 0.0;
            out.clusterEnergy = 1.0;
            out.batchCount = 0;
            return;
        }
        int batchCount = Math.min(MAX_BATCHES_PER_CELL, (int) Math.ceil(flakesPerCell / BATCH_SIZE));
        double clampedPerCell = Math.min(flakesPerCell, batchCount * (double) BATCH_SIZE);
        double rawRatio = nearEquivPerCell / clampedPerCell;
        out.cellSize = cellSize;
        out.radiusScale = 1.0;
        out.flakesPerCell = clampedPerCell;
        out.clusterEnergy = Math.min(MAX_CLUSTER_ENERGIES[shell], Math.max(1.0, rawRatio));
        out.batchCount = batchCount;
    }

    /**
     * Effective peak sprite opacity for one far flake, matching snow_far_draw.glsl. Models clusterEnergy independent
     * overlapping particles as 1 - (1 - baseAlpha)^clusterEnergy when clusterEnergy exceeds
     * CLUSTER_SATURATION_THRESHOLD, softly capping only the boosted sub-pixel portion at CLUSTER_ALPHA_CAP while
     * preserving exact baseAlpha for resolved flakes and keeping fade weight strictly linear.
     */
    public static double effectivePeakAlpha(double weight, double energy, double streakShare, double clusterEnergy) {
        if (!(weight > 0.0) || !(energy > 0.0) || !(streakShare > 0.0) || !(clusterEnergy > 0.0)) {
            return 0.0;
        }
        double baseAlpha = Math.min(1.0, energy * streakShare);
        double clusterAlpha;
        if (baseAlpha >= 1.0) {
            clusterAlpha = 1.0;
        } else if (clusterEnergy > CLUSTER_SATURATION_THRESHOLD) {
            double boosted = 1.0 - Math.pow(1.0 - baseAlpha, clusterEnergy);
            clusterAlpha = Math.max(baseAlpha, Math.min(CLUSTER_ALPHA_CAP, boosted));
        } else {
            clusterAlpha = Math.min(1.0, baseAlpha * clusterEnergy);
        }
        return weight * clusterAlpha;
    }

    /**
     * Decodes a SnowField distance byte analytically into a snow share in [0, 1], or -1 for SnowField.UNREAD,
     * matching SnowFogWalk.buildTable and snow_far_generate.glsl.
     */
    public static double fieldShelterShare(int distanceByte, double decayLength) {
        if (distanceByte >= SnowField.UNREAD) {
            return -1.0;
        }
        if (distanceByte > SnowField.CAP) {
            return 0.0;
        }
        double clampedDecay = clampDecayLength(decayLength);
        return Math.exp(-Math.max(0, distanceByte) / (8.0 * clampedDecay));
    }

    /**
     * Clamps decay length identically to SnowFogWalk.buildTable.
     */
    public static double clampDecayLength(double decayLength) {
        if (!(decayLength >= SnowFogWalk.MINIMUM_DECAY_LENGTH)) {
            return SnowFogWalk.MINIMUM_DECAY_LENGTH;
        }
        return Math.min(decayLength, SnowFogWalk.MAXIMUM_DECAY_LENGTH);
    }

    /**
     * Combines 3D SnowField shelter (out to +-64 blocks with a 56..64 crossfade and shownBox edge protection) with 2D
     * FarHeights shelter beyond 64 blocks, matching snow_far_generate.glsl.
     */
    public static double combinedShelterShare(double eyeChebyshev, double shownEdgeDistance, boolean hasSnowField,
            double fieldFade, double fieldShare, double heightShare) {
        if (!hasSnowField || !(shownEdgeDistance >= 0.0) || fieldShare < 0.0) {
            return heightShare;
        }
        double distFade = clampUnit((FIELD_RADIUS - eyeChebyshev) / FIELD_CROSSFADE_WIDTH);
        double boxEdgeFade = clampUnit((shownEdgeDistance + 1.0) / FIELD_CROSSFADE_WIDTH);
        double weight = Math.min(distFade, boxEdgeFade) * clampUnit(fieldFade);
        return heightShare + (fieldShare - heightShare) * weight;
    }

    /**
     * Deterministic 32-bit flake hash for a permanent cell coordinate, local index, shell and drift stream, matching
     * farFlakeHash in snow_far_generate.glsl.
     */
    public static int flakeHash(int cellIdX, int cellIdY, int cellIdZ, int localIndex, int shell, int driftStream) {
        int mixed = (cellIdX * 0x9e3779b1) ^ (cellIdY * 0x85ebca77) ^ (cellIdZ * 0xc2b2ae3d);
        return SnowFlakes.hash(mixed ^ (shell * 0x27d4eb2f) ^ (localIndex * 0x165667b1) ^ (driftStream * 0x517cc1b7));
    }

    public static int flakeHash(int cellIdX, int cellIdY, int cellIdZ, int localIndex, int shell) {
        return flakeHash(cellIdX, cellIdY, cellIdZ, localIndex, shell, DRIFT_STREAM_WIND);
    }

    private static double smoothstep(double edge0, double edge1, double value) {
        if (!(edge1 > edge0)) {
            return value >= edge1 ? 1.0 : 0.0;
        }
        double t = clampUnit((value - edge0) / (edge1 - edge0));
        return t * t * (3.0 - 2.0 * t);
    }

    private static double clampUnit(double value) {
        if (!(value > 0.0)) {
            return 0.0;
        }
        return Math.min(1.0, value);
    }

    private static double clampRange(double value, double min, double max) {
        if (!(value > min)) {
            return min;
        }
        return Math.min(max, value);
    }

    /**
     * Reusable mutable holder for one shell's computed LOD parameters to avoid per-frame allocations.
     */
    public static final class ShellLod {
        public int cellSize;
        public double radiusScale;
        public double flakesPerCell;
        public double clusterEnergy;
        public int batchCount;
    }

    /**
     * Tracks global wind and fall advection in double precision modulo MAX_CELL_SIZE (32 blocks) while carrying whole
     * 32-block crossings into integer counters. Because every cell size (4, 8, 16, 32) divides 32 evenly, any cell size
     * derives exact permanent cell IDs and camera-relative grid origins with zero wrap pops or float precision loss.
     * Allocates nothing after construction.
     */
    public static final class DriftTracker {
        private final long[] driftBlocks32 = new long[3];
        private final double[] driftFraction32 = new double[3];
        private double flutterTime;

        public void reset() {
            for (int axis = 0; axis < 3; axis++) {
                driftBlocks32[axis] = 0L;
                driftFraction32[axis] = 0.0;
            }
            flutterTime = 0.0;
        }

        /**
         * Advances the global drift vector and the harmonic flutter clock by stepSeconds.
         */
        public void advance(double stepSeconds, double windVelX, double fallSpeed, double windVelZ) {
            if (!(stepSeconds > 0.0) || !Double.isFinite(stepSeconds)) {
                return;
            }
            advanceAxis(0, Double.isFinite(windVelX) ? windVelX * stepSeconds : 0.0);
            advanceAxis(1, Double.isFinite(fallSpeed) ? -fallSpeed * stepSeconds : 0.0);
            advanceAxis(2, Double.isFinite(windVelZ) ? windVelZ * stepSeconds : 0.0);
            double nextFlutter = flutterTime + stepSeconds;
            flutterTime = nextFlutter - FLUTTER_CYCLE_SECONDS * Math.floor(nextFlutter / FLUTTER_CYCLE_SECONDS);
        }

        private void advanceAxis(int axis, double delta) {
            double next = driftFraction32[axis] + delta;
            long whole = (long) Math.floor(next / MAX_CELL_SIZE);
            if (whole != 0L) {
                driftBlocks32[axis] += whole;
                next -= whole * (double) MAX_CELL_SIZE;
            }
            driftFraction32[axis] = next;
        }

        /**
         * Computes the stable 32-bit permanent cell ID at localCell = (0, 0, 0) and the camera-relative grid origin
         * offset in (-cellSize, 0] for the given power-of-two cellSize dividing MAX_CELL_SIZE. Allocates nothing.
         */
        public void gridFrame(int cellSize, double cameraX, double cameraY, double cameraZ, int[] baseCellIdOut,
                float[] gridOriginOffsetOut) {
            gridAxis(0, cellSize, cameraX, baseCellIdOut, gridOriginOffsetOut);
            gridAxis(1, cellSize, cameraY, baseCellIdOut, gridOriginOffsetOut);
            gridAxis(2, cellSize, cameraZ, baseCellIdOut, gridOriginOffsetOut);
        }

        private void gridAxis(int axis, int cellSize, double camera, int[] baseCellIdOut,
                float[] gridOriginOffsetOut) {
            long cellsPer32 = MAX_CELL_SIZE / cellSize;
            double frac32 = driftFraction32[axis];
            long subCells = (long) Math.floor(frac32 / cellSize);
            double frac = frac32 - subCells * (double) cellSize;
            long driftCells = driftBlocks32[axis] * cellsPer32 + subCells;
            long cameraGridCell = (long) Math.floor((camera - frac) / cellSize);
            baseCellIdOut[axis] = (int) (cameraGridCell - driftCells);
            gridOriginOffsetOut[axis] = (float) ((cameraGridCell * (double) cellSize - camera) + frac);
        }

        public double flutterTime() {
            return flutterTime;
        }

        public double driftFraction(int cellSize, int axis) {
            double frac32 = driftFraction32[axis];
            return frac32 - cellSize * Math.floor(frac32 / cellSize);
        }
    }
}
