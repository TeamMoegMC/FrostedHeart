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

import com.teammoeg.frostedheart.content.scenario.npc.NpcOrigin;
import com.teammoeg.frostedheart.content.scenario.npc.NpcStage;
import java.util.LinkedList;
import java.util.List;

import com.mojang.serialization.Codec;
import net.minecraft.nbt.NbtOps;
import com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteStackElement;
import com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteTarget;
import com.teammoeg.frostedheart.content.scenario.runner.target.ScenarioTarget;

import net.minecraft.nbt.CompoundTag;

/**
 * An act is a basic unit of execution code
 * You should NOT store this object, always get it from {@link ScenarioConductor#getCurrentAct()}
 * */
public class Act extends BaseScenarioRunner{
	@Override
	public String toString() {
		return "Act [name=" + name + ", sp=" + sp + ", nodeNum=" + nodeNum + ", status=" + status + "]";
	}
    private ObjectiveVariables locals;

    /** The parent owns the player's task slot. Its personal child never binds to shared variables. */
    @Override
    public IScenarioVaribles variables(ScenarioContext ctx) {
        if (ActNamespace.PERSONAL.equals(name.chapter())) return owner.objective(name.act()).personalVariables(ctx);
        if (!ActNamespace.OBJECTIVES.equals(name.chapter())) return ctx.getVarData();
        return owner.objectives.variables(name.act(), personalVariables(ctx));
    }

    private ObjectiveVariables personalVariables(ScenarioContext ctx) {
        if (locals == null) {
            locals = new ObjectiveVariables(owner.objectives, ctx.getVarData(), null);
            locals.load(savedLocals == null ? new CompoundTag() : savedLocals);
            savedLocals = null;
        }
        return locals;
    }

    private ExecuteTarget checkpoint;
    private ExecuteStackElement continuation;
    private List<ScenarioTarget> checkpointStack = List.of();
    public boolean idle() { return getStatus() == RunStatus.STOPPED && toExecute.isEmpty(); }

    private CompoundTag savedLocals;
    final int actid;
    ScenarioConductor owner;
    private int requestId;
    private NpcStage npcStage;

    public NpcOrigin npcOrigin() {
        return owner != null && name.isObjective() ? owner.objectives.npcOrigin(name.act()) : null;
    }

    public NpcStage npcStage() { return npcStage; }

    public void startNpc(NpcStage stage) { npcStage = stage; }

    /** Release this reader's cast even when an objective is suspended or cancelled outside the script. */
    public void closeNpc(int fade) {
        var stage = npcStage;
        npcStage = null;
        if (stage != null) stage.close(fade);
    }

    @Override public void tickMain(ScenarioContext ctx) {
        if (npcStage != null) npcStage.tick();
        super.tickMain(ctx);
    }

    @Override
    public int responseId() { return requestId; }

    @Override
    protected void workChanged() {
        if (owner != null) owner.refresh(this);
    }
	ActNamespace name;
    private String title="";
    private String subtitle="";

    public Act(int actid,ActNamespace name) {
		super();
		this.scene=new SceneContext();
		this.name=name;
		this.actid=actid;
		//nodeNum=-1;
	}
    public Act(int actid,CompoundTag data) {
		super();
		this.scene=new SceneContext();
		load(data);
		this.actid=actid;
	}
    public void prepareForRun(ScenarioContext ctx) {
        restoreLocation(ctx);
    }

    /** Save the return path as it was at the label, before any later calls or returns. */
    @Override
    public void setCurrentLabel(String target) {
        super.setCurrentLabel(target);
        if (name.isObjective()) {
            continuation = null;
            checkpoint = currentLabel;
            checkpointStack = List.copyOf(callStack);
        }
    }

    /** A missing or removed checkpoint lets the objective restart its own configured entry. */
    public boolean resumeObjective(ScenarioContext ctx) {
        if (continuation != null) {
            var script = ctx.loadScenario(continuation.name());
            if (script.pieces().isEmpty() || continuation.nodeNum() > script.pieces().size()) return false;
            callStack.clear();
            callStack.addAll(checkpointStack);
            setScenario(script);
            setExecutePos(continuation.nodeNum());
            run();
            return true;
        }
        if (checkpoint == null || checkpoint.file() == null) return false;
        var script = ctx.loadScenario(checkpoint.file());
        if (script.pieces().isEmpty() || checkpoint.label() != null && !script.labels().containsKey(checkpoint.label()))
            return false;
        callStack.clear();
        callStack.addAll(checkpointStack);
        setScenario(script);
        jump(ctx, checkpoint);
        return true;
    }

