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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.topology;

import com.teammoeg.frostedheart.content.climate.thermal.mesh.AirRouteValidity;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockBrickLayout;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialBoundaryRegistry;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.PageSignatures;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.ThermalBrickCellLayout;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.ThermalCellArena;
import com.teammoeg.frostedheart.content.climate.thermal.profile.ThermalSignatureTable;
import com.teammoeg.frostedheart.content.climate.thermal.solver.ThermalFragment;
import com.teammoeg.frostedheart.content.climate.thermal.source.AirMixingRegion;

import net.minecraft.core.SectionPos;

import java.util.Arrays;
import java.util.function.Consumer;

/** Whole-block connectivity compiler with one-node full-Air fast paths. */
public final class BrickTopologyCompiler {
    private static final byte HORIZONTAL = 0, FIRST_BELOW = 1, SECOND_BELOW = 2;
    private final ThermalCellArena arena;
    private final ThermalSignatureTable signatures;
    private final MaterialBoundaryRegistry materials;
    private final ThermalTopologyParameters parameters;
    private final FarFieldSettings farField;
    private final int maximumArenaSlots;
    private final ThermalBrickCellLayout cells = new ThermalBrickCellLayout();
    private final int[] signatureIds = new int[64];
    private final byte[] blockToNode = new byte[64];
    private final long[] nodeBlockMasks = new long[64];
    private PrimitiveTopologyScratch.LongPairDouble[] airPairs;
    private final AirMixingRegion mixing = new AirMixingRegion();
    private final Consumer<AirMixingRegion> mixingSources;
    private final ThermalFragment.RoutedContacts.Builder routedContacts =
            new ThermalFragment.RoutedContacts.Builder();
    private PrimitiveTopologyScratch.LongPairDouble materialPairs;
    private final it.unimi.dsi.fastutil.ints.IntArrayList farBoundaryCells = new it.unimi.dsi.fastutil.ints.IntArrayList();
    private boolean fragmentResolved;
    private final it.unimi.dsi.fastutil.ints.IntArrayList farPatchCells = new it.unimi.dsi.fastutil.ints.IntArrayList();
    private final it.unimi.dsi.fastutil.longs.LongArrayList farPatchBlocks = new it.unimi.dsi.fastutil.longs.LongArrayList();
    private final it.unimi.dsi.fastutil.doubles.DoubleArrayList farPatchConductances = new it.unimi.dsi.fastutil.doubles.DoubleArrayList();

    /** A yielded topology job must see its sealed emitter set, not later intake. */
    BrickTopologyCompiler forInput(Consumer<AirMixingRegion> capturedSources) {
        var next = new BrickTopologyCompiler(arena, signatures, materials, parameters, farField,
                maximumArenaSlots, capturedSources);
        return next;
    }
    private static final long[] NEIGHBORS = new long[64];

    static {
        for (int blockIndex = 0; blockIndex < 64; blockIndex++) {
            long neighborMask = 0;
            if ((blockIndex & 3) > 0) neighborMask |= 1L << (blockIndex - 1);
            if ((blockIndex & 3) < 3) neighborMask |= 1L << (blockIndex + 1);
            if ((blockIndex >>> 2 & 3) > 0) neighborMask |= 1L << (blockIndex - 4);
            if ((blockIndex >>> 2 & 3) < 3) neighborMask |= 1L << (blockIndex + 4);
            if ((blockIndex >>> 4) > 0) neighborMask |= 1L << (blockIndex - 16);
            if ((blockIndex >>> 4) < 3) neighborMask |= 1L << (blockIndex + 16);
            NEIGHBORS[blockIndex] = neighborMask;
        }
    }

    public BrickTopologyCompiler(
            ThermalCellArena arena,
            ThermalSignatureTable signatures,
            MaterialBoundaryRegistry materials,
            ThermalTopologyParameters parameters,
            FarFieldSettings farField,
            int maximumArenaSlots,
            Consumer<AirMixingRegion> mixingSources) {
        this.arena = arena;
        this.signatures = signatures;
        this.materials = materials;
        this.parameters = parameters;
        this.farField = farField;
        this.maximumArenaSlots = maximumArenaSlots;
        this.mixingSources = mixingSources;
    }

