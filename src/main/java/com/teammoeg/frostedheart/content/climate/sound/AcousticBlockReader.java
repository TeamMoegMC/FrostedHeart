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

package com.teammoeg.frostedheart.content.climate.sound;

import com.teammoeg.frostedheart.content.climate.render.fog.SnowFaces;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;

/**
 * Pure-Java, zero-allocation voxel query interface consumed by {@link AcousticProbe}.
 * Face indices match {@link SnowFaces} and {@code Direction.get3DDataValue()}:
 * 0 down (-Y), 1 up (+Y), 2 north (-Z), 3 south (+Z), 4 west (-X), 5 east (+X), with opposite face {@code f ^ 1}.
 */
public interface AcousticBlockReader {
    int FACE_DOWN = 0;
    int FACE_UP = 1;
    int FACE_NORTH = 2;
    int FACE_SOUTH = 3;
    int FACE_WEST = 4;
    int FACE_EAST = 5;

    /**
     * Reserved 16-bit mask set id (outside {@link SnowFaces#MAXIMUM_MASK_SETS} = 65535 table ids 0..65534) for
     * acoustically porous grates such as fences, fence gates, and iron bars whose outline box is solid in Minecraft.
     */
    int POROUS_GRATE_MASK_SET = 0xFFFF;
    /** 6 of 16 sub-squares closed (openShare = 10/16 = 0.625) on horizontal faces of fences and iron bars. */
    int POROUS_GRATE_SIDE_MASK = 0x003F;

    /**
     * Returns the mask set id of the voxel at (x, y, z).
     */
    int maskSetAt(int x, int y, int z);

    /**
     * Returns the 16-bit closed sub-square mask for one face of the given mask set.
     */
    int faceMask(int maskSet, int face);

    /**
     * Returns whether the given mask set represents leaves.
     */
    boolean isLeaves(int maskSet);

    /**
     * Returns the acoustic material of the voxel at (x, y, z).
     */
    AcousticMaterial materialAt(int x, int y, int z);

    /**
     * Returns the lowest y coordinate above all non-leaf motion-blocking blocks in column (x, z),
     * matching Minecraft's {@code Level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)}.
     * Any voxel with {@code y >= noLeavesHeightAt(x, z)} is open to the sky.
     */
    int noLeavesHeightAt(int x, int z);

    /**
     * Synthetic zero-allocation 3D voxel grid for deterministic pure-Java GameTests.
     * Supports both custom 6-face mask sets and real Minecraft {@link BlockState}s via {@link SnowFaces}.
     */
    final class Grid implements AcousticBlockReader {
        private static final int INITIAL_MASK_CAPACITY = 16;

        private final int minX;
        private final int minY;
        private final int minZ;
        private final int sizeX;
        private final int sizeY;
        private final int sizeZ;
        private final int defaultGroundTopY;
        private final AcousticMaterial defaultGroundMaterial;
        private final short[] maskSets;
        private final byte[] materials;
        private final int[] noLeavesHeights;
        private final SnowFaces externalFaces;
        private final AcousticMaterial.Cache externalMaterialCache;
        private char[] customFaceMasks;
        private boolean[] customLeaves;
        private int customMaskCount;

        /**
         * Creates a grid backed by its own mask-set table, filled with air above {@code defaultGroundTopY} and
         * solid {@code defaultGroundMaterial} at and below {@code defaultGroundTopY}.
         */
        public Grid(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ,
                int defaultGroundTopY, AcousticMaterial defaultGroundMaterial) {
            this(minX, minY, minZ, sizeX, sizeY, sizeZ, defaultGroundTopY, defaultGroundMaterial, null, null);
        }

        /**
         * Creates a grid that delegates face-mask lookups to {@link SnowFaces} so real Minecraft block states can be
         * placed directly in pure-Java tests.
         */
        public Grid(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ,
                int defaultGroundTopY, AcousticMaterial defaultGroundMaterial,
                SnowFaces faces, AcousticMaterial.Cache materialCache) {
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
            this.defaultGroundTopY = defaultGroundTopY;
            this.defaultGroundMaterial = defaultGroundMaterial;
            this.externalFaces = faces;
            this.externalMaterialCache = materialCache;
            int volume = sizeX * sizeY * sizeZ;
            this.maskSets = new short[volume];
            this.materials = new byte[volume];
            this.noLeavesHeights = new int[sizeX * sizeZ];

            if (faces == null) {
                this.customFaceMasks = new char[INITIAL_MASK_CAPACITY * SnowFaces.FACE_COUNT];
                this.customLeaves = new boolean[INITIAL_MASK_CAPACITY];
                addCustomMaskSet(0, 0, 0, 0, 0, 0, false);
                addCustomMaskSet(SnowFaces.FULL_MASK, SnowFaces.FULL_MASK, SnowFaces.FULL_MASK,
                        SnowFaces.FULL_MASK, SnowFaces.FULL_MASK, SnowFaces.FULL_MASK, false);
                addCustomMaskSet(0, 0, 0, 0, 0, 0, true);
            }

            fillDefaultGround();
        }

