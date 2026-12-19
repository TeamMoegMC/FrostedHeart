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

package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.network.InfraredBrickCodec;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.DormantThermalCooling;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.AirFieldCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MinecraftThermalChunkAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.PendingHeatCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import io.netty.buffer.Unpooled;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_thermal_behavior")
@PrefixGameTestTemplate(false)
public final class ThermalStage3DormantHalfLifeGameTests {
    private static final String TEMPLATE = "phase0a_empty";
    private static final int COLD_SECTION_Y = 14;
    private static final double CABIN_HALF_LIFE_S = 1800.0D;
    private static final double PHASE_HALF_LIFE_S = 30.0D;

    private ThermalStage3DormantHalfLifeGameTests() {
    }

    @GameTest(template = TEMPLATE, batch = "stage3_dormant_cabin_retention", timeoutTicks = 120)
    public static void unloadedCabinAirAndDirtFloorRetainWarmthOnLongHalfLife(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);

        BlockPos brickOrigin = coldBrickOrigin(helper);
        LevelChunk chunk = level.getChunkAt(brickOrigin);
        DormantThermalMaintenance.unload(chunk);
        MinecraftThermalChunkAttachment attachment = (MinecraftThermalChunkAttachment) (Object) chunk;
        DormantChunkThermalState previousDormant = attachment.frostedheart$getDormantThermalState();
        BlockState[] savedBrick = snapshotBrick(level, brickOrigin);
        long baseTick = level.getGameTime();
        long elapsedTicks = 6_000L; // 300 seconds = 5 minutes.

        BlockPos dirtPos = brickOrigin.offset(0, 0, 0);
        BlockPos stonePos = brickOrigin.offset(1, 0, 0);
        BlockPos planksPos = brickOrigin.offset(2, 0, 0);
        BlockPos icePos = brickOrigin.offset(3, 0, 0);
        BlockPos packedSnowPos = brickOrigin.offset(0, 0, 1);
        BlockPos condensedOrePos = brickOrigin.offset(1, 0, 1);
        BlockPos midTransitionDirtPos = brickOrigin.offset(2, 0, 1);
        BlockPos completedPermafrostPos = brickOrigin.offset(3, 0, 1);
        BlockPos airPos = brickOrigin.offset(1, 1, 1);

