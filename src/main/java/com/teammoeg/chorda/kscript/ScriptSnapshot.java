package com.teammoeg.chorda.kscript;

import com.teammoeg.chorda.kscript.ScriptProgram.*;
import java.io.*;
import java.util.*;
import net.minecraft.nbt.*;

/** Compact, versioned continuation stream. Only the host supplies executable code. */
final class ScriptSnapshot {
    private static final int MAGIC = 0x49534302; // ISC, format 2
    private static final int STATE = 0x49535301; // Single-program state including globals
    private static final int NULL = 0, REF = 1, SCOPE = 2, FUNCTION = 3, GLOBAL = 4,
            OBJECT = 5, ARRAY = 6, SCALAR = 7, SMALL_DOUBLE = 8, SMALL_INT = 9;
    // One-byte numeric ranges reserve distinct tags for integers and integral doubles.
    private static final int INLINE_INT = 64, INT_ZERO = 80, INLINE_DOUBLE = 128, DOUBLE_ZERO = 160;
    private static final int MAX_DEPTH = 512;

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException("Invalid kscript state: " + message);
    }

    /** Owned by one snapshot. Skip synchronization for hot single-byte writes. */
    private static final class Buffer extends ByteArrayOutputStream {
        Buffer() { super(128); }
        @Override public void write(int b) {
            if (count == buf.length) buf = Arrays.copyOf(buf, count * 2);
            buf[count++] = (byte) b;
        }
    }

    private static final class Input extends ByteArrayInputStream {
        Input(byte[] bytes) { super(bytes); }
        @Override public int read() { return pos < count ? buf[pos++] & 255 : -1; }
    }

    private static final class Writer extends DataOutputStream {
        final IdentityHashMap<Object, Integer> ids = new IdentityHashMap<>();
        final Map<String, Integer> programs = new HashMap<>();
        final Buffer buffer;
        final CompoundTag globals;
        final IdentityHashMap<Tag, List<String>> paths = new IdentityHashMap<>();
        boolean indexed;

        final Collection<ScriptProgram> available;

        Writer(CompoundTag globals, Collection<ScriptProgram> available) {
            super(new Buffer());
            buffer = (Buffer) out;
            this.globals = globals;
            this.available = available;
        }

        void num(int value) throws IOException {
            while ((value & ~127) != 0) {
                buffer.write(value | 128);
                value >>>= 7;
            }
            buffer.write(value);
        }

        void code(ScriptProgram program) throws IOException {
            String hash = program.fingerprint();
            Integer id = programs.get(hash);
            if (id == null) {
                num(0);
                write(HexFormat.of().parseHex(hash));
                programs.put(hash, programs.size() + 1);
            } else num(id);
            num(program.codeId);
        }

        // Self-contained snapshots may include strings and keys beyond NBT's writeUTF limit.
        void text(String value) throws IOException {
            if (globals != null) writeUTF(value);
            else {
                num(value.length());
                writeChars(value);
            }
        }

        // Stored host values already have their own save lifecycle. Encode only the path.
        List<String> anchor(Tag value) {
            if (value == globals) return List.of();
            if (indexed) return paths.get(value);
            for (String key : globals.getAllKeys())
                if (globals.get(key) == value) return List.of(key);
            indexed = true;
            index(globals, new ArrayList<>());
            return paths.get(value);
        }

        void index(Tag value, ArrayList<String> path) {
            if (!(value instanceof CompoundTag || value instanceof ListTag) || value instanceof Function
                    || paths.containsKey(value)) return;
            require(path.size() <= MAX_DEPTH, "host depth");
            paths.put(value, List.copyOf(path));
            if (value instanceof CompoundTag obj) {
                for (String key : obj.getAllKeys()) {
                    path.add(key);
                    index(obj.get(key), path);
                    path.remove(path.size() - 1);
                }
            } else if (value instanceof ListTag list) {
                for (int i = 0; i < list.size(); i++) {
                    path.add(Integer.toString(i));
                    index(list.get(i), path);
                    path.remove(path.size() - 1);
                }
            }
        }

        void ref(Object value, int depth) throws IOException {
            if (value == null) { writeByte(NULL); return; }
            if (value instanceof DoubleTag doubleTag) {
                double v = doubleTag.getAsDouble();
                if (v == (int) v && v >= INLINE_DOUBLE - DOUBLE_ZERO && v < 256 - DOUBLE_ZERO
                        && Double.doubleToRawLongBits(v) != Long.MIN_VALUE) {
                    buffer.write(DOUBLE_ZERO + (int) v);
                    return;
                }
                if (v == (int) v && v >= 0 && v < 1 << 21 && Double.doubleToRawLongBits(v) >= 0) {
                    writeByte(SMALL_DOUBLE);
                    num((int) v);
                    return;
                }
            } else if (value instanceof IntTag integer && integer.getAsInt() >= INLINE_INT - INT_ZERO
                    && integer.getAsInt() < INLINE_DOUBLE - INT_ZERO) {
                buffer.write(INT_ZERO + integer.getAsInt());
                return;
            } else if (value instanceof IntTag integer && integer.getAsInt() >= 0) {
                writeByte(SMALL_INT);
                num(integer.getAsInt());
                return;
            }
            if (value instanceof Tag tag && !(tag instanceof CompoundTag || tag instanceof ListTag)) {
                writeByte(SCALAR);
                writeByte(tag.getId());
                if (globals == null && tag instanceof StringTag string) text(string.getAsString());
                else tag.write(this);
                return;
            }
            Integer id = ids.get(value);
            if (id != null) { writeByte(REF); num(id); return; }
            require(depth <= MAX_DEPTH, "object depth");
            ids.put(value, ids.size());
            if (value instanceof Scope scope) {
                writeByte(SCOPE);
                writeBoolean(scope.local());
                ref(scope.parent(), depth + 1);
                var bindings = scope.bindings();
                if (!scope.local() && available != null && !bindings.isEmpty()) {
                    // One host may retain functions from unrelated, previously loaded scenarios.
                    bindings = new LinkedHashMap<>(bindings);
                    bindings.entrySet().removeIf(e -> e.getValue() instanceof Function fn
                            && available.stream().noneMatch(p -> p.in.mentions(e.getKey())
                                || p.fingerprint().equals(fn.body.fingerprint())));
                }
                num(bindings.size());
                for (var binding : bindings.entrySet()) {
                    text(binding.getKey());
                    ref(binding.getValue(), depth + 1);
                }
            } else if (value instanceof Function function) {
                writeByte(FUNCTION);
                code(function.body);
                ref(function.captured, depth + 1);
            } else {
                var path = globals == null ? null : anchor((Tag) value);
                if (path != null) {
                    writeByte(GLOBAL);
                    num(path.size());
                    for (String key : path) writeUTF(key);
                } else if (value instanceof CompoundTag obj) {
                    writeByte(OBJECT);
                    num(obj.size());
                    for (String key : obj.getAllKeys()) {
                        text(key);
                        ref(obj.get(key), depth + 1);
                    }
                } else {
                    var list = (ListTag) value;
                    writeByte(ARRAY);
                    num(list.size());
                    for (var item : list) ref(item, depth + 1);
                }
            }
        }

        void frame(Frame f) throws IOException {
            code(f.code);
            num(f.pc);
            ref(f.scope, 0);
            if (f.caller != null) num(f.caller.code.in.ids.get(f.site));
            num(f.evaluated.size());
            for (var entry : f.evaluated.entrySet()) {
                num(f.code.in.ids.get(entry.getKey()));
                ref(entry.getValue(), 0);
            }
            num(f.cursors.size());
            for (var entry : f.cursors.entrySet()) {
                num(entry.getKey());
                num(entry.getValue().index());
                ref(entry.getValue().source(), 0);
            }
        }

        void frames(Frame top) throws IOException {
            if (top == null) { num(0); return; }
            var frames = new Frame[top.depth + 1];
            for (Frame f = top; f != null; f = f.caller) frames[f.depth] = f;
            num(frames.length);
            for (var f : frames) frame(f);
        }

        byte[] finish() { return ((ByteArrayOutputStream) out).toByteArray(); }
    }

    static byte[] saveBindings(ScriptEnvironment host, Collection<ScriptProgram> available) {
        try {
            var out = new Writer(host.getExecutionData(), available);
            out.writeInt(MAGIC);
            out.num(0);
            out.ref(host.functions() == null ? null : new Scope(null, host.functions(), false), 0);
            return out.finish();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    static byte[] save(Frame top, Collection<ScriptProgram> available) {
        try {
            var out = new Writer(top.globals, available);
            out.writeInt(MAGIC);
            out.frames(top);
            return out.finish();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    static byte[] saveState(CompoundTag globals, Frame top) {
        try {
            var out = new Writer(null, null);
            out.writeInt(STATE);
            out.ref(globals, 0);
            out.frames(top);
            return out.finish();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static final class Reader extends DataInputStream {
        final ArrayList<Object> refs = new ArrayList<>();
        final ArrayList<ScriptProgram> catalog = new ArrayList<>();
        final Map<String, ScriptProgram> trusted = new HashMap<>();
        final NbtAccounter accounter = new NbtAccounter(16L << 20);
        final Map<String, Tag> shared = new HashMap<>();
        final CompoundTag globals;
        final boolean complete;

        Reader(byte[] data, ScriptEnvironment host, Collection<ScriptProgram> programs) throws IOException {
            this(data, host, programs, MAGIC);
        }

        Reader(byte[] data, ScriptEnvironment host, Collection<ScriptProgram> programs, int format) throws IOException {
            super(new Input(data));
            require(readInt() == format, "version");
            complete = format == STATE;
            globals = host.getExecutionData();
            for (var p : programs) trusted.put(p.fingerprint(), p);
            ScriptArrays.registerPrograms(trusted);
        }

        String text() throws IOException {
            if (!complete) return readUTF();
            int length = num();
            require(length <= available() / 2, "string length");
            char[] chars = new char[length];
            for (int i = 0; i < length; i++) chars[i] = readChar();
            return new String(chars);
        }

        int num() throws IOException {
            int n = 0;
            for (int shift = 0; shift <= 28; shift += 7) {
                int b = readUnsignedByte();
                if (shift == 28) require(b <= 7, "integer overflow");
                n |= (b & 127) << shift;
                if (b < 128) return n;
            }
            throw new IOException("invalid integer");
        }

        ScriptProgram code() throws IOException {
            int index = num();
            if (index == 0) {
                byte[] hash = new byte[32];
                readFully(hash);
                var root = trusted.get(HexFormat.of().formatHex(hash));
                require(root != null, "changed or missing program");
                catalog.add(root);
                index = catalog.size();
            }
            return catalog.get(index - 1).in.programs.get(num());
        }

        Object ref(int depth) throws IOException {
            require(depth <= MAX_DEPTH + 1, "object depth");
            int kind = readUnsignedByte();
            if (kind >= INLINE_DOUBLE) return DoubleTag.valueOf(kind - DOUBLE_ZERO);
            if (kind >= INLINE_INT) return IntTag.valueOf(kind - INT_ZERO);
            if (kind == NULL) return null;
            if (kind == SMALL_DOUBLE) return DoubleTag.valueOf(num());
            if (kind == SMALL_INT) return IntTag.valueOf(num());
            if (kind == REF) {
                Object obj = refs.get(num());
                require(obj != null, "invalid reference");
                return obj;
            }
            if (kind == SCALAR) {
                int type = readUnsignedByte();
                if (complete && type == Tag.TAG_STRING) return StringTag.valueOf(text());
                require(type >= 1 && type <= 12 && type != 9 && type != 10, "scalar");
                return TagTypes.getType(type).load(this, 0, accounter);
            }
            int id = refs.size();
            refs.add(null);
            Object result;
            switch (kind) {
                case SCOPE -> {
                    boolean local = readBoolean();
                    Scope parent = (Scope) ref(depth + 1);
                    // A retained closure can refer to an earlier invocation's root scope.
                    Scope scope = new Scope(parent, local || complete ? new HashMap<>() : shared, local);
                    refs.set(id, scope);
                    for (int i = num(); i > 0; i--) scope.bindings().put(text(), (Tag) ref(depth + 1));
                    result = scope;
                }
                case FUNCTION -> {
                    var body = code();
                    Function fn = new Function(body.parameters, body, null);
                    refs.set(id, fn);
                    fn.captured = (Scope) ref(depth + 1);
                    result = fn;
                }
                case GLOBAL -> {
                    Tag value = globals;
                    for (int i = num(); i > 0; i--) {
                        String key = readUTF();
                        value = value instanceof ListTag list ? list.get(Integer.parseInt(key)) : ((CompoundTag) value).get(key);
                    }
                    require(value != null, "missing host value");
                    result = value;
                }
                case OBJECT -> {
                    CompoundTag obj = new CompoundTag();
                    refs.set(id, obj);
                    for (int i = num(); i > 0; i--) obj.put(text(), (Tag) ref(depth + 1));
                    result = obj;
                }
                case ARRAY -> {
                    ListTag list = new ListTag();
                    refs.set(id, list);
                    for (int i = num(); i > 0; i--) list.add((Tag) ref(depth + 1));
                    result = list;
                }
                default -> throw new IOException("invalid reference type");
            }
            refs.set(id, result);
            return result;
        }

        Frame frame(Frame caller) throws IOException {
            var code = code();
            int pc = num();
            require(pc <= code.size(), "instruction offset");
            var scope = (Scope) ref(0);
            require(scope != null, "missing frame scope");
            var site = caller == null ? null : caller.code.in.expressions.get(num());
            var frame = new Frame(code, caller, site, scope, pc, globals);
            for (int i = num(); i > 0; i--) frame.evaluated.put(code.in.expressions.get(num()), (Tag) ref(0));
            for (int i = num(); i > 0; i--) {
                int slot = num(), index = num();
                Tag value = (Tag) ref(0);
                require(slot < code.size() && (value instanceof CollectionTag<?> || value instanceof StringTag), "cursor");
                frame.cursors.put(slot, new Cursor(value, index));
            }
            return frame;
        }

        Continuation frames(ScriptProgram program) throws IOException {
            int count = num();
            if (complete && count == 0) return null;
            require(count > 0 && count <= 513, "frame count");
            Frame frame = frame(null);
            require(frame.code == program, "root program");
            for (int i = 1; i < count; i++) frame = frame(frame);
            return new Continuation(program, frame);
        }

        void finish(ScriptEnvironment host) throws IOException {
            require(available() == 0, "trailing bytes");
            if (host.functions() != null) host.functions().putAll(shared);
        }
    }

    static void restoreBindings(byte[] data, ScriptEnvironment host, Collection<ScriptProgram> programs) {
        try {
            var reader = new Reader(data, host, programs);
            require(reader.num() == 0, "expected bindings");
            reader.ref(0);
            reader.finish(host);
        } catch (IOException e) { throw new IllegalArgumentException("Invalid kscript bindings", e); }
    }

    static Continuation restore(ScriptProgram program, byte[] data, ScriptEnvironment host,
                                Collection<ScriptProgram> dependencies) {
        try {
            var reader = new Reader(data, host, dependencies);
            reader.trusted.put(program.fingerprint(), program);
            var resume = reader.frames(program);
            reader.finish(host);
            return resume;
        } catch (IOException e) { throw new IllegalArgumentException("Invalid kscript stream", e); }
    }

    static Continuation restoreState(ScriptProgram program, byte[] data, ScriptEnvironment host) {
        try {
            var reader = new Reader(data, host, List.of(program), STATE);
            var globals = (CompoundTag) reader.ref(0);
            var resume = reader.frames(program);
            reader.finish(host);
            reader.globals.getAllKeys().clear();
            // Preserve object identity for suspended expressions and active iteration cursors.
            for (String key : globals.getAllKeys()) reader.globals.put(key, globals.get(key));
            return resume;
        } catch (IOException e) { throw new IllegalArgumentException("Invalid kscript state", e); }
    }
}

