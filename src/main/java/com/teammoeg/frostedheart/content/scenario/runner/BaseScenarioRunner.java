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
import com.teammoeg.chorda.kscript.ScriptValues;
import com.teammoeg.chorda.kscript.ScriptExpression;

import java.util.ArrayList;
import net.minecraft.nbt.Tag;
import java.util.LinkedList;
import java.util.Map;
import com.teammoeg.chorda.kscript.ScriptProgram;
import java.util.Map.Entry;


import com.teammoeg.chorda.math.evaluator.Evaluator;
import com.teammoeg.frostedheart.content.scenario.FHScenario;
import com.teammoeg.frostedheart.content.scenario.ScenarioExecutionException;
import com.teammoeg.frostedheart.content.scenario.parser.Node;
import com.teammoeg.frostedheart.content.scenario.parser.Scenario;
import com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteStackElement;
import com.teammoeg.frostedheart.content.scenario.runner.target.ExecuteTarget;
import com.teammoeg.frostedheart.content.scenario.runner.target.NullTarget;
import com.teammoeg.frostedheart.content.scenario.runner.target.PreparedScenarioTarget;
import com.teammoeg.frostedheart.content.scenario.runner.target.ScenarioTarget;

import net.minecraft.nbt.CompoundTag;

/**
 * The Class BaseScenarioRunner.
 */
public class BaseScenarioRunner implements ScenarioThread{
    private boolean scriptFailed;
    public boolean scriptFailed() { return scriptFailed; }
	
	/** Current scenario. */
	protected Scenario sp;
	
	/** Program register. */
	protected int nodeNum=0;
    private ScriptProgram.Continuation scriptResume;

    // A node may contain several predicates or substitutions. Replay only their values on resume.
    private final ArrayList<Tag> completedScripts = new ArrayList<>();
    private int scriptIndex;
    private boolean scriptYielded, insideNode, chargedScript;

    protected final void clearScripts() {
        scriptResume = null;
        completedScripts.clear();
    }

    @Override public Tag executeScript(ScenarioCommandContext context, ScriptProgram program) {
        if (insideNode && scriptIndex < completedScripts.size()) return completedScripts.get(scriptIndex++);
        var conductor = context.context() instanceof ActScenarioContext player ? player.conductor() : null;
        // The outer node paid for one instruction. Each subsequent program pays its own first instruction.
        if (insideNode && chargedScript && conductor != null && !conductor.takeNode(this)) {
            scriptYielded = true;
            return null;
        }
        chargedScript = true;
        int effort = conductor == null ? 1000 : conductor.remainingNodes() + 1;
        var result = program.run(context.variables(), effort, scriptResume, context::assign);
        if (conductor != null) conductor.chargeScript(result.executed());
        scriptResume = result.continuation();
        if (!result.finished()) {
            scriptYielded = true;
            if (conductor != null && result.status() == ScriptProgram.Status.EXHAUSTED) conductor.takeNode(this);
            return null;
        }
        Tag value = result.value().orElseGet(ScriptValues::nil);
        if (insideNode) {
            completedScripts.add(value);
            scriptIndex++;
        }
        return value;
    }

    protected SceneContext scene;
	
	@Override
	public String toString() {
		return "BaseScenarioRunner [sp=" + sp + ", nodeNum=" + nodeNum + ", scene=" + scene + ", toExecute=" + toExecute
				+ ", status=" + status + ", waiting=" + waiting + ", callStack=" + callStack
				+ ", isConducting=" + isConducting + ", currentLabel=" + currentLabel + "]";
	}



	/** Actions appended by trigger and awaiting execution. */
	protected LinkedList<ScenarioTarget> toExecute=new LinkedList<>();

	
	/** Running Status. */
	protected RunStatus status=RunStatus.STOPPED;
	
	protected int waiting;
	
	/** Call stack. */
	protected LinkedList<ScenarioTarget> callStack=new LinkedList<>();
	
	/** Prevent call run recursively. */
	protected boolean isConducting;
	
	protected ExecuteTarget currentLabel;

	/**
	 * Instantiates a new base scenario runner.
	 */
	public BaseScenarioRunner() {
	}
	
	/**
	 * Gets the scenario.
	 *
	 * @return the scenario
	 */
	@Override
	public Scenario getScenario() {
		return sp;
	}
	
	/**
	 * Sets the scenario.
	 *
	 * @param sp the new scenario
	 */
	@Override
	public void setScenario(Scenario sp) {
		clearScripts();
		this.sp = sp;
	}
	
