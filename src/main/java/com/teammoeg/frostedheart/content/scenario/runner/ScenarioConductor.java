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

package com.teammoeg.frostedheart.content.scenario.runner;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.MarkerManager;

import com.teammoeg.chorda.io.CodecUtil;
import com.teammoeg.chorda.io.NBTSerializable;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.scenario.FHScenario;
import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteTarget;
import com.teammoeg.frostedheart.content.scenario.runner.target.ScenarioTarget;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.LazyOptional;

/**
 * ScenarioConductor
 * Main class for conducting and directing scenarios.
 * You shouldn't opearte this class from any other code except from scenario trigger and commands.
 * You should define triggers in script file and activate triggers to make it execute.
 * */
public class ScenarioConductor implements NBTSerializable{
	Marker MARKER = MarkerManager.getMarker("Scenario Conductor");
    //Sence control
    private transient Act currentAct;
    public Map<ActNamespace,Act> acts=new HashMap<>();
    private final ArrayList<Act> byId = new ArrayList<>();
    private final Set<Act> ready = new LinkedHashSet<>();
    private final Set<Act> restoring = new LinkedHashSet<>();
    private final Map<Integer, Act> requests = new HashMap<>();
    private int requestSequence;
    private int remaining = 1000;
    private int consecutiveYields;
    private boolean yielded;
    int remainingNodes() { return remaining; }

    void chargeScript(int executed) {
        // The outer scenario node already paid for the first instruction.
        remaining -= Math.max(0, executed - 1);
    }

    boolean budgetYielded() { return yielded; }

    /** All acts, including silent replay, share this player's allowance. */
    boolean takeNode(BaseScenarioRunner runner) {
        if (remaining > 0) {
            remaining--;
            return true;
        }
        if (!yielded) {
            yielded = true;
            consecutiveYields++;
            if (consecutiveYields == 5 || consecutiveYields % 200 == 0)
                FHMain.LOGGER.warn("Scenario budget exhausted for {} ticks: player={}, act={}, scene={}, label={}, node={}",
                        consecutiveYields, context.player(), runner.getRunId(), runner.getScenario().name(),
                        runner.currentLabel, runner.getExecutePos());
        }
        return false;
    }

    private Act register(Act act) {
        byId.add(act);
        acts.put(act.name, act);
        act.owner = this;
        refresh(act);
        return act;
    }

    void refresh(Act act) {
        if (act.getStatus() == RunStatus.PAUSED || (act.getStatus().shouldPause && act.toExecute.isEmpty())) ready.remove(act);
        else ready.add(act);
    }

    /** Echo a per-wait handle in the existing VarInt field. Zero never acknowledges a wait. */
    int beginRequest(Act act) {
        do { requestSequence++; } while (requestSequence == 0 || requests.containsKey(requestSequence));
        requests.put(requestSequence, act);
        return requestSequence;
    }

    void cancelRequest(int id) { requests.remove(id); }

    public Act pending(int id, RunStatus expected) {
        Act act = requests.get(id);
        return act != null && act.getStatus() == expected ? act : null;
    }
    private transient boolean isActsEnabled;
    private ServerScene scene=new ServerScene();
    //private transient ActNamespace lastQuest;
    private ActScenarioContext context=new ActScenarioContext(this,scene);
    
    public final com.teammoeg.frostedheart.content.scenario.objectives.ObjectiveManager objectives =
            new com.teammoeg.frostedheart.content.scenario.objectives.ObjectiveManager(this);
    private ActNamespace lastCurrent;
	private static final ActNamespace init=new ActNamespace(null,null);

    public void copy() {}
    public void enableActs() {
    	if(!isActsEnabled) {
    		isActsEnabled=true;
       		if(lastCurrent!=null) {
       			currentAct=acts.get(lastCurrent);
    		}
            new ArrayList<>(acts.values()).forEach(t->{
    			if(!t.name.isAct())return;
                if (t.name.isObjective() && objectives.pending(t.name.act())) {
                    // ObjectiveManager resumes only the selected story, after the registry is available.
                    if (!t.idle()) t.setStatus(RunStatus.PAUSED);
                    if (currentAct == t) currentAct = null;
                    return;
                }
    			if(t.getStatus()==RunStatus.WAITTRIGGER) {
    				t.scene().setSlient(true);
    				//t.getScene().setSlient(true);
    				t.setStatus(RunStatus.RUNNING);
    				//if(t.name.equals(lastQuest))lastQuest=null;
    				
    				t.restoreLocation(getContext());
    				t.runCodeExecutionLoop(getContext());
                    if (t.isRunning()) restoring.add(t);
                    else t.scene().setSlient(false);
                } else if (t.getStatus() == RunStatus.RUNNING) {
    				t.prepareForRun(context);
    			}
    		});
 
    	}
    }
    public void initContext(ServerPlayer player,String lang) {
    	scene.setPlayer(player);
    	context.setPlayerAndLang(player,lang);
    }
    public ScenarioConductor() {
		super();
		currentAct=register(new Act(0,init));
	}

