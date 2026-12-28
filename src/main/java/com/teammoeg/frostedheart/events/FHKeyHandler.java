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

package com.teammoeg.frostedheart.events;

import com.teammoeg.chorda.CompatModule;
import com.teammoeg.chorda.client.CapturableMouseHandler;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.client.FHKeyMappings;
import com.teammoeg.frostedheart.content.climate.network.C2SOpenClothesScreenMessage;
import com.teammoeg.frostedheart.content.climate.render.InfraredViewRenderer;
import com.teammoeg.frostedheart.content.health.network.C2SOpenNutritionScreenMessage;
import com.teammoeg.frostedheart.content.scenario.client.ClientScene;
import com.teammoeg.frostedheart.content.scenario.objectives.ObjectiveScreen;
import com.teammoeg.frostedheart.content.town.render.RoomZoneRenderer;
import com.teammoeg.frostedheart.content.town.render.SpaceOutlineRenderer;
import com.teammoeg.frostedheart.content.ui.wheelmenu.WheelMenuRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public class FHKeyHandler {

    /** Consume Scenario bindings on the device that produced the click. */
    private static boolean handleScenarioClick() {
        if (FHKeyMappings.objectives.get().consumeClick()) {
            ObjectiveScreen.open();
            return true;
        }
        if (FHKeyMappings.key_skipDialog.get().consumeClick() && ClientScene.INSTANCE != null)
            ClientScene.INSTANCE.sendContinuePacket(true);
        return false;
    }

    /** Consume auto-repeat clicks too, so holding the binding only toggles once. */
    private static void handleRdpKey(int action) {
        if (!FHKeyMappings.key_rdpMode.get().consumeClick() || action != GLFW.GLFW_PRESS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;
        boolean enabled = ((CapturableMouseHandler) mc.mouseHandler).toggleRdpMode();
        mc.gui.getChat().addMessage(Component.translatable(enabled
                ? "message.frostedheart.rdp_mode.enabled" : "message.frostedheart.rdp_mode.disabled"));
    }

    @SubscribeEvent
    public static void onClientMouse(InputEvent.MouseButton.Post event) {
        if (FHKeyMappings.key_rdpMode.get().matchesMouse(event.getButton()))
            handleRdpKey(event.getAction());
        if (event.getAction() == GLFW.GLFW_PRESS && (FHKeyMappings.objectives.get().matchesMouse(event.getButton())
                || FHKeyMappings.key_skipDialog.get().matchesMouse(event.getButton())))
            handleScenarioClick();
    }

    @SubscribeEvent
    public static void onClientKey(InputEvent.Key event) {
        if (FHKeyMappings.key_rdpMode.get().matches(event.getKey(), event.getScanCode()))
            handleRdpKey(event.getAction());
        if (event.getAction() == GLFW.GLFW_PRESS) {
            if (handleScenarioClick()) return;

            // toggle infrared view
            if (CompatModule.isLdLibLoaded() && FHKeyMappings.key_InfraredView.get().consumeClick()) {
                InfraredViewRenderer.toggleInfraredView();
            }

            // open nutrition screen
            if (FHKeyMappings.key_health.get().consumeClick()) {
                FHNetwork.INSTANCE.sendToServer(new C2SOpenNutritionScreenMessage());
            }

            // open clothes screen
            if(FHKeyMappings.key_clothes.get().consumeClick()) {
                FHNetwork.INSTANCE.sendToServer(new C2SOpenClothesScreenMessage());
            }

            // open wheel menu
            if(FHKeyMappings.key_openWheelMenu.get().consumeClick()&&!WheelMenuRenderer.isOpened()) {
            	WheelMenuRenderer.open();
            }
            if(FHKeyMappings.key_zoneView.get().consumeClick()) {
            	RoomZoneRenderer.visible=!RoomZoneRenderer.visible;
            }
            // drink water
            // see WaterClientEvents.java
        }
    }

    @SubscribeEvent
    public static void onClientScroll(InputEvent.MouseScrollingEvent event) {
    	if(WheelMenuRenderer.isOpened()) {
    		WheelMenuRenderer.scrollPage(event.getScrollDelta());
    		event.setCanceled(true);
    		
    	}
    }
}
