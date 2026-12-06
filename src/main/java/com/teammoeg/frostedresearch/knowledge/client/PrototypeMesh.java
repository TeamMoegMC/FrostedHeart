package com.teammoeg.frostedresearch.knowledge.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.Level;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Bakes static vanilla block-model elements, using the shared block atlas and an optional private atlas. */
record PrototypeMesh(List<BakedQuad> shared, List<BakedQuad> dedicated) {
    static final String MODEL_ROOT = "prototypes/appearance/";
    private static final String PRIVATE_TEXTURE_ROOT = "prototypes/textures/";
    private static final int MAX_ATLAS_SIZE = 512;
    private static final int MAX_ATLAS_PIXELS = MAX_ATLAS_SIZE * MAX_ATLAS_SIZE;
    private static final RenderType SHARED_LAYER = RenderType.entityCutout(TextureAtlas.LOCATION_BLOCKS);

    /** Reads from a snapshot of the active resource manager on a worker. No GL calls are made here. */
    static Prepared prepare(ResourceManager resources, TextureAtlas sharedAtlas, ResourceLocation appearance,
                            ResourceLocation atlasSlot) throws IOException {
        BlockModel model = readModel(resources, appearance, new HashSet<>());
        Map<ResourceLocation, SpriteContents> images = new HashMap<>();
        int remainingPixels = MAX_ATLAS_PIXELS;
        boolean prepared = false;
        try {
            for (var element : model.getElements()) {
                for (var face : element.faces.values()) {
                    var texture = model.getMaterial(face.texture).texture();
                    if (isPrivate(texture) && !images.containsKey(texture)) {
                        var image = readImage(resources, texture, remainingPixels);
                        remainingPixels -= image.width() * image.height();
                        images.put(texture, image);
                    }
                }
            }
            // With mip level zero, stitch does all its work synchronously on this worker.
            var atlas = images.isEmpty() ? null : new SpriteLoader(atlasSlot, MAX_ATLAS_SIZE, 0, 0)
                .stitch(List.copyOf(images.values()), 0, Runnable::run);
            List<BakedQuad> shared = new ArrayList<>();
            List<BakedQuad> dedicated = new ArrayList<>();
            for (var element : model.getElements()) {
                for (var entry : element.faces.entrySet()) {
                    var face = entry.getValue();
                    var texture = model.getMaterial(face.texture).texture();
                    boolean privateTexture = isPrivate(texture);
                    var sprite = privateTexture ? atlas.regions().get(texture) : sharedAtlas.getSprite(texture);
                    var quad = BlockModel.bakeFace(element, face, sprite, entry.getKey(), BlockModelRotation.X0_Y0, appearance);
                    (privateTexture ? dedicated : shared).add(quad);
                }
            }
            if (shared.isEmpty() && dedicated.isEmpty()) throw new IOException("Model has no faces");
            prepared = true;
            return new Prepared(new PrototypeMesh(List.copyOf(shared), List.copyOf(dedicated)), atlas);
        } finally {
            if (!prepared) images.values().forEach(SpriteContents::close);
        }
    }

    private static BlockModel readModel(ResourceManager resources, ResourceLocation id,
                                        Set<ResourceLocation> parents) throws IOException {
        if (!parents.add(id)) throw new IOException("Circular model parent: " + id);
        BlockModel model;
        try (var reader = resources.openAsReader(id.withPath(path -> MODEL_ROOT + path + ".json"))) {
            model = BlockModel.fromStream(reader);
        }
        if (model.customData.getCustomGeometry() != null || !model.getOverrides().isEmpty()) {
            throw new IOException("Prototype appearances use static block model elements: " + id);
        }
        if (model.getParentLocation() != null) {
            model.parent = readModel(resources, model.getParentLocation(), parents);
        }
        return model;
    }

    private static boolean isPrivate(ResourceLocation texture) {
        return texture.getPath().startsWith(PRIVATE_TEXTURE_ROOT);
    }

    private static SpriteContents readImage(ResourceManager resources, ResourceLocation texture,
                                            int remainingPixels) throws IOException {
        // Read the image dimensions before decoding to keep native pixel storage within the atlas budget.
        try (var stream = resources.open(texture.withSuffix(".png")); var stack = MemoryStack.stackPush()) {
            var encoded = TextureUtil.readResource(stream);
            try {
                encoded.flip();
                var widthOut = stack.mallocInt(1);
                var heightOut = stack.mallocInt(1);
                if (!STBImage.stbi_info_from_memory(encoded, widthOut, heightOut, stack.mallocInt(1))) {
                    throw new IOException("Unreadable prototype texture: " + texture);
                }
                int width = widthOut.get(0);
                int height = heightOut.get(0);
                if (width > MAX_ATLAS_SIZE || height > MAX_ATLAS_SIZE || (long) width * height > remainingPixels) {
                    throw new IOException("Private textures exceed the 512×512 prototype atlas budget: " + texture);
                }
                var image = NativeImage.read(encoded);
                return new SpriteContents(texture, new FrameSize(width, height), image, AnimationMetadataSection.EMPTY);
            } finally {
                MemoryUtil.memFree(encoded);
            }
        }
    }

    void draw(Level level, PoseStack pose, MultiBufferSource buffers, int light, int overlay,
              @Nullable RenderType privateLayer) {
        if (!shared.isEmpty()) drawQuads(shared, level, pose.last(), buffers.getBuffer(SHARED_LAYER), light, overlay);
        if (privateLayer != null) drawQuads(dedicated, level, pose.last(), buffers.getBuffer(privateLayer), light, overlay);
    }

    private static void drawQuads(List<BakedQuad> quads, Level level, PoseStack.Pose pose,
                                  VertexConsumer buffer, int light, int overlay) {
        for (var quad : quads) {
            float shade = level.getShade(quad.getDirection(), quad.isShade());
            buffer.putBulkData(pose, quad, shade, shade, shade, light, overlay);
        }
    }

    /** Carries ownership of decoded pixels until the render thread uploads or discards them. */
    record Prepared(PrototypeMesh mesh, @Nullable SpriteLoader.Preparations atlas) implements AutoCloseable {
        @Override
        public void close() {
            if (atlas != null) atlas.regions().values().forEach(sprite -> sprite.contents().close());
        }
    }
}