    public void init(ServerPlayer player,String lang) {
    	initContext(player,lang);
        context.flags.restore();
	}
	
	public void notifyClientResponse(int id,boolean isSkip,int status) {
		Act act = requests.get(id);
        if (act != null && !objectives.choosing(act)) act.notifyClientResponse(context, isSkip, status);
		
    }

	public void onLinkClicked(String link) {
        Act act = getCurrentAct();
        ExecuteTarget target = act.scene().getLinks().get(link);
        if (target == null || objectives.vote(act, target)) return;
        act.scene().clearLink();
        act.jump(getContext(), target);
	}


    public void run(String scenario) {
		if (scenario == null) {
			FHMain.LOGGER.error("[Scenario Conductor] Scenario to run is null");
		} else {
			FHMain.LOGGER.info("[Scenario Conductor] Running scenario "+scenario);
		}
		getContext().takeSnapshot();
		acts.get(init).jump(getContext(), scenario, null);
	}
	public void tick(ServerPlayer player) {
		
        init(player,null);
        beginTick(FHConfig.SERVER.MISC.scenarioNodesPerTick.get());
        if (isActsEnabled) objectives.tick(player);
        tickActs();
    }

    void beginTick(int budget) {
        remaining = budget;
        if (!yielded) consecutiveYields = 0;
        yielded = false;
    }

    void tickActs() {
        if (isActsEnabled) {
            for (var it = restoring.iterator(); it.hasNext();) {
                Act act = it.next();
                act.runCodeExecutionLoop(context);
                if (act.isRunning()) return;
                act.scene().setSlient(false);
                it.remove();
            }
            if (currentAct != null) {
                currentAct.tickMain(context);
                if (currentAct != null && currentAct.getStatus().shouldPause) currentAct = null;
            }
            if (currentAct == null && !ready.isEmpty()) {
                Act next = ready.iterator().next();
                next.runScheduled(context);
                if (!next.getStatus().shouldPause) currentAct = next;
            }
		}else {//during bootstrap steps
			Act initact=acts.get(init);
			initact.tickMain(context);
			initact.runScheduled(context);
		}
    	
    }


	public void pauseAct() {
		if(getCurrentAct().name.isAct()) {
			ActNamespace old=getCurrentAct().name;
			Act olddata=getCurrentAct();
            olddata.closeNpc(0);
			getContext().restoreSnapshot();//Protective against modify varibles without save
			if(!olddata.getStatus().shouldPause) {//Back to last savepoint unless it is waiting trigger
				olddata.restoreLocation(getContext());
			}else {
				olddata.setStatus(RunStatus.PAUSED);//pause current act
			}
			olddata.scene().clear(getContext(),olddata,RunStatus.STOPPED);
			
			
			acts.put(old, olddata);
			globalScope();
		}else {
			getContext().takeSnapshot();
		}	
	}
	public void continueAct(ActNamespace quest) {
		if(quest.equals(getCurrentAct().name))return;
		Act data=acts.get(quest);
		Act old=currentAct;
		if(data!=null) {
			pauseAct();
			currentAct=data;
			data.prepareForRun(getContext());
			data.sendTitles(getContext(),data,true, true);
			
			if(data.getStatus().shouldRun) {
				data.scene().forcedClear(getContext(),old,RunStatus.RUNNING);
				data.run();
			}
			
		}
	}
	private void globalScope() {
		currentAct=(acts.get(init));
	}
	public void enterAct(ActNamespace quest) {
		if(quest.equals(getCurrentAct().name))return;
		Act old=getCurrentAct();
		Act data=acts.get(quest);
		if(data!=null) {
		}else {
			data=register(new Act(byId.size(),quest));
		}
		if(old.currentLabel!=null)
			data.currentLabel=old.currentLabel;
		else
			data.currentLabel=new ExecuteTarget(old.getScenario().name(),null);
		currentAct=data;
		copyExecuteInfo(currentAct,old);
		FHMain.LOGGER.info(MARKER, "Entering new act: "+data);
		FHMain.LOGGER.info(MARKER, "Quiting old act: "+old);
		old.stop();
		
	}
	public void copyExecuteInfo(Act later,Act old) {
		later.setExecutePos(old.getExecutePos());
		later.setScenario(old.getScenario());
		later.setStatus(old.getStatus());
		later.setCallStack(old.getCallStack());
	}
    /** Suspend the old story without rolling back shared variables or other foreground acts. */
    public void pauseObjective(String id) {
        pauseObjectiveAct(acts.get(ActNamespace.personal(id)));
        pauseObjectiveAct(acts.get(ActNamespace.objective(id)));
    }

