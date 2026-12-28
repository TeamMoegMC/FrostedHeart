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

package com.teammoeg.frostedresearch.handler;

import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler;
import com.teammoeg.chorda.events.PlayerTeamChangedEvent;
import com.teammoeg.chorda.events.TeamCreatedEvent;
import com.teammoeg.chorda.events.TeamLoadedEvent;
import com.teammoeg.chorda.util.CUtils;
import com.teammoeg.frostedheart.content.climate.player.PlayerTemperatureData;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.Lang;
import com.teammoeg.frostedresearch.knowledge.LockedAccessHints;
import com.teammoeg.frostedresearch.knowledge.network.LockedAccessTipPacket;
import com.teammoeg.frostedresearch.ResearchHooks;
import com.teammoeg.frostedresearch.ResearchHooks.BlockUnlockList;
import com.teammoeg.frostedresearch.ResearchHooks.CategoryUnlockList;
import com.teammoeg.frostedresearch.ResearchHooks.MultiblockUnlockList;
import com.teammoeg.frostedresearch.ResearchHooks.RecipeUnlockList;
import com.teammoeg.frostedresearch.api.ClientResearchDataAPI;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedresearch.events.DrawDeskOpenEvent;
import com.teammoeg.frostedresearch.events.PopulateUnlockListEvent;
import com.teammoeg.frostedresearch.network.FHResearchDataSyncPacket;
import com.teammoeg.frostedresearch.recipe.InspireRecipe;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.PacketDistributor.PacketTarget;

@Mod.EventBusSubscriber(modid = FRMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ResearchCommonEvents {
    @SubscribeEvent
    public static void onDrawDeskOpen(DrawDeskOpenEvent event) {
        if (!event.getOpenPlayer().isCreative() && PlayerTemperatureData.getCapability(event.getOpenPlayer()).map((t) -> t.getBodyTempByPart(PlayerTemperatureData.BodyPart.HANDS)).orElse(0f) < -1.0F) {
            event.getOpenPlayer().displayClientMessage(Lang.translateMessage("research.too_cold"), true);
            event.setCanceled(true);
        }
    }
    @SubscribeEvent
    public static void syncDataChangeTeam(PlayerTeamChangedEvent event) {
    	FRNetwork.INSTANCE.sendPlayer(event.player,new FHResearchDataSyncPacket(ResearchDataAPI.getData(event.player).get()));
        TeamResearchService.sync(ResearchDataAPI.getData(event.player).team());
    }

    @SubscribeEvent
    public static void tickResearch(TickEvent.PlayerTickEvent event) {
        if (event.side == LogicalSide.SERVER && event.phase == TickEvent.Phase.START
                && event.player instanceof ServerPlayer) {
            ResearchHooks.tick((ServerPlayer) event.player);
        }
    }
	@SubscribeEvent
	public static void syncDataToClient(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer) {
			ServerLevel serverWorld = ((ServerPlayer) event.getEntity()).serverLevel();
			PacketTarget currentPlayer = PacketDistributor.PLAYER.with(() -> (ServerPlayer) event.getEntity());
			FHResearch.sendSyncPacket(currentPlayer);
			FRNetwork.INSTANCE.send(currentPlayer,
					new FHResearchDataSyncPacket(ResearchDataAPI.getData((ServerPlayer) event.getEntity()).get()));
			// KnowledgeRuntime.login sends the knowledge snapshot at LOWEST, after FTB Teams has set up the team.
		}
	}
    @SubscribeEvent
    public static void onPlayerKill(LivingDeathEvent event) {
        Entity ent = event.getSource().getEntity();

        if (!(ent instanceof Player) || ent instanceof FakePlayer) return;
        if (ent.getCommandSenderWorld().isClientSide) return;
        ServerPlayer p = (ServerPlayer) ent;

        ResearchHooks.kill(p, event.getEntity());
    }

    @SubscribeEvent
    public static void onIEMultiBlockForm(MultiblockHandler.MultiblockFormEvent event) {
        if (event.getEntity() instanceof FakePlayer) {
            event.setCanceled(true);
            return;
        }
        if (!ResearchHooks.canFormMultiblock(event.getEntity(), event.getMultiblock())) {
            event.setCanceled(true);
            // IE gives no feedback for a cancelled formation, so say what is missing once the machine really stands there.
            if (event.getEntity() instanceof ServerPlayer player
                    && LockedAccessHints.stands(event.getMultiblock(), player.level(), event.getClickedBlock()))
                LockedAccessTipPacket.buildRefused(player, event.getMultiblock(), event.getClickedBlock());
        }
    }

    @SubscribeEvent
    public static void canUseBlock(PlayerInteractEvent.RightClickBlock event) {
        Block block = event.getLevel().getBlockState(event.getHitVec().getBlockPos()).getBlock();
        if (!ResearchHooks.canUseBlock(event.getEntity(), block)) {
            event.setUseBlock(Event.Result.DENY);
            // The event fires for each hand on both sides; the server tells the player once per click.
            if (event.getEntity() instanceof ServerPlayer player && event.getHand() == InteractionHand.MAIN_HAND)
                LockedAccessTipPacket.useRefused(player, block);
        }
    }
    @SubscribeEvent
    public static void initData(TeamLoadedEvent ev) {
    	ev.getTeamData().getOptional(FRSpecialDataTypes.RESEARCH_DATA).ifPresent(t->t.initResearch(ev.getTeamData()));
    }
    @SubscribeEvent
    public static void createData(TeamCreatedEvent ev) {
    	ev.getTeamData().getOptional(FRSpecialDataTypes.RESEARCH_DATA).ifPresent(t->t.initResearch(ev.getTeamData()));
    }
    @SubscribeEvent
    public static void makeUnlocks(PopulateUnlockListEvent ev) {
    	RecipeUnlockList crafting = new RecipeUnlockList();
    	MultiblockUnlockList building = new MultiblockUnlockList();
    	BlockUnlockList block = new BlockUnlockList();
    	CategoryUnlockList categories = new CategoryUnlockList();
    	ev.registerUnlockList(ResearchHooks.RECIPE_UNLOCK_LIST, crafting);
    	ev.registerUnlockList(ResearchHooks.BLOCK_UNLOCK_LIST, block);
    	ev.registerUnlockList(ResearchHooks.CATEGORY_UNLOCK_LIST, categories);
    	ev.registerUnlockList(ResearchHooks.MULTIBLOCK_UNLOCK_LIST, building);
    	
    }
    
    /**
     * Custom tooltip handling.
     */
    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        final ItemStack stack = event.getItemStack();
        if (!stack.isEmpty()) {
            for (InspireRecipe ir : CUtils.filterRecipes(null, InspireRecipe.TYPE)) {
                if (ir.item.test(stack)) {
                    event.getToolTip().add(Lang.translateTooltip("inspire_item").withStyle(ChatFormatting.GRAY));
                    break;
                }
            }
        }

    }

	@SubscribeEvent
	public static void addReloadListenersLowest(AddReloadListenerEvent event) {
		event.addListener(new ServerReloadListener(event.getServerResources().getRecipeManager()));
	}
}
