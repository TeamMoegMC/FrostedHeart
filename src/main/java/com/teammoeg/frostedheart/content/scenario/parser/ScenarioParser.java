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

package com.teammoeg.frostedheart.content.scenario.parser;

import java.io.File;
import com.teammoeg.chorda.kscript.ScriptProgram;
import com.teammoeg.frostedheart.content.scenario.runner.ScenarioCommandContext;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import com.teammoeg.chorda.util.parsereader.CodeLineSource;
import com.teammoeg.chorda.util.parsereader.ParseReader;
import com.teammoeg.chorda.util.parsereader.ParseReader.ParserState;
import com.teammoeg.chorda.util.parsereader.source.ReaderLineSource;
import com.teammoeg.chorda.util.parsereader.source.StringLineSource;
import com.teammoeg.chorda.util.parsereader.source.StringListStringSource;

public class ScenarioParser {
    private static class CommandStack {
        IfNode f;
        List<ElseNode> elses=new ArrayList<>();
        public CommandStack( IfNode f) {
            super();
            this.f=f;
        }

        public void add(int idx, ElsifNode elsif) {
            f.elsifs.add(new IfNode.Branch(ScriptProgram.compileValue(elsif.exp), idx + 1));
            elses.add(elsif);
        }

        public void setElse(int idx,ElseNode els) {
            if(f.elseBlock==-1)
            	f.elseBlock=idx+1;
            elses.add(els);
        }

        public void setEndif(int idx) {
        	if(f.elseBlock==-1)
            	f.elseBlock=idx;
        	elses.forEach(t->t.target=idx);
        }
    }
    private static record ParseResult(List<NodeInfo> node,ParserState state) {
    	
    	
    }
    private NodeInfo createCommand(String command, Map<String, String> params,ParserState state,String text) {
        if (command.equalsIgnoreCase("save"))
            return new NodeInfo(new LabelNode(params.getOrDefault("name", "$save_" + state.lineNum())), state);
        if ("eval".equalsIgnoreCase(command) || "emb".equalsIgnoreCase(command)) {
            String exp = params.get("exp");
            if (params.size() != 1 || exp == null || exp.isBlank())
                throw state.generateException(command + " requires only a non-empty exp parameter");
            command = command.toLowerCase(java.util.Locale.ROOT);
        }
        return new NodeInfo(createCommandNode(command,params,text),state);
    }
    public static final Map<String,BiFunction<String,Map<String, String>,Node>> nodeFactory=new HashMap<>();
    static {
        nodeFactory.put("critical", CriticalNode::new);
        nodeFactory.put("endcritical", CriticalNode::new);
        for (String keyword : List.of("for","endfor","while","endwhile","break","continue"))
            nodeFactory.put(keyword, LoopNode::new);
	    nodeFactory.put("if",IfNode::new);
	    nodeFactory.put("elsif",ElsifNode::new);
	    nodeFactory.put("else",ElseNode::new);
	    nodeFactory.put("endif",EndIfNode::new);
	    nodeFactory.put("emb",EmbNode::new);
	    nodeFactory.put("label",LabelNode::new);
	    //nodeFactory.put("p",ParagraphNode::new);
	    nodeFactory.put("sharp",ShpNode::new);
	    nodeFactory.put("include",IncludeNode::new);
	    nodeFactory.put("call",CallNode::new);
    }
    private Node createCommandNode(String command, Map<String, String> params,String text) {
        BiFunction<String, Map<String, String>, Node> factory=nodeFactory.get(command);
        if(factory!=null)
        	return factory.apply(command, params);
        return new CommandNode(command, params,text);

    }
    public Scenario parseString(String name,List<String> code) {
        return process(name,parseLine(new StringListStringSource(name,code)));
    }
    public Scenario parseString(String name,String code){
        return process(name,parseLine(new StringLineSource(name,code)));
    }
    public Scenario parseFile(String name,File file) {
        try (FileInputStream fis = new FileInputStream(file);InputStreamReader isr = new InputStreamReader(fis,StandardCharsets.UTF_8)) {
        	return process(name,parseLine(new ReaderLineSource(name,isr)));

        }catch(IOException ex) {//ignored exception when closed
        }
        return new Scenario(name);
        
    }
    private Scenario process(String name,ParseResult result) {
        LinkedList<CommandStack> ifstack = new LinkedList<>();
        Map<String,Integer> labels=new HashMap<>();
        List<NodeInfo> nodes=result.node();
        LinkedList<LoopNode> loops = new LinkedList<>();
        LinkedList<CriticalNode> critical = new LinkedList<>();
        int macro=0;
        for (int i = 0; i < nodes.size(); i++) {
        	NodeInfo ni = nodes.get(i);
        	Node n=ni.node();
            if (n instanceof CriticalNode block) {
                if (block.command.equals("critical")) {
                    block.start = i;
                    critical.addLast(block);
                } else {
                    if (critical.isEmpty()) throw ni.state().generateException("Unexpected endcritical");
                    critical.removeLast().after = i + 1;
                }
            } else if (n instanceof LoopNode loop) {
                if (loop.command.equals("while") || loop.command.equals("for")) {
                    loop.start = i;
                    loop.ifDepth = ifstack.size();
                    loops.addLast(loop);
                } else {
                    if (loops.isEmpty()) throw ni.state().generateException("Unexpected " + loop.command);
                    loop.loop = loops.getLast();
                    if (loop.command.startsWith("end")) {
                        if (!loop.command.equals("end" + loop.loop.command) || loop.loop.ifDepth != ifstack.size())
                            throw ni.state().generateException("Mismatched " + loop.command);
                        loops.removeLast().end = i;
                    }
                }
            } else if(n instanceof LabelNode ln) {
            	labels.put(ln.name, i);
            }else if (n instanceof IfNode ifn) {
                ifstack.add(new CommandStack(ifn));
            }else if (n instanceof ElsifNode ifn) {
            	if(ifstack.isEmpty())
            		throw ni.state().generateException("Unexpected Elsif!");
                ifstack.peekLast().add(i, ifn);
            } else if (n instanceof ElseNode) {
                ElseNode els = (ElseNode) n;
                if(ifstack.isEmpty())
                	throw ni.state().generateException("Unexpected Else!");
                ifstack.peekLast().setElse(i,els);
            } else if (n instanceof EndIfNode) {
            	if(ifstack.isEmpty())
            		throw ni.state().generateException("Unexpected EndIf!");
                ifstack.pollLast().setEndif(i);
            }else if(n instanceof CommandNode cmd) {
            	if("macro".equals(cmd.command)){
            		macro++;
            	}
            	if("endmacro".equals(cmd.command)){
            		if(macro==0)
            			throw ni.state().generateException("Unexpected EndMacro!");
            		macro--;
            	}
            }else if(n instanceof IncludeNode) {
            	//IncludeNode in=(IncludeNode) n;
            }else if(n instanceof CallNode cn) {
            	//IncludeNode in=(IncludeNode) n;
            	if(cn.name!=null)
            		labels.put(cn.name, i);
            }
        }
        if (!critical.isEmpty()) throw nodes.get(critical.getLast().start).state().generateException("Unclosed critical");
        if (!loops.isEmpty()) throw nodes.get(loops.getLast().start).state().generateException("Unclosed loop");
        if(!ifstack.isEmpty()) {
            throw result.state().generateException("Unclosed if");
        }
        if(macro!=0) {
        	result.state().generateException("Unclosed Macro");
        }
        NpcSyntax.check(nodes, labels);
        List<Node> retlist=new ArrayList<>(nodes);
        return new Scenario(name,retlist,labels);
    }
    