    /** Save a decided branch before the next tick, so a reconnect cannot reopen the ballot. */
    public void followVote(ScenarioContext ctx, ExecuteTarget target) {
        continuation = null;
        checkpoint = target.file() == null ? new ExecuteTarget(getScenario().name(), target.label()) : target;
        checkpointStack = List.copyOf(callStack);
        scene.forcedClear(ctx, this, RunStatus.RUNNING);
        jump(ctx, checkpoint);
    }

    /** Suspend at the instruction following @personal without losing enclosing calls or macros. */
    public void suspendForPersonal(ScenarioContext ctx) {
        continuation = getCurrentPosition(1);
        checkpoint = null;
        checkpointStack = List.copyOf(callStack);
        scene.forcedClear(ctx, this, RunStatus.PAUSED);
        setStatus(RunStatus.PAUSED);
    }

    /** A child starts with its own entry checkpoint and a fresh scene, including on a second call. */
    public void startPersonal(ScenarioContext ctx, ExecuteTarget target) {
        cancelObjective();
        checkpoint = target;
        jump(ctx, target);
    }

    @Override public void popCallStack(ScenarioContext ctx) {
        if (ActNamespace.PERSONAL.equals(name.chapter()) && callStack.isEmpty()) stop();
        else super.popCallStack(ctx);
    }

    /** Bind relative queued labels to their source file before that script can stop or unload. */
    @Override
    public void queue(ScenarioTarget target) {
        if (target instanceof ExecuteTarget entry && entry.file() == null && getScenario() != null)
            target = new ExecuteTarget(getScenario().name(), entry.label());
        super.queue(target);
    }

    /** Once dequeued, the entry itself is the recovery target until the next label executes. */
    @Override
    protected void runScheduled(ScenarioContext ctx) {
        if (getStatus() == RunStatus.PAUSED) return;
        if (getStatus().shouldPause && toExecute.peekFirst() instanceof ExecuteTarget entry
                && name.isObjective()) {
            continuation = null;
            checkpoint = entry;
            checkpointStack = List.copyOf(callStack);
        }
        super.runScheduled(ctx);
    }

    private static <T> void writeField(Codec<T> codec, CompoundTag out, String key, T value) {
        out.put(key, codec.encodeStart(NbtOps.INSTANCE, value).result().orElseThrow());
    }

    private static <T> T readField(Codec<T> codec, CompoundTag in, String key) {
        return in.contains(key) ? codec.parse(NbtOps.INSTANCE, in.get(key)).result().orElse(null) : null;
    }

    void saveQueue(CompoundTag nbt) {
        if (!toExecute.isEmpty()) writeField(ExecuteStackElement.LIST_CODEC, nbt, "queue", toExecute);
    }

    void loadQueue(CompoundTag nbt) {
        toExecute.clear();
        if (nbt.contains("queue"))
            toExecute.addAll(readField(ExecuteStackElement.LIST_CODEC, nbt, "queue"));
        workChanged();
    }

    /** Discard only the reset objective's script state and queued work. */
    public void resetObjective(ScenarioContext ctx) {
        cancelObjective();
        locals = null;
        savedLocals = null;
    }

    /** Cancel displaced story work while keeping the task's locals available to its fallback. */
    public void cancelObjective() {
        toExecute.clear();
        callStack.clear();
        stop();
        waiting = 0;
        scene = new SceneContext();
    }

