package com.teammoeg.chorda.kscript;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import com.teammoeg.chorda.util.parsereader.ParseReader.ParserState;
import com.teammoeg.chorda.kscript.ScriptExpression.Expr;
import net.minecraft.nbt.*;

/** Compiled kscript. All mutable execution state belongs to a single invocation. */
public final class ScriptProgram {
    public enum Status { EXHAUSTED, YIELDED, RETURNED, FINISHED }

    /** pc points to the next instruction. A missing value differs from the script value null. */
    public record Result(Status status, int pc, int executed, Optional<Tag> value, Continuation continuation) {
        public boolean finished() { return status == Status.RETURNED || status == Status.FINISHED; }
    }

    /** Single-use resume point holding suspended callers, locals, operands and loop cursors. */
    public static final class Continuation {
        private final ScriptProgram program;
        private Frame top;

        /** Snapshot without consuming this resume point. Save the host variables at the same boundary. */
        public byte[] save() {
            if (top == null) throw new IllegalStateException("Continuation already consumed");
            return ScriptSnapshot.save(top, null);
        }

        public byte[] save(Collection<ScriptProgram> programs) {
            if (top == null) throw new IllegalStateException("Continuation already consumed");
            return ScriptSnapshot.save(top, programs);
        }

        public String fingerprint() { return program.fingerprint(); }

        Continuation(ScriptProgram program, Frame top) {
            this.program = program;
            this.top = top;
        }
    }

    record Scope(Scope parent, Map<String, Tag> bindings, boolean local) {
        Scope find(String name) {
            for (Scope s = this; s != null; s = s.parent)
                if (s.bindings.containsKey(name)) return s;
            return null;
        }
    }

    /** Runtime-only callable. Copying a function preserves its lexical bindings. */
    static final class Function extends CompoundTag {
        final List<String> params;
        final ScriptProgram body;
        Scope captured;

        Function(List<String> params, ScriptProgram body, Scope captured) {
            this.params = params;
            this.body = body;
            this.captured = captured;
        }
        @Override public Function copy() { return this; }
        Tag invoke(Expr site, List<Tag> args) { throw new Invoke(this, site, args); }
    }

    // Transfers control to the instruction loop without recursing on the JVM stack.
    private static final class Invoke extends RuntimeException {
        final Function function;
        final Expr site;
        final List<Tag> args;
        Invoke(Function function, Expr site, List<Tag> args) {
            super(null, null, false, false);
            this.function = function;
            this.site = site;
            this.args = args;
        }
    }

    record Cursor(Tag source, int index) {
        boolean hasNext() {
            return index < (source instanceof CollectionTag<?> list ? list.size() : source.getAsString().length());
        }
        void advance(Frame frame, int slot, String name) {
            int next = index + 1;
            if (source instanceof StringTag str) {
                String text = str.getAsString();
                next = text.offsetByCodePoints(index, 1);
                frame.assign(name, StringTag.valueOf(text.substring(index, next)));
            } else frame.assign(name, ScriptValues.read(source, Integer.toString(index)));
            frame.cursors.put(slot, new Cursor(source, next));
        }
    }

    static final class Frame implements ScriptEnvironment {
        final ScriptProgram code;
        final CompoundTag globals;
        final Frame caller;
        final Expr site;
        Scope scope;
        final int depth;
        final Map<Integer, Cursor> cursors = new HashMap<>();
        final IdentityHashMap<Expr, Tag> evaluated = new IdentityHashMap<>();
        ScriptEnvironment host;
        BiConsumer<String, Tag> writer;
        int pc;
        Status status;
        Tag value;

        Frame(ScriptProgram program, ScriptEnvironment host) {
            code = program;
            globals = host.getExecutionData();
            caller = null;
            site = null;
            depth = 0;
            var bindings = host.functions();
            scope = new Scope(null, bindings == null ? new HashMap<>() : bindings, false);
        }

        Frame(ScriptProgram code, Frame caller, Expr site, Scope scope, int pc, CompoundTag globals) {
            this.code = code;
            this.caller = caller;
            this.site = site;
            this.scope = scope;
            this.pc = pc;
            this.globals = globals;
            depth = caller == null ? 0 : caller.depth + 1;
        }