        /**
         * Registers a custom mask set on a standalone grid (without external {@link SnowFaces}) and returns its id.
         */
        public int addCustomMaskSet(int down, int up, int north, int south, int west, int east, boolean leaves) {
            if (externalFaces != null) {
                throw new IllegalStateException("Cannot add custom mask sets when backed by SnowFaces.");
            }
            if (customMaskCount >= customLeaves.length) {
                int newCap = customLeaves.length * 2;
                customFaceMasks = Arrays.copyOf(customFaceMasks, newCap * SnowFaces.FACE_COUNT);
                customLeaves = Arrays.copyOf(customLeaves, newCap);
            }
            int id = customMaskCount++;
            int base = id * SnowFaces.FACE_COUNT;
            customFaceMasks[base + FACE_DOWN] = (char) (down & SnowFaces.FULL_MASK);
            customFaceMasks[base + FACE_UP] = (char) (up & SnowFaces.FULL_MASK);
            customFaceMasks[base + FACE_NORTH] = (char) (north & SnowFaces.FULL_MASK);
            customFaceMasks[base + FACE_SOUTH] = (char) (south & SnowFaces.FULL_MASK);
            customFaceMasks[base + FACE_WEST] = (char) (west & SnowFaces.FULL_MASK);
            customFaceMasks[base + FACE_EAST] = (char) (east & SnowFaces.FULL_MASK);
            customLeaves[id] = leaves;
            return id;
        }

        /**
         * Sets one voxel to the given mask set id and acoustic material, updating the column heightmap.
         */
        public void setVoxel(int x, int y, int z, int maskSet, AcousticMaterial material) {
            if (!inBounds(x, y, z)) {
                return;
            }
            int idx = index(x, y, z);
            maskSets[idx] = (short) maskSet;
            materials[idx] = (byte) material.ordinal();
            recomputeColumnHeight(x, z);
        }

        /**
         * Sets one voxel to a full solid cube of the given material (or air/leaves for those materials).
         */
        public void setSolid(int x, int y, int z, AcousticMaterial material) {
            int maskSet;
            if (material == AcousticMaterial.AIR_POROUS) {
                maskSet = SnowFaces.EMPTY_MASK_SET;
            } else if (material == AcousticMaterial.LEAVES) {
                maskSet = SnowFaces.LEAVES_MASK_SET;
            } else {
                maskSet = SnowFaces.FULL_MASK_SET;
            }
            setVoxel(x, y, z, maskSet, material);
        }

        /**
         * Sets one voxel from a Minecraft {@link BlockState} (requires a {@link SnowFaces}-backed grid).
         */
        public void setBlockState(int x, int y, int z, BlockState state) {
            if (externalFaces == null) {
                throw new IllegalStateException("Grid was created without SnowFaces.");
            }
            boolean porousGrate = externalMaterialCache != null
                    ? externalMaterialCache.isPorousGrate(state)
                    : AcousticMaterial.isPorousGrate(state);
            int maskSet = porousGrate ? POROUS_GRATE_MASK_SET : externalFaces.maskSetOf(state);
            AcousticMaterial material = externalMaterialCache != null
                    ? externalMaterialCache.materialOf(state)
                    : AcousticMaterial.classify(state);
            setVoxel(x, y, z, maskSet, material);
        }