    public CompoundTag save() {
        CompoundTag nbt = new CompoundTag();
        saveQueue(nbt);
        boolean objective = name.isObjective();
        if (continuation != null) writeField(ExecuteStackElement.RAW_CODEC, nbt, "continuation", continuation);
        var label = objective ? checkpoint : currentLabel;
        if (label != null) writeField(ExecuteTarget.CODEC, nbt, "currentLabel", label);
        writeField(ExecuteStackElement.LIST_CODEC, nbt, "callStack", objective ? checkpointStack : callStack);
        if (objective && (locals != null || savedLocals != null))
            nbt.put("locals", (locals == null ? savedLocals : locals.getExecutionData()).copy());
        nbt.putString("chapter", name.chapter());
    	nbt.putString("act", name.act());
    	nbt.putString("title", title);
    	nbt.putString("subtitle", subtitle);
    	nbt.put("scene", scene.save());
    	if(getStatus().doPersist) {
    		nbt.putInt("status", getStatus().ordinal());
    	}else {
    		nbt.putInt("status", RunStatus.RUNNING.ordinal());
    	}
    	return nbt;
    }
    public void load(CompoundTag nbt) {
        currentLabel = readField(ExecuteTarget.CODEC, nbt, "currentLabel");
    	getCallStack().clear();
        var savedCalls = readField(ExecuteStackElement.LIST_CODEC, nbt, "callStack");
        if (savedCalls != null) getCallStack().addAll(savedCalls);
    	name=new ActNamespace(nbt.getString("chapter"),nbt.getString("act"));
        loadQueue(nbt);
        clearScripts();
        savedLocals = nbt.contains("locals") ? nbt.getCompound("locals").copy() : null;
        locals = null;
        if (name.isObjective()) {
            continuation = readField(ExecuteStackElement.RAW_CODEC, nbt, "continuation");
            checkpoint = currentLabel;
            checkpointStack = List.copyOf(callStack);
        }
        title=nbt.getString("title");
    	subtitle=nbt.getString("subtitle");
    	scene.load(nbt.getCompound("scene"));
    	setStatus((RunStatus.values()[nbt.getInt("status")]));
    	
    }

	@Override
	public void setExecutePos(int num) {
		super.setExecutePos(num);
	}
	@Override
	public int getExecutePos() {
		// TODO Auto-generated method stub
		return nodeNum;
	}
	public RunStatus getStatus() {
		return status;
	}
	public void setStatus(RunStatus status) {
		//if(!name.isAct()&&status==RunStatus.RUNNING)
		//	new Exception().printStackTrace();
        if (status.shouldPause) closeNpc(0);
		super.setStatus(status);
        if (owner == null) return;
        if (requestId != 0) owner.cancelRequest(requestId);
        requestId = switch (status) {
            case WAITCLIENT, WAITTIMER, WAITNETWORK, WAITTRANS, WAITRENDER -> owner.beginRequest(this);
            default -> 0;
        };
        workChanged();
	}
    public String getTitle() {
		return title;
	}
	public String getSubtitle() {
		return subtitle;
	}
	public void sendTitles(ScenarioContext ctx,ScenarioThread thread,boolean updateT,boolean updateSt) {
		ctx.getScene().sendTitles(thread, updateT?title:null, updateSt?subtitle:null);
		//FHNetwork.send(PacketDistributor.PLAYER.with(()->parent.getPlayer()), new ServerSenarioActPacket(updateT?title:null,updateSt?subtitle:null));
	}
	public void setTitles(ScenarioContext ctx,ScenarioThread thread,String t,String st) {
		//System.out.println(t+","+st);
		boolean b1 = false,b2 = false;
		if(t!=null&&!title.equals(t)) {
			this.title=t;
			b1=true;
		}
		if(st!=null&&!subtitle.equals(st)) {
			this.subtitle=st;
			b2=true;
		}
		sendTitles(ctx,thread,b1,b2);
	}
	public void setTitle(ScenarioContext ctx,ScenarioThread thread,String title) {
		if(title!=null&&!this.title.equals(title)) {
			this.title=title;
			sendTitles(ctx,thread,true,false);
		}
	}
	public void setSubtitle(ScenarioContext ctx,ScenarioThread thread,String subtitle) {
		if(subtitle!=null&&!this.subtitle.equals(subtitle)) {
			this.subtitle=subtitle;
			sendTitles(ctx,thread,false,true);
		}
	}
	public void setCallStack(LinkedList<ScenarioTarget> linkedList) {
		this.callStack.clear();;
		this.callStack.addAll(linkedList);
	}
	@Override
	public void stop() {
		super.stop();
		currentLabel=null;
        checkpoint = null;
        continuation = null;
        checkpointStack = List.of();
	}
	@Override
	public int getRunId() {
		return actid;
	}
}