    WorkerBrickTopology compileCells(
            WorkerPageStore.PageState page,
            PageSignatures nextSignatures,
            int brick,
            TopologyView view) {
        int x = brickMinX(page, brick), y = brickMinY(page, brick), z = brickMinZ(page, brick);
        cells.reset(x, y, z);
        long mergeableAirBlocks = 0;
        for (int blockIndex = 0; blockIndex < 64; blockIndex++) {
            signatureIds[blockIndex] =
                    nextSignatures.get(BlockBrickLayout.pageBlock(brick, blockIndex));
            if (!signatures.valid(signatureIds[blockIndex])) return WorkerBrickTopology.EMPTY;
            if (signatures.mergeable(signatureIds[blockIndex]))
                mergeableAirBlocks |= 1L << blockIndex;
        }
        int nodeCount = 0, airNodeCount = 0;
        int phaseMaterialCount = 0;
        long materialNodeMask = 0;
        BlockBrickLayout layout = null;
        if (mergeableAirBlocks == -1L) {
            cells.setRegularAir(parameters.effectiveAirCapacityJPerBlockK());
            airNodeCount = 1;
        } else {
            Arrays.fill(blockToNode, (byte) 255);
            nodeCount = compileConnectedAir(mergeableAirBlocks);
            // Only actual Air owns air capacity. Ventilated materials
            // participate in geometric routes and retain one separate body H.
            for (int blockIndex = 0; blockIndex < 64; blockIndex++) {
                if (!signatures.isAir(signatureIds[blockIndex])
                        || blockToNode[blockIndex] != (byte) 255
                        || signatures.ventilation(signatureIds[blockIndex]) == 0) continue;
                mapNode(nodeCount, 1L << blockIndex);
                cells.setAirCapacity(nodeCount++, parameters.effectiveAirCapacityJPerBlockK());
            }
            airNodeCount = nodeCount;
            // Material nodes follow Air nodes. Each block keeps its own H and whole-body C.
            for (int blockIndex = 0; blockIndex < 64; blockIndex++) {
                var profile =
                        materials.profileOrNull(
                                signatures.materialProfileId(signatureIds[blockIndex]));
                if (profile == null) continue;
                materialNodeMask |= 1L << nodeCount;
                mapNode(nodeCount++, 1L << blockIndex);
                cells.addMaterialCell(
                        x + (blockIndex & 3),
                        y + (blockIndex >>> 4),
                        z + (blockIndex >>> 2 & 3),
                        profile.thermalLaw().capacityJPerK(),
                        view.naturalTemperature(page));
                if (profile.thermalLaw().heating() != null
                        || profile.thermalLaw().cooling() != null) phaseMaterialCount++;
            }
            if (nodeCount > 0) {
                layout =
                        new BlockBrickLayout(
                                blockToNode.clone(),
                                Arrays.copyOf(nodeBlockMasks, nodeCount),
                                airNodeCount,
                                materialNodeMask);
                if (airNodeCount > 0)
                    cells.setMixedAir(layout, parameters.effectiveAirCapacityJPerBlockK());
            }
        }
        // Allocate only after the complete layout is known. Nothing is live until commit.
        var allocation =
                arena.stageBrickCells(
                        page.pageSlot,
                        page.lifecycleGeneration,
                        cells,
                        view.naturalTemperature(page),
                        parameters.referenceTemperatureC(),
                        maximumArenaSlots);
        if (allocation == null)
            throw new TopologyUpdatePlanner.WorkLimitedException(
                    "thermal arena slot limit reached");
        try {
            // Register only phase-capable material slots; this does not merge material bodies.
            int[] phaseSlots = new int[phaseMaterialCount];
            int phaseSlotCount = 0;
            if (layout != null)
                for (int block = 0; block < 64; block++) {
                    var profile =
                            materials.profileOrNull(
                                    signatures.materialProfileId(signatureIds[block]));
                    if (profile == null || profile.thermalLaw() == null) continue;
                    int slot = allocation.firstSlot() + layout.nodeAt(block);
                    arena.stageMaterialLaw(
                            slot,
                            profile.id(),
                            profile.thermalLaw(),
                            view.naturalTemperature(page));
                    if (profile.thermalLaw().heating() == null
                            && profile.thermalLaw().cooling() == null) continue;
                    phaseSlots[phaseSlotCount++] = slot;
                }
            int coverage = airNodeCount == 0 ? -1 : allocation.firstSlot();
            return new WorkerBrickTopology(
                    allocation,
                    coverage,
                    allocation.count() == 0 ? 0 : arena.lifecycleGeneration(allocation.firstSlot()),
                    layout,
                    airNodeCount,
                    phaseSlots,
                    true,
                    true);
        } catch (RuntimeException | Error failure) {
            arena.discardStagedCells(allocation);
            throw failure;
        }
    }

