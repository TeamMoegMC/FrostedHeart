package com.teammoeg.frostedresearch.knowledge.client;

import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.vertex.PoseStack;
import com.teammoeg.frostedresearch.FRMain;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Render-thread cache with one worker job, one upload per frame and a fixed number of texture bindings. */
public final class PrototypeAppearances {
    private static final int CAPACITY = 32;
    private static final long IDLE_MILLIS = 10_000;
    private static final LinkedHashMap<ResourceLocation, Entry> CACHE = new LinkedHashMap<>(16, 0.75f, true);
    private static final boolean[] SLOTS = new boolean[CAPACITY];
    private static Request pending;
    private static long frame;
    private static long now;
    private static long nextSweep;
    private static boolean needsRoom;

    private PrototypeAppearances() {}

    /** Returns false while the shared appearance is being prepared or has failed. */
    static boolean draw(ResourceLocation id, Level level, PoseStack pose, MultiBufferSource buffers,
                        int light, int overlay) {
        var entry = CACHE.get(id);
        if (entry == null) {
            if (pending == null) {
                if (CACHE.size() < CAPACITY) request(id);
                else needsRoom = true;
            }
            return false;
        }
        entry.lastFrame = frame;
        entry.lastSeen = now;
        if (entry.mesh == null) return false;
        entry.mesh.draw(level, pose, buffers, light, overlay, entry.privateLayer);
        return true;
    }

    private static void request(ResourceLocation id) {
        if (CACHE.isEmpty()) now = Util.getMillis();
        int slot = 0;
        while (SLOTS[slot]) slot++;
        SLOTS[slot] = true;
        var entry = new Entry(FRMain.rl("runtime/prototype_atlas/" + slot), slot);
        CACHE.put(id, entry);
        var mc = Minecraft.getInstance();
        var resources = mc.getResourceManager();
        var atlas = mc.getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        var future = CompletableFuture.supplyAsync(() -> {
            try {
                FRMain.LOGGER.debug("Preparing prototype appearance {}", id);
                return PrototypeMesh.prepare(resources, atlas, id, entry.atlasId);
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, Util.backgroundExecutor());
        pending = new Request(id, entry, future);
    }

    /** Called before rendering a frame, after buffers submitted in the preceding frame have flushed. */
    public static void beginFrame() {
        if (CACHE.isEmpty() && pending == null) return;
        frame++;
        now = Util.getMillis();
        finishRequest();
        if (!needsRoom && now < nextSweep) return;
        nextSweep = now + 500;
        var entries = CACHE.values().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            if (pending != null && pending.entry == entry) continue;
            if (now - entry.lastSeen >= IDLE_MILLIS || needsRoom && entry.lastFrame < frame - 1) {
                release(entry);
                entries.remove();
                needsRoom = false;
            }
        }
        needsRoom = false;
    }

    private static void finishRequest() {
        if (pending == null || !pending.future.isDone()) return;
        var request = pending;
        pending = null;
        try {
            var prepared = request.future.join();
            if (request.discarded) {
                prepared.close();
                return;
            }
            if (prepared.atlas() != null) upload(request.entry, prepared);
            request.entry.mesh = prepared.mesh();
        } catch (Exception e) {
            if (!request.discarded) FRMain.LOGGER.warn("Could not prepare prototype appearance {}", request.id, e);
        }
    }

    private static void upload(Entry entry, PrototypeMesh.Prepared prepared) {
        var textures = Minecraft.getInstance().getTextureManager();
        var texture = new AbstractTexture() {
            @Override
            public void load(ResourceManager resources) {
                // These pixels were prepared by the appearance worker.
            }
        };
        try (prepared) {
            var atlas = prepared.atlas();
            TextureUtil.prepareImage(texture.getId(), atlas.width(), atlas.height());
            texture.setFilter(false, false);
            atlas.regions().values().forEach(TextureAtlasSprite::uploadFirstFrame);
            textures.register(entry.atlasId, texture);
            entry.privateLayer = RenderType.entityCutout(entry.atlasId);
        } finally {
            if (entry.privateLayer == null) texture.releaseId();
        }
    }

    /** Drops assets at world exit or model reload. A stale worker result is disposed of at the next frame. */
    public static void reset() {
        if (pending != null) pending.discarded = true;
        CACHE.values().forEach(PrototypeAppearances::release);
        CACHE.clear();
        needsRoom = false;
    }

    private static void release(Entry entry) {
        if (entry.privateLayer != null) Minecraft.getInstance().getTextureManager().release(entry.atlasId);
        SLOTS[entry.slot] = false;
    }

    private static final class Entry {
        final ResourceLocation atlasId;
        final int slot;
        long lastSeen = now;
        long lastFrame = frame;
        @Nullable PrototypeMesh mesh;
        @Nullable RenderType privateLayer;

        Entry(ResourceLocation atlasId, int slot) {
            this.atlasId = atlasId;
            this.slot = slot;
        }
    }

    private static final class Request {
        final ResourceLocation id;
        final Entry entry;
        final CompletableFuture<PrototypeMesh.Prepared> future;
        boolean discarded;

        Request(ResourceLocation id, Entry entry, CompletableFuture<PrototypeMesh.Prepared> future) {
            this.id = id;
            this.entry = entry;
            this.future = future;
        }
    }
}