    private NodeInfo parseAtCommand(ParseReader reader) {
        Map<String, String> params = new java.util.LinkedHashMap<>();
        ParserState state=reader.getCurrentState();
        String command = parseLiteralOrString(reader, -1);
        reader.skipWhitespace();
        //System.out.println("cmd:"+command);
        if(!reader.has()) return createCommand(command, params,state,reader.fromStart());
        while (reader.has()) {
            String name = parseLiteralOrString(reader, '=');
            reader.skipWhitespace();
            if (!reader.eat('=')) {
                 break;
            }
            reader.skipWhitespace();
            
            String val = parseLiteralOrString(reader, -1);
            params.put(name, val);
            reader.skipWhitespace();
            
            if (!reader.has()||reader.eat('#')) return createCommand(command, params,state,reader.fromStart());
        }
        return new NodeInfo(new LiteralNode(reader.fromStart()),state);

    }

    private NodeInfo parseBarackCommand(ParseReader reader) {
        Map<String, String> params = new java.util.LinkedHashMap<>();
        ParserState state=reader.getCurrentState();
        String command = parseLiteralOrString(reader, ']');
        reader.skipWhitespace();
        
        if(reader.eat(']')) return createCommand(command, params,state,reader.fromStart());
        while (reader.has()) {
            String name = parseLiteralOrString(reader, '=');
            reader.skipWhitespace();
            if (!reader.eat('=')) {
                break;
            }
            reader.skipWhitespace();
            String val = parseLiteralOrString(reader, ']');
            params.put(name, val);
            reader.skipWhitespace();
            if(reader.eat(']'))return createCommand(command, params,state,reader.fromStart());
        }
        return new NodeInfo(new LiteralNode(reader.fromStart()),state);
    }