        try {
            attachment.frostedheart$setDormantThermalState(null);
            clearBrick(level, brickOrigin);

            BlockState dirtState = Blocks.DIRT.defaultBlockState();
            BlockState stoneState = Blocks.STONE.defaultBlockState();
            BlockState planksState = Blocks.OAK_PLANKS.defaultBlockState();
            BlockState iceState = Blocks.ICE.defaultBlockState();
            BlockState packedSnowState = FHBlocks.PACKED_SNOW.get().defaultBlockState();
            BlockState condensedOreState = FHBlocks.CONDENSED_IRON_ORE_BLOCK.get().defaultBlockState();
            BlockState permafrostState = FHBlocks.DIRT_PERMAFROST.get().defaultBlockState();

            level.setBlockAndUpdate(dirtPos, dirtState);
            level.setBlockAndUpdate(stonePos, stoneState);
            level.setBlockAndUpdate(planksPos, planksState);
            level.setBlockAndUpdate(icePos, iceState);
            level.setBlockAndUpdate(packedSnowPos, packedSnowState);
            level.setBlockAndUpdate(condensedOrePos, condensedOreState);
            level.setBlockAndUpdate(midTransitionDirtPos, dirtState);
            level.setBlockAndUpdate(completedPermafrostPos, permafrostState);
            level.setBlockAndUpdate(airPos, Blocks.AIR.defaultBlockState());

            MaterialThermalLaw dirtLaw = MinecraftThermalProfiles.materialLaw(dirtState);
            MaterialThermalLaw permafrostLaw = MinecraftThermalProfiles.materialLaw(permafrostState);
            helper.assertTrue(dirtLaw != null && dirtLaw.cooling() != null && permafrostLaw != null,
                    "Dirt and dirt permafrost must have thermal laws");
            MaterialThermalLaw.Transition dirtCooling = dirtLaw.cooling();
            double midLatentH = 0.5D * (dirtCooling.sourceEnthalpyJ() + dirtCooling.targetEnthalpyJ());

            int sectionX = brickOrigin.getX() >> 4;
            int sectionY = brickOrigin.getY() >> 4;
            int sectionZ = brickOrigin.getZ() >> 4;
            long sectionKey = SectionPos.asLong(sectionX, sectionY, sectionZ);
            int brick = brickIndex(brickOrigin);

            double sectionNatural = WorldTemperature.naturalAir(level, brickOrigin);
            AirFieldCheckpoint.Capture airCapture = new AirFieldCheckpoint.Capture(sectionNatural).atTick(baseTick);
            long airMask = 0L;
            int airCount = 0;
            for (int cell = 0; cell < 64; cell++) {
                BlockPos cellPos = brickOrigin.offset(cell & 3, cell >>> 4, (cell >>> 2) & 3);
                if (level.getBlockState(cellPos).isAir()) {
                    airMask |= 1L << cell;
                    airCount++;
                }
            }
            double[] airTemps = new double[airCount];
            Arrays.fill(airTemps, 20.0D);
            airCapture.addCellBrick(
                    SectionPos.sectionToBlockCoord(sectionX),
                    SectionPos.sectionToBlockCoord(sectionY),
                    SectionPos.sectionToBlockCoord(sectionZ),
                    brick,
                    airMask,
                    airTemps);

            // Place the mid-transition dirt 30 s before futureTick so it stays strictly inside the plateau.
            long futureTick = baseTick + elapsedTicks;
            long recentTick = futureTick - 600L;

            MaterialSectionState materials = null;
            materials = addSensibleMaterial(materials, dirtPos, dirtState, 20.0D, baseTick);
            materials = addSensibleMaterial(materials, stonePos, stoneState, 20.0D, baseTick);
            materials = addSensibleMaterial(materials, planksPos, planksState, 20.0D, baseTick);
            materials = addSensibleMaterial(materials, icePos, iceState, -2.0D, baseTick);
            materials = addSensibleMaterial(materials, packedSnowPos, packedSnowState, 20.0D, baseTick);
            materials = addSensibleMaterial(materials, condensedOrePos, condensedOreState, 20.0D, baseTick);
            materials = MaterialSectionState.startPhase(
                    materials,
                    pageBlockIndex(midTransitionDirtPos),
                    Block.getId(dirtState),
                    dirtLaw,
                    midLatentH,
                    MaterialThermalLaw.COOLING,
                    recentTick);
            // Completed dirt cooling checkpoint while the live world block is already dirt_permafrost.
            materials = MaterialSectionState.startPhase(
                    materials,
                    pageBlockIndex(completedPermafrostPos),
                    Block.getId(dirtState),
                    dirtLaw,
                    dirtCooling.targetEnthalpyJ(),
                    MaterialThermalLaw.COOLING,
                    baseTick);

            DormantChunkThermalState dormant = new DormantChunkThermalState(chunk.getMinSection(), chunk.getSectionsCount());
            dormant.replace(sectionY, new DormantChunkThermalState.SectionEntry(baseTick, sectionNatural, airCapture.finish()));
            dormant.replaceMaterials(sectionY, materials);

            // Attach an aged coldPending checkpoint to verify production drainPendingSources uses 1800 s.
            PendingHeatCheckpoint.Builder pendingBuilder = new PendingHeatCheckpoint.Builder(1);
            pendingBuilder.add(airPos.asLong(), (byte) 0, -1, baseTick, baseTick, 10_000.0D);
            PendingHeatCheckpoint coldPending = pendingBuilder.build(baseTick);
            dormant.setPending(coldPending, coldPending, 0L);

            attachment.frostedheart$setDormantThermalState(dormant);
            ((ServerLevelData) level.getLevelData()).setGameTime(futureTick);

            double cabinRate = DormantThermalCooling.rate(CABIN_HALF_LIFE_S);
            double phaseRate = DormantThermalCooling.rate(PHASE_HALF_LIFE_S);
            double cabinFactor = DormantThermalCooling.factor(baseTick, futureTick, cabinRate);
            double phaseFactor = DormantThermalCooling.factor(baseTick, futureTick, phaseRate);

            double airNatural = WorldTemperature.naturalAir(level, airPos);
            double expectedAirC = DormantThermalCooling.temperature(20.0D, airNatural, cabinFactor);
            double dormantAirC = dormant.sampleAt(
                    airPos.getX() + 0.5D, airPos.getY() + 0.5D, airPos.getZ() + 0.5D,
                    futureTick, MinecraftThermalInput.dormantHalfLifeSeconds(), level, new BlockPos.MutableBlockPos());
            assertNear(helper, expectedAirC, dormantAirC, 0.25D,
                    "Dormant cabin air must cool on 1800 s half-life");

            double expectedDirtC = DormantThermalCooling.temperature(20.0D, WorldTemperature.naturalAir(level, dirtPos), cabinFactor);
            double expectedStoneC = DormantThermalCooling.temperature(20.0D, WorldTemperature.naturalAir(level, stonePos), cabinFactor);
            double expectedPlanksC = DormantThermalCooling.temperature(20.0D, WorldTemperature.naturalAir(level, planksPos), cabinFactor);
            double expectedPackedSnowC = DormantThermalCooling.temperature(20.0D, WorldTemperature.naturalAir(level, packedSnowPos), cabinFactor);
            double expectedCondensedOreC = DormantThermalCooling.temperature(20.0D, WorldTemperature.naturalAir(level, condensedOrePos), cabinFactor);
            double expectedIceC = DormantThermalCooling.temperature(-2.0D, WorldTemperature.naturalAir(level, icePos), phaseFactor);

            assertNear(helper, expectedDirtC, MinecraftThermalInput.materialTemperature(level, dirtPos), 0.25D,
                    "Dormant sensible dirt floor must retain warmth on 1800 s half-life");
            assertNear(helper, expectedStoneC, MinecraftThermalInput.materialTemperature(level, stonePos), 0.25D,
                    "Dormant stone wall must retain warmth on 1800 s half-life");
            assertNear(helper, expectedPlanksC, MinecraftThermalInput.materialTemperature(level, planksPos), 0.25D,
                    "Dormant planks must retain warmth on 1800 s half-life");
            assertNear(helper, expectedPackedSnowC, MinecraftThermalInput.materialTemperature(level, packedSnowPos), 0.25D,
                    "Dormant packed snow solid block must retain warmth on 1800 s half-life");
            assertNear(helper, expectedCondensedOreC, MinecraftThermalInput.materialTemperature(level, condensedOrePos), 0.25D,
                    "Dormant condensed ore solid block must retain warmth on 1800 s half-life");
            assertNear(helper, expectedIceC, MinecraftThermalInput.materialTemperature(level, icePos), 0.25D,
                    "Dormant ice must cool on 30 s phase half-life");

            MinecraftThermalInput input = MinecraftThermalInput.start(level, airPos);
            helper.assertTrue(input != null, "Active thermal input must start");
            input.drainPendingSourcesForChunkForTest(chunk.getPos().toLong(), futureTick);
            PendingHeatCheckpoint restoredPending = input.physicalSourcesForTest()
                    .capturePendingForChunk(chunk.getPos().toLong(), futureTick, null);
            double restoredPendingJ = totalPendingJoules(restoredPending);
            double expectedPendingJ = 10_000.0D * cabinFactor;
            assertNear(helper, expectedPendingJ, restoredPendingJ, 25.0D,
                    "Production pending heat restoration must cool on 1800 s half-life");

            input.residencyForTest().ensureBricksResident(sectionKey, 1L << brick, futureTick, true);
            helper.assertTrue((input.fieldForTest().allocatedBricks(sectionKey) & (1L << brick)) != 0L,
                    "Target brick must be resident after dormant reload");

            TiledThermalField field = input.fieldForTest();
            TiledThermalField.Sample airSample = new TiledThermalField.Sample();
            helper.assertTrue(
                    field.sampleAir(airPos.getX() + 0.5D, airPos.getY() + 0.5D, airPos.getZ() + 0.5D, airSample),
                    "Restored cabin air brick must be readable in live field");
            assertNear(helper, expectedAirC, airSample.temperatureC(), 0.35D,
                    "Restored live cabin air must inherit 1800 s projected temperature");

            TiledThermalField.Sample matSample = new TiledThermalField.Sample();
            helper.assertTrue(field.read(dirtPos.asLong(), true, matSample), "Restored dirt cell must be readable");
            assertNear(helper, expectedDirtC, matSample.temperatureC(), 0.35D,
                    "Restored live dirt floor must inherit 1800 s projected temperature");

            helper.assertTrue(field.read(stonePos.asLong(), true, matSample), "Restored stone cell must be readable");
            assertNear(helper, expectedStoneC, matSample.temperatureC(), 0.35D,
                    "Restored live stone must inherit 1800 s projected temperature");

            helper.assertTrue(field.read(icePos.asLong(), true, matSample), "Restored ice cell must be readable");
            assertNear(helper, expectedIceC, matSample.temperatureC(), 0.35D,
                    "Restored live ice must inherit 30 s projected temperature");

            // Mid-transition dirt restored into live field must advance its plateau at 30 s phase rate.
            MaterialSample expectedLiveMid = new MaterialSample();
            expectedLiveMid.setStored(midLatentH, dirtLaw, MaterialThermalLaw.COOLING, recentTick);
            DormantThermalCooling.project(expectedLiveMid, futureTick, WorldTemperature.naturalAir(level, midTransitionDirtPos), phaseRate);
            helper.assertTrue(field.read(midTransitionDirtPos.asLong(), true, matSample),
                    "Restored mid-transition dirt cell must be readable");
            assertNear(helper, expectedLiveMid.enthalpyJ(), matSample.enthalpyJ(), 5.0D,
                    "Restored live mid-transition dirt must advance plateau on 30 s phase half-life");

            // Completed dirt cooling record restored onto live dirt_permafrost must project permafrost sensibly on 1800 s.
            double permafrostStartC = permafrostLaw.temperatureC(dirtCooling.targetEnthalpyJ(), MaterialThermalLaw.SENSIBLE);
            double permafrostNatural = WorldTemperature.naturalAir(level, completedPermafrostPos);
            double expectedPermafrostC = DormantThermalCooling.temperature(permafrostStartC, permafrostNatural, cabinFactor);
            helper.assertTrue(field.read(completedPermafrostPos.asLong(), true, matSample),
                    "Restored completed-transition permafrost cell must be readable");
            assertNear(helper, expectedPermafrostC, matSample.temperatureC(), 0.35D,
                    "Completed dirt->permafrost fallback must project live permafrost on 1800 s sensible half-life");
        } finally {
            MinecraftThermalInput.closeActiveLevel(level);
            DormantThermalMaintenance.unload(chunk);
            ((ServerLevelData) level.getLevelData()).setGameTime(baseTick);
            attachment.frostedheart$setDormantThermalState(null);
            restoreBrick(level, brickOrigin, savedBrick);
            attachment.frostedheart$setDormantThermalState(previousDormant);
            if (previousDormant != null) {
                DormantThermalMaintenance.loaded(chunk);
            }
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "stage3_dormant_phase_split", timeoutTicks = 120)
    public static void phaseMaterialsAndMidTransitionRecordsCoolOnShortHalfLife(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);

