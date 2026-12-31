/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.block.sensor;

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticField;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalFieldKey;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftGameplayFields;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import static com.teammoeg.frostedheart.content.climate.WorldTemperature.BlockTemperatureUse.SURROUNDINGS;

@GameTestHolder("frostedheart_temperature_sensor")
@PrefixGameTestTemplate(false)
public class TemperatureSensorGameTests {
    /** Verify inclusive forecast bounds, strict comparisons and persisted settings. */
    @GameTest(template = "phase0a_empty")
    public static void forecastWindow(GameTestHelper helper) {
        var level = helper.getLevel();
        var climate = com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate.get(level);
        BlockPos pos = helper.absolutePos(new BlockPos(4, 3, 4));
        level.setBlockAndUpdate(pos, FHBlocks.WEATHER_FORECASTER.get().defaultBlockState());
        var sensor = (TemperatureSensorBlockEntity) level.getBlockEntity(pos);
        float high = Float.NEGATIVE_INFINITY, low = Float.POSITIVE_INFINITY;
        for (int h = 5; h <= 48; h++) {
            float sample = climate.getFutureTemp(h);
            high = Math.max(high, sample);
            low = Math.min(low, sample);
        }
        sensor.setWindow(5, 48);
        sensor.configure(high, false);
        helper.assertTrue(sensor.getTemperature() == high, "maximum");
        checkPower(helper, pos, 0);
        sensor.configure(high - 1, false);
        checkPower(helper, pos, 15);
        sensor.configure(low, true);
        helper.assertTrue(sensor.getTemperature() == low, "minimum");
        checkPower(helper, pos, 0);
        sensor.configure(low + 1, true);
        checkPower(helper, pos, 15);
        var saved = sensor.saveWithoutMetadata();
        sensor.setWindow(48, 48);
        helper.assertTrue(sensor.getTemperature() == climate.getFutureTemp(48), "single hour");
        sensor.load(saved);
        helper.assertTrue(sensor.getStartHour() == 5 && sensor.getEndHour() == 48, "saved window");
        helper.succeed();
    }

