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
package com.teammoeg.frostedresearch.knowledge;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Bounds;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Exposure;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Site;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectRequirement.Space;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSite;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentStaffing;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 实验场地检查的真实世界测试：地面与空旷度是基本需求，封闭房间找出漏风点并核对房间上限，露天标出被遮的列，
 * 方块与生物只数方框内的，天气类条件在场地内读取，旧格式按封闭房间读入。
 * <p>
 * Experiment site checks in a real level: floor and openness are base requirements, an enclosed room finds its leaks
 * and is held to its limits, open air marks covered columns, blocks and entities count only inside the box, weather
 * conditions are read on the site, and the old format reads as an enclosed room.
 */
@GameTestHolder(FRMain.MODID)
@PrefixGameTestTemplate(false)
public final class ExperimentSiteGameTests {
    /**
     * The table sits in the middle of the 17×12×17 template, one layer above the floor built at y 0.
     */
    private static final BlockPos TABLE = new BlockPos(8, 1, 8);

    private ExperimentSiteGameTests() {
    }

    private static void floor(GameTestHelper helper, int radius, Block block) {
        for (int x = -radius; x <= radius; x++)
            for (int z = -radius; z <= radius; z++)
                helper.setBlock(TABLE.offset(x, -1, z), block);
        helper.setBlock(TABLE, FRContents.Blocks.EXPERIMENT_TABLE.get());
    }

    private static ExperimentSite.Scan scan(GameTestHelper helper, Space space) {
        return ExperimentSite.scan(helper.getLevel(), helper.absolutePos(TABLE), space, Optional.empty());
    }

    private static ExperimentReport.Line line(ExperimentSite.Scan scan, String key) {
        return scan.lines().stream().filter(line -> line.key().equals(key)).findFirst().orElseThrow(() -> new AssertionError("no " + key + " in " + scan.lines()));
    }

    private static Space site() {
        return Space.site(Site.DEFAULT, Exposure.ANY, List.of());
    }

    @GameTest(template = "experiment_site_empty")
    public static void floorAndOpennessAreBaseRequirements(GameTestHelper helper) {
        floor(helper, 2, Blocks.STONE);
        var ready = scan(helper, site());
        helper.assertTrue(ready.tone() == ExperimentReport.Tone.GOOD, "a flat empty 5x5 site is green: " + ready.lines());
        helper.assertTrue(line(ready, "site.floor").args().get(0).value().equals("25"), "all 25 floor cells hold: " + ready.lines());

        helper.setBlock(TABLE.offset(2, -1, -2), Blocks.AIR);
        var hole = scan(helper, site());
        helper.assertTrue(hole.tone() == ExperimentReport.Tone.BAD && !line(hole, "site.floor").ok(), "a missing floor cell is a red base failure");
        var box = hole.box().orElseThrow();
        helper.assertTrue(hole.cells().badFloor().cardinality() == 1
                && hole.cells().badFloor().get(box.column(box.maxX(), box.minZ())), "exactly the missing corner is marked");
        helper.setBlock(TABLE.offset(2, -1, -2), Blocks.STONE);

        // Fill three of the five layers; 40% of the cells stay passable, under the default half.
        for (int y = 0; y < 3; y++)
            for (int x = -2; x <= 2; x++)
                for (int z = -2; z <= 2; z++)
                    if (x != 0 || z != 0) helper.setBlock(TABLE.offset(x, y, z), Blocks.STONE);
        var crowded = scan(helper, site());
        helper.assertTrue(!line(crowded, "site.openness").ok() && crowded.tone() == ExperimentReport.Tone.BAD,
                "a crowded site fails openness: " + crowded.lines());
        helper.succeed();
    }