    /** Flood-fill real Air using x/z/y bits 0..1/2..3/4..5 within this Brick. */
    private int compileConnectedAir(long remainingBlocks) {
        int nodeCount = 0;
        while (remainingBlocks != 0) {
            long pendingBlocks = Long.lowestOneBit(remainingBlocks);
            long memberBlocks = 0;
            while (pendingBlocks != 0) {
                int blockIndex = Long.numberOfTrailingZeros(pendingBlocks);
                pendingBlocks &= pendingBlocks - 1;
                if ((remainingBlocks & 1L << blockIndex) == 0) continue;
                remainingBlocks &= ~(1L << blockIndex);
                memberBlocks |= 1L << blockIndex;
                pendingBlocks |= NEIGHBORS[blockIndex] & remainingBlocks;
            }
            mapNode(nodeCount, memberBlocks);
            cells.setAirCapacity(
                    nodeCount++,
                    Long.bitCount(memberBlocks) * parameters.effectiveAirCapacityJPerBlockK());
        }
        return nodeCount;
    }

    private void mapNode(int node, long members) {
        nodeBlockMasks[node] = members;
        while (members != 0) {
            int blockIndex = Long.numberOfTrailingZeros(members);
            members &= members - 1;
            blockToNode[blockIndex] = (byte) node;
        }
    }

    CompiledFragment compileFragment(WorkerPageStore.PageState page, int brick, TopologyView view) {
        return compileFragment(page, brick, view, true);
    }

    /** Fixed cells exchange local faces directly; only routes, sky and the resolved layout are shared. */
    CompiledFragment compileTransport(WorkerPageStore.PageState page, int brick, TopologyView view) {
        return compileFragment(page, brick, view, false);
    }