    /** A solid ceiling must not hide a rise in the air temperature inside the frame. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void coveredSensorRespondsToCampfireInSealedRoom(GameTestHelper helper) {
        var level = helper.getLevel();
        var states = MinecraftThermalProfiles.prepare().states();
        int air = states.signatureId(Blocks.AIR.defaultBlockState());
        for (var state : FHBlocks.TEMPERATURE_SENSOR.get().getStateDefinition().getPossibleStates()) {
            helper.assertTrue(states.signatureId(state) == air && !state.canOcclude(),
                    "Both output states must let air and radiation through");
        }
        BlockPos pos = helper.absolutePos(new BlockPos(4, 3, 4));
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-2, -2, -2), pos.offset(2, 1, 2))) {
            boolean wall = Math.abs(p.getX() - pos.getX()) == 2 || Math.abs(p.getZ() - pos.getZ()) == 2
                    || p.getY() == pos.getY() + 1 || p.getY() == pos.getY() - 2;
            level.setBlockAndUpdate(p, (wall ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }
        level.setBlockAndUpdate(pos, FHBlocks.TEMPERATURE_SENSOR.get().defaultBlockState());
        var sensor = (TemperatureSensorBlockEntity) level.getBlockEntity(pos);
        float baseline = (float) WorldTemperature.getTempAtBlock(level, pos, SURROUNDINGS);
        sensor.configure(baseline + .5F, false);
        checkPower(helper, pos, 0);
        BlockPos fire = pos.below();
        level.setBlockAndUpdate(fire, Blocks.CAMPFIRE.defaultBlockState());
        var fuel = level.getBlockEntity(fire).getCapability(ForgeCapabilities.ITEM_HANDLER)
                .orElseThrow(() -> new IllegalStateException("Campfire fuel slot missing"));
        helper.assertTrue(fuel.insertItem(0, new ItemStack(Items.COAL), false).isEmpty(), "Campfire accepts coal");
        helper.succeedWhen(() -> {
            double local = MinecraftThermalInput.sampleAirTemperature(level, pos, WorldTemperature.naturalAir(level, pos));
            helper.assertTrue(local >= baseline + .5 && sensor.getTemperature() >= baseline + .5F,
                    "Campfire should warm the sensor's own air cell and raise its reading");
            checkPower(helper, pos, 15);
            sensor.configure(sensor.getTargetTemperature(), false);
            helper.assertTrue(sensor.getTemperature() == (float) local, "Refresh reads the air under the ceiling");
        });
    }

    /** A redirected probe must work on every face and retain its source after a reload. */
    @GameTest(template = "phase0a_empty")
    public static void directionalSampling(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, FHBlocks.DIRECTIONAL_TEMPERATURE_SENSOR.get().defaultBlockState());
        var sensor = (TemperatureSensorBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(sensor.getTargetTemperature() == 0 && !sensor.isInverted(), "default 0 Celsius, normal mode");
        var player = net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(level);
        player.setPos(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        var menu = new TemperatureSensorMenu(1, player.getInventory(), sensor);
        helper.assertTrue(menu.stillValid(player), "shared validator accepts nearby player");
        helper.assertTrue(sensor.canSelectSource() && !sensor.measuresBlock(), "Default source is local air");
        var key = new ThermalFieldKey(new ResourceLocation("frostedheart", "sensor_test"), pos.asLong(), 0, 0);
        for (Direction face : Direction.values()) {
            level.setBlockAndUpdate(pos, sensor.getBlockState().setValue(BlockStateProperties.FACING, face));
            BlockPos sample = pos.relative(face);
            level.setBlockAndUpdate(sample, Blocks.STONE.defaultBlockState());
            // A newly placed block can have the same temperature as the air. Heat only the facing cell.
            float air = (float) WorldTemperature.getTempAtBlock(level, pos, SURROUNDINGS);
            MinecraftGameplayFields.upsertSphere(level, key, 0, ThermalAnalyticField.CombineMode.OVERRIDE,
                    sample.getX() + .5, sample.getY() + .5, sample.getZ() + .5, .45, air + 20);
            try {
                sensor.configure(air + 10, false);
                checkPower(helper, pos, 0);
                menu.receiveMessage((short) 2, 0);
                helper.assertTrue(sensor.measuresBlock() && sensor.getTemperature() == air + 20, "Facing " + face);
                checkPower(helper, pos, 15);
                var copy = new TemperatureSensorBlockEntity(pos, sensor.getBlockState());
                copy.load(sensor.saveWithoutMetadata());
                helper.assertTrue(copy.measuresBlock(), "Block mode persists");
                menu.receiveMessage((short) 2, 0);
                helper.assertTrue(!sensor.measuresBlock() && sensor.getTemperature() == air, "Return to air");
                checkPower(helper, pos, 0);
            } finally {
                MinecraftGameplayFields.remove(level, key);
                level.setBlockAndUpdate(sample, Blocks.AIR.defaultBlockState());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void thresholdInversionPersistenceAndPeriodicOutput(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, FHBlocks.TEMPERATURE_SENSOR.get().defaultBlockState());
        var sensor = (TemperatureSensorBlockEntity) level.getBlockEntity(pos);
        helper.assertTrue(sensor.getTargetTemperature() == 0 && !sensor.isInverted(), "default 0 Celsius, normal mode");
        var player = net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(level);
        player.setPos(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
        var menu = new TemperatureSensorMenu(1, player.getInventory(), sensor);
        helper.assertTrue(menu.stillValid(player), "shared validator accepts nearby player");
        helper.assertTrue(sensor.getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.NORTH,
                "Thermometer defaults to a north-facing dial");
        menu.receiveMessage((short) 2, 0);
        helper.assertTrue(!menu.canSelectSource() && !sensor.measuresBlock(), "Thermometer ignores source switches");
        var legacy = sensor.saveWithoutMetadata();
        legacy.putBoolean("MeasureBlock", true);
        sensor.load(legacy);
        helper.assertTrue(!sensor.measuresBlock(), "A stale source flag cannot redirect a thermometer");
        player.setPos(pos.getX() + 9, pos.getY() + .5, pos.getZ() + .5);
        helper.assertTrue(!menu.stillValid(player), "shared validator rejects player outside eight blocks");
        float temperature = (float) WorldTemperature.getTempAtBlock(level, pos, SURROUNDINGS);
        sensor.configure(temperature, false);
        checkPower(helper, pos, 15);
        sensor.configure(temperature, true);
        checkPower(helper, pos, 0);
        sensor.configure(temperature + 10, true);
        checkPower(helper, pos, 15);
        sensor.configure(temperature + 10, false);
        checkPower(helper, pos, 0);
        sensor.configure(temperature - 10, false);
        checkPower(helper, pos, 15);
        sensor.configure(-42.5F, true);
        var saved = sensor.saveWithoutMetadata();
        var restored = new TemperatureSensorBlockEntity(pos, sensor.getBlockState());
        restored.load(saved);
        helper.assertTrue(restored.getTargetTemperature() == -42.5F && restored.isInverted(), "negative decimal target and mode survive NBT reload");
        sensor.configure(Float.NaN, false);
        helper.assertTrue(sensor.getTargetTemperature() == -42.5F && sensor.isInverted(), "invalid input leaves configuration intact");
        sensor.configure(temperature - 10, false);
        level.setBlockAndUpdate(pos, sensor.getBlockState().setValue(BlockStateProperties.POWERED, false));
        helper.runAfterDelay(25, () -> {
            checkPower(helper, pos, 15);
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            helper.assertTrue(level.getSignal(pos, Direction.NORTH) == 0, "removed sensor stops emitting");
            helper.succeed();
        });
    }
    private static void checkPower(GameTestHelper helper, BlockPos pos, int expected) {
        var level = helper.getLevel();
        for (Direction side : Direction.values()) {
            helper.assertTrue(level.getSignal(pos, side) == expected, "weak signal " + side + " = " + expected);
            helper.assertTrue(level.getDirectSignal(pos, side) == expected, "strong signal " + side + " = " + expected);
        }
    }
}