	/**
	 * Sets the execute pos.
	 *
	 * @param num the new execute pos
	 */
	@Override
	public void setExecutePos(int num) {
        clearScripts();
		nodeNum = num;
	}
	
	/**
	 * Gets the status.
	 *
	 * @return the status
	 */
	public RunStatus getStatus() {
		return status;
	}


	/**
	 * Gets the execute pos.
	 *
	 * @return the execute pos
	 */
	@Override
	public int getExecutePos() {
        return nodeNum;
    }


	@Override
	public void jump(ScenarioContext ctx, ScenarioTarget t) {
		if(t instanceof ExecuteTarget et)
			this.currentLabel=et;
		jump(t.prepare(ctx, getScenario()));
	}

	@Override
	public void jump(PreparedScenarioTarget target) {
		if(target.target()!=null)
			this.setScenario(target.target());
		this.setExecutePos(target.nodeNum());
		run();
	}
	/**
	 * Gets the call stack.
	 *
	 * @return the call stack
	 */
	public LinkedList<ScenarioTarget> getCallStack() {
		return callStack;
	}

	
	/**
	 * Queue.
	 *
	 * @param questExecuteTarget the quest execute target
	 */
	public void queue(ScenarioTarget questExecuteTarget) {
		addToQueue(questExecuteTarget);
	}
	
	/**
	 * Adds the to queue.
	 *
	 * @param questExecuteTarget the quest execute target
	 */
	public final void addToQueue(ScenarioTarget questExecuteTarget) {
		toExecute.add(questExecuteTarget);
        workChanged();
	}
    
    /**
     * Pop call stack.
     */
	@Override
    public void popCallStack(ScenarioContext ctx) {
		if(getCallStack().isEmpty()) {
			throw new ScenarioExecutionException("Invalid return at "+getScenario().name());
		}
		jump(ctx,getCallStack().pollLast());
		nodeNum++;//start from net command
	}
    
    /**
     * Try pop call stack.
     */
	@Override
    public void tryPopCallStack(ScenarioContext ctx) {
		if(!getCallStack().isEmpty()) {
			jump(ctx,getCallStack().pollLast());
			nodeNum++;
		}
	}
	
	/**
	 * Adds the call stack.
	 */
	@Override
	public void addCallStack(ExecuteTarget replace) {
		if(replace!=null)
			getCallStack().add(replace);
		else
			getCallStack().add(getCurrentPosition(0));
	}
	
	
	/**
	 * Gets the current position.
	 *
	 * @return the current position
	 */
	@Override
	public ExecuteStackElement getCurrentPosition(int offset) {
		if(sp==null)
			return NullTarget.NULL_STACK;
    	return new ExecuteStackElement(sp.name(),nodeNum+offset-1);
    }
	
	/**
	 * Run code.
	 */
    protected void runCode(ScenarioContext ctx) {
        scriptFailed = false;
        scriptYielded = false;
    	ScenarioCommandContext commandCtx=new ScenarioCommandContext(ctx,this);
    	while(isRunning()&&getScenario()!=null&&nodeNum<getScenario().pieces().size()) {
            if (ctx instanceof ActScenarioContext player && !player.conductor().takeNode(this)) return;
			Node node=getScenario().pieces().get(nodeNum++);
    		try {
                insideNode = true;
                chargedScript = false;
                scriptIndex = 0;
                String literal = node.getLiteral(commandCtx);
                if (!scriptYielded) {
                    scene.appendLiteral(literal);
                    node.run(commandCtx);
                }
                if (scriptYielded) {
                    nodeNum--;
                    return;
                }
                clearScripts();
            }catch(Throwable t) {
                scriptFailed = true;
                new ScenarioExecutionException("Unexpected error when executing scenario",t).printStackTrace();
    			ctx.sendMessage("Execution Exception when executing scenario: "+t.getMessage()+" see logs for more detail");
    			setStatus((RunStatus.STOPPED));
    			//ctx.scene().clear(this);
	    		//sendCachedSence();
    			break;
            } finally {
                insideNode = false;
            }
            if (getStatus() == RunStatus.WAITTRIGGER || getStatus() == RunStatus.PAUSED
                    || getStatus() == RunStatus.WAITCLIENT) return;
            if(getScenario()==null||nodeNum>=getScenario().pieces().size()) {
	    		setStatus((RunStatus.STOPPED));
	    		//ctx.scene().clear(this);
	    		//sendCachedSence();
	    		this.tryPopCallStack(ctx);
	    		return;
    		}
    	}
    	if(isRunning())
    		setStatus((RunStatus.STOPPED));
    }
	