        BlockPos brickOrigin = coldBrickOrigin(helper);
        // Mild section (y = 16, natural ~ -6.6 C) keeps both ice (< 0 C) and dirt (> -10 C) strictly sensible.
        BlockPos mildBrickOrigin = new BlockPos(brickOrigin.getX(), 16, brickOrigin.getZ());
        LevelChunk chunk = level.getChunkAt(brickOrigin);
        DormantThermalMaintenance.unload(chunk);
        MinecraftThermalChunkAttachment attachment = (MinecraftThermalChunkAttachment) (Object) chunk;
        DormantChunkThermalState previousDormant = attachment.frostedheart$getDormantThermalState();
        BlockState[] savedColdBrick = snapshotBrick(level, brickOrigin);
        BlockState[] savedMildBrick = snapshotBrick(level, mildBrickOrigin);
        long baseTick = level.getGameTime();
        long elapsedTicks = 600L; // 30 seconds = 1 phase half-life.

        BlockPos waterPos = brickOrigin.offset(0, 0, 0);
        BlockPos thinIcePos = brickOrigin.offset(1, 0, 0);
        BlockPos snowSupportPos = brickOrigin.offset(2, 0, 0);
        BlockPos snowPos = brickOrigin.offset(2, 1, 0);
        BlockPos sensibleDirtPos = brickOrigin.offset(3, 0, 0);
        BlockPos midTransitionDirtPos = brickOrigin.offset(0, 0, 1);
        BlockPos iciclePos = brickOrigin.offset(1, 0, 1);
        BlockPos magmaPos = brickOrigin.offset(2, 0, 1);
        BlockPos lavaPos = brickOrigin.offset(3, 0, 1);

