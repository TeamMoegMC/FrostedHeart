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

package com.teammoeg.frostedheart.content.scenario.commands.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.teammoeg.chorda.client.ClientUtils;
import com.teammoeg.chorda.client.MultipleItemHoverEvent;
import com.teammoeg.chorda.client.StringTextComponentParser;
import com.teammoeg.chorda.io.nbtbuilder.CompoundNBTBuilder;
import com.teammoeg.chorda.math.Point;
import com.teammoeg.chorda.math.Rect;
import com.teammoeg.chorda.text.Components;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.scenario.Param;
import com.teammoeg.frostedheart.content.scenario.client.ClientScene;
import com.teammoeg.frostedheart.content.scenario.client.FHScenarioClient;
import com.teammoeg.frostedheart.content.scenario.client.IClientScene;
import com.teammoeg.frostedheart.content.scenario.client.dialog.HUDDialog;
import com.teammoeg.frostedheart.content.scenario.client.dialog.ImageScreenDialog;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.LayerManager;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.Transition;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.gl.GLEntityContent;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.gl.GLImageContent;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.gl.GLShapeContent;
import com.teammoeg.frostedheart.content.scenario.client.gui.layered.gl.GLTextContent;
import com.teammoeg.frostedheart.util.Lang;

import dev.ftb.mods.ftbquests.client.FTBQuestsClient;
import dev.ftb.mods.ftbquests.quest.BaseQuestFile;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import dev.ftb.mods.ftbquests.quest.task.KillTask;
import dev.ftb.mods.ftbquests.quest.task.Task;
import dev.latvian.mods.itemfilters.api.ItemFiltersAPI;
import net.minecraft.ChatFormatting;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance.Attenuation;
import net.minecraft.core.Holder.Reference;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.Lazy;

