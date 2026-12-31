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

package com.teammoeg.frostedheart.content.scenario;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.MarkerManager;

import com.teammoeg.chorda.CompatModule;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.scenario.ScenarioExecutor.ScenarioMethod;
import com.teammoeg.frostedheart.content.scenario.commands.ActCommand;
import com.teammoeg.frostedheart.content.scenario.commands.ControlCommands;
import com.teammoeg.frostedheart.content.scenario.commands.CookieCommand;
import com.teammoeg.frostedheart.content.scenario.commands.FTBQCommands;
import com.teammoeg.frostedheart.content.scenario.commands.MCCommands;
import com.teammoeg.frostedheart.content.scenario.commands.TextualCommands;
import com.teammoeg.frostedheart.content.scenario.commands.VariableCommand;
import com.teammoeg.frostedheart.content.scenario.commands.client.IClientControlCommand;
import com.teammoeg.frostedheart.content.scenario.commands.client.TipCommand;
import com.teammoeg.frostedheart.content.scenario.network.S2CScenarioCommandPacket;
import com.teammoeg.frostedheart.content.scenario.parser.Scenario;
import com.teammoeg.frostedheart.content.scenario.parser.ScenarioParser;
import com.teammoeg.frostedheart.content.scenario.parser.providers.FTBQProvider;
import com.teammoeg.frostedheart.content.scenario.parser.providers.ScenarioProvider;
import com.teammoeg.frostedheart.content.scenario.runner.ScenarioCommandContext;
import com.teammoeg.frostedheart.content.scenario.runner.ScenarioConductor;
import com.teammoeg.frostedheart.content.scenario.runner.ScenarioContext;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.fml.loading.FMLPaths;

public class FHScenario {
	static Marker MARKER = MarkerManager.getMarker("Scenario Conductor");
	public static ScenarioExecutor<ScenarioCommandContext> server = new ScenarioExecutor<>(ScenarioCommandContext.class);
	private static final List<ScenarioProvider> scenarioProviders = new ArrayList<>();
	//private static Map<ServerPlayerEntity,ScenarioConductor> runners=new HashMap<>();
	public static void startFor(ServerPlayer pe,String lang) {
		ScenarioConductor sr = get(pe);
		FHMain.LOGGER.debug(MARKER, "From saved: "+pe.getLanguage()+" From packet: "+lang);
		sr.init(pe,lang);
		sr.enableActs();
	}
	public static final ScenarioParser parser = new ScenarioParser();
	static File scenarioPath = new File(FMLPaths.CONFIGDIR.get().toFile(), "fhscenario");
	
	public static void registerScenarioProvider(ScenarioProvider p) {
		scenarioProviders.add(p);
	}

	public static Scenario loadScenario(ScenarioContext ctx,String name) {
		if("empty".equals(name))
			return Scenario.EMPTY;
		String[] paths=name.split("\\?");
		String[] args=new String[0];
		if(paths.length>1&&!paths[1].isEmpty())
			args=paths[1].split("&");
		Map<String,String> params=new HashMap<>();
		for(String arg:args) {
			if(arg.isEmpty())continue;
			String[] kv=arg.split("=");
			if(kv.length>1) {
				params.put(kv[0], kv[1]);
			}else if(kv.length>0) {
				params.put(kv[0], "");
			}
		}
		try {
			for (ScenarioProvider i : scenarioProviders) {
				try {
					Scenario s = i.apply(paths[0],params,name);
					
					if (s != null) {
						FHMain.LOGGER.info("Loaded scenario from provider "+i.getName());
						return s;
					}
				}catch(Exception e) {
					new ScenarioExecutionException("Unexpected exception getting from provider '"+i.getName()+"' ,Exceptions should be caught within provider and return null. ",e).printStackTrace();
				}
				
			}
			File f=new File(scenarioPath, ctx.getLang()+"/"+paths[0] + ".ks");
			if(!f.exists()) {
				f=new File(scenarioPath, paths[0] + ".ks");
            }
			if(f.exists()) {
				FHMain.LOGGER.info("Loading scenario from "+f.getAbsolutePath());
				return parser.parseFile(name, f);
			}
		} catch (Exception e) {
			ctx.sendMessage("Exception loading scenario "+name+": "+e.getMessage()+" see log for more detail");
			e.printStackTrace();
			
		}
		FHMain.LOGGER.error("Scenario "+name+" not found, falling back to empty scenario");
		return new Scenario(name);
	}

	public static void callCommand(String name, ScenarioCommandContext scenarioVM, Map<String, String> params) {
		server.callCommand(name, scenarioVM, params);
	}

    /** Build one ordered set of opaque links and suspend the script until selection. */
    private static void choice(ScenarioCommandContext runner, Map<String, String> params) {
        var thread = runner.thread();
        var scene = thread.scene();
        int count = 0;
        for (String key : params.keySet())
            if (key.matches("(text|l)[0-9]+")) count++;
        if (count == 0 || count % 2 != 0) throw new IllegalArgumentException("choice requires text1/l1 pairs");
        count /= 2;
        for (int i = 1; i <= count; i++)
            if (params.getOrDefault("text" + i, "").isBlank() || params.getOrDefault("l" + i, "").isBlank())
                throw new IllegalArgumentException("Missing choice text" + i + " or l" + i);

        scene.clearLink();
        scene.choiceId = params.get("id");
        Map<String, String> rows = new HashMap<>();
        for (int i = 1; i <= count; i++) {
            rows.put("text" + i, params.get("text" + i));
            rows.put("link" + i, scene.createLink(null, params.get("s" + i), params.get("l" + i)));
        }
        thread.waitClient();
        if (!(thread instanceof com.teammoeg.frostedheart.content.scenario.runner.Act act
                && get((ServerPlayer) runner.context().player()).objectives.choosing(act)))
            thread.setStatus(com.teammoeg.frostedheart.content.scenario.runner.RunStatus.WAITACTION);
        scene.sendCurrent(runner.context(), thread, thread.getStatus(), true);
        if (!scene.isSlient()) callClientCommand("choice", runner, rows);
    }

