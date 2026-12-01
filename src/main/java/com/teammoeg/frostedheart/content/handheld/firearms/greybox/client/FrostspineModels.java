package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.teammoeg.chorda.client.pose.HeldGripPose.Point;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxFeature;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ForgeRenderTypes;
import net.minecraftforge.client.RenderTypeGroup;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.CompositeModel;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;

/** Shares the approved A1 exterior and its independently movable decoration across item displays. */
@Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class FrostspineModels {
    private static final ResourceLocation ASSEMBLY = new ResourceLocation(FHMain.MODID, "item/frostspine_a1/parts");
    private static final ResourceLocation SPENT_CASE = new ResourceLocation(FHMain.MODID, "item/frostspine_a1/spent_case");
    // The decoration was the tenth OBJ object. Insert it between the same faces in the idle model.
    private static final int FACES_BEFORE_ACCENT = 784;

    // Corner-frame baked blocks (+Y up, -Z forward): the editable A1 origin and an exterior face centroid.
    static final Point ACCENT_PIVOT = new Point(.518375F, .5565F, .7103125F);
    static final Point ACCENT_CONTACT = new Point(.54709227F, .53315410F, .70366805F);

    @Nullable
    private static Parts baked;
    @Nullable
    private static BakedModel bakedSpentCase;

    private FrostspineModels() {}

    /** Complete and split views of the same quads, all in the same corner-frame coordinates. */
    record Parts(BakedModel complete, BakedModel shell, BakedModel accent) {}

    /** Returns the unposed exterior as a single mesh, or null while unavailable. */
    @Nullable
    static BakedModel model() {
        Parts loaded = baked;
        return loaded == null ? null : loaded.complete();
    }

    /** Returns the split exterior from the same applied atlas generation as {@link #model()}. */
    @Nullable
    static Parts parts() {
        return baked;
    }

    /** Returns the optional voxel effect, independently of mesh readiness. */
    @Nullable
    static BakedModel spentCase() {
        return bakedSpentCase;
    }

    /** Registers the additional assets used by the custom item renderers. */
    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        if (!GreyboxFeature.ENABLED) return;
        event.register(ASSEMBLY);
        event.register(SPENT_CASE);
    }

    /** Switches cached meshes only once the new atlas has been applied. */
    @SubscribeEvent
    public static void baked(ModelEvent.BakingCompleted event) {
        if (!GreyboxFeature.ENABLED) return;
        BakedModel missing = event.getModelManager().getMissingModel();
        BakedModel optional = event.getModels().get(SPENT_CASE);
        bakedSpentCase = isReady(optional, missing) ? optional : null;
        baked = event.getModels().get(ASSEMBLY) instanceof CompositeModel.Baked assembly
                ? collectParts(assembly, missing) : null;
    }

    private static boolean isReady(@Nullable BakedModel model, BakedModel missing) {
        return model != null && model != missing && !model.isCustomRenderer()
                && !MissingTextureAtlasSprite.getLocation().equals(model.getParticleIcon(ModelData.EMPTY).contents().name());
    }

    @Nullable
    private static Parts collectParts(CompositeModel.Baked assembly, BakedModel missing) {
        BakedModel shell = assembly.getPart("shell");
        BakedModel accent = assembly.getPart("accent");
        if (!isReady(shell, missing) || !isReady(accent, missing)) return null;

        // Both OBJ slices have automatic_culling disabled. Bake each triangle exactly once and share the references.
        RandomSource random = RandomSource.create(42L);
        var shellFaces = shell.getQuads(null, null, random, ModelData.EMPTY, null);
        var accentFaces = accent.getQuads(null, null, random, ModelData.EMPTY, null);
        if (shellFaces.isEmpty() || accentFaces.isEmpty()) return null;
        var complete = new SimpleBakedModel.Builder(shell.useAmbientOcclusion(), shell.usesBlockLight(), shell.isGui3d(),
                ItemTransforms.NO_TRANSFORMS, ItemOverrides.EMPTY).particle(shell.getParticleIcon(ModelData.EMPTY));
        int split = Math.min(FACES_BEFORE_ACCENT, shellFaces.size());
        shellFaces.subList(0, split).forEach(complete::addUnculledFace);
        accentFaces.forEach(complete::addUnculledFace);
        shellFaces.subList(split, shellFaces.size()).forEach(complete::addUnculledFace);
        var solid = new RenderTypeGroup(RenderType.solid(), ForgeRenderTypes.ITEM_LAYERED_SOLID.get());
        return new Parts(complete.build(solid), shell, accent);
    }
}