        Frame(Frame caller, Invoke call) {
            globals = caller.globals;
            this.caller = caller;
            depth = caller.depth + 1;
            if (depth > 512) throw new ScriptException("calls");
            code = call.function.body;
            site = call.site;
            scope = new Scope(call.function.captured, new HashMap<>(), true);
            for (int i = 0; i < call.function.params.size(); i++) {
                var arg = i < call.args.size() ? call.args.get(i) : null;
                scope.bindings.put(call.function.params.get(i), arg == null ? ScriptValues.nil() : arg);
            }
        }

        // An interrupted expression retries only its unfinished operands after a call returns.
        Tag evaluate(Expr expr) {
            if (evaluated.containsKey(expr)) return evaluated.get(expr);
            Tag result = expr.compute(this);
            if (result instanceof ListTag || result instanceof CompoundTag || result instanceof StringTag)
                ScriptMemory.copies(host.variableMemoryLimit(), result, 1);
            if (code.in.ids.containsKey(expr)) evaluated.put(expr, result);
            return result;
        }

        @Override public CompoundTag getExecutionData() { return host.getExecutionData(); }
        @Override public Tag resolve(String name) {
            var owner = scope.find(name);
            return owner == null ? host.resolve(name) : owner.bindings.get(name);
        }
        @Override public Tag property(Tag parent, String key) { return host.property(parent, key); }
        @Override public Tag call(String name, List<Tag> args) { return host.call(name, args); }
        @Override public Tag callMethod(Tag target, String name, List<Tag> args) {
            return host.callMethod(target, name, args);
        }

        void assign(String path, Tag value) { assign(path, value, false); }
        void assign(String path, Tag value, boolean declaration) {
            var keys = ScriptExpression.path(this, path);
            String name = keys.get(0);
            Scope owner = declaration ? scope : scope.find(name);
            if (owner == null && value instanceof Function) {
                owner = scope;
                while (owner.parent != null) owner = owner.parent;
            }
            if (owner != null && (owner.local || value instanceof Function)) {
                if (keys.size() == 1) owner.bindings.put(name, value == null ? ScriptValues.nil() : value.copy());
                else ScriptExpression.assign(owner.bindings.get(name), keys.subList(1, keys.size()), value, host.variableMemoryLimit());
            } else {
                if (owner != null) owner.bindings.remove(name);
                writer.accept(path, value);
            }
        }
    }

    private int blockDepth;

    private void enterBlock() {
        blockDepth++;
        emit(ctx -> ctx.scope = new Scope(ctx.scope, new HashMap<>(), true));
    }

    private void leaveBlock() {
        blockDepth--;
        emit(ctx -> ctx.scope = ctx.scope.parent);
    }

    private final class Label {
        final int depth = blockDepth;
        int position;
        void jump(Frame frame) { frame.pc = position; }
    }

    private final List<Consumer<Frame>> output = new ArrayList<>();
    private final List<Integer> sourceLines = new ArrayList<>();
    private int statementLine;
    final ScriptExpression in;
    final int codeId;
    List<String> parameters = List.of();
    private String fingerprint;
    private boolean implicit;

    int size() { return output.size(); }

    /** IDs are local to the same token stream and compilation mode. */
    public String fingerprint() {
        ScriptProgram root = in.programs.get(0);
        if (root.fingerprint == null) {
            String signature = "ks3:" + (root.implicit ? "value:" : "script:") + in.signature();
            root.fingerprint = com.google.common.hash.Hashing.sha256()
                    .hashString(signature, java.nio.charset.StandardCharsets.UTF_8).toString();
        }
        return root.fingerprint;
    }

    /** Persist runtime bindings between program invocations, separately from ordinary host NBT. */
    public static byte[] saveBindings(ScriptEnvironment host) {
        return ScriptSnapshot.saveBindings(host, null);
    }

    public static byte[] saveBindings(ScriptEnvironment host, Collection<ScriptProgram> programs) {
        return ScriptSnapshot.saveBindings(host, programs);
    }

    public static void restoreBindings(byte[] data, ScriptEnvironment host, Collection<ScriptProgram> programs) {
        ScriptSnapshot.restoreBindings(data, host, programs);
    }

    public Continuation restore(byte[] data, ScriptEnvironment host) {
        return restore(data, host, List.of());
    }

    public Continuation restore(byte[] data, ScriptEnvironment host, Collection<ScriptProgram> dependencies) {
        return ScriptSnapshot.restore(this, data, host, dependencies);
    }

    /**
     * Save a single-program host's globals and optional suspended call stack together.
     * Unlike {@link Continuation#save()}, this also preserves closures inside host containers.
     */
    public byte[] saveState(ScriptEnvironment host, Continuation resume) {
        if (resume != null && (resume.program != this || resume.top == null))
            throw new IllegalArgumentException("Invalid resume point");
        return ScriptSnapshot.saveState(host.getExecutionData(), resume == null ? null : resume.top);
    }

