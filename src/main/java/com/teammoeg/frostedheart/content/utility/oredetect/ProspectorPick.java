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


import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.utility.FHLeveledTool;
import com.teammoeg.frostedheart.content.world.OreSeam;
import com.teammoeg.frostedheart.util.Lang;
import com.teammoeg.frostedheart.bootstrap.common.ToolCompat;
import net.minecraftforge.common.ToolAction;
import se.mickelus.tetra.properties.IToolProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.FakePlayer;

/** Long-range survey of the nearest planned ore seam. */
public class ProspectorPick extends FHLeveledTool {
    private static final int BASE_RANGE = 800;

    static int rangeForLevel(int level) {
        return BASE_RANGE + 100 * Math.max(0, level - 1);
    }

    /** Read the level of the action used by this tool, including modular heads. */
    static int surveyLevel(ItemStack stack, ToolAction action) {
        if (stack.getItem() instanceof FHLeveledTool tool) return tool.getLevel();
        return stack.getItem() instanceof IToolProvider provider ? provider.getToolLevel(stack, action) : 1;
    }

    public static InteractionResult doProspect(Player player, Level world, BlockPos pos, ItemStack stack, InteractionHand hand) {
        int range = rangeForLevel(surveyLevel(stack, ToolCompat.proPick));
        return survey(player, stack, hand, range, (server, bearing) -> {
            var message = bearing.distance() <= GeologistsHammer.BASE_RANGE
                    ? Lang.translateMessage("prospecting.nearby")
                    : Lang.translateMessage("prospecting.distance", (int) Math.ceil(bearing.distance()));
            server.displayClientMessage(message.withStyle(ChatFormatting.GOLD), true);
        });
    }

    /** Common server-side use path for standard items and Tetra tool actions. */
    static InteractionResult survey(Player player, ItemStack stack, InteractionHand hand, int range,
                                    java.util.function.BiConsumer<ServerPlayer, OreSeam.Bearing> onFound) {
        if (!(player instanceof ServerPlayer server) || player instanceof FakePlayer)
            return InteractionResult.SUCCESS;
        var level = server.serverLevel();
        stack.hurtAndBreak(1, server, owner -> owner.broadcastBreakEvent(hand));
        if (level.dimension() == Level.OVERWORLD && !FHBlocks.ORE_SEAMS.isEmpty()) {
            var bearing = OreSeam.nearest(level.getSeed(), player.getBlockX(), player.getBlockZ(), range);
            if (bearing.isPresent()) {
                onFound.accept(server, bearing.get());
                return InteractionResult.SUCCESS;
            }
        }
        player.displayClientMessage(Lang.translateMessage("prospecting.none", range).withStyle(ChatFormatting.GRAY), true);
        return InteractionResult.SUCCESS;
    }

    public ProspectorPick(int lvl, Properties properties) {
        super(lvl, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        return doProspect(context.getPlayer(), context.getLevel(), context.getClickedPos(), context.getItemInHand(), context.getHand());
    }
}
