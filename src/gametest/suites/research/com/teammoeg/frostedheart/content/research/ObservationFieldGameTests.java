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

package com.teammoeg.frostedheart.content.research;

import blusunrize.immersiveengineering.api.multiblocks.TemplateMultiblock;
import blusunrize.immersiveengineering.api.multiblocks.blocks.env.IMultiblockBEHelper;
import blusunrize.immersiveengineering.common.blocks.multiblocks.IEMultiblocks;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.MetalPressLogic;
import blusunrize.immersiveengineering.common.blocks.multiblocks.logic.sawmill.SawmillLogic;
import blusunrize.immersiveengineering.common.register.IEItems;
import com.teammoeg.chorda.multiblock.CMultiblockHelper;
import com.teammoeg.frostedheart.bootstrap.common.FHMultiblocks;
import com.teammoeg.frostedheart.content.research.observation.MultiblockObservationFields;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.TownViewSyncGameTests;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseBlockEntity;
import com.teammoeg.frostedheart.content.town.buildings.house.HouseBuilding;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedheart.content.town.resident.ResidentNutrition;
import com.teammoeg.frostedresearch.data.TeamKnowledgeData;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.TrialKilnGameTests;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationSampling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

import java.util.Map;
import java.util.UUID;

/**
 * 成形多方块与城镇建筑核心的观察字段：真实成形的一级能量塔任何部位都记下多方块名、运行状态与半径，
 * 金属冲压机记下由哪个队伍搭成、做完过几件，锯木机按锯完的件数计数，
 * 住宅核心记下建筑类型、归属、容量与住户营养；采样到的字段能直接满足 TWR 营养研究的开题条件。
 * <p>
 * Observation fields of formed multiblocks and town building cores, sampled from real blocks.
 */
@GameTestHolder("frostedheart_knowledge_views")
@PrefixGameTestTemplate(false)
public final class ObservationFieldGameTests {
    private ObservationFieldGameTests() {
    }

    private static String text(Map<String, ObservationValue> values, String key) {
        ObservationValue value = values.get(key);
        return value == null ? null : value.text().orElse(null);
    }

    private static double number(Map<String, ObservationValue> values, String key) {
        ObservationValue value = values.get(key);
        return value == null ? Double.NaN : value.number().orElse(Double.NaN);
    }

