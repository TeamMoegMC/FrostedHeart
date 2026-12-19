package com.teammoeg.frostedheart.content.plc;

import net.minecraft.nbt.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.Consumer;

/** Keep long UTF-8 programs out of NBT's short string field and split oversized client payloads. */
final class PlcSource {
    private static final int PART = 30000;
    private static final int MAX_BYTES = 2 * 1024 * 1024;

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
        try {
            var buffer = new ByteArrayOutputStream();
            NbtIo.write(pack(config), new DataOutputStream(buffer));
            byte[] bytes = buffer.toByteArray();
            if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("PLC 配置超过 2 MiB");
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
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        CompoundTag accept(CompoundTag part) {
            if (!part.contains("part", Tag.TAG_BYTE_ARRAY)) return unpack(part);
            int offset = part.getInt("offset");
            if (offset == 0) bytes.reset();
            byte[] data = part.getByteArray("part");
            if (offset != bytes.size() || data.length > PART || offset + data.length > MAX_BYTES)
                throw new IllegalArgumentException("PLC 配置分包错误");
            bytes.writeBytes(data);
            if (!part.getBoolean("last")) return null;
            try (var input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                return unpack(NbtIo.read(input, new NbtAccounter(MAX_BYTES)));
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            } finally {
                bytes.reset();
            }
        }
    }
}
