package com.teammoeg.frostedheart.content.climate.block;

import static com.teammoeg.frostedheart.content.climate.WorldTemperature.BlockTemperatureUse.PHASE_CHANGE;
import static com.teammoeg.frostedheart.content.climate.WorldTemperature.BlockTemperatureUse.SURROUNDINGS;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticField;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalFieldKey;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MinecraftThermalChunkAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftGameplayFields;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.ThermalStoredFixtureSupport;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.MinecraftPhaseController;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_thin_ice")
@PrefixGameTestTemplate(false)
public class ThinIceGameTests {
    @GameTest(template = "phase0a_empty", batch = "thin_ice", timeoutTicks = 100)
    public static void cooldownDoesNotAdvanceUnoccupiedIceAndImpactBypassesIt(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 3, 1));
        var block = FHBlocks.THIN_ICE_BLOCK.get();
        level.setBlockAndUpdate(pos.below(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        var item = new ItemEntity(level, pos.getX(), pos.getY() + 1, pos.getZ(), new ItemStack(Items.STICK));
        block.stepOn(level, pos, level.getBlockState(pos), item);
        helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 0, "items do not crack ice");
        block.impact(level, pos, 2); // One certain stage, then a 24-tick cooldown.
        helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 1, "two-block impact adds exactly one stage");
        block.ordinaryContact(level, pos, 1); // A certain ordinary draw must still obey cooldown.
        helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 1, "ordinary contact obeys cooldown");
        block.impact(level, pos, 2);
        helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 2, "impact bypasses cooldown");
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 2, "cooldown expiration leaves cracks unchanged");
            block.impact(level, pos, 4);
            helper.assertTrue(level.getBlockState(pos).isAir(), "suspended ice fractures to air");
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(1)).isEmpty(), "fracture drops nothing");
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "thin_ice", timeoutTicks = 40)
    public static void fractureWaterDependsOnIceTypeThicknessAndNeighbors(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 3, 1));
        var block = FHBlocks.THIN_ICE_BLOCK.get();
        for (Direction face : Direction.values()) {
            for (Direction clear : Direction.values())
                level.setBlockAndUpdate(pos.relative(clear), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            level.setBlockAndUpdate(pos.relative(face), Blocks.WATER.defaultBlockState());
            block.impact(level, pos, 8);
            helper.assertTrue(level.getBlockState(pos).is(Blocks.WATER) && level.getFluidState(pos).isSource(),
                    "water on " + face + " produces a source");
        }

        var layered = FHBlocks.LAYERED_THIN_ICE.get();
        for (int layers = 1; layers <= 8; layers++) {
            for (int neighbor = -1; neighbor < Direction.values().length; neighbor++) {
                for (Direction face : Direction.values())
                    level.setBlockAndUpdate(pos.relative(face), Blocks.STONE.defaultBlockState());
                if (neighbor >= 0)
                    level.setBlockAndUpdate(pos.relative(Direction.values()[neighbor]), Blocks.WATER.defaultBlockState());
                level.setBlockAndUpdate(pos, layered.defaultBlockState().setValue(LayeredThinIceBlock.LAYERS, layers));
                layered.advanceCrack(level, pos, 4);
                helper.assertTrue(level.getBlockState(pos).is(Blocks.WATER)
                                && !level.getFluidState(pos).isSource()
                                && level.getFluidState(pos).getAmount() == Math.min(layers, 7),
                        "layer " + layers + ", neighbor " + neighbor + " must produce non-source water");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "thin_ice", timeoutTicks = 40)
    public static void thicknessSetsFractureCountAndStackingPreservesDamageRatio(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 3, 1));
        var block = FHBlocks.LAYERED_THIN_ICE.get();
        for (Direction face : Direction.values()) level.setBlockAndUpdate(pos.relative(face), Blocks.AIR.defaultBlockState());
        for (int layers = 1; layers <= 8; layers++) {
            var state = block.defaultBlockState().setValue(LayeredThinIceBlock.LAYERS, layers);
            helper.assertTrue(Math.abs(state.getCollisionShape(level, pos).max(Direction.Axis.Y) - layers / 8.0) < 0.0001,
                    "collision matches layer " + layers);
            level.setBlockAndUpdate(pos, state);
            int hits = (layers + 1) / 2;
            for (int hit = 1; hit < hits; hit++) {
                block.impact(level, pos, 2);
                helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == hit, "thickness preserves stage");
            }
            block.impact(level, pos, 2);
            helper.assertTrue(level.getBlockState(pos).is(Blocks.WATER) && !level.getFluidState(pos).isSource()
                    && level.getFluidState(pos).getAmount() == Math.min(layers, 7),
                    "layer " + layers + " fractures into matching non-source water after " + hits + " hits");
        }
        helper.assertTrue(LayeredThinIceBlock.inheritedCrack(1, 4, 5) == 2, "half damaged 4-layer ice becomes 2/3 damaged 5-layer ice");
        helper.assertTrue(LayeredThinIceBlock.inheritedCrack(2, 6, 7) == 3, "stacking rounds damage up");
        var random = net.minecraft.util.RandomSource.create(381);
        helper.assertTrue(ThinIceBlock.impactDamage(0.99F, random) == 0, "sub-block falls have no impact");
        int sum = 0;
        for (int i = 0; i < 4096; i++) sum += ThinIceBlock.impactDamage(3, random);
        helper.assertTrue(Math.abs(sum / 4096.0 - 1.5) < 0.05, "fractional impact uses the fractional probability");
        helper.succeed();
    }
    @GameTest(template = "phase0a_empty", batch = "thin_ice_phase", timeoutTicks = 100)
    public static void meltEnthalpyDrivesCracksAndSavedRepairStillWorks(GameTestHelper helper) {
        var level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        var pos = helper.absolutePos(new BlockPos(1, 3, 1));
        var ice = FHBlocks.THIN_ICE_BLOCK.get();
        var chunk = level.getChunkAt(pos);
        var attachment = (MinecraftThermalChunkAttachment) (Object) chunk;
        var previous = attachment.frostedheart$getDormantThermalState();
        boolean forced = level.setChunkForced(chunk.getPos().x, chunk.getPos().z, true);
        var law = MinecraftThermalProfiles.materialLaw(ice.defaultBlockState());
        var sample = new MaterialSample();
        for (var block : new Block[] {Blocks.ICE, ice, FHBlocks.LAYERED_THIN_ICE.get()}) {
            helper.assertTrue(MinecraftThermalProfiles.materialLaw(block.defaultBlockState()).heating()
                    .transitionTemperatureC() == 0, "heating transition of " + block + " starts at 0°C");
        }
        helper.assertTrue(MinecraftThermalProfiles.materialLaw(Blocks.WATER.defaultBlockState()).cooling()
                .transitionTemperatureC() == -5, "water still freezes at -5°C");
        for (double progress : new double[] {0, .249, .25, .499, .50, .749, .75, .99, 1}) {
            double enthalpy = meltEnthalpy(law.heating(), progress);
            sample.set(enthalpy, law, MaterialThermalLaw.HEATING, level.getGameTime());
            double earnedProgress = sample.law().heating().progress(sample.enthalpyJ());
            helper.assertTrue(sample.temperatureC() == 0
                    && ThinIcePhaseData.meltCrackStage(earnedProgress, 4) == Math.min(3, (int) (4 * progress)),
                    "melt plateau and crack boundary at " + progress);
            helper.assertTrue(ThinIcePhaseData.meltCrackStage(earnedProgress, 2) <= 1,
                    "thermal cracks cannot remove a shallow layer before the phase completes");
        }
        helper.assertTrue(Math.abs(ThinIcePhaseData.coolingBudgetJ() - 90800) < 0.01, "repair work is a quarter of the compiled freezing budget");
        var waterState = Blocks.WATER.defaultBlockState();
        var waterLaw = MinecraftThermalProfiles.materialLaw(waterState);
        var coolingPos = pos.above(2);
        level.setBlockAndUpdate(coolingPos, waterState);
        int coolingLocal = (coolingPos.getY() & 15) << 8 | (coolingPos.getZ() & 15) << 4 | (coolingPos.getX() & 15);
        var coolingMaterials = MaterialSectionState.startPhase(
                null,
                coolingLocal,
                Block.getId(waterState),
                waterLaw,
                waterLaw.cooling().sourceEnthalpyJ() - 5000.0,
                MaterialThermalLaw.COOLING,
                level.getGameTime());
        var coolingStored = new DormantChunkThermalState(chunk.getMinSection(), chunk.getSectionsCount());
        coolingStored.replaceMaterials(coolingPos.getY() >> 4, coolingMaterials);
        attachment.frostedheart$setDormantThermalState(coolingStored);
        helper.assertTrue(MinecraftThermalInput.materialMeltProgress(level, coolingPos) < 0.0,
                "cooling body must not report melt progress");
        level.setBlockAndUpdate(coolingPos, Blocks.AIR.defaultBlockState());
        attachment.frostedheart$setDormantThermalState(previous);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(pos),
                "the thin ice fixture needs an entity-ticking chunk"))
                .thenExecute(() -> {
                    level.setBlockAndUpdate(pos, ice.defaultBlockState());
                    seedMelt(helper, pos, attachment, .40);
                    ThinIcePhaseData.observe(level, pos, level.getBlockState(pos));
                }).thenWaitUntil(() -> helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 1,
                        "40% latent progress advances one stage, temperature=" + WorldTemperature.getTempAtBlock(level, pos, PHASE_CHANGE)
                                + ", ticking=" + level.isPositionEntityTicking(pos)))
                .thenExecute(() -> {
                    helper.assertTrue(MinecraftThermalInput.sampleMaterialTemperature(level, pos, sample)
                            && sample.branch() == MaterialThermalLaw.HEATING
                            && sample.law().heating().progress(sample.enthalpyJ()) > .25,
                            "changing the visual stage preserves the stored melt progress");
                    ice.impact(level, pos, 2);
                    helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 2,
                            "mechanical damage can exceed the earned melt stage");
                    level.setBlockAndUpdate(pos.below(), Blocks.WATER.defaultBlockState());
                    seedBody(helper, pos, attachment, -6);
                    seedPhase(level, pos, -ThinIcePhaseData.coolingBudgetJ() + 1);
                    ThinIcePhaseData.observe(level, pos, level.getBlockState(pos));
                }).thenWaitUntil(() -> helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 1,
                        "cold adjacent water repairs one stage, temperature=" + WorldTemperature.getTempAtBlock(level, pos, PHASE_CHANGE)
                                + ", ticking=" + level.isPositionEntityTicking(pos)))
                .thenExecute(() -> {
                    attachment.frostedheart$setDormantThermalState(previous);
                    if (forced) level.setChunkForced(chunk.getPos().x, chunk.getPos().z, false);
                }).thenSucceed();
    }


    /** Exercises the real jump, landing and walking paths on the same ice test site. */
    @GameTest(template = "phase0a_empty", batch = "thin_ice_entity_contact", timeoutTicks = 70)
    public static void entityContactTargetsTheSupportingIce(GameTestHelper helper) {
        var pos = helper.absolutePos(new BlockPos(1, 3, 1));
        checkLandingDuringCooldown(helper, pos);
        checkCreativeAndSpectatorContact(helper, pos);
        checkOrdinaryContactTargetsSupportingLayer(helper, pos);
        helper.succeed();
    }

    private static void checkLandingDuringCooldown(GameTestHelper helper, BlockPos pos) {
        var level = helper.getLevel();
        var ice = FHBlocks.LAYERED_THIN_ICE.get();
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, ice.defaultBlockState());
        level.scheduleTick(pos, ice, 200); // Rules out ordinary random contact as the cause.
        var key = new com.teammoeg.frostedheart.content.climate.thermal.field.ThermalFieldKey(
                new net.minecraft.resources.ResourceLocation("frostedheart", "thin_ice_landing_test"), 0, pos.asLong(), 0);
        com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftGameplayFields.upsertSphere(
                level, key, 100, com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticField.CombineMode.OVERRIDE,
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 2, 0);
        var pig = EntityType.PIG.create(level);
        pig.setNoAi(true);
        pig.moveTo(pos.getX() + 0.5, pos.getY() + 9.125, pos.getZ() + 0.5, 0, 0);
        level.addFreshEntity(pig);
        try {
            // A headless GameTest world can suspend automatic entity ticks without players.
            // Drive the real movement/collision/fallOn path, not the impact helper directly.
            pig.fallDistance = 9;
            pig.move(net.minecraft.world.entity.MoverType.SELF, new net.minecraft.world.phys.Vec3(0, -10, 0));
            helper.assertTrue(level.getBlockState(pos).is(Blocks.WATER) && !level.getFluidState(pos).isSource(), "collision landing must fracture single-layer ice into flowing water despite cooldown");
        } finally {
            com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftGameplayFields.remove(level, key);
            pig.discard();
        }
    }

    @GameTest(template = "phase0a_empty", batch = "thin_ice_body_temperature", timeoutTicks = 100)
    public static void materialTemperatureControlsHeatAndRepairDespiteOppositeEnvironment(GameTestHelper helper) {
        var level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        var pos = helper.absolutePos(new BlockPos(1, 3, 1));
        var ice = FHBlocks.THIN_ICE_BLOCK.get();
        var attachment = (MinecraftThermalChunkAttachment) (Object) level.getChunkAt(pos);
        var previous = attachment.frostedheart$getDormantThermalState();
        var key = new ThermalFieldKey(new net.minecraft.resources.ResourceLocation("frostedheart", "thin_ice_body_test"), 0, pos.asLong(), 0);
        level.setBlockAndUpdate(pos, ice.defaultBlockState());
        for (Direction face : Direction.values()) level.setBlockAndUpdate(pos.relative(face), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos.below(), Blocks.WATER.defaultBlockState());
        double coldDelta = -10 - WorldTemperature.getTempAtBlock(level, pos, SURROUNDINGS);
        MinecraftGameplayFields.upsertSphere(level, key, Integer.MAX_VALUE, ThermalAnalyticField.CombineMode.ADD_DELTA,
                pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, 2, coldDelta);
        var stale = ThermalStoredFixtureSupport.storedBrick(helper, pos, 2);
        level.setBlockAndUpdate(pos, ice.defaultBlockState().setValue(ThinIceBlock.CRACK, 1));
        var chunk = level.getChunkAt(pos);
        var staleContainer = new DormantChunkThermalState(chunk.getMinSection(), chunk.getSectionsCount());
        staleContainer.replaceMaterials(pos.getY() >> 4, stale);
        attachment.frostedheart$setDormantThermalState(staleContainer);
        helper.assertTrue(Double.isNaN(WorldTemperature.getTempAtBlock(level, pos, PHASE_CHANGE))
                        && MinecraftPhaseController.tryAtRandomTick(level, level.getChunkAt(pos), pos, level.getBlockState(pos))
                        == MinecraftPhaseController.PhaseAttempt.DEFERRED,
                "both phase paths wait on a mismatched material checkpoint instead of substituting the environment");
        level.setBlockAndUpdate(pos, ice.defaultBlockState());
        seedMelt(helper, pos, attachment, .40);
        var sample = new MaterialSample();
        helper.assertTrue(MinecraftThermalInput.sampleMaterialTemperature(level, pos, sample)
                && sample.temperatureC() == 0 && WorldTemperature.getTempAtBlock(level, pos, SURROUNDINGS) < -9,
                "fixture separates melting material from cold surroundings");
        ThinIcePhaseData.observe(level, pos, level.getBlockState(pos));
        helper.runAfterDelay(25, () -> {
            helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 1,
                    "a warm body cracks even when its environment is cold");
            seedPhase(level, pos, -ThinIcePhaseData.coolingBudgetJ() + 1);
            ThinIcePhaseData.observe(level, pos, level.getBlockState(pos));
        });
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 1,
                    "cold environment cannot repair a still-warm body");
            MinecraftGameplayFields.remove(level, key);
            double warmDelta = 2 - WorldTemperature.getTempAtBlock(level, pos, SURROUNDINGS);
            MinecraftGameplayFields.upsertSphere(level, key, Integer.MAX_VALUE, ThermalAnalyticField.CombineMode.ADD_DELTA,
                    pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, 2, warmDelta);
            seedBody(helper, pos, attachment, -10 - warmDelta);
            helper.assertTrue(WorldTemperature.getTempAtBlock(level, pos, PHASE_CHANGE) < -9
                            && WorldTemperature.getTempAtBlock(level, pos, SURROUNDINGS) > 1,
                    "fixture separates cold material from warm environment");
            seedPhase(level, pos, 100_000); // old positive heating work cannot advance cracks in a cold body
            ThinIcePhaseData.observe(level, pos, level.getBlockState(pos));
        });
        helper.runAfterDelay(75, () -> {
            helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 1,
                    "warm environment cannot heat-crack a still-cold body");
            seedPhase(level, pos, -ThinIcePhaseData.coolingBudgetJ() + 1);
            ThinIcePhaseData.observe(level, pos, level.getBlockState(pos));
        });
        helper.runAfterDelay(95, () -> {
            try {
                helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 0,
                        "a cold body repairs despite warm environment");
                helper.succeed();
            } finally {
                MinecraftGameplayFields.remove(level, key);
                attachment.frostedheart$setDormantThermalState(previous);
            }
        });
    }

    private static void checkCreativeAndSpectatorContact(GameTestHelper helper, BlockPos pos) {
        var level = helper.getLevel();
        var ice = FHBlocks.THIN_ICE_BLOCK.get();
        var player = net.minecraftforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.fromString("c44c4ba1-3eaf-4c7d-ae35-e09b57eb2854"), "ThinIceCreative"));
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        try {
            helper.assertTrue(ThinIceBlock.canCrack(player), "creative players can apply pressure and impacts");
            level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(pos, ice.defaultBlockState());
            player.moveTo(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5, 0, 0);
            player.setOnGround(true);
            // Repeated independent jump events make the half-chance impact deterministic in practice.
            for (int i = 0; i < 128 && level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 0; i++)
                ThinIceEvents.jump(new net.minecraftforge.event.entity.living.LivingEvent.LivingJumpEvent(player));
            helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 1, "creative jump events crack ice");
            player.fallDistance = 2;
            player.doCheckFallDamage(0, -2, 0, true);
            helper.assertTrue(level.getBlockState(pos).getValue(ThinIceBlock.CRACK) == 2,
                    "creative landing bypasses the cooldown on full ice");
            var layer = FHBlocks.LAYERED_THIN_ICE.get();
            level.setBlockAndUpdate(pos.below(), ice.defaultBlockState());
            level.setBlockAndUpdate(pos, layer.defaultBlockState());
            level.scheduleTick(pos, layer, 200);
            player.moveTo(pos.getX() + .5, pos.getY() + 9.125, pos.getZ() + .5, 0, 0);
            player.move(net.minecraft.world.entity.MoverType.SELF, new net.minecraft.world.phys.Vec3(0, -10, 0));
            player.fallDistance = 9;
            player.doCheckFallDamage(0, -9, 0, true);
            helper.assertTrue(level.getBlockState(pos).is(Blocks.WATER) && !level.getFluidState(pos).isSource(), "creative landing must reach single-layer ice without LivingFallEvent");
            helper.assertTrue(level.getBlockState(pos.below()).is(ice)
                            && level.getBlockState(pos.below()).getValue(ThinIceBlock.CRACK) == 0,
                    "landing must not also damage the lower ice selected by legacy sampling");
            player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
            helper.assertTrue(!ThinIceBlock.canCrack(player), "spectators remain nonphysical");
        } finally {
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            player.moveTo(0, level.getMinBuildHeight() + 1, 0);
        }
    }

    private static void checkOrdinaryContactTargetsSupportingLayer(GameTestHelper helper, BlockPos pos) {
        var level = helper.getLevel();
        var ice = FHBlocks.THIN_ICE_BLOCK.get();
        var layer = FHBlocks.LAYERED_THIN_ICE.get();
        level.setBlockAndUpdate(pos.below(), ice.defaultBlockState());
        level.setBlockAndUpdate(pos, layer.defaultBlockState());
        level.scheduleTick(pos, layer, 200);
        var pig = EntityType.PIG.create(level);
        pig.setNoAi(true);
        pig.moveTo(pos.getX() + .5, pos.getY() + .125, pos.getZ() + .5, 0, 0);
        var endTick = new net.minecraftforge.event.TickEvent.LevelTickEvent(
                net.minecraftforge.fml.LogicalSide.SERVER, net.minecraftforge.event.TickEvent.Phase.END, level, () -> true);
        try {
            // Real collision/stepOn callbacks must only touch the upper surface.
            for (int i = 0; i < 512; i++) {
                pig.move(net.minecraft.world.entity.MoverType.SELF,
                        new net.minecraft.world.phys.Vec3(i % 2 == 0 ? .01 : -.01, -.01, 0));
                ThinIceEvents.endTick(endTick);
            }
            helper.assertTrue(level.getBlockState(pos).is(layer), "upper ice remains under cooldown");
            helper.assertTrue(level.getBlockState(pos.below()).is(ice)
                            && level.getBlockState(pos.below()).getValue(ThinIceBlock.CRACK) == 0,
                    "ordinary contact must not reach ice below the actual supporting layer");
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            pig.moveTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5, 0, 0);
            for (int i = 0; i < 512 && level.getBlockState(pos.below()).getValue(ThinIceBlock.CRACK) == 0; i++) {
                pig.move(net.minecraft.world.entity.MoverType.SELF,
                        new net.minecraft.world.phys.Vec3(i % 2 == 0 ? .01 : -.01, -.01, 0));
                ThinIceEvents.endTick(endTick);
            }
            helper.assertTrue(level.getBlockState(pos.below()).getValue(ThinIceBlock.CRACK) == 1,
                    "ordinary contact still cracks directly supporting full ice");
        } finally {
            pig.discard();
        }
    }

    private static void seedBody(GameTestHelper helper, BlockPos pos, MinecraftThermalChunkAttachment attachment, double temperature) {
        var state = ThermalStoredFixtureSupport.storedBrick(helper, pos, temperature);
        var chunk = helper.getLevel().getChunkAt(pos);
        var stored = new DormantChunkThermalState(chunk.getMinSection(), chunk.getSectionsCount());
        stored.replaceMaterials(pos.getY() >> 4, state);
        attachment.frostedheart$setDormantThermalState(stored);
    }

    private static void seedMelt(GameTestHelper helper, BlockPos pos, MinecraftThermalChunkAttachment attachment,
            double progress) {
        var level = helper.getLevel();
        var state = level.getBlockState(pos);
        var law = MinecraftThermalProfiles.materialLaw(state);
        int local = (pos.getY() & 15) << 8 | (pos.getZ() & 15) << 4 | (pos.getX() & 15);
        var materials = MaterialSectionState.startPhase(null, local, Block.getId(state), law,
                meltEnthalpy(law.heating(), progress), MaterialThermalLaw.HEATING, level.getGameTime());
        var chunk = level.getChunkAt(pos);
        var stored = new DormantChunkThermalState(chunk.getMinSection(), chunk.getSectionsCount());
        stored.replaceMaterials(pos.getY() >> 4, materials);
        attachment.frostedheart$setDormantThermalState(stored);
    }

    private static double meltEnthalpy(MaterialThermalLaw.Transition edge, double progress) {
        return edge.sourceEnthalpyJ() + progress * (edge.targetEnthalpyJ() - edge.sourceEnthalpyJ());
    }

    private static void seedPhase(net.minecraft.server.level.ServerLevel level, BlockPos pos, double work) {
        var tag = ThinIcePhaseData.get(level).save(new net.minecraft.nbt.CompoundTag());
        var list = tag.getList("progress", net.minecraft.nbt.Tag.TAG_COMPOUND);
        // Round-trip the real save format so this also checks sub-stage persistence.
        list.removeIf(item -> ((net.minecraft.nbt.CompoundTag) item).getLong("position") == pos.asLong());
        var entry = new net.minecraft.nbt.CompoundTag();
        entry.putLong("position", pos.asLong());
        entry.putDouble("work_j", work);
        list.add(entry);
        tag.put("progress", list);
        level.getDataStorage().set("frostedheart_thin_ice", ThinIcePhaseData.load(tag));
    }

}
