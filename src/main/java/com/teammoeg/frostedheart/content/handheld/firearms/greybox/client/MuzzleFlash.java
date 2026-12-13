package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.google.gson.JsonElement;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

/** An optional emissive flash positioned in the held mesh coordinate system. */
record MuzzleFlash(float x, float y, float z, float size, float ticks, int surfaceLight, ResourceLocation texture) {

    /** A malformed visual binding leaves the same model usable without the flash. */
    static MuzzleFlash read(JsonElement value) {
        if (value == null || value.isJsonNull()) return null;
        try {
            var json = value.getAsJsonObject();
            var origin = GsonHelper.getAsJsonArray(json, "position");
            if (origin.size() != 3) throw new IllegalArgumentException("Expected three coordinates");
            float x = origin.get(0).getAsFloat(), y = origin.get(1).getAsFloat(), z = origin.get(2).getAsFloat();
            float size = GsonHelper.getAsFloat(json, "size", .10F);
            float ticks = GsonHelper.getAsFloat(json, "ticks", 2.2F);
            if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)
                    || !Float.isFinite(size) || size <= 0 || !Float.isFinite(ticks) || ticks <= 0) {
                throw new IllegalArgumentException("Expected finite coordinates, positive size and positive duration");
            }
            int surfaceLight = GsonHelper.getAsInt(json, "surfaceLight", 0);
            if (surfaceLight < 0 || surfaceLight > 15) throw new IllegalArgumentException("Invalid surface light");
            var texture = new ResourceLocation(GsonHelper.getAsString(json, "texture", "minecraft:textures/particle/flash.png"));
            return new MuzzleFlash(x, y, z, size, ticks, surfaceLight, texture);
        } catch (RuntimeException failure) {
            LogUtils.getLogger().warn("Ignoring muzzle flash: {}", failure.toString());
            return null;
        }
    }

    /** Samples a short bright onset and a rapidly fading tail on the receipt clock. */
    float intensity(float age) {
        if (!(age >= 0 && age < ticks)) return 0;
        float remaining = 1 - age / ticks;
        return remaining * remaining;
    }

    /** Raises local block light on the drawn surface while preserving skylight and brighter surroundings. */
    int litSurface(int packed, float intensity) {
        int block = Math.round(surfaceLight * intensity);
        return block > LightTexture.block(packed) ? LightTexture.pack(block, LightTexture.sky(packed)) : packed;
    }

    /** Draws three intersecting quads from the same intensity sample as the illuminated model. */
    void draw(float life, PoseStack poses, MultiBufferSource buffers) {
        float width = size * (.42F + .58F * life) * .5F;
        float front = z - width * 3;
        float cross = z - width;
        int alpha = Math.round(255 * life);
        var vertices = buffers.getBuffer(RenderType.entityTranslucentEmissive(texture));
        var pose = poses.last();
        vertex(vertices, pose, x - width, y, z, 0, 1, alpha);
        vertex(vertices, pose, x - width, y, front, 0, 0, alpha);
        vertex(vertices, pose, x + width, y, front, 1, 0, alpha);
        vertex(vertices, pose, x + width, y, z, 1, 1, alpha);
        vertex(vertices, pose, x, y - width, z, 0, 1, alpha);
        vertex(vertices, pose, x, y - width, front, 0, 0, alpha);
        vertex(vertices, pose, x, y + width, front, 1, 0, alpha);
        vertex(vertices, pose, x, y + width, z, 1, 1, alpha);
        vertex(vertices, pose, x - width, y - width, cross, 0, 1, alpha);
        vertex(vertices, pose, x - width, y + width, cross, 0, 0, alpha);
        vertex(vertices, pose, x + width, y + width, cross, 1, 0, alpha);
        vertex(vertices, pose, x + width, y - width, cross, 1, 1, alpha);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, int u, int v, int alpha) {
        out.vertex(pose.pose(), x, y, z).color(255, 255, 255, alpha).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                .normal(pose.normal(), 0, 0, 1).endVertex();
    }
}