        BlockPos retireIcePos = mildBrickOrigin.offset(1, 0, 1);
        BlockPos retainDirtPos = mildBrickOrigin.offset(2, 0, 1);
        BlockPos retainYoungIcePos = mildBrickOrigin.offset(3, 0, 1);

        try {
            attachment.frostedheart$setDormantThermalState(null);
            clearBrick(level, brickOrigin);
            clearBrick(level, mildBrickOrigin);

            BlockState waterState = Blocks.WATER.defaultBlockState();
            BlockState iceState = Blocks.ICE.defaultBlockState();
            BlockState thinIceState = FHBlocks.THIN_ICE_BLOCK.get().defaultBlockState();
            BlockState snowState = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 4);
            BlockState dirtState = Blocks.DIRT.defaultBlockState();
            BlockState icicleState = FHBlocks.ICICLE.get().defaultBlockState();
            BlockState magmaState = Blocks.MAGMA_BLOCK.defaultBlockState();
            BlockState lavaState = Blocks.LAVA.defaultBlockState();

            level.setBlockAndUpdate(waterPos, waterState);
            level.setBlockAndUpdate(thinIcePos, thinIceState);
            level.setBlockAndUpdate(snowSupportPos, Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(snowPos, snowState);
            level.setBlockAndUpdate(sensibleDirtPos, dirtState);
            level.setBlockAndUpdate(midTransitionDirtPos, dirtState);
            level.setBlockAndUpdate(iciclePos.above(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(iciclePos, icicleState);
            helper.assertTrue(level.getBlockState(iciclePos).is(FHBlocks.ICICLE.get()),
                    "Icicle must survive below stone ceiling: " + level.getBlockState(iciclePos));
            level.setBlockAndUpdate(magmaPos, magmaState);
            level.setBlockAndUpdate(lavaPos, lavaState);
            level.setBlockAndUpdate(retireIcePos, iceState);
            level.setBlockAndUpdate(retainDirtPos, dirtState);
            level.setBlockAndUpdate(retainYoungIcePos, iceState);

            MaterialThermalLaw dirtLaw = MinecraftThermalProfiles.materialLaw(dirtState);
            MaterialThermalLaw waterLaw = MinecraftThermalProfiles.materialLaw(waterState);
            MaterialThermalLaw lavaLaw = MinecraftThermalProfiles.materialLaw(lavaState);
            MaterialThermalLaw magmaLaw = MinecraftThermalProfiles.materialLaw(magmaState);
            helper.assertTrue(dirtLaw != null && dirtLaw.cooling() != null && waterLaw != null && lavaLaw != null && magmaLaw != null,
                    "Test blocks must have material laws");
            MaterialThermalLaw.Transition dirtCooling = dirtLaw.cooling();
            double halfLatentH = 0.5D * (dirtCooling.sourceEnthalpyJ() + dirtCooling.targetEnthalpyJ());

            double retireIceNatural = WorldTemperature.naturalAir(level, retireIcePos);
            double retainDirtNatural = WorldTemperature.naturalAir(level, retainDirtPos);
            helper.assertTrue(
                    retireIceNatural + 0.8D < 0.0D && retainDirtNatural + 0.8D > dirtCooling.transitionTemperatureC(),
                    "Mild section must keep both ice and dirt strictly sensible: natural=" + retainDirtNatural);

            MaterialSectionState materials = null;
            materials = addSensibleMaterial(materials, waterPos, waterState, 15.0D, baseTick);
            materials = addSensibleMaterial(materials, thinIcePos, thinIceState, -2.0D, baseTick);
            materials = addSensibleMaterial(materials, snowPos, snowState, -2.0D, baseTick);
            materials = addSensibleMaterial(materials, sensibleDirtPos, dirtState, 20.0D, baseTick);
            materials = MaterialSectionState.startPhase(
                    materials,
                    pageBlockIndex(midTransitionDirtPos),
                    Block.getId(dirtState),
                    dirtLaw,
                    halfLatentH,
                    MaterialThermalLaw.COOLING,
                    baseTick);
            materials = addSensibleMaterial(materials, iciclePos, icicleState, -2.0D, baseTick);
            materials = addSensibleMaterial(materials, magmaPos, magmaState, 500.0D, baseTick);
            materials = addSensibleMaterial(materials, lavaPos, lavaState, 1000.0D, baseTick);

            // Mixed savedTicks in mildSection exercise per-rate fraction cache invalidation in DormantThermalMaintenance.
            MaterialSectionState mildMaterials = null;
            mildMaterials = addSensibleMaterial(mildMaterials, retireIcePos, iceState, retireIceNatural + 0.8D, baseTick);
            mildMaterials = addSensibleMaterial(mildMaterials, retainDirtPos, dirtState, retainDirtNatural + 0.8D, baseTick);
            // Younger ice record (savedTick = baseTick + 400 -> 10 s elapsed -> 0.8 * 2^(-1/3) = 0.635 C > 0.5 C) must retain.
            mildMaterials = addSensibleMaterial(mildMaterials, retainYoungIcePos, iceState, retireIceNatural + 0.8D, baseTick + 400L);

            int sectionY = brickOrigin.getY() >> 4;
            int mildSectionY = mildBrickOrigin.getY() >> 4;
            DormantChunkThermalState dormant = new DormantChunkThermalState(chunk.getMinSection(), chunk.getSectionsCount());
            dormant.replaceMaterials(sectionY, materials);
            dormant.replaceMaterials(mildSectionY, mildMaterials);
            attachment.frostedheart$setDormantThermalState(dormant);

            long futureTick = baseTick + elapsedTicks;
            ((ServerLevelData) level.getLevelData()).setGameTime(futureTick);

            double cabinRate = DormantThermalCooling.rate(CABIN_HALF_LIFE_S);
            double phaseRate = DormantThermalCooling.rate(PHASE_HALF_LIFE_S);
            double cabinFactor = DormantThermalCooling.factor(baseTick, futureTick, cabinRate);
            double phaseFactor = DormantThermalCooling.factor(baseTick, futureTick, phaseRate);

            // Latent-aware water oracle (handles any season/natural temperature cleanly).
            MaterialSample expectedWater = new MaterialSample();
            expectedWater.setStored(waterLaw.enthalpyAtTemperature(15.0D), waterLaw, MaterialThermalLaw.SENSIBLE, baseTick);
            DormantThermalCooling.project(expectedWater, futureTick, WorldTemperature.naturalAir(level, waterPos), phaseRate);
            assertNear(helper, expectedWater.temperatureC(), MinecraftThermalInput.materialTemperature(level, waterPos), 0.25D,
                    "Dormant sensible water must cool on 30 s phase half-life");

            assertNear(helper,
                    DormantThermalCooling.temperature(-2.0D, WorldTemperature.naturalAir(level, thinIcePos), phaseFactor),
                    MinecraftThermalInput.materialTemperature(level, thinIcePos),
                    0.25D,
                    "Dormant thin ice must cool on 30 s phase half-life");
            assertNear(helper,
                    DormantThermalCooling.temperature(-2.0D, WorldTemperature.naturalAir(level, snowPos), phaseFactor),
                    MinecraftThermalInput.materialTemperature(level, snowPos),
                    0.25D,
                    "Dormant snow must cool on 30 s phase half-life");
            assertNear(helper,
                    DormantThermalCooling.temperature(-2.0D, WorldTemperature.naturalAir(level, iciclePos), phaseFactor),
                    MinecraftThermalInput.materialTemperature(level, iciclePos),
                    0.25D,
                    "Dormant icicle must cool on 30 s phase half-life");

            MaterialSample expectedMagma = new MaterialSample();
            expectedMagma.setStored(magmaLaw.enthalpyAtTemperature(500.0D), magmaLaw, MaterialThermalLaw.SENSIBLE, baseTick);
            DormantThermalCooling.project(expectedMagma, futureTick, WorldTemperature.naturalAir(level, magmaPos), phaseRate);
            assertNear(helper, expectedMagma.temperatureC(), MinecraftThermalInput.materialTemperature(level, magmaPos), 1.0D,
                    "Dormant magma block must cool on 30 s phase half-life");

            MaterialSample expectedLava = new MaterialSample();
            expectedLava.setStored(lavaLaw.enthalpyAtTemperature(1000.0D), lavaLaw, MaterialThermalLaw.SENSIBLE, baseTick);
            DormantThermalCooling.project(expectedLava, futureTick, WorldTemperature.naturalAir(level, lavaPos), phaseRate);
            assertNear(helper, expectedLava.temperatureC(), MinecraftThermalInput.materialTemperature(level, lavaPos), 1.0D,
                    "Dormant lava must cool on 30 s phase half-life");

            assertNear(helper,
                    DormantThermalCooling.temperature(20.0D, WorldTemperature.naturalAir(level, sensibleDirtPos), cabinFactor),
                    MinecraftThermalInput.materialTemperature(level, sensibleDirtPos),
                    0.25D,
                    "Dormant sensible dirt must cool on 1800 s cabin half-life");

            MaterialSample midSample = new MaterialSample();
            double midNatural = WorldTemperature.naturalAir(level, midTransitionDirtPos);
            helper.assertTrue(
                    dormant.readMaterial(sectionY, pageBlockIndex(midTransitionDirtPos), Block.getId(dirtState), midSample)
                            == DormantChunkThermalState.MaterialRead.MATCH,
                    "Mid-transition dirt record must exist");
            dormant.projectMaterial(level, midTransitionDirtPos, Block.getId(dirtState), dirtLaw, midSample, new BlockPos.MutableBlockPos());

            MaterialSample expectedPhaseMid = new MaterialSample();
            expectedPhaseMid.setStored(halfLatentH, dirtLaw, MaterialThermalLaw.COOLING, baseTick);
            DormantThermalCooling.project(expectedPhaseMid, futureTick, midNatural, phaseRate);

            MaterialSample slowMid = new MaterialSample();
            slowMid.setStored(halfLatentH, dirtLaw, MaterialThermalLaw.COOLING, baseTick);
            DormantThermalCooling.project(slowMid, futureTick, midNatural, cabinRate);

            helper.assertTrue(
                    Math.abs(expectedPhaseMid.enthalpyJ() - slowMid.enthalpyJ()) > 100.0D,
                    "Cold section must separate 30 s and 1800 s mid-transition dirt flux: phase="
                            + expectedPhaseMid.enthalpyJ() + ", slow=" + slowMid.enthalpyJ() + ", natural=" + midNatural);
            assertNear(helper, expectedPhaseMid.enthalpyJ(), midSample.enthalpyJ(), 1.0D,
                    "Mid-transition dirt must advance on 30 s phase half-life");

            // Verify ThinIcePhaseData repair conductance stays on 30 s phase half-life.
            MaterialThermalLaw thinIceLaw = MinecraftThermalProfiles.materialLaw(thinIceState);
            helper.assertTrue(thinIceLaw != null, "Thin ice must have a material law");
            assertNear(helper,
                    DormantThermalCooling.rate(PHASE_HALF_LIFE_S) * thinIceLaw.capacityJPerK(),
                    MinecraftThermalInput.materialPhaseRepairConductanceWPerK(thinIceState),
                    1e-6D,
                    "Thin ice repair conductance must stay on 30 s phase half-life");

            // Isolate the mild section for maintenance so cold-section phase mutations cannot reset the section cursor.
            dormant.replaceMaterials(sectionY, null);
            long examinedBefore = DormantThermalMaintenance.statistics().examinedRecords();
            DormantThermalMaintenance.loaded(chunk);
            for (int tick = 0; tick < 64; tick++) {
                DormantThermalMaintenance.tick();
                if (DormantThermalMaintenance.statistics().examinedRecords() - examinedBefore >= 3L
                        && !dormant.hasMaterial(mildSectionY, pageBlockIndex(retireIcePos))) {
                    break;
                }
            }
            long examinedDelta = DormantThermalMaintenance.statistics().examinedRecords() - examinedBefore;
            helper.assertTrue(examinedDelta >= 3L,
                    "Maintenance must examine all 3 mild section records: examinedDelta=" + examinedDelta);
            DormantChunkThermalState afterMaint = MinecraftThermalInput.dormantState(chunk);
            helper.assertTrue(afterMaint != null, "Dormant state must remain after maintenance");
            helper.assertTrue(!afterMaint.hasMaterial(mildSectionY, pageBlockIndex(retireIcePos)),
                    "Maintenance must retire dormant ice whose excess cooled below EXIT_C on 30 s half-life");
            helper.assertTrue(afterMaint.hasMaterial(mildSectionY, pageBlockIndex(retainDirtPos)),
                    "Maintenance must retain sensible dirt whose excess stayed above EXIT_C on 1800 s half-life");
            helper.assertTrue(afterMaint.hasMaterial(mildSectionY, pageBlockIndex(retainYoungIcePos)),
                    "Maintenance must respect per-record savedTick cache and retain younger ice record");
        } finally {
            MinecraftThermalInput.closeActiveLevel(level);
            DormantThermalMaintenance.unload(chunk);
            ((ServerLevelData) level.getLevelData()).setGameTime(baseTick);
            attachment.frostedheart$setDormantThermalState(null);
            restoreBrick(level, brickOrigin, savedColdBrick);
            restoreBrick(level, mildBrickOrigin, savedMildBrick);
            attachment.frostedheart$setDormantThermalState(previousDormant);
            if (previousDormant != null) {
                DormantThermalMaintenance.loaded(chunk);
            }
        }
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "stage3_dormant_edit_and_ir", timeoutTicks = 120)
    public static void dormantEditAndInfraredMatchPerRecordHalfLife(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);

        BlockPos brickOrigin = coldBrickOrigin(helper);
        LevelChunk chunk = level.getChunkAt(brickOrigin);
        DormantThermalMaintenance.unload(chunk);
        MinecraftThermalChunkAttachment attachment = (MinecraftThermalChunkAttachment) (Object) chunk;
        DormantChunkThermalState previousDormant = attachment.frostedheart$getDormantThermalState();
        BlockState[] savedBrick = snapshotBrick(level, brickOrigin);
        ServerPlayer player = FakePlayerFactory.getMinecraft(level);
        double oldPlayerX = player.getX();
        double oldPlayerY = player.getY();
        double oldPlayerZ = player.getZ();
        long baseTick = level.getGameTime();
        long elapsedTicks = 600L; // 30 seconds = 1 phase half-life.
        long midTick = baseTick + 200L; // 20 seconds elapsed by futureTick -> exercises mixed savedTick caches.

        BlockPos dirtPos = brickOrigin.offset(0, 0, 0);
        BlockPos stonePos = brickOrigin.offset(0, 0, 1);
        BlockPos icePos = brickOrigin.offset(1, 0, 0);
        BlockPos youngIcePos = brickOrigin.offset(1, 0, 1);
        BlockPos snowSupportPos = brickOrigin.offset(2, 0, 0);
        BlockPos snowPos = brickOrigin.offset(2, 1, 0);
        BlockPos farmlandPos = brickOrigin.offset(3, 0, 0);
        BlockPos midFarmPos = brickOrigin.offset(3, 0, 1);

        try {
            attachment.frostedheart$setDormantThermalState(null);
            clearBrick(level, brickOrigin);

            BlockState dirtState = Blocks.DIRT.defaultBlockState();
            BlockState stoneState = Blocks.STONE.defaultBlockState();
            BlockState iceState = Blocks.ICE.defaultBlockState();
            BlockState snowTwoState = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2);
            BlockState snowThreeState = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3);
            BlockState dryFarmState = Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 0);
            BlockState wetFarmState = Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 1);

            level.setBlockAndUpdate(dirtPos, dirtState);
            level.setBlockAndUpdate(stonePos, stoneState);
            level.setBlockAndUpdate(icePos, iceState);
            level.setBlockAndUpdate(youngIcePos, iceState);
            level.setBlockAndUpdate(snowSupportPos, stoneState);
            level.setBlockAndUpdate(snowPos, snowTwoState);
            level.setBlockAndUpdate(farmlandPos, dryFarmState);
            level.setBlockAndUpdate(midFarmPos, dryFarmState);

            MaterialThermalLaw farmLaw = MinecraftThermalProfiles.materialLaw(dryFarmState);
            helper.assertTrue(farmLaw != null && farmLaw.cooling() != null, "Farmland must have a cooling transition law");
            MaterialThermalLaw.Transition farmCooling = farmLaw.cooling();
            double midFarmLatentH = 0.5D * (farmCooling.sourceEnthalpyJ() + farmCooling.targetEnthalpyJ());

            MaterialSectionState materials = null;
            materials = addSensibleMaterial(materials, dirtPos, dirtState, 20.0D, baseTick);
            materials = addSensibleMaterial(materials, stonePos, stoneState, 20.0D, midTick);
            materials = addSensibleMaterial(materials, icePos, iceState, -2.0D, baseTick);
            materials = addSensibleMaterial(materials, youngIcePos, iceState, -2.0D, midTick);
            materials = addSensibleMaterial(materials, snowPos, snowTwoState, -2.0D, baseTick);
            materials = addSensibleMaterial(materials, farmlandPos, dryFarmState, 20.0D, baseTick);
            materials = MaterialSectionState.startPhase(
                    materials,
                    pageBlockIndex(midFarmPos),
                    Block.getId(dryFarmState),
                    farmLaw,
                    midFarmLatentH,
                    MaterialThermalLaw.COOLING,
                    baseTick);

            int sectionY = brickOrigin.getY() >> 4;
            DormantChunkThermalState dormant = new DormantChunkThermalState(chunk.getMinSection(), chunk.getSectionsCount());
            dormant.replaceMaterials(sectionY, materials);
            attachment.frostedheart$setDormantThermalState(dormant);

            long futureTick = baseTick + elapsedTicks;
            ((ServerLevelData) level.getLevelData()).setGameTime(futureTick);

            double cabinRate = DormantThermalCooling.rate(CABIN_HALF_LIFE_S);
            double phaseRate = DormantThermalCooling.rate(PHASE_HALF_LIFE_S);

            // 1. Verify InfraredCapture matches independent 1800 s / 30 s oracles across mixed savedTicks.
            player.setPos(dirtPos.getX() + 0.5D, dirtPos.getY(), dirtPos.getZ() + 0.5D);
            MinecraftThermalInput.InfraredSnapshot snapshot = MinecraftThermalInput.captureInfraredSnapshot(
                    player, true, 0L, 0L, 0, new long[12], false, new long[0], 0L, 0L);
            helper.assertTrue(snapshot != null && snapshot.brickRecords().length > 0,
                    "Full infrared snapshot must include stored brick");

            int targetAddress = 364 * 64 + brickIndex(brickOrigin);
            short[] decoded = new short[64];
            boolean foundBrick = false;
            InfraredBrickCodec.Decoder decoder = new InfraredBrickCodec.Decoder();
            for (byte[] record : snapshot.brickRecords()) {
                FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(record));
                try {
                    int address;
                    while ((address = decoder.readRecord(buffer, decoded)) >= 0) {
                        if (address == targetAddress) {
                            short expectedDirt = InfraredBrickCodec.quantize(DormantThermalCooling.temperature(
                                    20.0D, WorldTemperature.naturalAir(level, dirtPos),
                                    DormantThermalCooling.factor(baseTick, futureTick, cabinRate)));
                            short expectedStone = InfraredBrickCodec.quantize(DormantThermalCooling.temperature(
                                    20.0D, WorldTemperature.naturalAir(level, stonePos),
                                    DormantThermalCooling.factor(midTick, futureTick, cabinRate)));
                            short expectedIce = InfraredBrickCodec.quantize(DormantThermalCooling.temperature(
                                    -2.0D, WorldTemperature.naturalAir(level, icePos),
                                    DormantThermalCooling.factor(baseTick, futureTick, phaseRate)));
                            short expectedYoungIce = InfraredBrickCodec.quantize(DormantThermalCooling.temperature(
                                    -2.0D, WorldTemperature.naturalAir(level, youngIcePos),
                                    DormantThermalCooling.factor(midTick, futureTick, phaseRate)));

                            helper.assertTrue(Math.abs(decoded[brickCellIndex(dirtPos)] - expectedDirt) <= 1,
                                    "IR dirt value must match independent 1800 s oracle: ir="
                                            + decoded[brickCellIndex(dirtPos)] + ", expected=" + expectedDirt);
                            helper.assertTrue(Math.abs(decoded[brickCellIndex(stonePos)] - expectedStone) <= 1,
                                    "IR stone (midTick) must match independent 1800 s oracle: ir="
                                            + decoded[brickCellIndex(stonePos)] + ", expected=" + expectedStone);
                            helper.assertTrue(Math.abs(decoded[brickCellIndex(icePos)] - expectedIce) <= 1,
                                    "IR ice value must match independent 30 s oracle: ir="
                                            + decoded[brickCellIndex(icePos)] + ", expected=" + expectedIce);
                            helper.assertTrue(Math.abs(decoded[brickCellIndex(youngIcePos)] - expectedYoungIce) <= 1,
                                    "IR young ice (midTick) must match independent 30 s oracle: ir="
                                            + decoded[brickCellIndex(youngIcePos)] + ", expected=" + expectedYoungIce);
                            foundBrick = true;
                        }
                    }
                } finally {
                    buffer.release();
                }
            }
            helper.assertTrue(foundBrick, "Infrared snapshot must contain the target brick");

            // 2. Verify dormant edits project snow (30 s), sensible farmland (1800 s), and mid-transition farmland (30 s).
            double snowNatural = WorldTemperature.naturalAir(level, snowPos);
            MaterialThermalLaw snowTwoLaw = MinecraftThermalProfiles.materialLaw(snowTwoState);
            MaterialThermalLaw snowThreeLaw = MinecraftThermalProfiles.materialLaw(snowThreeState);
            helper.assertTrue(snowTwoLaw != null && snowThreeLaw != null, "Snow layers must have material laws");
            MaterialSample expectedSnowBeforeEdit = new MaterialSample();
            expectedSnowBeforeEdit.setStored(snowTwoLaw.enthalpyAtTemperature(-2.0D), snowTwoLaw, MaterialThermalLaw.SENSIBLE, baseTick);
            DormantThermalCooling.project(expectedSnowBeforeEdit, futureTick, snowNatural, phaseRate);
            double expectedSnowAfterEnergy = snowTwoLaw.afterMassChange(expectedSnowBeforeEdit.enthalpyJ(), snowThreeLaw, snowNatural);
            double expectedSnowAfterC = snowThreeLaw.temperatureC(expectedSnowAfterEnergy, MaterialThermalLaw.SENSIBLE);

            level.setBlockAndUpdate(snowPos, snowThreeState);
            helper.assertTrue(level.getBlockState(snowPos).equals(snowThreeState),
                    "Snow layer update must persist on stone support: " + level.getBlockState(snowPos));
            assertNear(helper, expectedSnowAfterC, MinecraftThermalInput.materialTemperature(level, snowPos), 0.25D,
                    "Dormant snow mass change must project old snow on 30 s phase half-life");

            double farmNatural = WorldTemperature.naturalAir(level, farmlandPos);
            double expectedFarmAfterC = DormantThermalCooling.temperature(
                    20.0D, farmNatural, DormantThermalCooling.factor(baseTick, futureTick, cabinRate));
            level.setBlockAndUpdate(farmlandPos, wetFarmState);
            assertNear(helper, expectedFarmAfterC, MinecraftThermalInput.materialTemperature(level, farmlandPos), 0.25D,
                    "Dormant sensible farmland moisture edit must project on 1800 s cabin half-life");

            double midFarmNatural = WorldTemperature.naturalAir(level, midFarmPos);
            MaterialSample expectedMidFarm = new MaterialSample();
            expectedMidFarm.setStored(midFarmLatentH, farmLaw, MaterialThermalLaw.COOLING, baseTick);
            DormantThermalCooling.project(expectedMidFarm, futureTick, midFarmNatural, phaseRate);
            level.setBlockAndUpdate(midFarmPos, wetFarmState);
            MaterialSample actualMidFarm = new MaterialSample();
            helper.assertTrue(
                    dormant.readMaterial(sectionY, pageBlockIndex(midFarmPos), Block.getId(wetFarmState), actualMidFarm)
                            == DormantChunkThermalState.MaterialRead.MATCH,
                    "Edited mid-transition farmland record must persist with updated stateId");
            assertNear(helper, expectedMidFarm.enthalpyJ(), actualMidFarm.enthalpyJ(), 5.0D,
                    "Dormant edit on mid-transition farmland must project plateau on 30 s phase half-life");
        } finally {
            player.setPos(oldPlayerX, oldPlayerY, oldPlayerZ);
            MinecraftThermalInput.closeActiveLevel(level);
            DormantThermalMaintenance.unload(chunk);
            ((ServerLevelData) level.getLevelData()).setGameTime(baseTick);
            attachment.frostedheart$setDormantThermalState(null);
            restoreBrick(level, brickOrigin, savedBrick);
            attachment.frostedheart$setDormantThermalState(previousDormant);
            if (previousDormant != null) {
                DormantThermalMaintenance.loaded(chunk);
            }
        }
        helper.succeed();
    }

    private static double totalPendingJoules(PendingHeatCheckpoint checkpoint) {
        if (checkpoint == null || checkpoint.empty()) {
            return 0.0D;
        }
        double total = 0.0D;
        for (int index = 0; index < checkpoint.size(); index++) {
            total += checkpoint.energyJ(index);
        }
        return total;
    }

    private static MaterialSectionState addSensibleMaterial(
            MaterialSectionState existing,
            BlockPos pos,
            BlockState state,
            double temperatureC,
            long tick) {
        MaterialThermalLaw law = MinecraftThermalProfiles.materialLaw(state);
        if (law == null) {
            throw new IllegalStateException("Missing material law for " + state);
        }
        return MaterialSectionState.startPhase(
                existing,
                pageBlockIndex(pos),
                Block.getId(state),
                law,
                law.enthalpyAtTemperature(temperatureC),
                MaterialThermalLaw.SENSIBLE,
                tick);
    }

    private static BlockState[] snapshotBrick(ServerLevel level, BlockPos brickOrigin) {
        BlockState[] saved = new BlockState[64];
        for (int cell = 0; cell < 64; cell++) {
            saved[cell] = level.getBlockState(brickOrigin.offset(cell & 3, cell >>> 4, (cell >>> 2) & 3));
        }
        return saved;
    }

    private static void restoreBrick(ServerLevel level, BlockPos brickOrigin, BlockState[] saved) {
        for (int cell = 0; cell < 64; cell++) {
            if (saved[cell] != null) {
                level.setBlockAndUpdate(brickOrigin.offset(cell & 3, cell >>> 4, (cell >>> 2) & 3), saved[cell]);
            }
        }
    }

    private static void clearBrick(ServerLevel level, BlockPos brickOrigin) {
        for (int dy = 0; dy < 4; dy++) {
            for (int dz = 0; dz < 4; dz++) {
                for (int dx = 0; dx < 4; dx++) {
                    level.setBlockAndUpdate(brickOrigin.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static BlockPos coldBrickOrigin(GameTestHelper helper) {
        BlockPos base = helper.absolutePos(new BlockPos(2, 2, 2));
        return new BlockPos(base.getX() & ~15, COLD_SECTION_Y << 4, base.getZ() & ~15);
    }

    private static int brickIndex(BlockPos pos) {
        return ((pos.getX() & 15) >>> 2) | (((pos.getZ() & 15) >>> 2) << 2) | (((pos.getY() & 15) >>> 2) << 4);
    }

    private static int brickCellIndex(BlockPos pos) {
        return (pos.getX() & 3) | ((pos.getZ() & 3) << 2) | ((pos.getY() & 3) << 4);
    }

    private static int pageBlockIndex(BlockPos pos) {
        return (pos.getX() & 15) | ((pos.getZ() & 15) << 4) | ((pos.getY() & 15) << 8);
    }

    private static void assertNear(GameTestHelper helper, double expected, double actual, double tolerance, String message) {
        helper.assertTrue(
                Double.isFinite(actual) && Math.abs(expected - actual) <= tolerance,
                message + ": expected=" + expected + ", actual=" + actual + ", tol=" + tolerance);
    }
}