    @GameTest(template = "phase0a_empty", batch = "kv_observation_tower", timeoutTicks = 40)
    public static void formedTowerObservationNamesTheMultiblock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 0; x < 20; x++) for (int z = 0; z < 20; z++)
            level.setBlockAndUpdate(helper.absolutePos(new BlockPos(x, 0, z)), Blocks.STONE.defaultBlockState());
        TemplateMultiblock structure = FHMultiblocks.GENERATOR_T1;
        BlockPos origin = helper.absolutePos(new BlockPos(8, 1, 8));
        for (var block : structure.getStructure(level)) level.setBlockAndUpdate(origin.offset(block.pos()), block.state());
        ServerPlayer observer = FakePlayerFactory.getMinecraft(level);
        helper.assertTrue(!ObservationSampling.block(observer, origin).values().containsKey("context.multiblock"),
                "an unformed tower part is only a block");
        helper.assertTrue(structure.createStructure(level, origin.offset(structure.getTriggerOffset()), Direction.SOUTH, observer),
                "the tower must form");
        BlockPos master = origin.offset(structure.getMasterFromOriginOffset());

        for (BlockPos part : new BlockPos[]{master, origin}) {
            Map<String, ObservationValue> values = ObservationSampling.block(observer, part).values();
            helper.assertTrue("frostedheart:multiblocks/generator".equals(text(values, "context.multiblock")),
                    "every formed part names the tower: " + values);
            helper.assertTrue("idle".equals(text(values, "context.generator")), "an unlit tower is idle: " + values);
            helper.assertTrue("none".equals(text(values, "context.multiblock_owner")), "a tower nobody formed has no owner: " + values);
            helper.assertTrue(number(values, "field.generator_radius") >= 0 && number(values, "field.generator_temperature_level") >= 0
                            && number(values, "field.generator_range_level") >= 0,
                    "the tower's levels and radius are recorded: " + values);
        }
        helper.succeed();
    }

    /**
     * A metal press remembers the team that hammered it together and counts every piece it finishes, not the ones it only
     * starts. Both survive saving, and a press from an older save has neither.
     */
    @GameTest(template = "phase0a_empty", batch = "kv_observation_press", timeoutTicks = 260)
    public static void metalPressRemembersItsTeamAndItsRuns(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TrialKilnGameTests.PlayerFixture owner = new TrialKilnGameTests.PlayerFixture(helper);
        TemplateMultiblock structure = IEMultiblocks.METAL_PRESS;
        BlockPos origin = helper.absolutePos(new BlockPos(12, 1, 12));
        for (var block : structure.getStructure(level)) level.setBlockAndUpdate(origin.offset(block.pos()), block.state());
        helper.assertTrue(structure.createStructure(level, origin.offset(structure.getTriggerOffset()), Direction.SOUTH, owner.player), "the press forms");
        BlockPos master = origin.offset(structure.getMasterFromOriginOffset());
        Map<String, ObservationValue> fresh = ObservationSampling.block(owner.player, master).values();
        helper.assertTrue("own".equals(text(fresh, "context.multiblock_owner")) && number(fresh, "field.machine_runs") == 0,
                "a new press is ours and has done nothing: " + fresh);

        IMultiblockBEHelper<?> press = CMultiblockHelper.getBEHelper(level, master);
        MetalPressLogic.State state = (MetalPressLogic.State) press.getState();
        state.mold = new ItemStack(IEItems.Molds.MOLD_PLATE.get());
        state.getEnergy().receiveEnergy(16000, false);
        helper.assertTrue(input(level, origin).insertItem(0, new ItemStack(Items.COPPER_INGOT), false).isEmpty(), "the press takes an ingot");
        helper.runAfterDelay(5, () -> helper.assertTrue(number(ObservationSampling.block(owner.player, origin).values(), "field.machine_runs") == 0,
                "a piece on the belt is not a finished one"));
        helper.succeedWhen(() -> {
            Map<String, ObservationValue> done = ObservationSampling.block(owner.player, origin).values();
            helper.assertTrue(number(done, "field.machine_runs") == 1, "one plate, one run: " + done);
            CompoundTag saved = new CompoundTag();
            state.writeSaveNBT(saved);
            state.readSaveNBT(new CompoundTag());
            Map<String, ObservationValue> old = ObservationSampling.block(owner.player, master).values();
            helper.assertTrue(number(old, "field.machine_runs") == 0, "a press from an older save starts at zero");
            state.readSaveNBT(saved);
            Map<String, ObservationValue> loaded = ObservationSampling.block(owner.player, master).values();
            helper.assertTrue("own".equals(text(loaded, "context.multiblock_owner")) && number(loaded, "field.machine_runs") == 1,
                    "team and count come back: " + loaded);
            owner.close();
        });
    }

    /** The first side of a formed machine that takes items. */
    private static IItemHandler input(ServerLevel level, BlockPos origin) {
        for (BlockPos part : BlockPos.betweenClosed(origin, origin.offset(4, 2, 2))) {
            if (level.getBlockEntity(part) == null) continue;
            for (Direction side : Direction.values()) {
                IItemHandler found = level.getBlockEntity(part).getCapability(ForgeCapabilities.ITEM_HANDLER, side).orElse(null);
                if (found != null) return found;
            }
        }
        throw new IllegalStateException("no item input at " + origin);
    }

    /** A sawmill keeps its own queue, so its runs are counted apart: one per piece that leaves it, none without a blade. */
    @GameTest(template = "phase0a_empty", batch = "kv_observation_sawmill", timeoutTicks = 400)
    public static void sawmillCountsEveryPieceThatLeavesIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TrialKilnGameTests.PlayerFixture owner = new TrialKilnGameTests.PlayerFixture(helper);
        TemplateMultiblock structure = IEMultiblocks.SAWMILL;
        BlockPos origin = helper.absolutePos(new BlockPos(8, 1, 8));
        for (var block : structure.getStructure(level)) level.setBlockAndUpdate(origin.offset(block.pos()), block.state());
        helper.assertTrue(structure.createStructure(level, origin.offset(structure.getTriggerOffset()), Direction.SOUTH, owner.player), "the sawmill forms");
        BlockPos master = origin.offset(structure.getMasterFromOriginOffset());
        SawmillLogic.State state = (SawmillLogic.State) CMultiblockHelper.getBEHelper(level, master).getState();
        state.sawblade = new ItemStack(IEItems.Tools.SAWBLADE.get());
        state.getEnergy().receiveEnergy(32000, false);
        helper.assertTrue(number(ObservationSampling.block(owner.player, origin).values(), "field.machine_runs") == 0, "a new sawmill has sawn nothing");
        helper.assertTrue(input(level, origin).insertItem(0, new ItemStack(Items.OAK_LOG), false).isEmpty(), "the sawmill takes a log");
        helper.runAfterDelay(5, () -> helper.assertTrue(number(ObservationSampling.block(owner.player, origin).values(), "field.machine_runs") == 0,
                "a log on the belt is not sawn yet"));
        helper.succeedWhen(() -> {
            Map<String, ObservationValue> done = ObservationSampling.block(owner.player, origin).values();
            helper.assertTrue(number(done, "field.machine_runs") == 1 && "own".equals(text(done, "context.multiblock_owner")), "one log, one run: " + done);
            owner.close();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "kv_observation_house", timeoutTicks = 60)
    public static void houseCoreObservationReadsTheTown(GameTestHelper helper) {
        TownViewSyncGameTests.Session session = new TownViewSyncGameTests.Session(helper.getLevel(), helper.absolutePos(new BlockPos(2, 2, 2)), null);
        try {
            HouseBuilding house = ((HouseBlockEntity) session.level.getBlockEntity(session.housePos)).getBuilding().orElseThrow();
            TeamTown town = session.data.createTeamTown();
            Map<String, ObservationValue> empty = ObservationSampling.block(session.first, session.housePos).values();
            helper.assertTrue("house".equals(text(empty, "context.town_building")) && "own".equals(text(empty, "context.town_owner")),
                    "your house core is recorded as your house: " + empty);
            helper.assertTrue(number(empty, "field.town_residents") == 0 && number(empty, "field.town_capacity") >= 1
                            && number(empty, "field.town_malnourished") == 0 && Double.isFinite(number(empty, "field.town_temperature")),
                    "an empty house records its capacity and temperature: " + empty);
            helper.assertTrue(!empty.get("field.town_lowest_nutrition").known(), "an empty house has no lowest nutrition");

            // The room takes the test world's own weather, which may be too cold for anyone to move in.
            house.setTemperature(20.0);
            Resident resident = new Resident("Mina", "Frost");
            helper.assertTrue(town.addResident(resident) && house.getResidentsID().contains(resident.getUUID()),
                    "a new resident moves into the only house");
            resident.setNutrition(new ResidentNutrition(90.0, 90.0, 5.0, 90.0));
            Observation sampled = ObservationSampling.block(session.first, session.housePos);
            Map<String, ObservationValue> values = sampled.values();
            helper.assertTrue(number(values, "field.town_residents") == 1 && number(values, "field.town_malnourished") == 1
                            && number(values, "field.town_lowest_nutrition") == 5.0,
                    "a resident short of protein makes the house malnourished: " + values);

            helper.assertTrue("other".equals(MultiblockObservationFields.relation(session.first, UUID.randomUUID()))
                            && "none".equals(MultiblockObservationFields.relation(session.first, null)),
                    "another team's or an unowned structure is not yours");

            // The sampled field names and values meet the TWR nutrition idea as written.
            TwrKnowledgeFixtures.withInstalled(NutritionResearchGameTests.definitions(), () -> {
                KnowledgeService service = TwrKnowledgeFixtures.service(new TeamKnowledgeData());
                service.initialize();
                TwrKnowledgeFixtures.observed(service, KnowledgeElement.observation(ObservationSampling.block(session.first, session.housePos)));
                helper.assertTrue(TwrKnowledgeFixtures.has(service, KnowledgeKey.idea(TwrKnowledgeFixtures.id("winter_nutrition"))),
                        "observing your own malnourished house gives the nutrition idea");
            });
        } finally {
            session.close();
        }
        helper.succeed();
    }
}