    @GameTest(template = "experiment_site_empty")
    public static void enclosedRoomFindsLeaksAndHoldsItsLimits(GameTestHelper helper) {
        floor(helper, 3, Blocks.STONE);
        // Walls one block outside the box and a ceiling over the fifth layer: a 5x5x5 room.
        for (int y = 0; y <= 5; y++)
            for (int x = -3; x <= 3; x++)
                for (int z = -3; z <= 3; z++) {
                    boolean wall = Math.abs(x) == 3 || Math.abs(z) == 3;
                    if (wall || y == 5) helper.setBlock(TABLE.offset(x, y, z), Blocks.STONE_BRICKS);
                }
        Space enclosed = Space.site(Site.DEFAULT, Exposure.ENCLOSED, List.of());
        var room = scan(helper, enclosed);
        helper.assertTrue(line(room, "site.enclosed").ok() && room.tone() == ExperimentReport.Tone.GOOD, "the closed room is green: " + room.lines());

        var tight = scan(helper, enclosed.withRoom(new ProjectRequirement.Room(30, 5, 1, 100)));
        helper.assertTrue(line(tight, "site.room.area").ok() && line(tight, "site.room.height").ok(), "25 cells under 5 high fit: " + tight.lines());
        helper.assertTrue(!line(tight, "site.room.volume").ok() && tight.tone() == ExperimentReport.Tone.WARN,
                "124 passable cells exceed a 100 volume limit, an orange special failure: " + tight.lines());

        // Underground the hole opens into the test's cleared cavern rather than the sky: the room is no longer
        // enclosed because it grows past the scan limit. Leaks to the open sky are checked in game.
        helper.setBlock(TABLE.offset(1, 5, 1), Blocks.AIR);
        var opened = scan(helper, enclosed);
        helper.assertTrue(opened.lines().stream().noneMatch(l -> l.key().equals("site.enclosed"))
                && opened.lines().stream().anyMatch(l -> (l.key().equals("site.too_large") || l.key().equals("site.leaky")) && !l.ok())
                && opened.tone() == ExperimentReport.Tone.WARN, "an opened ceiling is no longer enclosed: " + opened.lines());
        helper.succeed();
    }

    /**
     * GameTest 的测试区在地下（上方约三十格就是岩层），所以这里只能验证被遮挡的一面；露天放行在实机测试中核对。
     * The GameTest area lies underground, so only the covered side can be checked here; open sky is checked in game.
     */
    @GameTest(template = "experiment_site_empty")
    public static void openAirUndergroundIsCoveredEverywhere(GameTestHelper helper) {
        floor(helper, 2, Blocks.STONE);
        Space open = Space.site(Site.DEFAULT, Exposure.OPEN_AIR, List.of());
        helper.setBlock(TABLE.offset(-1, 4, 0), Blocks.PISTON);
        var covered = scan(helper, open);
        var line = line(covered, "site.covered");
        helper.assertTrue(!line.ok() && covered.cells().covered().cardinality() == 25 && covered.tone() == ExperimentReport.Tone.WARN,
                "rock overhead covers all 25 columns, an orange special failure: " + covered.lines());
        helper.succeed();
    }

    @GameTest(template = "experiment_site_empty")
    public static void blocksAndEntitiesCountInsideTheBoxOnly(GameTestHelper helper) {
        floor(helper, 3, Blocks.STONE);
        helper.setBlock(TABLE.offset(-2, -1, -2), Blocks.OAK_PLANKS);
        helper.setBlock(TABLE.offset(1, 0, 1), Blocks.OAK_PLANKS);
        helper.setBlock(TABLE.offset(3, 0, 3), Blocks.OAK_PLANKS);
        helper.spawn(EntityType.COW, TABLE.offset(1, 0, -1));
        helper.spawn(EntityType.COW, TABLE.offset(3, 0, -3));
        var planks = new ProjectRequirement.BlockCount(Optional.of(new ResourceLocation("minecraft", "oak_planks")), Optional.empty(), 2);
        var cows = new ProjectRequirement.EntityCount(Optional.of(new ResourceLocation("minecraft", "cow")), Optional.empty(), 1);
        Space space = new Space(Optional.of(Site.DEFAULT), ProjectRequirement.DEFAULT_OPENNESS, Exposure.ANY, ProjectRequirement.Room.ANY,
                Bounds.ANY, List.of(), Bounds.ANY, Bounds.ANY, List.of(planks), List.of(cows), Optional.empty());
        // Checked each tick until it holds: a freshly spawned cow was occasionally not yet found on the first tick.
        helper.succeedWhen(() -> {
            var counted = scan(helper, space);
            var block = line(counted, "site.block");
            var entity = line(counted, "site.entity");
            helper.assertTrue(block.ok() && block.args().get(1).value().equals("2"), "the floor plank and the inner plank count, the outer does not: " + block);
            helper.assertTrue(entity.ok() && entity.args().get(1).value().equals("1"), "only the cow inside counts: " + entity);
            helper.assertTrue(counted.cells().found().size() == 2, "both counted planks are marked found");
        });
    }

