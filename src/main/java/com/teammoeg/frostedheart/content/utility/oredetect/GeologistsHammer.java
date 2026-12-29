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

package com.teammoeg.frostedheart.content.utility.oredetect;


import com.teammoeg.frostedheart.content.utility.FHLeveledTool;
import com.teammoeg.frostedheart.content.world.OreSeam;
import com.teammoeg.frostedheart.bootstrap.common.ToolCompat;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/** Close-range survey with a private particle arrow above the struck block. */
public class GeologistsHammer extends FHLeveledTool {
    static final int BASE_RANGE = 200;

    public static InteractionResult doProspect(Player player, Level world, BlockPos pos, ItemStack stack, InteractionHand hand) {
        return ProspectorPick.survey(player, stack, hand, getHorizonalRange(stack),
                (server, bearing) -> showBearing(server, pos, bearing));
    }

    public static int getHorizonalRange(ItemStack stack) {
        return rangeForLevel(ProspectorPick.surveyLevel(stack, ToolCompat.geoHammer));
    }

    static int rangeForLevel(int level) {
        return BASE_RANGE + 50 * Math.max(0, level - 1);
    }

    /** Round to sixteen compass directions. At the center only a stationary burst is shown. */
    private static void showBearing(ServerPlayer player, BlockPos pos, OreSeam.Bearing bearing) {
        var level = player.serverLevel();
        double x = pos.getX() + .5, y = pos.getY() + 1.2, z = pos.getZ() + .5;
        level.sendParticles(player, ParticleTypes.END_ROD, false, x, y, z, 8, .12, .12, .12, .01);
        if (bearing.dx() == 0 && bearing.dz() == 0) return;
        double step = Math.PI / 8;
        double angle = Math.round(Math.atan2(bearing.dz(), bearing.dx()) / step) * step;
        double dx = Math.cos(angle), dz = Math.sin(angle);
        for (int i = 1; i <= 12; i++) {
            double t = i * .25;
            level.sendParticles(player, ParticleTypes.END_ROD, false,
                    x + t * dx, y + t * .15, z + t * dz, 1, 0, 0, 0, 0);
        }
        for (int side : new int[]{-1, 1}) {
            for (int i = 1; i <= 3; i++) {
                double t = 3 - .2 * i, offset = side * .16 * i;
                level.sendParticles(player, ParticleTypes.END_ROD, false,
                        x + t * dx - offset * dz, y + t * .15, z + t * dz + offset * dx, 1, 0, 0, 0, 0);
            }
        }
    }

    public GeologistsHammer(int lvl, Properties properties) {
        super(lvl, properties);

    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        return doProspect(context.getPlayer(), context.getLevel(), context.getClickedPos(), context.getItemInHand(), context.getHand());
    }
}