	/**
	 * Checks if is running.
	 *
	 * @return true, if is running
	 */
	public boolean isRunning() {
		return getStatus()==RunStatus.RUNNING;
	}

    /**
     * Run scheduled.
     */
    protected void runScheduled(ScenarioContext ctx) {
    	if(getStatus().shouldPause) {
    		ScenarioTarget nxt=toExecute.pollFirst();
    		if(nxt!=null) {
    			jump(ctx,nxt);
    		}
    	}
    }
    /**
	 * Break any waits and stop, Execute on next tick.
	 * <p>
	 * 
	 * */
    protected void run() {
    	setStatus((RunStatus.RUNNING));
    }


    /**
     * Run.
     *
     * @param sp the sp
     */
    public void run(Scenario sp) {
		this.setScenario(sp);
		nodeNum=0;
		run();
	}

    /**
     * Stop.
     */
    public void stop() {
    	this.sp=null;
    	nodeNum=0;
    	setStatus(RunStatus.STOPPED);
    }
    protected void runCodeExecutionLoop(ScenarioContext ctx) {
		while(isRunning()){
    		runCode(ctx);
            if (scriptYielded) return;
			if (ctx instanceof ActScenarioContext player && player.conductor().budgetYielded()) return;
    		runScheduled(ctx);
		}
    }
	/**
	 * Tick.
	 */
	public void tick(ScenarioContext ctx) {
		runIfNeeded(ctx);
		if(tickWaitIfNeeded())
			return;
    	runScheduled(ctx);
    }
	public boolean tickWaitIfNeeded() {
		if(getStatus()==RunStatus.WAITTIMER) {
    		if(tickWait()) {
    			run();
    			return true;
    		}
    	}
		return false;
	}
	@Override
	public void appendLiteral(String text) {
		scene.appendLiteral(text);
	}
	public void tickMain(ScenarioContext ctx) {
		runIfNeeded(ctx);
		tickWaitIfNeeded();
	}
	
	public void runIfNeeded(ScenarioContext ctx) {
		if(getStatus()==RunStatus.RUNNING) {
			runCodeExecutionLoop(ctx);
		}
	}
	protected void workChanged() {}

	/**
	 * Call command.
	 *
	 * @param name the name
	 * @param params the params
	 */
	public void callCommand(ScenarioCommandContext ctx,String name,Map<String,String> params) {
		name=name.toLowerCase();
		if(ctx.context().macros.containsKey(name)) {
			CompoundTag mp=new CompoundTag();
			for(Entry<String, String> e:params.entrySet()) {
				mp.putString(e.getKey(), e.getValue());
			}
			ctx.variables().getExecutionData().put("mp", mp);
			addCallStack(null);
			jump(ctx.context(),ctx.context().macros.get(name));
		}else
			FHScenario.callCommand(name, ctx, params);
			
	}
	
    
    /**
     * Eval.
     *
     * @param exp the exp
     * @return the double
     */
    public double eval(ScenarioContext ctx,String exp) {
        return ScriptValues.number(ScriptExpression.compile(exp).eval(variables(ctx)));
    }
    @Override
	public void addWait( int time) {
		waiting += time;
		setStatus(RunStatus.WAITTIMER);
	}

	public boolean tickWait() {
		if (waiting > 0) {
			waiting--;

            return waiting <= 0;
		}
		return false;
	}
	public void stopWait() {
		if(getStatus()==RunStatus.WAITTIMER) {
			waiting=0;
			run();
		}
	}
	@Override
	public void setStatus(RunStatus status) {
		if (status == RunStatus.STOPPED) {
            clearScripts();
        }
		this.status=status;
	}
	@Override
	public void notifyClientResponse(ScenarioContext ctx,boolean isSkip,int status) {
		
		if(this.getStatus()==RunStatus.WAITCLIENT) {
			scene.notifyClientResponse(ctx,this, status);
			run();
		}else if(this.getStatus()==RunStatus.WAITTIMER&&isSkip) {
			scene.notifyClientResponse(ctx,this, status);
			this.stopWait();
			run();
		}
		
    }
	public void restoreLocation(ScenarioContext ctx) {
		if(currentLabel!=null)
			this.jump(ctx, currentLabel);
	}


	@Override
	public SceneContext scene() {
		return scene;
	}

	@Override
	public void waitClient() {
		this.setStatus(RunStatus.WAITCLIENT);
	}

	@Override
	public void setCurrentLabel(String target) {
		scene.rollLogs();
		if(this.sp!=null)
			currentLabel=new ExecuteTarget(this.sp.name(),target);
	}

	@Override
	public int getRunId() {
		return 0;
	}
}