    @GameTest(template = "experiment_site_empty")
    public static void weatherConditionsReadTheSite(GameTestHelper helper) {
        floor(helper, 2, Blocks.STONE);
        BlockPos table = helper.absolutePos(TABLE);
        var biome = helper.getLevel().getBiome(table).unwrapKey().orElseThrow().location();
        Space space = new Space(Optional.of(Site.DEFAULT), ProjectRequirement.DEFAULT_OPENNESS, Exposure.ANY, ProjectRequirement.Room.ANY,
                new Bounds(Optional.of(-1000.0), Optional.of(1000.0)), List.of(biome.toString()),
                new Bounds(Optional.of(table.getY() + 1.0), Optional.empty()), Bounds.ANY, List.of(), List.of(), Optional.empty());
        var read = scan(helper, space);
        helper.assertTrue(line(read, "site.temperature").ok(), "any finite temperature lies in ±1000°C: " + read.lines());
        helper.assertTrue(line(read, "site.biome").ok(), "the table's own biome matches: " + read.lines());
        helper.assertTrue(!line(read, "site.altitude").ok() && read.tone() == ExperimentReport.Tone.WARN,
                "an altitude above the table fails as a special requirement: " + read.lines());

        var lit = new Space(Optional.of(Site.DEFAULT), ProjectRequirement.DEFAULT_OPENNESS, Exposure.ANY, ProjectRequirement.Room.ANY,
                Bounds.ANY, List.of(), Bounds.ANY, new Bounds(Optional.of(14.0), Optional.empty()), List.of(), List.of(), Optional.empty());
        // Glowstone over every sample keeps the reading high whatever the time of day.
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++)
                if ((x != 0 || z != 0) && (x + z) % 2 == 0) helper.setBlock(TABLE.offset(x, 1, z), Blocks.GLOWSTONE);
        var light = line(scan(helper, lit), "site.light");
        helper.assertTrue(light.args().size() == 2, "the light line carries the reading and the range: " + light);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void researchersWithoutAnInstituteAskForOne(GameTestHelper helper) {
        var need = new ProjectRequirement.Researchers(2, 1);
        var status = ExperimentStaffing.Status.noInstitute(need);
        var line = status.line();
        helper.assertTrue(!line.ok() && line.tier() == ExperimentReport.Tier.CREW && line.key().equals("researchers.no_institute"),
                "no institute leaves the post unstaffed: " + line);
        helper.assertTrue(ExperimentStaffing.Status.clock(2000).equals("8:00") && ExperimentStaffing.Status.clock(18000).equals("0:00"),
                "day time 2000 is eight o'clock and 18000 midnight");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void spaceFormatsReadAndValidate(GameTestHelper helper) {
        var legacy = Space.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"blocks\":[{\"block\":\"minecraft:piston\",\"count\":1}]}"))
                .getOrThrow(false, error -> {
                });
        helper.assertTrue(legacy.site().equals(Optional.of(Site.DEFAULT)) && legacy.exposure() == Exposure.ENCLOSED,
                "an old block list reads as an enclosed default site: " + legacy);
        var weather = Space.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"enclosed\":false,\"min_temperature\":-5}"))
                .getOrThrow(false, error -> {
                });
        helper.assertTrue(weather.site().isEmpty() && weather.exposure() == Exposure.ANY && weather.temperature().min().equals(Optional.of(-5.0)),
                "an old open temperature check needs no site: " + weather);
        var modern = Space.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                        "{\"site\":{\"size\":7,\"height\":6},\"exposure\":\"open_air\",\"light\":{\"min\":8},\"researchers\":{\"count\":2,\"education\":1}}"))
                .getOrThrow(false, error -> {
                });
        var again = Space.CODEC.parse(JsonOps.INSTANCE, Space.CODEC.encodeStart(JsonOps.INSTANCE, modern).getOrThrow(false, error -> {
        })).getOrThrow(false, error -> {
        });
        helper.assertTrue(modern.equals(again) && modern.researchers().isPresent(), "the new format survives a round trip: " + modern);

        List<String> errors = new ArrayList<>();
        ProjectRequirement.experiment("even", "t", 1, 20, List.of(), Space.site(new Site(6, 5), Exposure.ANY, List.of())).validate(errors);
        ProjectRequirement.experiment("low", "t", 1, 20, List.of(), Space.site(new Site(5, 4), Exposure.ANY, List.of())).validate(errors);
        ProjectRequirement.experiment("siteless", "t", 1, 20, List.of(), new Space(Optional.empty(), ProjectRequirement.DEFAULT_OPENNESS,
                Exposure.ENCLOSED, ProjectRequirement.Room.ANY, Bounds.ANY, List.of(), Bounds.ANY, Bounds.ANY, List.of(), List.of(), Optional.empty())).validate(errors);
        ProjectRequirement.experiment("nobody", "t", 1, 20, List.of(), site().withResearchers(new ProjectRequirement.Researchers(0, 0))).validate(errors);
        ProjectRequirement.experiment("dark", "t", 1, 20, List.of(), new Space(Optional.empty(), ProjectRequirement.DEFAULT_OPENNESS,
                Exposure.ANY, ProjectRequirement.Room.ANY, Bounds.ANY, List.of(), Bounds.ANY, new Bounds(Optional.of(9.0), Optional.of(3.0)),
                List.of(), List.of(), Optional.empty())).validate(errors);
        helper.assertTrue(errors.size() == 5, "each malformed site is reported once, got " + errors);
        helper.succeed();
    }
}
