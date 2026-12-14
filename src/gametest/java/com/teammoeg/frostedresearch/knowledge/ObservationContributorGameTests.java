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

package com.teammoeg.frostedresearch.knowledge;

import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeCondition;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationContributors;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationSampling;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Map;

/**
 * 观察字段贡献者：注册后方块与实体观察带上它写的 {@code context.*}/{@code field.*} 字段，知识条件可以匹配；
 * 中途失败的贡献者一个字段也不留，注销后不再参与。
 * <p>
 * Observation field contributors: their fields reach block and entity observations and match knowledge conditions,
 * a contributor that fails halfway leaves nothing, and an unregistered one no longer runs.
 */
@GameTestHolder("frostedresearch_observation")
@PrefixGameTestTemplate(false)
public final class ObservationContributorGameTests {
    private static final ResourceLocation MARKER = new ResourceLocation("frostedresearch", "test_marker"),
            BROKEN = new ResourceLocation("frostedresearch", "test_broken"),
            CREATURE = new ResourceLocation("frostedresearch", "test_creature");

    private ObservationContributorGameTests() {
    }

    @GameTest(template = "empty", batch = "observation_contributors")
    public static void contributorFieldsReachObservationsAndConditions(GameTestHelper helper) {
        ServerPlayer observer = FakePlayerFactory.getMinecraft(helper.getLevel());
        BlockPos furnace = helper.absolutePos(new BlockPos(1, 1, 1)), stone = helper.absolutePos(new BlockPos(2, 1, 1));
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.FURNACE);
        helper.setBlock(new BlockPos(2, 1, 1), Blocks.STONE);
        ObservationContributors.registerBlock(MARKER, (player, pos, state, blockEntity, fields) -> {
            if (!state.is(Blocks.FURNACE)) return;
            fields.text("test_block", blockEntity == null ? "bare" : "with_entity");
            fields.number("test_count", 3);
            fields.text("test_missing", null);
            fields.number("test_nan", Double.NaN);
        });
        ObservationContributors.registerBlock(BROKEN, (player, pos, state, blockEntity, fields) -> {
            fields.text("test_partial", "written");
            throw new IllegalStateException("expected test contributor failure");
        });
        ObservationContributors.registerEntity(CREATURE, (player, target, fields) ->
                fields.text("test_creature", target.getType() == EntityType.PIG ? "pig" : "other"));
        try {
            Map<String, ObservationValue> values = ObservationSampling.block(observer, furnace).values();
            helper.assertTrue(ObservationValue.known("with_entity").equals(values.get("context.test_block"))
                            && ObservationValue.known(3).equals(values.get("field.test_count")),
                    "a block contributor's text and number fields are recorded: " + values);
            helper.assertTrue(ObservationValue.unknown(ObservationValue.ValueType.STRING).equals(values.get("context.test_missing"))
                            && ObservationValue.unknown(ObservationValue.ValueType.NUMBER).equals(values.get("field.test_nan")),
                    "a missing text or non-finite number is recorded as unknown: " + values);
            helper.assertTrue(!values.containsKey("context.test_partial"), "a contributor that fails leaves no field behind");
            helper.assertTrue(!ObservationSampling.block(observer, stone).values().containsKey("context.test_block"),
                    "a contributor writes only what it chooses to");

            var condition = KnowledgeCondition.CODEC.parse(JsonOps.INSTANCE, com.google.gson.JsonParser.parseString("""
                    {"kind":"observation","observation_type":"block","conditions":[
                      {"field":"context.test_block","operator":"eq","value":{"state":"known","type":"string","text":"with_entity"}},
                      {"field":"field.test_count","operator":"gte","value":{"state":"known","type":"number","number":2}}
                    ]}
                    """)).getOrThrow(false, helper::fail);
            helper.assertTrue(condition.matches(KnowledgeElement.observation(ObservationSampling.block(observer, furnace)))
                            && !condition.matches(KnowledgeElement.observation(ObservationSampling.block(observer, stone))),
                    "knowledge conditions read contributed fields");

            var pig = helper.spawn(EntityType.PIG, new BlockPos(3, 2, 3));
            helper.assertTrue(ObservationValue.known("pig").equals(ObservationSampling.entity(observer, pig).values().get("context.test_creature")),
                    "an entity contributor's fields are recorded");
        } finally {
            ObservationContributors.unregister(MARKER);
            ObservationContributors.unregister(BROKEN);
            ObservationContributors.unregister(CREATURE);
        }
        helper.assertTrue(!ObservationSampling.block(observer, furnace).values().containsKey("context.test_block"),
                "an unregistered contributor no longer runs");
        helper.succeed();
    }
}
