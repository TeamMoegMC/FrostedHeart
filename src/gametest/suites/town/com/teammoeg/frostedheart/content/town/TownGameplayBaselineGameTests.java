/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.town;

import com.google.gson.GsonBuilder;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock;
import com.teammoeg.frostedheart.content.climate.FHTemperatureDifficulty;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.data.PlantTempData;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.content.climate.player.PlayerTemperatureData;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.query.ThermalEnvironmentSample;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.content.health.capability.NutritionCapability;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseBuilding;
import com.teammoeg.frostedheart.content.town.buildings.hunting.HuntingBaseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.hunting.HuntingBaseBuilding;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionMode;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionType;
import com.teammoeg.frostedheart.content.town.resource.action.TownResourceActions;
import com.teammoeg.frostedheart.content.water.capability.WaterLevelCapability;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.util.mixin.ICampfireExtra;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Runs a shared village, agriculture, animal and player trace against the production systems. */
@GameTestHolder("frostedheart_town_gameplay_baseline")
@PrefixGameTestTemplate(false)
public final class TownGameplayBaselineGameTests {
    private static final int IGNITE = 600;
    private static final int STOCK_BARN = 3000;
    private static final int SETTLE = 4000;
    private static final int EXTINGUISH = 4200;
    private static final int END = 5400;
    private static final int SAMPLE = 100;
    private static final float OUTDOOR_TARGET_C = -14;
    private static final String BATCH = "town_gameplay_baseline";
    private static final Path OUTPUT = Path.of("town-gameplay-baseline.json");
    private static Village active;

    @GameTest(template = "phase0a_empty", batch = BATCH, timeoutTicks = END + 300)
    public static void measureVillageThroughColdBurnAndCooling(GameTestHelper helper) throws Exception {
        Files.deleteIfExists(OUTPUT);
        var scene = active = new Village(helper);
        try {
            scene.build();
            scene.town.warm();
            helper.startSequence().thenWaitUntil(() -> {
                scene.town.data.tick(scene.level, scene.town.holder);
                helper.assertTrue(scene.town.scanWorks(scene.town.housePos, scene.town.warehousePos, scene.town.extraPos),
                        "Wait for all three registered road entrances: " + scene.town.data.connectivityView().view().working());
            })
                    .thenExecute(scene::start)
                    .thenExecuteFor(END + 1, scene::tick)
                    .thenExecute(() -> {
                        try { scene.finish(); }
                        finally { scene.close(); }
                    }).thenSucceed();
        } catch (RuntimeException | Error failure) {
            scene.close();
            throw failure;
        }
    }

    @AfterBatch(batch = BATCH)
    public static void cleanup(ServerLevel level) {
        if (active != null) active.close();
    }

    private record Plot(String id, BlockPos pos, Block plant) { }
    private record Subject(String id, ServerPlayer player, BlockPos station, PlayerTemperatureData temperature) { }
    private record Livestock(String id, Animal animal, BlockPos station) { }

    /** Owns the fixture and samples every subsystem at the same server tick. */
    private static final class Village implements AutoCloseable {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos origin = new BlockPos(612352, 196, 612352);
        final BlockPos houseFire = origin.offset(4, 1, 2);
        final BlockPos warmBarn = origin.offset(4, 1, -10);
        final BlockPos coldBarn = origin.offset(20, 1, -10);
        final BlockPos glassFire = origin.offset(4, 1, 12);
        final BlockPos outside = origin.offset(19, 1, 15);
        final List<ChunkPos> tickets = new ArrayList<>();
        final List<Plot> plots = new ArrayList<>();
        final List<Subject> players = new ArrayList<>();
        final List<Livestock> animals = new ArrayList<>();
        final List<Map<String, Object>> samples = new ArrayList<>();
        final ThermalEnvironmentSample environment = new ThermalEnvironmentSample();
        final MaterialSample material = new MaterialSample();
        final RandomSource growth = RandomSource.create(72431);
        final Float oldDimension;
        final long oldDayTime;
        final boolean oldDaylight;
        final int oldRandomTicks;
        final ServerLevelData weather;
        final int clearTime, rainTime, thunderTime;
        final boolean raining, thundering;
        TownViewSyncGameTests.Session town;
        long startedAt;
        long initialTownDay;
        boolean settled;
        boolean closed;