    /** Replace the host globals and return the suspended invocation, or null between runs. */
    public Continuation restoreState(byte[] data, ScriptEnvironment host) {
        return ScriptSnapshot.restoreState(this, data, host);
    }

    private final ParserState origin;

    private ScriptProgram(String source, ParserState origin) {
        this(new ScriptExpression(source), origin);
    }

    private ScriptProgram(ScriptExpression parser, ParserState origin) {
        this.in = parser;
        statementLine = origin.lineNum() + parser.line();
        codeId = parser.programs.size();
        parser.programs.add(this);
        this.origin = origin;
    }

    public static ScriptProgram compile(String source) {
        return compile(source, new ParserState("kscript", 1, 0));
    }

    /** A single expression returns its value implicitly. Statements use explicit return. */
    public static ScriptProgram compileValue(String source) {
        var parser = new ScriptExpression(source);
        var program = new ScriptProgram(parser, new ParserState("kscript", 1, 0));
        if (!parser.peek().equals("return") && !parser.peek().equals("yield")) {
            try {
                Expr expression = parser.sequence();
                parser.eat(";");
                if (parser.peek().isEmpty()) {
                    program.implicit = true;
                    program.emitResult(expression, Status.RETURNED);
                    return program;
                }
            } catch (IllegalArgumentException ignored) {
                // A statement such as if (...) { ... } can start like an expression.
            }
        }
        return compile(source);
    }

    private void emitResult(Expr expr, Status status) {
        emit(ctx -> {
            if (expr != null) {
                Tag value = expr.eval(ctx);
                ctx.value = value == null ? ScriptValues.nil() : value.copy();
            }
            ctx.status = status;
        });
    }

    public static ScriptProgram compile(String source, ParserState state) {
        var program = new ScriptProgram(source, state);
        try {
            while (!program.in.peek().isEmpty()) program.statement(null, null);
            return program;
        } catch (IllegalArgumentException e) {
            var at = program.location();
            if (e instanceof ScriptException script) script.locate(at.name(), at.lineNum(), at.position());
            throw at.generateException(e);
        }
    }

    public Result run(ScriptEnvironment vars, int effort) {
        return run(vars, effort, null);
    }

    public Result run(ScriptEnvironment vars, int effort, Continuation resume) {
        return run(vars, effort, resume, (path, value) -> ScriptExpression.assign(vars, path, value));
    }

    /** Execute at most effort instructions. Resume with the same environment and the previous continuation. */
    public Result run(ScriptEnvironment vars, int effort, Continuation resume, BiConsumer<String, Tag> writer) {
        return run(vars, effort, resume, writer, null);
    }

    /** Report the source statement before dispatch, including instructions that throw or suspend. */
    public Result run(ScriptEnvironment vars, int effort, Continuation resume, BiConsumer<String, Tag> writer,
                      java.util.function.IntConsumer traceLine) {
        if (effort < 0) throw new ScriptException("effort");
        Frame frame;
        if (resume == null) frame = new Frame(this, vars);
        else {
            if (resume.program != this || resume.top == null) throw new IllegalArgumentException("Invalid resume point");
            frame = resume.top;
            resume.top = null;
        }
        int limit = vars.variableMemoryLimit();
        var memory = limit > 0 ? new ScriptMemory(limit) : null;
        int executed = 0;
        while (true) {
            if (memory != null) memory.check(frame);
            if (frame.status == Status.YIELDED) {
                Tag value = frame.value;
                frame.status = null;
                frame.value = null;
                return new Result(Status.YIELDED, frame.pc, executed, Optional.ofNullable(value), new Continuation(this, frame));
            }
            if (frame.status == Status.RETURNED || frame.pc == frame.code.output.size()) {
                if (frame.caller == null)
                    return new Result(frame.status == null ? Status.FINISHED : frame.status,
                            frame.pc, executed, Optional.ofNullable(frame.value), null);
                frame.caller.evaluated.put(frame.site, frame.value == null ? ScriptValues.nil() : frame.value);
                frame = frame.caller;
                continue;
            }
            if (executed == effort)
                return new Result(Status.EXHAUSTED, frame.pc, executed, Optional.empty(), new Continuation(this, frame));
            executed++;
            Frame active = frame;
            active.host = vars;
            active.writer = writer;
            try {
                if (traceLine != null) {
                    // Built-in array helpers run synthetic scripts. Attribute them to the call site.
                    Frame source = active;
                    while (source != null && source.code.in != in) source = source.caller;
                    if (source != null) traceLine.accept(source.code.sourceLines.get(source.pc));
                }
                active.code.output.get(active.pc++).accept(active);
                active.evaluated.clear();
            } catch (Invoke call) {
                active.pc--;
                frame = new Frame(active, call);
            } finally {
                active.host = null;
                active.writer = null;
            }
        }
    }