    private record EmbeddedScript(String getText, ScriptProgram program) implements Node {
        public String getLiteral(ScenarioCommandContext ctx) { return ""; }
        public boolean isLiteral() { return false; }
        public void run(ScenarioCommandContext ctx) {
            ctx.thread().executeScript(ctx, program);
        }
    }

    private static void appendScript(String source, ParserState state, List<NodeInfo> nodes) {
        nodes.add(new NodeInfo(new EmbeddedScript(source, ScriptProgram.compile(source, state)), state));
    }

    private void appendCommand(List<NodeInfo> nodes, NodeInfo info) {
        if (info.node() instanceof CommandNode eval && eval.command.equals("eval")) {
            appendScript(eval.params.get("exp"), info.state(), nodes);
        } else if (info.node() instanceof CommandNode cmd &&
                (cmd.command.equals("script") || cmd.command.equals("endscript"))) {
            throw info.state().generateException("Script delimiters must be paired on separate lines");
        } else nodes.add(info);
    }

    private static String rawLine(ParseReader reader) {
        reader.saveIndex();
        while (reader.has()) reader.eat();
        String line = reader.fromStart();
        reader.restoreIndex();
        return line;
    }

    private ParseResult parseLine(CodeLineSource source) {
        ParseReader reader = new ParseReader(source);
        List<NodeInfo> nodes = new ArrayList<>();
        while(reader.nextLine()) {
            String raw = rawLine(reader);
            String marker = raw.strip();
            if (marker.equals("@script") || marker.equals("[script]")) {
                ParserState opening = reader.getCurrentState();
                StringBuilder body = new StringBuilder();
                boolean closed = false;
                while (reader.nextLine()) {
                    String line = rawLine(reader);
                    if (line.strip().equals("@endscript") || line.strip().equals("[endscript]")) {
                        closed = true;
                        break;
                    }
                    body.append(line).append('\n');
                }
                if (!closed) throw opening.generateException("Missing @endscript");
                appendScript(body.toString(), new ParserState(opening.name(), opening.lineNum() + 1, 0), nodes);
                continue;
            }
        	try {
		        while (reader.has()) {
		        	reader.saveIndex();
		        	if(reader.eat('#')) {
		        		break;
		        	}else if (reader.eat('@')) {
		                appendCommand(nodes, parseAtCommand(reader));
		            } else if (reader.eat('[')) {
		                appendCommand(nodes, parseBarackCommand(reader));
		            }else{
		            	ParserState state=reader.getCurrentState();
		            	String lit=parseLiteral(reader);
		            	if(lit!=null&&!lit.isEmpty()) {
		            		if(lit.startsWith("*")) {
		            			nodes.add(new NodeInfo(new LabelNode(lit),state));
		                	}else
		            		nodes.add(new NodeInfo(new LiteralNode(lit),state));
		            	}
		            }
		        }
        	}catch(Exception ex) {
        		throw reader.getCurrentState().generateException(ex);
        	}
        }
        return new ParseResult(nodes,reader.getCurrentState());
    }

    private String parseLiteral(ParseReader reader) {
        StringBuilder all = new StringBuilder();
        boolean isEscaping = false;
        while (reader.has()) {
            char r = reader.read();
            if (!isEscaping && r == '\\') {
                isEscaping = true;
                reader.eat();
                continue;
            }
            if (isEscaping) {
                all.append(r);
                isEscaping = false;
                reader.eat();
                continue;
            }
            if (r == '[' || r == '@'||r=='#') {
                break;
            }
            all.append(r);
            reader.eat();
        }
        return all.toString();
    }

    private String parseLiteralOrString(ParseReader reader, int ch) {
        StringBuilder all = new StringBuilder();
        boolean isEscaping = false;
        boolean hasQuote = false;
        while (reader.has()) {
            char r = reader.read();
            if (!isEscaping && r == '\\') {
                isEscaping = true;
                reader.eat();
                continue;
            }
            if (isEscaping) {
                all.append(r);
                isEscaping = false;
                reader.eat();
                continue;
            }
            if (r == '"') {
                if (!hasQuote) {
                    hasQuote = true;
                } else {
                	reader.eat();
                    break;
                }
                reader.eat();
                continue;
            }
            if (!hasQuote && (r == ch || Character.isWhitespace(r) || r=='#')) {
                break;
            }
            all.append(r);
            reader.eat();
        }
        return all.toString();
    }
    /*public static void main(String[] args) throws IOException {
    	for(Node n:new ScenarioParser().parseFile("prelogue", new File("config\\fhscenario\\prelogue.ks")).pieces)
    		System.out.println(n.getText());
    }*/
}
