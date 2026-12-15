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

import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalMemoryBudget;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_climate_cover")
@PrefixGameTestTemplate(false)
public final class InfraredUnpublishedFieldGameTests {
    private InfraredUnpublishedFieldGameTests() {
    }

    @GameTest(template = "phase0a_empty", batch = "infrared_unpublished_field", timeoutTicks = 100)
    public static void anUnpublishedFieldStillSendsTheWindowAndNaturalClimate(GameTestHelper helper) {
        var level = helper.getLevel();
        var profiles = MinecraftThermalProfiles.prepare();
        var budget = new ThermalMemoryBudget(8L << 20);
        ServerPlayer player = FakePlayerFactory.getMinecraft(level);
        var previous = player.position();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 2, 2));
        try (var field = new TiledThermalField(budget, profiles.signatures(), profiles.materials(),
                profiles.tuning().airHeatCapacityJPerBlockK(), profiles.tuning().airMixingWPerBlockK(), 0.0D, 4, 0L);
                var infrared = new InfraredCapture()) {
            player.setPos(origin.getX() + 0.5D, origin.getY(), origin.getZ() + 0.5D);
            helper.assertTrue(!field.hasFreshSample(level.getGameTime(), MinecraftThermalInput.MAX_PUBLICATION_AGE_TICKS),
                    "a field that has published nothing cannot be read as fresh");
            var full = infrared.capture(field, null, 1L, 0, player, true, 0L, 0L, 0, new long[12], false,
                    new long[0], 0L, 0L, -1, -1, 0L);
            helper.assertTrue(full != null && full.full() && !full.readable() && full.natural() != null,
                    "a client without a readable baseline gets the window and the natural climate");
            long center = SectionPos.asLong(full.centerChunkX(), full.centerSectionY(), full.centerChunkZ());
            var kept = infrared.capture(field, null, 1L, 0, player, false, 1L, center, 5, new long[12], true,
                    new long[0], full.storedEpoch(), full.storedSampleTick(), -1, -1, full.natural().revision());
            helper.assertTrue(kept == null, "a readable baseline is kept rather than mistaken for deleted");
        } finally {
            player.setPos(previous.x, previous.y, previous.z);
        }
        helper.succeed();
    }
}