    static Expr function(ScriptExpression parser, List<String> params, boolean expression) {
        var body = new ScriptProgram(parser, new ParserState("function", 1, 0));
        body.parameters = params;
        if (expression) body.emitResult(parser.expr(0), Status.RETURNED);
        else {
            parser.require("{");
            while (!parser.eat("}")) body.statement(null, null);
        }
        return vars -> new Function(params, body, ((Frame) vars).scope);
    }

    private ParserState location() {
        return new ParserState(origin.name(), origin.lineNum() + in.line(), origin.position());
    }

    private void emit(Consumer<Frame> action) {
        sourceLines.add(statementLine);
        output.add(action);
    }

    private void statement(Label exit, Label next) {
        int enclosing = statementLine;
        statementLine = origin.lineNum() + in.line();
        try {
            compileStatement(exit, next);
        } finally {
            statementLine = enclosing;
        }
    }

    private void compileStatement(Label exit, Label next) {
        if (in.eat(";")) return;
        if (in.eat("function")) {
            String name = in.identifier();
            Expr fn = function(in, in.parameters(), false);
            emit(ctx -> ctx.assign(name, fn.eval(ctx), true));
            return;
        }
        if (in.eat("{")) {
            enterBlock();
            while (!in.eat("}")) statement(exit, next);
            leaveBlock();
            return;
        }
        if (in.eat("if")) {
            in.require("(");
            Expr test = in.sequence();
            in.require(")");
            Label other = new Label();
            emit(ctx -> { if (!ScriptValues.truth(test.eval(ctx))) other.jump(ctx); });
            statement(exit, next);
            if (in.eat("else")) {
                Label after = new Label();
                emit(after::jump);
                other.position = output.size();
                statement(exit, next);
                after.position = output.size();
            } else other.position = output.size();
            return;
        }
        if (in.eat("do")) {
            int head = output.size();
            Label done = new Label(), check = new Label();
            statement(done, check);
            check.position = output.size();
            in.require("while");
            in.require("(");
            Expr test = in.sequence();
            in.require(")");
            in.eat(";");
            emit(ctx -> {
                if (ScriptValues.truth(test.eval(ctx))) ctx.pc = head;
            });
            done.position = output.size();
            return;
        }
        if (in.eat("switch")) {
            enterBlock();
            switchStatement(next);
            leaveBlock();
            return;
        }
        boolean counted = in.eat("for");
        if (counted || in.eat("while")) {
            in.require("(");
            boolean scoped = counted && in.peek().equals("let");
            if (scoped) enterBlock();
            if (counted && !in.eat(";")) {
                int start = in.pos;
                boolean declare = in.eat("let") || in.eat("var");
                if (!in.peek().isEmpty() && Character.isJavaIdentifierStart(in.peek().charAt(0))) {
                    String name = in.identifier();
                    boolean keys = in.eat("in");
                    if (keys || in.eat("of")) {
                        forOf(name, declare, scoped, keys);
                        if (scoped) leaveBlock();
                        return;
                    }
                }
                in.pos = start;
                emit(assignment());
                in.require(";");
            }
            int head = output.size();
            Expr test = counted && in.peek().equals(";") ? vars -> IntTag.valueOf(1) : in.sequence();
            Label done = new Label(), step = new Label();
            emit(ctx -> { if (!ScriptValues.truth(test.eval(ctx))) done.jump(ctx); });
            if (counted) in.require(";");
            var update = counted && !in.peek().equals(")") ? assignment() : null;
            in.require(")");
            statement(done, step);
            step.position = output.size();
            if (scoped) emit(ctx -> ctx.scope = new Scope(ctx.scope.parent, new HashMap<>(ctx.scope.bindings), true));
            if (update != null) emit(update);
            emit(ctx -> ctx.pc = head);
            done.position = output.size();
            if (scoped) leaveBlock();
            return;
        }
        String keyword = in.peek();
        if (in.eat("yield") || in.eat("return")) {
            boolean bare = in.peek().isEmpty() || in.newLine() || in.peek().equals(";") || in.peek().equals("}");
            Expr expr = bare ? null : in.sequence();
            emitResult(expr, keyword.equals("yield") ? Status.YIELDED : Status.RETURNED);
        } else if (in.eat("break") || in.eat("continue")) {
            Label target = keyword.equals("break") ? exit : next;
            if (target == null) throw new ScriptException("control", keyword);
            int unwind = blockDepth - target.depth;
            emit(ctx -> {
                for (int i = 0; i < unwind; i++) ctx.scope = ctx.scope.parent;
                target.jump(ctx);
            });
        } else {
            var action = assignment();
            emit(action);
        }
        if (!in.eat(";") && !in.newLine() && !in.peek().isEmpty() && !in.peek().equals("}"))
            throw new ScriptException("separator", in.peek());
    }