    private void pauseObjectiveAct(Act act) {
        if (act == null || act.idle() || act.getStatus() == RunStatus.PAUSED) return;
        act.setStatus(RunStatus.PAUSED);
        restoring.remove(act);
        if (currentAct == act) {
            currentAct = null;
            act.scene().forcedClear(context, act, RunStatus.PAUSED);
            FHScenario.callClientCommand(
                    "hudDialog", new ScenarioCommandContext(context, act), "show", "0");
        }
        act.scene = new SceneContext();
        act.waiting = 0;
    }

    /** Resolve a stable per-player task scope shared by all stages of this objective. */
    public Act objective(String id) {
        return objectiveAct(ActNamespace.objective(id));
    }

    public Act personal(String id) { return objectiveAct(ActNamespace.personal(id)); }

    private Act objectiveAct(ActNamespace name) {
        Act existing = acts.get(name);
        return existing != null ? existing : register(new Act(byId.size(), name));
    }

	public void queueAct(ActNamespace quest,String scene,String label) {
		Act data=getCurrentAct();
		if(!quest.equals(getCurrentAct().name)) {
			data=acts.get(quest);
			if(data==null){
				data=register(new Act(byId.size(),quest));
			}
		}
		if(scene==null)
			scene=getCurrentAct().getScenario().name();
		ExecuteTarget target;
		if(label!=null) {
			target=new ExecuteTarget(scene,label);
		}else {
			target=new ExecuteTarget(scene,null);
		}
		data.jump(getContext(), target);
	}

	public void endAct() {
		Act old=getCurrentAct();
		if(old.name.isAct()) {
			
			globalScope();
			copyExecuteInfo(currentAct,old);
			old.stop();
		}
	}


	public Act getCurrentAct() {
		return currentAct==null?acts.get(init):currentAct;
	}
    public static LazyOptional<ScenarioConductor> getCapability(@Nullable Player player) {
    	return FHCapabilities.SCENARIO.getCapability(player);
    }

	@Override
	public void save(CompoundTag data, boolean isPacket) {
    	data.put("vars", getContext().varData.save());
        data.put("objectives", objectives.save());
    	ListTag lacts=new ListTag();
        acts.get(init).saveQueue(data);
        // Registration order is the scheduling order on load, including queued background acts.
        var ordered = new LinkedHashSet<>(ready);
        ordered.addAll(byId);
        for (Act act : ordered) if (act.name.isAct()) lacts.add(act.save());
    	
    	data.put("acts", lacts);
    	if(getCurrentAct()!=null&&getCurrentAct().name.isAct()) {
    		CodecUtil.encodeNBT(ActNamespace.CODEC, data, "current",getCurrentAct().name);
    	}
	}
	@Override
	public void load(CompoundTag data, boolean isPacket) {
		getContext().varData.load(data.getCompound("vars"));
        context.flags.reset();
        objectives.load(data.getCompound("objectives"));
        acts.get(init).loadQueue(data);
    	getContext().takeSnapshot();
    	FHMain.LOGGER.info(MARKER, data.getCompound("vars"));
    	ListTag lacts=data.getList("acts", Tag.TAG_COMPOUND);
    	//Act initact=acts.get(init);
    	for(Tag v:lacts) {
    		CompoundTag t=(CompoundTag) v;
    		ActNamespace ns=new ActNamespace(t.getString("chapter"),t.getString("act"));
    		if(acts.containsKey(ns)) {
    			acts.get(ns).load(t);
    		}else {
                register(new Act(byId.size(),t));
    		}
    		
    	}
    	//acts.put(init, initact);
    	if(data.contains("current")) {
    		lastCurrent=CodecUtil.decodeNBT(ActNamespace.CODEC, data, "current");
    	}
    	//lastQuest=

    	//currentAct=acts.get();
    	//if(currentAct==null)
    	//currentAct=acts.get(empty);
	}
	public ScenarioContext getContext() {
		return context;
	}

	public void jump(ExecuteTarget executeTarget) {
        getCurrentAct().closeNpc(0);
		getCurrentAct().jump(context,executeTarget);
	}
	public void queue(ExecuteTarget executeTarget) {
		getCurrentAct().queue(executeTarget);
	}
	public Act getById(int id) {
		return id >= 0 && id < byId.size() ? byId.get(id) : null;
	}
}
