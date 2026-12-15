package com.teammoeg.frostedheart.content.scenario.runner;

import java.util.List;
import java.util.function.Consumer;
import com.teammoeg.chorda.util.parsereader.ParseReader.ParserState;
import com.teammoeg.frostedheart.content.scenario.parser.Node;
import com.teammoeg.frostedheart.content.scenario.parser.NodeInfo;
import com.teammoeg.frostedheart.content.scenario.runner.ScriptExpression.Expr;
import net.minecraft.nbt.IntTag;

/** Lower procedural statements to ordinary scenario nodes so waits and tick limits share one PC. */
public final class ScriptProgram {
    private record Instruction(String getText, Consumer<ScenarioCommandContext> action) implements Node {
        public String getLiteral(ScenarioCommandContext ctx) { return ""; }
        public boolean isLiteral() { return false; }
        public void run(ScenarioCommandContext ctx) { action.accept(ctx); }
    }

    private static final class Label {
        int position;
        void jump(ScenarioCommandContext ctx) { ctx.thread().setExecutePos(position); }
    }

    private final ScriptExpression in;
    private final List<NodeInfo> output;
    private final ParserState origin;

    private ScriptProgram(String source, ParserState origin, List<NodeInfo> output) {
        this.in = new ScriptExpression(source);
        this.output = output;
        this.origin = origin;
    }

    public static void append(String source, ParserState state, List<NodeInfo> output) {
        var program = new ScriptProgram(source, state, output);
        try {
            while (!program.in.peek().isEmpty()) program.statement(null, null);
        } catch (IllegalArgumentException e) {
            throw program.location().generateException(e);
        }
    }

    private ParserState location() {
        return new ParserState(origin.name(), origin.lineNum() + in.line(), origin.position());
    }

    private void emit(ParserState state, String text, Consumer<ScenarioCommandContext> action) {
        output.add(new NodeInfo(new Instruction(text, action), state));
    }

    private void statement(Label exit, Label next) {
        ParserState state = location();
        if (in.eat(";")) return;
        if (in.eat("{")) {
            while (!in.eat("}")) statement(exit, next);
            return;
        }
        if (in.eat("if")) {
            in.require("(");
            Expr test = in.expr(0);
            in.require(")");
            Label other = new Label();
            emit(state, "if", ctx -> { if (!ScriptValues.truth(test.eval(ctx.variables()))) other.jump(ctx); });
            statement(exit, next);
            if (in.eat("else")) {
                Label after = new Label();
                emit(state, "else", after::jump);
                other.position = output.size();
                statement(exit, next);
                after.position = output.size();
            } else other.position = output.size();
            return;
        }
        boolean counted = in.eat("for");
        if (counted || in.eat("while")) {
            in.require("(");
            if (counted && !in.eat(";")) {
                emit(state, "init", assignment());
                in.require(";");
            }
            int head = output.size();
            Expr test = counted && in.peek().equals(";") ? vars -> IntTag.valueOf(1) : in.expr(0);
            Label done = new Label(), step = new Label();
            emit(state, "test", ctx -> { if (!ScriptValues.truth(test.eval(ctx.variables()))) done.jump(ctx); });
            if (counted) in.require(";");
            var update = counted && !in.peek().equals(")") ? assignment() : null;
            in.require(")");
            statement(done, step);
            step.position = output.size();
            if (update != null) emit(state, "update", update);
            emit(state, "repeat", ctx -> ctx.thread().setExecutePos(head));
            done.position = output.size();
            return;
        }
        int start = in.pos;
        String keyword = in.peek();
        if (in.eat("break") || in.eat("continue")) {
            if (exit == null) throw new IllegalArgumentException(keyword + " outside loop");
            Label target = keyword.equals("break") ? exit : next;
            emit(state, keyword, target::jump);
        } else {
            var action = assignment();
            emit(state, in.slice(start), action);
        }
        if (!in.eat(";") && !in.newLine() && !in.peek().isEmpty() && !in.peek().equals("}"))
            throw new IllegalArgumentException("Expected statement separator near " + in.peek());
    }

    private Consumer<ScenarioCommandContext> assignment() {
        if (!in.eat("let")) in.eat("var");
        int start = in.pos;
        in.identifier();
        while (in.peek().equals("[") || in.peek().equals(".")) in.property();
        String path = in.slice(start);
        if (in.eat("=")) {
            Expr value = in.expr(0);
            return ctx -> ctx.assign(path, value.eval(ctx.variables()));
        }
        String op = in.peek();
        if (!List.of("+","-","*","/","%").contains(op))
            throw new IllegalArgumentException("Expected assignment to " + path);
        in.pos++;
        Expr right;
        if ((op.equals("+") || op.equals("-")) && in.eat(op)) right = vars -> IntTag.valueOf(1);
        else {
            in.require("=");
            right = in.expr(0);
        }
        Expr left = ScriptExpression.compile(path);
        return ctx -> {
            var vars = ctx.variables();
            ctx.assign(path, ScriptExpression.binary(op, left.eval(vars), right.eval(vars)));
        };
    }
}