public class ClientControl implements IClientControlCommand {
	public void link(IClientScene runner,@Param("lid")String linkId) {
		runner.setPreset(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,FHScenarioClient.LINK_SYMBOL+linkId)).withUnderlined(true));
	}
	public void endlink(IClientScene runner) {
		runner.setPreset(null);
	}
	@Override
	public void showTask(IClientScene runner,@Param("q")String q,@Param("t")int t) {
		
		BaseQuestFile qf=FTBQuestsClient.getClientQuestFile();
		Quest quest=qf.getQuest(BaseQuestFile.parseCodeString(q));
		Task tsk=quest.getTasksAsList().get(t);
		Component itt;
		if(tsk instanceof ItemTask itmtask) {
			ItemStack stack=itmtask.getItemStack();
			HoverEvent.ItemStackInfo ev;
			if(ItemFiltersAPI.isFilter(stack)) {
				List<ItemStack> toshow=new ArrayList<>();
				ItemFiltersAPI.getDisplayItemStacks(stack, toshow);
				Lazy<CompoundTag> tagBuilder=Lazy.of(()->{
					CompoundNBTBuilder<Void> disp=CompoundNBTBuilder.create();
					var b=disp.array("Lore");
					b.addString(Component.Serializer.toJson(Lang.translateTooltip("suitable_items")));
					
					for(ItemStack is:toshow) {
						b.addString(Component.Serializer.toJson(Lang.builder().text("- ").add(is.getDisplayName()).component()));
					}
					return disp.build();
				});
				List<Lazy<ItemStack>> tolazy=new ArrayList<>();
				for(ItemStack is:toshow) {
					tolazy.add(Lazy.of(()->{
						
						is.addTagElement("display", tagBuilder.get());
						return is;
					}));
				}
				ev=new MultipleItemHoverEvent(tolazy);
			}else {
				ev=new HoverEvent.ItemStackInfo(itmtask.getItemStack());
			}
			
			MutableComponent cmp=tsk.getTitle().copy().withStyle(Style.EMPTY.withColor(ChatFormatting.YELLOW).withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ITEM,ev)));
			itt= Lang.translateMessage("item_task",cmp);
			
		}else if(tsk instanceof KillTask) {
			itt= Lang.translateMessage("kill_task",tsk.getTitle().copy().withStyle(Style.EMPTY.withColor(ChatFormatting.YELLOW)));
		}else {
			itt= Lang.translateMessage("other_task",tsk.getTitle().copy().withStyle(Style.EMPTY.withColor(ChatFormatting.YELLOW)));
		}
		runner.cls();
		runner.processClient(itt, true, false);
		runner.setActHud(null, tsk.getTitle().getString());
	}
	@Override
	public void speed(IClientScene runner,@Param("v")double value,@Param("space")Integer s) {
		runner.setSpeed(value);
		
	}
	@Override
	public void showTitle(IClientScene runner,@Param("t")String t,@Param("st")String st,@Param("in")Integer i1,@Param("show")Integer i2,@Param("out")Integer i3) {
		Component t1=null,t2=null;
		if(t!=null) {
			t1=StringTextComponentParser.parse(t);
			ClientUtils.getMc().gui.setTitle(t1);
		}
		if(st!=null) {
			t2=StringTextComponentParser.parse(st);
			ClientUtils.getMc().gui.setSubtitle(t2);
		}
		
	}
	@Override
	public void hudDialog(IClientScene runner,@Param("show")Integer show) {
		HUDDialog id=null;
		if(show!=null) {
			if(show>0) {
				if(!(ClientScene.INSTANCE.dialog instanceof HUDDialog)) {
					if (ClientScene.INSTANCE.dialog != null) ClientScene.INSTANCE.dialog.closeDialog();
                    id=new HUDDialog();
					ClientScene.INSTANCE.dialog=id;
				}else {
					id=(HUDDialog) ClientScene.INSTANCE.dialog;
				}
			}else if(ClientScene.INSTANCE.dialog!=null){
				ClientScene.INSTANCE.dialog.closeDialog();
				ClientScene.INSTANCE.dialog=null;
			}
		}
	}
	@Override
	public void fullScreenDialog(IClientScene runner,@Param("show")Integer show,@Param("x")Float x,@Param("y")Float y,@Param("w")Float w,@Param("m")Integer m) {
		ImageScreenDialog id=null;
		if(show!=null) {
			if(show>0) {
				if(!(ClientScene.INSTANCE.dialog instanceof ImageScreenDialog)) {
					id=new ImageScreenDialog(Components.str(""));
					if(ClientScene.INSTANCE.dialog!=null)
						ClientScene.INSTANCE.dialog.closeDialog();
					ClientScene.INSTANCE.dialog=id;
					ClientUtils.getMc().setScreen(id);
				}else {
					id=(ImageScreenDialog) ClientScene.INSTANCE.dialog;
				}
				
				
			}else {
				if(ClientScene.INSTANCE.dialog!=null){
					ClientScene.INSTANCE.dialog.closeDialog();
				}
				/*while(ClientUtils.mc().currentScreen instanceof IScenarioDialog)
					ClientUtils.mc().currentScreen.closeScreen();*/
			}
			
		}
		if(id==null)
			return;
		if(x!=null)
			id.dialogX=(x);
		if(y!=null)
			id.dialogY=(y);
		if(w!=null)
			id.dialogW=(w);
		if(m!=null)
			id.alignMiddle=m>0;
	}
	@Override
	public void startLayer(IClientScene runner,@Param("n")@Param("name")String name) {
		if(ClientScene.INSTANCE.dialog==null)
			return;
		LayerManager lm=ClientScene.INSTANCE.layers.peekLast();
		if(lm==null) {
			lm=ClientScene.INSTANCE.dialog.getPrimary();
		}else{
			if(name!=null) {
				lm=lm.getLayer(name);
			}else {
				lm=new LayerManager();
			}
		}
		ClientScene.INSTANCE.layers.add(lm);
	}
	@Override
	public void showLayer(IClientScene runner,@Param("n")@Param("name")String name,@Param("trans")String transition,@Param("t")int time,@Param("x")float x,@Param("y")float y,@Param("w")Float w,@Param("h")Float h,@Param("nowait")boolean nowait) {
		if(ClientScene.INSTANCE.dialog==null)
			return;
		LayerManager lm=ClientScene.INSTANCE.layers.pollLast();
		if(w==null)
			w=1f;
		if(h==null)
			h=1f;
		if(time<=0)
			time=10;
		lm.setViewport(x, y, w, h);

		lm.commitChanges(transition!=null?Transition.valueOf(transition.toLowerCase()):null,time);

		if(ClientScene.INSTANCE.layers.isEmpty()) {
			ClientScene.INSTANCE.dialog.setPrimary(lm);
		}else {
			ClientScene.INSTANCE.layers.peekLast().addLayer(name, lm);
		}
		
	}
	@Override
	public void ImageLayer(IClientScene runner,@Param("n")@Param("name")String name,@Param("s")String path,@Param("")Rect drect,@Param("s")Rect srect,@Param("z")int z,@Param("opacity")Float opacity) {
		if(ClientScene.INSTANCE.dialog==null)
			return;
		if(opacity==null)
			opacity=1f;
		ResourceLocation ip=FHScenarioClient.getPathOf(new ResourceLocation(path), "textures/gui/");
		ClientScene.INSTANCE.layers.peekLast().addLayer(name, new GLImageContent(ip, drect, srect, z, opacity));
	}
	@Override
	public void EntityLayer(IClientScene runner, @Param("n") @Param("name") String name, @Param("type") String type,
			@Param("") Rect rect, @Param("z") int z, @Param("yaw") float yaw, @Param("pitch") float pitch,
			@Param("scale") Float scale, @Param("opacity") Float opacity) {
		var layers = ClientScene.INSTANCE.layers.peekLast();
		if (ClientScene.INSTANCE.dialog == null || layers == null) return;
		var entityType = type == null ? null : EntityType.byString(type).orElse(null);
		if (entityType == null) {
			FHMain.LOGGER.warn("Unknown scenario entity type {}", type);
			return;
		}
		layers.addLayer(name, new GLEntityContent(entityType, rect, z, yaw, pitch,
				scale == null ? 1 : scale, opacity == null ? 1 : opacity));
	}
	@Override
	public void TextLayer(IClientScene runner,@Param("n")@Param("name")String name,@Param("text")String text,@Param("")Rect rect,@Param("z")int z,@Param("opacity")Float opacity,@Param("shadow")int shadow,@Param("resize")int resize) {
		addText(name, text, rect.getX(), rect.getY(), rect.getW(), rect.getH(), z, opacity, shadow, resize);
	}
	@Override
	public void textElement(IClientScene runner,@Param("n")@Param("name")String name,@Param("text")String text,@Param("x")float x,@Param("y")float y,@Param("w")float w,@Param("h")float h,@Param("z")int z,@Param("opacity")Float opacity,@Param("shadow")int shadow,@Param("resize")int resize) {
		addText(name, text, x, y, w == 0 ? -1 : w, h == 0 ? -1 : h, z, opacity, shadow, resize);
	}

	private void addText(String name, String text, float x, float y, float w, float h, int z, Float opacity, int shadow, int resize) {
		if (ClientScene.INSTANCE.dialog == null) return;
		ClientScene.INSTANCE.layers.peekLast().addLayer(name, new GLTextContent(StringTextComponentParser.parse(text),
				x, y, w, h, z, shadow > 0, resize, opacity == null ? 1 : opacity));
	}
	@Override
	public void FillRect(IClientScene runner,@Param("n")@Param("name")String name,@Param("")Rect rect,@Param("z")int z,@Param("clr")int color) {
		if(ClientScene.INSTANCE.dialog==null)
			return;
		ClientScene.INSTANCE.layers.peekLast().addLayer(name, new GLShapeContent(rect, color, z));
		
	}
	@Override
	public void DrawLine(IClientScene runner,@Param("n")@Param("name")String name,@Param("s")Point start,@Param("d")Point end,@Param("w")int w,@Param("z")int z,@Param("clr")int color) {
		if(ClientScene.INSTANCE.dialog==null)
			return;
		ClientScene.INSTANCE.layers.peekLast().addLayer(name, new GLShapeContent(start, end, w, color, z));
		
	}
	@Override
	public void freeLayer(IClientScene runner,@Param("n")@Param("name")String name) {
		if(ClientScene.INSTANCE.dialog==null)
			return;

		ClientScene.INSTANCE.layers.peekLast().freeLayer(name);
		
	}
	@Override
	public void bgm(IClientScene runner,@Param("n")@Param("name")String name) {
		//ISound sound=SimpleSound.music();
		ClientUtils.getMc().getMusicManager().stopPlaying();
		//ForgeRegistries.SOUND_EVENTS.getKeys().forEach(System.out::println);
		/*FHScenarioClient.getPathFrom(ForgeRegistries.SOUND_EVENTS,new ResourceLocation(name),"")
		.ifPresentOrElse(t->ClientUtils.mc().getMusicManager().startPlaying(new Music(t, 0, 0, true)), ()->{
			FHMain.LOGGER.error("[FHScenario] Music "+name+" Not found");
		});*/
		Optional<Reference<SoundEvent>> sound=ClientUtils.getWorld().registryAccess().lookup(Registries.SOUND_EVENT).get().get(ResourceKey.create(Registries.SOUND_EVENT, new ResourceLocation(name)));
		//ClientUtils.mc().getSoundManager().play(SimpleSoundInstance.forMusic(SoundEvent.createVariableRangeEvent(new ResourceLocation(name))));
		sound.ifPresentOrElse(t->ClientUtils.getMc().getMusicManager().startPlaying(new Music(t, 0, 0, true)), ()->{
			FHMain.LOGGER.error("[FHScenario] Music "+name+" Not found");
		});
		
	
	}
	@Override
	public void stopbgm(IClientScene runner) {
		//ISound sound=SimpleSound.music();
		ClientUtils.getMc().getMusicManager().stopPlaying();
	}
	List<SoundInstance> current=new ArrayList<>();
	@Override
	public void sound(IClientScene runner,@Param("n")@Param("name")String name,@Param("repeat")int rep) {
		//ISound sound=SimpleSound.music();
		
		SoundInstance sound=new SimpleSoundInstance(FHScenarioClient.getPathOf(new ResourceLocation(name),""), SoundSource.MASTER,1, 1, ClientUtils.getWorld().getRandom(), rep>0, 0, Attenuation.LINEAR, 0, 0, 0, true);
		ClientUtils.getMc().getSoundManager().play(sound);
		current.add(sound);
	}
	@Override
	public void stopAllsounds(IClientScene runner) {
		current.forEach(ClientUtils.getMc().getSoundManager()::stop);
		current.clear();
		
	}
}
