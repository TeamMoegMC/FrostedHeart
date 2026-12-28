package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.kscript.*;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;
import java.io.*;
import java.util.*;

/** Standalone boundary tests using the Minecraft runtime classpath. */
public final class PlcLimitsTest {
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    private static void reject(Runnable action, String key) {
        try { action.run(); }
        catch (ScriptException ex) {
            if (ex.key.equals(key)) return;
            throw ex;
        }
        throw new AssertionError("Expected rejection: " + key);
    }

    private static void run(String code, int budget) {
        var env = new ScriptEnvironment() {
            final CompoundTag globals = new CompoundTag();
            public CompoundTag getExecutionData() { return globals; }
            public int variableMemoryLimit() { return budget; }
        };
        var program = ScriptProgram.compile(code);
        var result = program.run(env, 2);
        for (int i = 0; !result.finished() && i < 500; i++)
            result = program.run(env, 2, result.continuation());
        check(result.finished());
    }

    public static void main(String[] args) throws IOException {
        var data = new CompoundTag();
        String code = "雪".repeat(262144);
        data.putString("code", code);
        var slot = new CompoundTag();
        slot.putByteArray("payload", new byte[131020]);
        data.put("s63", slot);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        String error = PlcSource.message(code);
        check(error.length() == 512);
        buf.writeUtf(code, 262144).writeUtf(error, 262144).writeNbt(PlcSource.channels(data));
        int down = buf.readableBytes();
        check(down < 1048576 && code.equals(buf.readUtf(262144)) && error.equals(buf.readUtf(262144)));
        check(slot.equals(buf.readNbt().getCompound("s63")) && !buf.isReadable());
        var parts = new ArrayList<CompoundTag>();
        PlcSource.fragments(data, parts::add);
        var upload = new PlcSource.Upload();
        check(upload.accept(parts.get(0)) == null);
        reject(() -> upload.accept(parts.get(2)), "sequence");
        reject(() -> upload.accept(parts.get(1)), "sequence");
        int up = 0;
        CompoundTag result = null;
        for (var part : parts) {
            buf.clear();
            buf.writeLong(0);
            buf.writeNbt(part);
            up = Math.max(up, buf.readableBytes());
            buf.readLong();
            result = upload.accept(buf.readNbt());
        }
        buf.release();
        check(up < 32767 && data.equals(result));
        var bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(PlcSource.pack(data), bytes);
        check(data.equals(PlcSource.clipboard("PLC1:" + Base64.getEncoder().encodeToString(bytes.toByteArray()))));
        data.putString("code", code + "x");
        reject(() -> PlcSource.channels(data), "source");
        data.putString("code", "");
        slot.putByteArray("payload", new byte[131072]);
        reject(() -> PlcSource.fragments(data, part -> { throw new AssertionError(); }), "channels");
        bytes.reset();
        slot.putByteArray("payload", new byte[2097152]);
        NbtIo.writeCompressed(data, bytes);
        try {
            PlcSource.clipboard("PLC1:" + Base64.getEncoder().encodeToString(bytes.toByteArray()));
            throw new AssertionError();
        } catch (IOException expected) { }
        var sparse = new ScriptEnvironment() {
            final CompoundTag globals = new CompoundTag();
            public CompoundTag getExecutionData() { return globals; }
            public int variableMemoryLimit() { return 16384; }
        };
        for (String assignment : List.of("a[65534]=1;", "a.length=65535;")) {
            reject(() -> ScriptProgram.compile("a=[];" + assignment).run(sparse, 8), "memory");
            check(((ListTag) sparse.resolve("a")).isEmpty());
        }
        run("function f(n){if(n<2)return 1;return n*f(n-1);} a=f(5);yield a;return a;", 16384);
        for (String script : List.of("a='x'.repeat(9000);", "a=[];a.length=100; a.fill('x'.repeat(1000));",
                "a=[];while(true){a.push('x'.repeat(500));yield 1;}",
                "function f(n){return x=>n+x;} a=f('a'.repeat(4500));b=f('b'.repeat(4500));",
                "for(let k in 'x'.repeat(1000)){yield k;}",
                "a='x'.repeat(1000).matchAll('x');", "a='x'.repeat(1000).split('');"))
            reject(() -> run(script, 16384), "memory");
        // Empty host (496), binding a (82), string (48 + 2 per UTF-16 unit).
        run("a='x'.repeat(65223);", 128 * 1024);
        reject(() -> run("a='x'.repeat(65224);", 128 * 1024), "memory");
        run("a='x'.repeat(9000);", 32768);
        run("a='x'.repeat(9000);", 0);
        System.out.println("menu fields=" + down + ", largest upload=" + up + ", parts=" + parts.size());
    }
}