    private CompiledFragment compileFragment(WorkerPageStore.PageState page, int brick, TopologyView view, boolean localFaces) {
        if (localFaces) {
            if (airPairs == null) {
                airPairs = new PrimitiveTopologyScratch.LongPairDouble[] {
                        new PrimitiveTopologyScratch.LongPairDouble(), new PrimitiveTopologyScratch.LongPairDouble(),
                        new PrimitiveTopologyScratch.LongPairDouble()};
                materialPairs = new PrimitiveTopologyScratch.LongPairDouble();
            }
            for (var pairs : airPairs) pairs.reset();
            materialPairs.reset();
        }
        farBoundaryCells.clear();
        farPatchCells.clear();
        farPatchBlocks.clear();
        farPatchConductances.clear();
        fragmentResolved = true;
        routedContacts.clear();
        var owner = view.brick(page, brick);
        if (!owner.cellsResolved) return new CompiledFragment(ThermalFragment.EMPTY, false);
        int x = brickMinX(page, brick), y = brickMinY(page, brick), z = brickMinZ(page, brick);
        if (localFaces) {
            mixing.reset(x, y, z);
            mixingSources.accept(mixing);
        }
        PageSignatures cut = view.signatures(page);
        if (localFaces && owner.blockLayout != null) {
            for (int blockIndex = 0; blockIndex < 64; blockIndex++)
                signatureIds[blockIndex] = cut.get(BlockBrickLayout.pageBlock(brick, blockIndex));
            for (int blockIndex = 0; blockIndex < 64; blockIndex++) {
                int bx = x + (blockIndex & 3),
                        by = y + (blockIndex >>> 4),
                        bz = z + (blockIndex >>> 2 & 3);
                if ((blockIndex & 3) < 3)
                    connectFace(
                            owner,
                            blockIndex,
                            owner,
                            blockIndex + 1,
                            0,
                            bx,
                            by,
                            bz,
                            signatureIds[blockIndex],
                            signatureIds[blockIndex + 1],
                            view);
                if ((blockIndex >>> 4) < 3)
                    connectFace(
                            owner,
                            blockIndex,
                            owner,
                            blockIndex + 16,
                            1,
                            bx,
                            by,
                            bz,
                            signatureIds[blockIndex],
                            signatureIds[blockIndex + 16],
                            view);
                if ((blockIndex >>> 2 & 3) < 3)
                    connectFace(
                            owner,
                            blockIndex,
                            owner,
                            blockIndex + 4,
                            2,
                            bx,
                            by,
                            bz,
                            signatureIds[blockIndex],
                            signatureIds[blockIndex + 4],
                            view);
            }
        }
        for (int axis = 0; axis < 3; axis++) {
            int nx = x + (axis == 0 ? 4 : 0);
            int ny = y + (axis == 1 ? 4 : 0);
            int nz = z + (axis == 2 ? 4 : 0);
            var neighborPage =
                    view.page(
                            SectionPos.asLong(
                                    SectionPos.blockToSectionCoord(nx),
                                    SectionPos.blockToSectionCoord(ny),
                                    SectionPos.blockToSectionCoord(nz)));
            if (neighborPage == null) continue;
            int neighborBrick = (nx & 15) >>> 2 | ((nz & 15) >>> 2) << 2 | ((ny & 15) >>> 2) << 4;
            if (!view.resident(neighborPage, neighborBrick)) continue;
            var neighbor = view.brick(neighborPage, neighborBrick);
            if (!neighbor.cellsResolved) {
                fragmentResolved = false;
                continue;
            }
            if (!localFaces) continue;
            int plane = axis == 0 ? nx : axis == 1 ? ny : nz;
            if (owner.blockLayout == null
                    && neighbor.blockLayout == null
                    && owner.coverageSlot >= 0
                    && neighbor.coverageSlot >= 0) {
                addAirPair(
                        owner.coverageSlot,
                        neighbor.coverageSlot,
                        axis,
                        plane,
                        mixing.brickFaceArea(axis, x, y, z),
                        100,
                        100);
                continue;
            }
            PageSignatures neighborCut = neighborPage == page ? cut : view.signatures(neighborPage);
            for (int i = 0; i < 16; i++) {
                int left = BlockBrickLayout.faceBlock(axis, 3, i);
                int right = BlockBrickLayout.faceBlock(axis, 0, i);
                int leftId = cut.get(BlockBrickLayout.pageBlock(brick, left));
                int rightId = neighborCut.get(BlockBrickLayout.pageBlock(neighborBrick, right));
                connectFace(
                        owner,
                        left,
                        neighbor,
                        right,
                        axis,
                        x + (left & 3),
                        y + (left >>> 4),
                        z + (left >>> 2 & 3),
                        leftId,
                        rightId,
                        view);
            }
        }
        // The computational boundary can end at any Brick, not only at the Section ceiling.
        if (view.brickAtWorld(x, y + 4, z) == null
                && owner.coverageSlot >= 0) {
            for (int i = 0; i < 16; i++) {
                int blockIndex = BlockBrickLayout.faceBlock(1, 3, i),
                        slot = owner.airSlotAt(blockIndex);
                int column =
                        ((x + (blockIndex & 3)) & 15) | ((z + (blockIndex >>> 2 & 3)) & 15) << 4;
                if (slot < 0 || view.firstExposedLocalY(page, column) > ((brick >>> 4) * 4 + 3)) continue;
                int v =
                        signatures.ventilation(
                                cut.get(BlockBrickLayout.pageBlock(brick, blockIndex)));
                double conductance = farField.skyFaceConductanceWPerK() * v / 100.0;
                if (!farBoundaryCells.contains(slot)) farBoundaryCells.add(slot);
                farPatchCells.add(slot);
                farPatchBlocks.add(net.minecraft.core.BlockPos.asLong(x + (blockIndex & 3),
                        y + (blockIndex >>> 4), z + (blockIndex >>> 2 & 3)));
                farPatchConductances.add(conductance);
            }
        }
        long origin = net.minecraft.core.BlockPos.asLong(x, y, z);
        view.airRoutes()
                .appendEdges(origin, view, parameters.effectiveMixingWPerBlockK(), routedContacts);
        BlockBrickLayout routedLayout = view.airRoutes().publishRoutes(origin, owner.blockLayout);
        long passages = routedLayout == null ? 0 : routedLayout.routedAirMask();
        while (passages != 0) {
            int block = Long.numberOfTrailingZeros(passages);
            passages &= passages - 1;
            int passage = cut.get(BlockBrickLayout.pageBlock(brick, block));
            long position = AirRouteCompiler.blockPosition(origin, block);
            int air = view.airSlotAt(routedLayout.routedAirBlock(block));
            if (air < 0) continue;
            var routes = view.airRoutes();
            var trace = routes.outletTrace(position);
            var validity = routes.validity(position);
            double resistance = routes.normalizedResistance(position) / parameters.effectiveMixingWPerBlockK();
            int bx = x + (block & 3), by = y + (block >>> 4), bz = z + (block >>> 2 & 3);
            int body = signatures.materialProfileId(passage);
            if (body != 0 && !view.hasDirectAir(bx, by, bz, signatures)) {
                int face = materials.hasDirectionalFaces(body) ? routes.firstFace(position) : 0;
                addRoutedSurface(owner.slotAt(block), body, face, 1,
                        air, resistance, validity, trace);
            }
            // Each wall face has exactly one passage-side owner. Include the final half block to its surface.
            double surfaceResistance = resistance + 50.0 / (signatures.ventilation(passage) * parameters.effectiveMixingWPerBlockK());
            for (int face = 0; face < 6; face++) {
                int nx = bx + TopologyView.DX[face], ny = by + TopologyView.DY[face], nz = bz + TopologyView.DZ[face];
                int terminal = view.signatureAtWorld(nx, ny, nz);
                double area = signatures.passageSurfaceFraction(passage, terminal, face);
                if (area == 0) continue;
                var neighbor = view.brickAtWorld(nx, ny, nz);
                if (neighbor == null || !neighbor.cellsResolved) continue;
                int slot = neighbor.slotAt((nx & 3) | (nz & 3) << 2 | (ny & 3) << 4);
                if (slot >= 0) addRoutedSurface(slot, signatures.materialProfileId(terminal), face ^ 1, area,
                        air, surfaceResistance, validity, trace);
            }
        }
        return new CompiledFragment(
                new ThermalFragment(
                        localFaces ? freezeAirPairs() : ThermalFragment.AirPairs.EMPTY,
                        localFaces ? freezeMaterialPairs() : ThermalFragment.MaterialContacts.EMPTY,
                        routedContacts.build(),
                        freezeFarBoundaries(page.pageSlot)),
                fragmentResolved,
                routedLayout);
    }