        Village(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            oldDimension = WorldTemperature.worldCache.get(level);
            oldDayTime = level.getDayTime();
            weather = (ServerLevelData) level.getLevelData();
            clearTime = weather.getClearWeatherTime();
            rainTime = weather.getRainTime();
            thunderTime = weather.getThunderTime();
            raining = weather.isRaining();
            thundering = weather.isThundering();
            oldDaylight = level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT);
            oldRandomTicks = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
        }

        void build() {
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
            level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, level.getServer());
            level.setDayTime(6000);
            level.setWeatherParameters(12000, 0, false, false);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 2; z++) {
                var chunk = new ChunkPos((origin.getX() >> 4) + x, (origin.getZ() >> 4) + z);
                if (level.setChunkForced(chunk.x, chunk.z, true)) tickets.add(chunk);
                level.getChunk(chunk.x, chunk.z);
            }
            fill(origin.offset(-1, 1, -14), origin.offset(27, 9, 31), Blocks.AIR);
            fill(origin.offset(-1, 0, -14), origin.offset(27, 0, 31), Blocks.STONE);
            town = new TownViewSyncGameTests.Session(level, origin, null);
            TownSchedulingGameTests.populate(town);
            town.second.closeContainer();
            stock(ResourceActionType.ADD, 48);
            prepareFire(houseFire);
            for (BlockPos stove : List.of(warmBarn, coldBarn)) {
                for (BlockPos cell : BlockPos.betweenClosed(stove.offset(-2, 0, -2), stove.offset(2, 3, 2))) {
                    if (Math.abs(cell.getX() - stove.getX()) == 2 || Math.abs(cell.getZ() - stove.getZ()) == 2
                            || cell.getY() == stove.getY() + 3) set(cell, Blocks.STONE);
                }
                level.setBlockAndUpdate(stove, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
                // Both pens have the same entrance for the animals and the same heat losses.
                set(stove.south(2).above(), Blocks.AIR);
                set(stove.south(2), Blocks.OAK_FENCE_GATE);
            }
            for (BlockPos pos : BlockPos.betweenClosed(origin.offset(1, 1, 9), origin.offset(7, 8, 15))) {
                int x = pos.getX() - origin.getX();
                int z = pos.getZ() - origin.getZ();
                if (x == 1 || x == 7 || z == 9 || z == 15 || pos.getY() == origin.getY() + 8) set(pos, Blocks.GLASS);
            }
            prepareFire(glassFire);
            set(glassFire.offset(1, -1, 1), Blocks.WATER);
            set(outside.offset(0, -1, 1), Blocks.WATER);
            plot("glass_wheat", glassFire.east(), Blocks.WHEAT);
            plot("glass_carrot", glassFire.east(2), Blocks.CARROTS);
            plot("glass_potato", glassFire.south(), Blocks.POTATOES);
            plot("open_wheat", outside.east(), Blocks.WHEAT);
            plot("open_carrot", outside.east(2), Blocks.CARROTS);
            plot("open_potato", outside.east().south(), Blocks.POTATOES);
            plot("nursery_oak", origin.offset(4, 1, 28), FHBlocks.CULTIVATED_OAK.get());
            plot("nursery_spruce", origin.offset(20, 1, 28), FHBlocks.CULTIVATED_SPRUCE.get());
            player("house", town.first, origin.offset(4, 1, 3));
            player("outside", town.second, outside);
        }

        void start() {
            float offset = WorldTemperature.dimension(level) + OUTDOOR_TARGET_C - WorldTemperature.naturalAir(level, outside);
            WorldTemperature.worldCache.put(level, offset);
            refreshTown();
            initialTownDay = town.data.townDay;
            startedAt = level.getGameTime();
            capture(0);
        }

        void tick() {
            int tick = Math.toIntExact(level.getGameTime() - startedAt);
            if (tick <= 0 || tick > END) return;
            if (tick == IGNITE) {
                stock(ResourceActionType.COST, 48);
                fire(true);
            }
            if (tick == STOCK_BARN) {
                animal("warm_cow", EntityType.COW, warmBarn.east());
                animal("warm_sheep", EntityType.SHEEP, warmBarn.west());
                animal("cold_cow", EntityType.COW, coldBarn.east());
                animal("cold_sheep", EntityType.SHEEP, coldBarn.west());
            }
            if (tick == EXTINGUISH) fire(false);
            if (tick == SETTLE) {
                refreshTown();
                settled = TownSettlement.advanceOneDay(town.data, level, town.holder, OptionalLong.empty()) == TownSettlement.Result.COMMITTED;
            }
            for (Subject subject : players) {
                if (subject.player.isAlive()) {
                    hold(subject.player, subject.station);
                    // An embedded connection does not participate in the server network tick.
                    subject.player.doTick();
                }
            }
            for (Livestock subject : animals) {
                if (subject.animal.isAlive()) hold(subject.animal, subject.station);
            }
            if (tick >= IGNITE && tick % 20 == 0) {
                for (Plot plot : plots) {
                    var plant = level.getBlockState(plot.pos);
                    if (plant.is(plot.plant)) plant.randomTick(level, plot.pos, growth);
                }
            }
            if (tick % SAMPLE == 0) {
                town.drain();
                capture(tick);
            }
        }

        void capture(int tick) {
            var row = new LinkedHashMap<String, Object>();
            row.put("tick", tick);
            row.put("phase", tick < IGNITE ? "cold" : tick < EXTINGUISH ? "burning" : "cooling");
            row.put("outdoorBackgroundC", WorldTemperature.naturalAir(level, outside));
            row.put("wind", WorldClimate.getWind(level));
            row.put("houseFire", fireReading(houseFire));
            row.put("greenhouseFire", fireReading(glassFire));
            row.put("barnFire", fireReading(warmBarn));
            row.put("town", townReading());
            if (tick == 0) {
                helper.assertTrue(town.data.residents.size() == 3 && animals.isEmpty()
                        && town.data.resources.read(view -> view.get(new ItemStack(Items.BREAD))) == 64 && players.size() == 2,
                        "Both wool-clad players start in the same stocked three-resident town");
            }
            if (tick == EXTINGUISH - SAMPLE) {
                var house = players.get(0);
                var open = players.get(1);
                helper.assertTrue(house.temperature.getAbsoluteCoreBodyTemp() > open.temperature.getAbsoluteCoreBodyTemp(),
                        "Occupied heated house provides a measurable core-temperature advantage");
                for (var plot : plots) {
                    if (plot.plant instanceof CropBlock)
                        helper.assertTrue(level.getBlockState(plot.pos).is(plot.plant), "Keep the measured crop intact: " + plot.id);
                }
                helper.assertTrue(animals.size() == 4 && animals.get(0).animal.getHealth() > animals.get(2).animal.getHealth()
                        && animals.get(1).animal.getHealth() > animals.get(3).animal.getHealth(),
                        "Both livestock species benefit from the preheated pen");
                for (var fire : List.of(houseFire, glassFire, warmBarn)) {
                    helper.assertTrue(level.getBlockState(fire).getValue(CampfireBlock.LIT)
                            && MinecraftThermalInput.sampleMaterialTemperature(level, fire, material)
                            && material.source() == MaterialSample.Source.LIVE, "Each burning hearth has published body heat");
                }
            }
            Map<String, Object> plantRows = new LinkedHashMap<>();
            for (Plot plot : plots) plantRows.put(plot.id, plantReading(plot));
            row.put("plants", plantRows);
            Map<String, Object> animalRows = new LinkedHashMap<>();
            for (Livestock subject : animals) {
                var animal = subject.animal;
                var data = animal.saveWithoutId(new CompoundTag());
                animalRows.put(subject.id, Map.of("temperatureC", WorldTemperature.getTempAtBlock(level, animal.blockPosition()),
                        "health", animal.getHealth(), "alive", animal.isAlive(), "feedUnits", data.getByte("feed_stored")));
            }
            row.put("animals", animalRows);
            Map<String, Object> playerRows = new LinkedHashMap<>();
            for (Subject subject : players) playerRows.put(subject.id, playerReading(subject));
            row.put("players", playerRows);
            samples.add(row);
        }

        Map<String, Object> townReading() {
            var data = town.data;
            var house = (HouseBuilding) data.buildings.get(town.housePos);
            var hunt = (HuntingBaseBuilding) data.buildings.get(town.extraPos);
            var meal = house.getDailyReport();
            var production = hunt.getDailyReport();
            var row = new LinkedHashMap<String, Object>();
            row.put("day", data.townDay - initialTownDay);
            row.put("residents", data.residents.size());
            row.put("housed", data.residents.values().stream().filter(r -> r.getHousePos() != null).count());
            row.put("employed", data.residents.values().stream().filter(r -> r.getWorkPos() != null).count());
            row.put("meanHealth", data.residents.values().stream().mapToDouble(r -> r.getHealth()).average().orElse(0));
            row.put("connectedBuildings", data.connectivityView().view().working().size());
            row.put("houseTemperatureC", house.getEffectiveTemperature());
            row.put("warehouseSticks", data.resources.read(view -> view.get(new ItemStack(Items.STICK))));
            row.put("warehouseBread", data.resources.read(view -> view.get(new ItemStack(Items.BREAD))));
            row.put("warehouseItems", data.resources.read(view -> view.getAllItems()).values().stream().mapToDouble(Double::doubleValue).sum());
            row.put("meal", Map.of("required", meal.foodRequired(), "consumed", meal.foodConsumed(), "satisfaction", meal.foodSatisfaction()));
            row.put("hunting", Map.of("rolls", production.executedRolls(), "stopReason", production.stopReason().name(), "items", production.items().stream().map(item -> Map.of(
                    "id", BuiltInRegistries.ITEM.getKey(item.item()).toString(), "produced", item.produced(), "stored", item.stored())).toList()));
            return row;
        }

        Map<String, Object> fireReading(BlockPos fire) {
            var row = new LinkedHashMap<String, Object>();
            row.put("lit", level.getBlockState(fire).getValue(CampfireBlock.LIT));
            row.put("fuelTicks", ((ICampfireExtra) level.getBlockEntity(fire)).getLifeTime());
            row.put("body", materialReading(fire));
            row.put("floor", materialReading(fire.below()));
            return row;
        }

        Map<String, Object> materialReading(BlockPos pos) {
            boolean read = MinecraftThermalInput.sampleMaterialTemperature(level, pos, material);
            var row = new LinkedHashMap<String, Object>();
            row.put("source", read ? material.source().name() : "NATURAL");
            row.put("temperatureC", read ? material.temperatureC() : WorldTemperature.naturalAir(level, pos));
            row.put("sampleAgeTicks", read && material.sampleTick() >= 0 ? level.getGameTime() - material.sampleTick() : null);
            return row;
        }

        Map<String, Object> plantReading(Plot plot) {
            var state = level.getBlockState(plot.pos);
            var row = new LinkedHashMap<String, Object>();
            row.put("block", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
            row.put("temperatureC", WorldTemperature.getTempAtBlock(level, plot.pos));
            if (state.getBlock() instanceof CropBlock crop) {
                row.put("age", crop.getAge(state));
                row.put("growth", WorldTemperature.checkPlantStatus(level, plot.pos, PlantTempData.getPlantData(crop)).name());
            } else if (state.getBlock() instanceof CultivatedOakBlock) {
                row.put("age", state.getValue(CultivatedOakBlock.AGE));
                var sapling = level.getBlockEntity(plot.pos).saveWithoutMetadata();
                row.put("progressUnits", sapling.getShort("p"));
                row.put("yieldUnits", sapling.getShort("v"));
            }
            return row;
        }

        Map<String, Object> playerReading(Subject subject) {
            var player = subject.player;
            var temperature = subject.temperature;
            double ambient = WorldTemperature.naturalAir(level, BlockPos.containing(player.getX(), player.getEyeY(), player.getZ()));
            double air = MinecraftThermalInput.samplePlayerAirTemperature(player, ambient, environment);
            var row = new LinkedHashMap<String, Object>();
            row.put("airC", air);
            row.put("airSampleAgeTicks", environment.airSampleTick() < 0 ? null : level.getGameTime() - environment.airSampleTick());
            row.put("radiationWPerM2", environment.radiantFluxWPerM2());
            row.put("coreC", temperature.getAbsoluteCoreBodyTemp());
            row.put("torsoC", temperature.getAbsoluteBodyTempByPart(PlayerTemperatureData.BodyPart.TORSO));
            row.put("netBodyW", temperature.getNetBodyPowerW());
            row.put("health", player.getHealth());
            row.put("hunger", player.getFoodData().getFoodLevel());
            row.put("water", WaterLevelCapability.getCapability(player).orElseThrow(IllegalStateException::new).getWaterLevel());
            row.put("nutrition", NutritionCapability.getCapability(player).orElseThrow(IllegalStateException::new).get());
            return row;
        }

        void finish() {
            try {
                var report = new LinkedHashMap<String, Object>();
                report.put("schema", 2);
                report.put("fixture", "campfire-village");
                report.put("worldSeed", level.getSeed());
                report.put("origin", origin.toShortString());
                report.put("tickRate", 20);
                report.put("sampleEveryTicks", SAMPLE);
                report.put("igniteTick", IGNITE);
                report.put("barnEntryTick", STOCK_BARN);
                report.put("settlementTick", SETTLE);
                report.put("extinguishTick", EXTINGUISH);
                report.put("endTick", END);
                report.put("outdoorTargetC", OUTDOOR_TARGET_C);
                report.put("campfirePowerW", FHConfig.COMMON.THERMAL_RUNTIME.campfirePowerW.get());
                report.put("generatorCount", 0);
                report.put("heatedCampfires", List.of("house", "greenhouse", "warmBarn"));
                report.put("controlledCropOpportunityIntervalTicks", 20);
                report.put("firstCropOpportunityTick", IGNITE);
                report.put("samples", samples);
                Files.writeString(OUTPUT, new GsonBuilder().serializeNulls().setPrettyPrinting().create().toJson(report));
            } catch (java.io.IOException ex) {
                throw new IllegalStateException("Write town gameplay baseline", ex);
            }
            helper.assertTrue(samples.size() == 1 + END / SAMPLE, "capture the full common clock");
            helper.assertTrue(settled && town.data.townDay == initialTownDay + 1, "commit exactly one real town settlement");
            FHMain.LOGGER.info("TOWN_GAMEPLAY_BASELINE samples={} output={}", samples.size(), OUTPUT.toAbsolutePath());
        }

        void refreshTown() {
            var house = (HouseBlockEntity) level.getBlockEntity(town.housePos);
            house.refresh_safe(house.getBuilding().orElseThrow());
            var hunt = (HuntingBaseBlockEntity) level.getBlockEntity(town.extraPos);
            hunt.refresh_safe(hunt.getBuilding().orElseThrow());
        }

        void stock(ResourceActionType operation, int sticks) {
            double before = town.data.resources.read(view -> view.get(new ItemStack(Items.STICK)));
            town.data.createTeamTown().getActionExecutorHandler().execute(new TownResourceActions.ItemStackAction(
                    new ItemStack(Items.STICK, sticks), operation, ResourceActionMode.ATTEMPT));
            double expected = before + (operation == ResourceActionType.ADD ? sticks : -sticks);
            helper.assertTrue(Math.abs(town.data.resources.read(view -> view.get(new ItemStack(Items.STICK))) - expected) < 1e-6,
                    "warehouse accounts for the fuel used by all three fires");
        }

        void prepareFire(BlockPos pos) {
            level.setBlockAndUpdate(pos, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, false));
        }

        void loadFuel(BlockPos pos) {
            var fuel = level.getBlockEntity(pos).getCapability(ForgeCapabilities.ITEM_HANDLER).orElseThrow(IllegalStateException::new);
            helper.assertTrue(fuel.insertItem(0, new ItemStack(Items.STICK, 16), false).isEmpty(), "load real campfire fuel");
        }

        void fire(boolean lit) {
            for (BlockPos pos : List.of(houseFire, glassFire, warmBarn)) {
                if (lit) loadFuel(pos);
                level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(CampfireBlock.LIT, lit));
            }
        }

        void plot(String id, BlockPos pos, Block plant) {
            var soil = plant instanceof CropBlock
                    ? Blocks.FARMLAND.defaultBlockState().setValue(FarmBlock.MOISTURE, 7) : Blocks.DIRT.defaultBlockState();
            level.setBlockAndUpdate(pos.below(), soil);
            set(pos, plant);
            plots.add(new Plot(id, pos, plant));
        }

        void player(String id, ServerPlayer player, BlockPos pos) {
            player.setGameMode(GameType.SURVIVAL);
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(FHItems.wool_hat.get()));
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(FHItems.wool_jacket.get()));
            player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(FHItems.wool_pants.get()));
            player.setItemSlot(EquipmentSlot.FEET, new ItemStack(FHItems.wool_boots.get()));
            var data = PlayerTemperatureData.getCapability(player).orElseThrow(IllegalStateException::new);
            data.setDifficulty(FHTemperatureDifficulty.normal);
            data.setAllPartsBodyTemp(-2);
            player.getFoodData().setFoodLevel(20);
            player.getFoodData().setSaturation(5);
            player.getFoodData().setExhaustion(0);
            hold(player, pos);
            players.add(new Subject(id, player, pos, data));
        }

        void animal(String id, EntityType<? extends Animal> type, BlockPos pos) {
            var animal = type.create(level);
            animal.setNoAi(true);
            animal.setPersistenceRequired();
            hold(animal, pos);
            helper.assertTrue(level.addFreshEntity(animal), "spawn " + id);
            animals.add(new Livestock(id, animal, pos));
        }

        @Override
        public void close() {
            if (closed) return;
            closed = true;
            active = null;
            for (Livestock subject : animals) subject.animal.discard();
            if (town != null) town.close();
            set(houseFire, Blocks.AIR);
            set(glassFire, Blocks.AIR);
            set(warmBarn, Blocks.AIR);
            MinecraftThermalInput.closeActiveLevel(level);
            for (ChunkPos chunk : tickets) level.setChunkForced(chunk.x, chunk.z, false);
            if (oldDimension == null) WorldTemperature.worldCache.remove(level);
            else WorldTemperature.worldCache.put(level, oldDimension);
            level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(oldRandomTicks, level.getServer());
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(oldDaylight, level.getServer());
            level.setDayTime(oldDayTime);
            weather.setClearWeatherTime(clearTime);
            weather.setRainTime(rainTime);
            weather.setThunderTime(thunderTime);
            weather.setRaining(raining);
            weather.setThundering(thundering);
        }

        void fill(BlockPos from, BlockPos to, Block block) {
            for (BlockPos pos : BlockPos.betweenClosed(from, to)) set(pos, block);
        }

        void set(BlockPos pos, Block block) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
        }
    }

    private static void hold(net.minecraft.world.entity.Entity entity, BlockPos pos) {
        entity.setPos(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
        entity.setDeltaMovement(Vec3.ZERO);
    }
}
