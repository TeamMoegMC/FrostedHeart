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

package com.teammoeg.frostedheart.content.scenario.client;

import java.util.Map;
import java.util.Optional;

import com.teammoeg.chorda.client.ClientUtils;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.scenario.network.C2SLinkClickedPacket;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import com.teammoeg.frostedheart.content.scenario.ScenarioExecutor;
import com.teammoeg.frostedheart.content.scenario.ScenarioExecutor.ScenarioMethod;
import com.teammoeg.frostedheart.content.scenario.commands.client.ClientControl;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.IForgeRegistry;

public class FHScenarioClient {
    static ScenarioExecutor<IClientScene> client = new ScenarioExecutor<>(IClientScene.class);
    public static final String LINK_SYMBOL="fh$scenario$link:";

    /** Forward the opaque scenario link from either a chat line or a full-screen dialogue. */
    public static boolean clickLink(Style style) {
        var click = style == null ? null : style.getClickEvent();
        if (click == null || click.getAction() != ClickEvent.Action.RUN_COMMAND
                || !click.getValue().startsWith(LINK_SYMBOL)) return false;
        FHNetwork.INSTANCE.sendToServer(new C2SLinkClickedPacket(click.getValue().substring(LINK_SYMBOL.length())));
        return true;
    }
    public static void callCommand(String name, IClientScene runner, Map<String, String> params) {
        client.callCommand(name, runner, params);
    }
    public static ResourceLocation getPathOf(ResourceLocation orig,String path) {
    	ResourceLocation rl= new ResourceLocation(orig.getNamespace(),path+ClientUtils.getMc().getLanguageManager().getSelected()+"/"+orig.getPath());
    	if(ClientUtils.getMc().getResourceManager().getResource(rl).isPresent()) {
    		return rl;
    	}
    	return new ResourceLocation(orig.getNamespace(),path+orig.getPath());
    }
    public static <T> Optional<Holder<T>> getPathFrom(IForgeRegistry<T> registry,ResourceLocation orig,String path) {
    	ResourceLocation rl= new ResourceLocation(orig.getNamespace(),path+ClientUtils.getMc().getLanguageManager().getSelected()+"/"+orig.getPath());
    	//System.out.println(rl);
    	if(registry.containsKey(rl)) {
    		return registry.getHolder(rl);
    	}
    	//System.out.println(new ResourceLocation(orig.getNamespace(),path+orig.getPath()));
    	return registry.getHolder(new ResourceLocation(orig.getNamespace(),path+orig.getPath()));
    }
    public static void register(Class<?> clazz) {
        client.register(clazz);
    }

    public static void registerCommand(String cmdName, ScenarioMethod<IClientScene> method) {
        client.registerCommand(cmdName, method);
    }
    static {
        registerCommand("choice", (scene, rows) -> {
            var mc = ClientUtils.getMc();
            var choices = new ChoiceScreen(rows);
            if (mc.screen == null) mc.setScreen(choices);
            else mc.pushGuiLayer(choices);
        });
    	register(ClientControl.class);
    }
}