        /**
         * Fills an inclusive axis-aligned box with the given material.
         */
        public void fillBox(int x0, int y0, int z0, int x1, int y1, int z1, AcousticMaterial material) {
            int maskSet;
            if (material == AcousticMaterial.AIR_POROUS) {
                maskSet = SnowFaces.EMPTY_MASK_SET;
            } else if (material == AcousticMaterial.LEAVES) {
                maskSet = SnowFaces.LEAVES_MASK_SET;
            } else {
                maskSet = SnowFaces.FULL_MASK_SET;
            }
            int loX = Math.max(minX, Math.min(x0, x1));
            int hiX = Math.min(minX + sizeX - 1, Math.max(x0, x1));
            int loY = Math.max(minY, Math.min(y0, y1));
            int hiY = Math.min(minY + sizeY - 1, Math.max(y0, y1));
            int loZ = Math.max(minZ, Math.min(z0, z1));
            int hiZ = Math.min(minZ + sizeZ - 1, Math.max(z0, z1));
            byte matOrd = (byte) material.ordinal();
            for (int x = loX; x <= hiX; x++) {
                for (int z = loZ; z <= hiZ; z++) {
                    for (int y = loY; y <= hiY; y++) {
                        int idx = index(x, y, z);
                        maskSets[idx] = (short) maskSet;
                        materials[idx] = matOrd;
                    }
                    recomputeColumnHeight(x, z);
                }
            }
        }

        @Override
        public int maskSetAt(int x, int y, int z) {
            if (inBounds(x, y, z)) {
                return maskSets[index(x, y, z)] & 0xFFFF;
            }
            return y <= defaultGroundTopY ? SnowFaces.FULL_MASK_SET : SnowFaces.EMPTY_MASK_SET;
        }

        @Override
        public int faceMask(int maskSet, int face) {
            if (maskSet == POROUS_GRATE_MASK_SET) {
                return (face == FACE_DOWN || face == FACE_UP) ? 0 : POROUS_GRATE_SIDE_MASK;
            }
            if (externalFaces != null) {
                return externalFaces.faceMask(maskSet, face);
            }
            return customFaceMasks[maskSet * SnowFaces.FACE_COUNT + face];
        }

        @Override
        public boolean isLeaves(int maskSet) {
            if (maskSet == POROUS_GRATE_MASK_SET) {
                return false;
            }
            if (externalFaces != null) {
                return externalFaces.isLeaves(maskSet);
            }
            return customLeaves[maskSet];
        }

        @Override
        public AcousticMaterial materialAt(int x, int y, int z) {
            if (inBounds(x, y, z)) {
                return AcousticMaterial.byOrdinal(materials[index(x, y, z)]);
            }
            return y <= defaultGroundTopY ? defaultGroundMaterial : AcousticMaterial.AIR_POROUS;
        }

        @Override
        public int noLeavesHeightAt(int x, int z) {
            if (x >= minX && x < minX + sizeX && z >= minZ && z < minZ + sizeZ) {
                return noLeavesHeights[(x - minX) * sizeZ + (z - minZ)];
            }
            return defaultGroundTopY + 1;
        }

        private void fillDefaultGround() {
            byte groundOrd = (byte) defaultGroundMaterial.ordinal();
            byte airOrd = (byte) AcousticMaterial.AIR_POROUS.ordinal();
            for (int x = minX; x < minX + sizeX; x++) {
                for (int z = minZ; z < minZ + sizeZ; z++) {
                    for (int y = minY; y < minY + sizeY; y++) {
                        int idx = index(x, y, z);
                        if (y <= defaultGroundTopY) {
                            maskSets[idx] = (short) SnowFaces.FULL_MASK_SET;
                            materials[idx] = groundOrd;
                        } else {
                            maskSets[idx] = (short) SnowFaces.EMPTY_MASK_SET;
                            materials[idx] = airOrd;
                        }
                    }
                    recomputeColumnHeight(x, z);
                }
            }
        }

        private void recomputeColumnHeight(int x, int z) {
            int height = defaultGroundTopY >= minY ? minY : defaultGroundTopY + 1;
            for (int y = minY + sizeY - 1; y >= minY; y--) {
                int idx = index(x, y, z);
                int maskSet = maskSets[idx] & 0xFFFF;
                if (isLeaves(maskSet)) {
                    continue;
                }
                if (maskSet != SnowFaces.EMPTY_MASK_SET || materials[idx] == (byte) AcousticMaterial.WATER.ordinal()) {
                    height = y + 1;
                    break;
                }
            }
            noLeavesHeights[(x - minX) * sizeZ + (z - minZ)] = height;
        }

        private boolean inBounds(int x, int y, int z) {
            return x >= minX && x < minX + sizeX
                    && y >= minY && y < minY + sizeY
                    && z >= minZ && z < minZ + sizeZ;
        }

        private int index(int x, int y, int z) {
            return ((x - minX) * sizeY + (y - minY)) * sizeZ + (z - minZ);
        }
    }
}