	public static void register(Class<?> clazz) {
		server.register(clazz);
	}

	public static void callClientCommand(String name, ScenarioCommandContext runner, Map<String, String> params) {
        ServerPlayer player = (ServerPlayer) runner.context().player();
        if (name.equalsIgnoreCase("fullScreenDialog") || name.equalsIgnoreCase("hudDialog")) {
            if (runner.thread().scene().isSlient()) return;
            Integer show = server.castParamType(runner, params, Integer.class, (Integer) null, "show");
            if (show != null) {
                if (show > 0 && name.equalsIgnoreCase("fullScreenDialog")) {
                    params = new HashMap<>(params);
                    params.put("$dialog", DialogFreeze.open(player).toString());
                } else DialogFreeze.release(player);
            }
        }
        FHNetwork.INSTANCE.sendPlayer(player,
                new S2CScenarioCommandPacket(runner.thread().getRunId(), name.toLowerCase(java.util.Locale.ROOT), params));
	}

	public static void callClientCommand(String name, ScenarioCommandContext runner, String... params) {
		Map<String, String> data = new HashMap<>();
		for (int i = 0; i < params.length / 2; i++) {
			data.put(params[i * 2], params[i * 2 + 1]);
		}

        callClientCommand(name, runner, data);
	}

	public static void registerClientDelegate(Class<?> cls) {
		for (Method met : cls.getMethods()) {
			if (Modifier.isPublic(met.getModifiers())) {
				final String name = met.getName();
				registerCommand(name, (r, p) -> callClientCommand(name, r, p));
			}
		}
	}

	public static void registerCommand(String cmdName, ScenarioMethod<ScenarioCommandContext> method) {
		server.registerCommand(cmdName, method);
	}

	static {
		/*Type anno=Type.getType(ScenarioCommandProvider.class);
		for(ModFileScanData data:ModList.get().getAllScanData()) {
			AnnotationData dat=null;
			for(AnnotationData an:data.getAnnotations()) {
				if(Objects.equals(an.annotationType(), anno)) {
					dat=an;
					break;
				}
			}
		}*/
		register(TextualCommands.class);
        registerCommand("choice", FHScenario::choice);
        com.teammoeg.frostedheart.content.scenario.npc.NpcStage.register();
		register(ControlCommands.class);
		if(CompatModule.isFTBQLoaded())
			register(FTBQCommands.class);
		register(ActCommand.class);
		register(VariableCommand.class);
		registerClientDelegate(IClientControlCommand.class);
		registerScenarioProvider(new FTBQProvider());
		register(MCCommands.class);
		register(CookieCommand.class);
		register(TipCommand.class);
	}
	static Path local;
	static final LevelResource dataFolder = new LevelResource("fhscenario");
/*
	public static ScenarioConductor load(ServerPlayerEntity player) {
		local = FHResearchDataManager.server.getWorldPath(dataFolder);
		local.toFile().mkdirs();
		File pfile = new File(local.toFile(), player.getUniqueID() + ".nbt");
		if (pfile.exists())
			try {
				CompoundNBT nbt = CompressedStreamTools.readCompressed(pfile);
				ScenarioConductor trd = new ScenarioConductor(player, nbt);
				return trd;
			} catch (IllegalArgumentException ex) {
				ex.printStackTrace();
				FHMain.LOGGER.error("Unexpected data file " + pfile.getName() + ", ignoring...");
			} catch (IOException e) {
				e.printStackTrace();
				FHMain.LOGGER.error("Unable to read data file " + pfile.getName() + ", ignoring...");
			}
		return new ScenarioConductor(player);

	}

	public static void save() {
		for (Entry<ServerPlayerEntity, ScenarioConductor> entry : runners.entrySet()) {
			String fn = entry.getKey().getUniqueID() + ".nbt";
			File f = local.resolve(fn).toFile();

			try {
				CompressedStreamTools.writeCompressed(entry.getValue().save(), f);
			} catch (IOException e) {

				e.printStackTrace();
				FHMain.LOGGER
						.error("Unable to save data file for player " + entry.getKey().toString() + ", ignoring...");
			}
		}

		runners.values().removeIf(t -> t.isOfflined());

	}*/
	public static ScenarioConductor getNullable(Player playerEntity) {
		//return runners.computeIfAbsent((ServerPlayerEntity) playerEntity, FHScenario::load);
		return ScenarioConductor.getCapability(playerEntity).orElse(null);
	}
	public static ScenarioConductor get(Player playerEntity) {
		//return runners.computeIfAbsent((ServerPlayerEntity) playerEntity, FHScenario::load);
		return ScenarioConductor.getCapability(playerEntity).orElseThrow(()->new NoSuchElementException("conductor not present"));
	}
}
