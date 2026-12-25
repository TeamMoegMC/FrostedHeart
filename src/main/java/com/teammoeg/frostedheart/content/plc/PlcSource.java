package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.kscript.ScriptException;
import net.minecraft.nbt.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.Consumer;

/** Keep long UTF-8 programs out of NBT's short string field and split oversized client payloads. */
final class PlcSource {
    private static final int PART = 30000;
    private static final int MAX_BYTES = 2 * 1024 * 1024;

    /** Only expose diagnostics produced by the script or its parser. */
    static String message(Throwable failure) {
        if (failure instanceof ScriptException) return message(failure.getMessage());
        if (failure instanceof com.teammoeg.chorda.util.parsereader.ParseReaderException
                && failure.getCause() instanceof ScriptException) return message(failure.getMessage());
        if (failure instanceof java.util.regex.PatternSyntaxException) return "正则表达式格式错误";
        return "内部错误";
    }

    static String message(String text) {
        return text.length() <= 512 ? text : text.substring(0, 511) + "…";
    }

    // Full menu also carries up to 3 * 262144 source bytes plus a short diagnostic.
    static CompoundTag channels(CompoundTag config) {
        if (config.getString("code").length() > 262144) throw new IllegalArgumentException("PLC 源码超过同步上限");
        var result = new CompoundTag();
        result.putInt("budget", config.getInt("budget"));
        for (int i = 0; i < 64; i++) {
            String key = "s" + i;
            if (config.contains(key, Tag.TAG_COMPOUND)) result.put(key, config.getCompound(key));
        }
        try {
            var buffer = new ByteArrayOutputStream();
            NbtIo.write(result, new DataOutputStream(buffer));
            if (buffer.size() > 128 * 1024) throw new ScriptException("PLC 频道数据超过 128 KiB");
            // Check the decoder's allocation quota too, including many tiny tags.
            read(buffer.toByteArray(), 1024 * 1024);
            return result;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static CompoundTag read(byte[] bytes, int quota) throws IOException {
        var input = new DataInputStream(new ByteArrayInputStream(bytes));
        var tag = NbtIo.read(input, new NbtAccounter(quota));
        if (tag == null || input.available() != 0) throw new IOException("PLC 配置格式错误");
        return tag;
    }

    static CompoundTag clipboard(String text) throws IOException {
        if (!text.startsWith("PLC1:") || text.length() > 3 * 1024 * 1024) throw new IOException();
        byte[] compressed = java.util.Base64.getDecoder().decode(text.substring(5));
        try (var gzip = new java.util.zip.GZIPInputStream(new ByteArrayInputStream(compressed))) {
            byte[] bytes = gzip.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new IOException();
            var data = unpack(read(bytes, MAX_BYTES));
            if (!data.contains("code", Tag.TAG_STRING)) throw new IOException();
            var draft = channels(data);
            draft.remove("budget");
            draft.putString("code", data.getString("code"));
            return draft;
        }
    }

    static CompoundTag pack(CompoundTag config) {
        var copy = config.copy();
        String code = config.getString("code");
        if (code.length() > 21845) copy.putByteArray("code", code.getBytes(StandardCharsets.UTF_8));
        return copy;
    }

    static CompoundTag unpack(CompoundTag data) {
        if (data.contains("code", Tag.TAG_BYTE_ARRAY))
            data.putString("code", new String(data.getByteArray("code"), StandardCharsets.UTF_8));
        return data;
    }

    static void fragments(CompoundTag config, Consumer<CompoundTag> send) {
        channels(config);
        try {
            var buffer = new ByteArrayOutputStream();
            NbtIo.write(pack(config), new DataOutputStream(buffer));
            byte[] bytes = buffer.toByteArray();
            if (bytes.length > MAX_BYTES) throw new ScriptException("PLC 配置超过 2 MiB");
            for (int offset = 0; offset < bytes.length; offset += PART) {
                int end = Math.min(offset + PART, bytes.length);
                var part = new CompoundTag();
                part.putInt("offset", offset);
                part.putBoolean("last", end == bytes.length);
                part.putByteArray("part", Arrays.copyOfRange(bytes, offset, end));
                send.accept(part);
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** One ordered upload per open menu. Closing it discards any incomplete draft. */
    static final class Upload {
        private ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        CompoundTag accept(CompoundTag part) {
            if (!part.contains("part", Tag.TAG_BYTE_ARRAY) || !part.contains("offset", Tag.TAG_INT)
                    || !part.contains("last", Tag.TAG_BYTE)) {
                bytes = new ByteArrayOutputStream();
                throw new IllegalArgumentException("PLC 配置分包格式错误");
            }
            int offset = part.getInt("offset");
            if (offset == 0) bytes.reset();
            byte[] data = part.getByteArray("part");
            if (offset != bytes.size() || data.length == 0 || data.length > PART || offset + data.length > MAX_BYTES
                    || (!part.getBoolean("last") && data.length != PART)) {
                bytes = new ByteArrayOutputStream();
                throw new IllegalArgumentException("PLC 配置分包错误");
            }
            bytes.writeBytes(data);
            if (!part.getBoolean("last")) return null;
            try {
                var config = unpack(read(bytes.toByteArray(), MAX_BYTES));
                if (!config.contains("code", Tag.TAG_STRING)) throw new IOException("PLC 缺少源码");
                return config;
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            } finally {
                bytes = new ByteArrayOutputStream();
            }
        }
    }
}
