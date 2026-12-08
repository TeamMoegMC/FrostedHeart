package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose.Cue;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ForgeRenderTypes;
import net.minecraftforge.client.RenderTypeGroup;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.CompositeModel;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.io.IOException;

/** Publishes WoodTrim geometry and transforms together when Forge applies a new atlas. */
@Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class FrostspineModels {
    private static final ResourceLocation ASSEMBLY = new ResourceLocation(FHMain.MODID, "item/woodtrim/parts");
    private static final ResourceLocation CARTRIDGE = new ResourceLocation(FHMain.MODID, "item/woodtrim/refill_cartridge");
    private static final ResourceLocation MOTION = new ResourceLocation(FHMain.MODID, "animations/handheld/woodtrim.json");
    private static final Matrix4f OBSERVER = new Matrix4f();
    private static final Matrix3f NORMAL = new Matrix3f();
    private static BakedModel complete;
    private static WoodTrimRig rig;
    private static BakedModel[] parts;

    private FrostspineModels() {}

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        event.register(ASSEMBLY);
        event.register(CARTRIDGE);
    }

    @SubscribeEvent
    public static void baked(ModelEvent.BakingCompleted event) {
        complete = null;
        rig = null;
        if (!(event.getModels().get(ASSEMBLY) instanceof CompositeModel.Baked assembly)) return;
        var builder = new SimpleBakedModel.Builder(true, true, true, ItemTransforms.NO_TRANSFORMS, ItemOverrides.EMPTY)
                .particle(assembly.getParticleIcon(ModelData.EMPTY));
        var quads = assembly.getQuads(null, null, RandomSource.create(42), ModelData.EMPTY, null);
        if (quads.isEmpty()) return;
        quads.forEach(builder::addUnculledFace);
        complete = builder.build(new RenderTypeGroup(RenderType.solid(), ForgeRenderTypes.ITEM_LAYERED_SOLID.get()));
        try (var reader = Minecraft.getInstance().getResourceManager().openAsReader(MOTION)) {
            var next = new WoodTrimRig(JsonParser.parseReader(reader).getAsJsonObject());
            var slices = new BakedModel[next.parts.length];
            for (int i = 0; i < slices.length; i++) {
                slices[i] = i == next.cartridgePart ? event.getModels().get(CARTRIDGE) : assembly.getPart(next.parts[i]);
                if (slices[i] == null && i != next.cartridgePart) throw new IOException("Unknown WoodTrim part " + next.parts[i]);
            }
            parts = slices;
            rig = next;
        } catch (RuntimeException | IOException e) {
            LogUtils.getLogger().warn("Using static WoodTrim mesh after animation reload", e);
        }
    }

    static WoodTrimRig.HipView hipView() { return rig == null ? WoodTrimRig.LEGACY_VIEW : rig.hip; }

    static boolean hasRig() { return rig != null; }

    static boolean available() { return complete != null; }

    /** Samples a normalized action fraction. Inspection holds one authored pose until release. */
    static void draw(Cue cue, float progress, WoodTrimRig.Mixer mixer, double now, ItemStack stack,
                     PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        boolean charged = stack.getItem() instanceof GreyboxItem item && item.profileCode() == GreyboxItem.Profile.CHARGE.ordinal();
        String name = WoodTrimRig.clipName(cue, charged);
        WoodTrimRig.Clip clip = rig == null ? null : rig.clips.get(name);
        if (clip == null && rig != null && cue == Cue.REFILL) clip = rig.clips.get("parts_view");
        // Full charge holds the midpoint of its comparison animation.
        if (cue == Cue.CHARGE) progress *= .5F;
        float seconds = clip == null ? 0 : clip.timeAt(progress);
        Matrix4f[] mixed = rig == null || mixer == null ? null : mixer.sample(rig, clip, seconds, now);
        if (mixed == null && clip == null) {
            FrostspineHeldRenderer.drawModel(complete, stack, poses, buffers, light, overlay);
            return;
        }
        for (int i = 0; i < parts.length; i++) {
            Matrix4f transform;
            if (i == rig.shellPart || i == rig.cartridgePart) {
                // Sample the transient prop on the action clock so cancellation cannot pull it back into view.
                if (parts[i] == null || clip == null || !clip.animates(i)) continue;
                WoodTrimRig.samplePart(clip, i, seconds, OBSERVER);
                transform = OBSERVER;
            } else if (mixed == null) {
                WoodTrimRig.samplePart(clip, i, seconds, OBSERVER);
                transform = OBSERVER;
            } else transform = mixed[i];
            // Some source effects collapse to a point while hidden. Singular normals have no visible surface.
            float determinant = transform.determinant3x3();
            if (Math.abs(determinant) < 1e-12F) continue;
            poses.pushPose();
            poses.mulPoseMatrix(transform);
            poses.last().normal().mul(transform.normal(NORMAL).scale((float) Math.cbrt(Math.abs(determinant))));
            FrostspineHeldRenderer.drawModel(parts[i], stack, poses, buffers, light, overlay);
            poses.popPose();
        }
    }
}
