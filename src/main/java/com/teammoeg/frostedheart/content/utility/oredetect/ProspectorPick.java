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


import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import com.teammoeg.frostedheart.bootstrap.common.ToolCompat;
import com.teammoeg.frostedheart.bootstrap.reference.FHTags;
import com.teammoeg.frostedheart.content.utility.FHLeveledTool;
import com.teammoeg.frostedheart.util.Lang;
import com.teammoeg.frostedresearch.knowledge.KnowledgeAvailability;
import com.teammoeg.frostedresearch.knowledge.KnowledgeEditMode;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.network.LockedAccessTipPacket;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.ToolAction;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.FakePlayer;
import se.mickelus.tetra.properties.IToolProvider;

public class ProspectorPick extends FHLeveledTool {
    private static final ResourceLocation PROSPECTING_IDEA = new ResourceLocation("the_winter_rescue", "prospecting");
    @Override
    public boolean canPerformAction(ItemStack stack, ToolAction action) {
        return action == ToolCompat.proPick || super.canPerformAction(stack, action);
    }

    public static InteractionResult doProspect(Player player, Level world, BlockPos blockpos, ItemStack is, InteractionHand h) {
        if (world.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer serverPlayer && !(player instanceof FakePlayer)) {
            var knowledge = KnowledgeService.forPlayer(serverPlayer);
            if (!knowledge.canUseToolAction(ToolCompat.proPick.name()) && !KnowledgeEditMode.active(serverPlayer)) {
                var idea = KnowledgeElement.idea(PROSPECTING_IDEA);
                var existing = knowledge.query(idea.key());
                if (!existing.inArchive() && !existing.inInbox() && KnowledgeAvailability.available(idea)) {
                    knowledge.produce(idea, AcquisitionSource.of("prospector_pick", serverPlayer));
                    var acquired = knowledge.query(idea.key());
                    if (acquired.inArchive() || acquired.inInbox()) {
                        player.sendSystemMessage(Component.translatable("knowledge.frostedresearch.behavior.acquired",
                                Component.translatable("knowledge.the_winter_rescue.prospecting.idea.title")));
                    }
                }
                LockedAccessTipPacket.toolRefused(serverPlayer, is, ToolCompat.proPick.name());
                return InteractionResult.FAIL;
            }
        }
        if (player != null && (!(player instanceof FakePlayer))) {//fake players does not deserve XD
            if (world.getBlockState(blockpos).is(FHTags.Blocks.ORES.tag)) {//early exit 'cause ore found
                player.displayClientMessage(Lang.translateKey(world.getBlockState(blockpos).getBlock().getDescriptionId()).withStyle(ChatFormatting.GOLD), false);
                return InteractionResult.SUCCESS;
            }
            int x = blockpos.getX();
            int y = blockpos.getY();
            int z = blockpos.getZ();
            is.hurtAndBreak(1, player, (player2) -> player2.broadcastBreakEvent(h));
            if (!world.isClientSide) {
                Random rnd = new Random(BlockPos.asLong(x, y, z) ^ 0xf64128086dd425ffL);//randomize
                //This is predictable, but not any big problem. Cheaters can use x-ray or other things rather then hacking in this.
                float corr = getCorrectness(is);
                if (rnd.nextInt((int) (10 * corr)) != 0) {//mistaken rate 10%
                    BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos(x, y, z);
                    BlockState ore;
                    HashMap<String, Integer> founded = new HashMap<>();
                    int rseed = 0;
                    int hrange = getHorizonalRange(is);
                    int vrange = getVerticalRange(is);
                    for (int x2 = -hrange; x2 < hrange; x2++)
                        for (int y2 = -vrange; y2 < vrange; y2++)
                            for (int z2 = -hrange; z2 < hrange; z2++) {
                                int BlockX = x + x2;
                                int BlockY = y + y2;
                                int BlockZ = z + z2;
                                ore = world.getBlockState(mutable.set(BlockX, BlockY, BlockZ));
                                if (ore.is(FHTags.Blocks.ORES.tag)) {
                                    founded.merge(ore.getBlock().getDescriptionId(), 1, Integer::sum);
                                    rseed++;
                                }
                            }

                    if (!founded.isEmpty()) {
                        int cnt = founded.values().stream().reduce(0, Integer::sum);
                        rseed = rnd.nextInt(cnt);
                        String ore_name = null;
                        int count = 0;
                        for (Map.Entry<String, Integer> me : founded.entrySet()) {
                            rseed -= me.getValue();
                            if (rseed <= 0) {
                                ore_name = me.getKey();
                                count = me.getValue();

                            }
                        }
                        if (ore_name != null) {
                            if (count < 10)
                                player.displayClientMessage(Lang.translateMessage("vein_size.small").append(Lang.translateKey(ore_name)).withStyle(ChatFormatting.GOLD), false);
                            else if (count < 20)
                                player.displayClientMessage(Lang.translateMessage("vein_size.medium").append(Lang.translateKey(ore_name)).withStyle(ChatFormatting.GOLD), false);
                            else {
                                player.displayClientMessage(Lang.translateMessage("vein_size.large").append(Lang.translateKey(ore_name)).withStyle(ChatFormatting.GOLD), false);
                            }
                            return InteractionResult.SUCCESS;
                        }
                    }
                }
                player.displayClientMessage(Lang.translateMessage("vein_size.nothing").withStyle(ChatFormatting.GOLD), false);
            }
        }
        return InteractionResult.SUCCESS;
    }

    public static float getCorrectness(ItemStack item) {
        if (item.getItem() instanceof FHLeveledTool)
            return 1;

        return ((IToolProvider) item.getItem()).getToolEfficiency(item, ToolCompat.proPick) + 1;
    }

    public static int getHorizonalRange(ItemStack item) {
        return getLevel(item) + 8;
    }

    public static int getVerticalRange(ItemStack item) {
        return getLevel(item) + 3;
    }

    public ProspectorPick(int lvl, Properties properties) {
        super(lvl, properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        return doProspect(context.getPlayer(), context.getLevel(), context.getClickedPos(), context.getItemInHand(), context.getHand());
    }
}