    /** Compiles one air-to-body contact with the surface and air resistances in series. */
    private void addRoutedSurface(int slot, int body, int face, double area, int air, double airResistance,
            AirRouteValidity validity, ThermalFragment.AirFaceTrace trace) {
        double surfaceG = materials.faceConductance(body, face);
        if (surfaceG > 0) routedContacts.add(slot, air, area / (airResistance + 1 / surfaceG), validity, null, trace);
    }

    private void connectFace(
            WorkerBrickTopology firstBrick,
            int firstBlock,
            WorkerBrickTopology secondBrick,
            int secondBlock,
            int axis,
            int x,
            int y,
            int z,
            int firstSignature,
            int secondSignature,
            TopologyView view) {
        int firstSlot = firstBrick.slotAt(firstBlock), secondSlot = secondBrick.slotAt(secondBlock);
        if (firstSlot < 0 || secondSlot < 0 || firstSlot == secondSlot) return;
        boolean firstBody = arena.materialLaw(firstSlot) != null;
        boolean secondBody = arena.materialLaw(secondSlot) != null;
        if (firstBody && secondBody) {
            int first = arena.materialProfileId(firstSlot), second = arena.materialProfileId(secondSlot);
            double g = materials.fullFaceConductance(first, second, axis);
            if (g > 0) materialPairs.add(Math.min(firstSlot, secondSlot), Math.max(firstSlot, secondSlot), g);
            return;
        }
        if (firstBody || secondBody) {
            int materialSlot = firstBody ? firstSlot : secondSlot;
            int airSlot = firstBody ? secondSlot : firstSlot;
            if (!arena.isAirCell(airSlot)) return;
            double g = materials.faceConductance(arena.materialProfileId(materialSlot), axis * 2 + (firstBody ? 1 : 0));
            if (g > 0) materialPairs.add(Math.min(airSlot, materialSlot), Math.max(airSlot, materialSlot), g);
            return;
        }
        int firstVentilation = signatures.ventilation(firstSignature),
                secondVentilation = signatures.ventilation(secondSignature);
        if (firstVentilation > 0 && secondVentilation > 0) {
            int plane = (axis == 0 ? x : axis == 1 ? y : z) + 1;
            addAirPair(
                    firstSlot,
                    secondSlot,
                    axis,
                    plane,
                    mixing.faceArea(axis, x, y, z),
                    firstVentilation,
                    secondVentilation);
        }
    }