    private void forOf(String name, boolean declare, boolean scoped, boolean keys) {
        Expr source = in.sequence();
        in.require(")");
        int slot = output.size(), enclosing = blockDepth;
        Label head = new Label(), done = new Label();
        emit(ctx -> {
            Tag value = source.eval(ctx);
            if (keys) value = ScriptValues.keys(value, ctx.host.variableMemoryLimit());
            if (!(value instanceof CollectionTag<?> || value instanceof StringTag))
                throw new ScriptException("for_of");
            if (declare && !scoped && ctx.caller != null) {
                Scope owner = ctx.scope;
                for (int i = 0; i < enclosing; i++) owner = owner.parent;
                owner.bindings.put(name, ScriptValues.nil());
            }
            ctx.cursors.put(slot, new Cursor(value, 0));
        });
        head.position = output.size();
        emit(ctx -> {
            var cursor = ctx.cursors.get(slot);
            if (cursor.hasNext()) {
                if (scoped) {
                    ctx.scope = new Scope(ctx.scope.parent, new HashMap<>(), true);
                    ctx.scope.bindings.put(name, ScriptValues.nil());
                }
                cursor.advance(ctx, slot, name);
            }
            else done.jump(ctx);
        });
        statement(done, head);
        emit(head::jump);
        done.position = output.size();
        emit(ctx -> ctx.cursors.remove(slot));
    }

    private record Case(Expr test, int position) {}

    private void switchStatement(Label next) {
        in.require("(");
        Expr selector = in.sequence();
        in.require(")");
        in.require("{");
        List<Case> cases = new ArrayList<>();
        Label done = new Label(), fallback = new Label();
        emit(ctx -> {
            var vars = ctx;
            var value = selector.eval(vars);
            for (var branch : cases) {
                if (ScriptValues.truth(ScriptExpression.binary("===", value, branch.test.eval(vars)))) {
                    ctx.pc = branch.position;
                    return;
                }
            }
            fallback.jump(ctx);
        });
        // Labels point directly into the body. Only an explicit break skips the next case.
        boolean hasDefault = false;
        while (!in.eat("}")) {
            if (in.eat("case")) {
                cases.add(new Case(in.sequence(), output.size()));
                in.require(":");
            } else if (in.eat("default")) {
                if (hasDefault) throw new ScriptException("default_duplicate");
                hasDefault = true;
                fallback.position = output.size();
                in.require(":");
            } else {
                if (cases.isEmpty() && !hasDefault) throw new ScriptException("case");
                statement(done, next);
            }
        }
        done.position = output.size();
        if (!hasDefault) fallback.position = done.position;
    }

    private Consumer<Frame> assignment() {
        boolean lexical = in.eat("let");
        if (!lexical && !in.eat("var")) {
            Expr expression = in.sequence();
            return expression::eval;
        }
        int levels = lexical ? 0 : blockDepth;
        List<Expr> declarations = new ArrayList<>();
        do {
            String name = in.identifier();
            Expr initial = in.eat("=") ? in.expr(0) : vars -> ScriptValues.nil();
            declarations.add(in.track(vars -> {
                Frame ctx = (Frame) vars;
                Tag value = initial.eval(ctx);
                Scope previous = ctx.scope;
                try {
                    for (int i = 0; i < levels; i++) ctx.scope = ctx.scope.parent;
                    ctx.assign(name, value, true);
                } finally {
                    ctx.scope = previous;
                }
                return value;
            }));
        } while (in.eat(","));
        return ctx -> declarations.forEach(expr -> expr.eval(ctx));
    }
}