    private void addAirPair(
            int first,
            int second,
            int axis,
            int plane,
            double area,
            int firstVentilation,
            int secondVentilation) {
        double firstDistance = Math.max(0.5, plane - arena.center(first, axis));
        double secondDistance = Math.max(0.5, arena.center(second, axis) - plane);
        byte direction =
                axis != 1
                        ? HORIZONTAL
                        : first < second
                                ? FIRST_BELOW
                                : SECOND_BELOW;
        airPairs[direction].add(
                Math.min(first, second),
                Math.max(first, second),
                area
                        / (firstDistance * 100.0 / firstVentilation
                                + secondDistance * 100.0 / secondVentilation));
    }

    private ThermalFragment.MaterialContacts freezeMaterialPairs() {
        int count = materialPairs.size();
        if (count == 0) return ThermalFragment.MaterialContacts.EMPTY;
        int[] firstSlots = new int[count];
        int[] secondSlots = new int[count];
        double[] conductancesWPerK = new double[count];
        for (int index = 0; index < count; index++) {
            firstSlots[index] = (int) materialPairs.first(index);
            secondSlots[index] = (int) materialPairs.second(index);
            conductancesWPerK[index] = materialPairs.value(index);
        }
        return new ThermalFragment.MaterialContacts(
                firstSlots, secondSlots, conductancesWPerK);
    }

    private ThermalFragment.AirPairs freezeAirPairs() {
        int count = 0;
        for (var pairs : airPairs) count += pairs.size();
        if (count == 0) {
            return ThermalFragment.AirPairs.EMPTY;
        }
        int[] first = new int[count];
        int[] second = new int[count];
        double[] conductance = new double[count];
        int index = 0;
        for (byte direction = 0; direction < airPairs.length; direction++) {
            var pairs = airPairs[direction];
            for (int i = 0; i < pairs.size(); i++, index++) {
                first[index] = (int) pairs.first(i);
                second[index] = (int) pairs.second(i);
                conductance[index] = parameters.effectiveMixingWPerBlockK() * pairs.value(i);
            }
        }
        return new ThermalFragment.AirPairs(first, second, conductance);
    }

    private ThermalFragment.FarBoundaries freezeFarBoundaries(int ownerPageSlot) {
        if (farBoundaryCells.isEmpty()) {
            return ThermalFragment.FarBoundaries.EMPTY;
        }
        return new ThermalFragment.FarBoundaries(farBoundaryCells.toIntArray(), ownerPageSlot,
                farPatchCells.toIntArray(), farPatchBlocks.toLongArray(), farPatchConductances.toDoubleArray());
    }

    private static int brickMinX(WorkerPageStore.PageState page, int brick) {
        return SectionPos.sectionToBlockCoord(SectionPos.x(page.handle.sectionKey()))
                + ((brick & 3) << 2);
    }

    private static int brickMinY(WorkerPageStore.PageState page, int brick) {
        return SectionPos.sectionToBlockCoord(SectionPos.y(page.handle.sectionKey()))
                + ((brick >>> 4 & 3) << 2);
    }

    private static int brickMinZ(WorkerPageStore.PageState page, int brick) {
        return SectionPos.sectionToBlockCoord(SectionPos.z(page.handle.sectionKey()))
                + ((brick >>> 2 & 3) << 2);
    }

    record CompiledFragment(ThermalFragment fragment, boolean resolved, BlockBrickLayout layout) {
        CompiledFragment(ThermalFragment fragment, boolean resolved) {
            this(fragment, resolved, null);
        }
    }
}
