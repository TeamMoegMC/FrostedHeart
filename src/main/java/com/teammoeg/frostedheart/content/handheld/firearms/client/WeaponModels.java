package com.teammoeg.frostedheart.content.handheld.firearms.client;

import com.google.gson.JsonParser;
import com.google.gson.JsonObject;
import com.google.gson.JsonArray;
import com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.ClipSet;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponMotion.Playback;
import net.minecraft.server.packs.resources.ResourceManager;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Cue;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponItem;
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
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;

/** Publishes held-item geometry and transforms together when Forge applies a new atlas. */
@Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WeaponModels {
    private static final Matrix3f NORMAL = new Matrix3f();
    private record Prop(ResourceLocation model) {}

    private record Definition(ResourceLocation assembly, ResourceLocation motion, Map<String, Prop> props,
                              ResourceLocation view, ResourceLocation camera, JsonObject slots, JsonObject extraClips,
                              JsonArray layers, JsonObject markerEffects, WeaponAudio audio, MuzzleFlash muzzle,
                              FirstPersonDisplay firstPerson, boolean chargeIndicator) {
        static Definition read(JsonObject json) {
            var props = new HashMap<String, Prop>();
            section(json, "props").entrySet().forEach(entry -> {
                if (entry.getValue().isJsonObject()) props.put(entry.getKey(), new Prop(path(entry.getValue().getAsJsonObject(), "model", null)));
            });
            return new Definition(path(json, "model", null), path(json, "rig", null), Map.copyOf(props),
                    path(json, "view", null), path(json, "camera", null), section(json, "clips"), section(json, "extraClips"),
                    json.has("layers") && json.get("layers").isJsonArray() ? json.getAsJsonArray("layers") : null, section(json, "effects"),
                    new WeaponAudio(section(json, "sounds"), section(json, "soundTracks")),
                    MuzzleFlash.read(json.get("muzzle")), FirstPersonDisplay.read(section(json, "firstPerson")),
                    json.get("chargeIndicator") instanceof com.google.gson.JsonPrimitive flag && flag.getAsBoolean());
        }
        private static JsonObject section(JsonObject json, String key) {
            if (!json.has(key)) return new JsonObject();
            if (json.get(key).isJsonObject()) return json.getAsJsonObject(key);
            LogUtils.getLogger().warn("Ignoring invalid display section {}", key);
            return new JsonObject();
        }

        private static ResourceLocation path(JsonObject json, String key, ResourceLocation fallback) {
            if (!json.has(key)) return fallback;
            if (json.get(key).isJsonPrimitive()) {
                ResourceLocation id = ResourceLocation.tryParse(json.get(key).getAsString());
                if (id != null) return id;
            }
            LogUtils.getLogger().warn("Ignoring invalid display reference {}", key);
            return fallback;
        }
    }

    private static JsonObject displayFile(ResourceManager resources, ResourceLocation item, java.util.Set<ResourceLocation> chain) throws IOException {
        if (!chain.add(item)) throw new IOException("Cycle in display parents: " + chain);
        var file = new ResourceLocation(item.getNamespace(), "firearms/displays/" + item.getPath() + ".json");
        var resource = resources.getResource(file);
        if (resource.isEmpty()) {
            if (chain.size() == 1) return new JsonObject();
            throw new IOException("Missing parent " + file);
        }
        try (var reader = resource.get().openAsReader()) {
            var child = JsonParser.parseReader(reader).getAsJsonObject();
            if (!child.has("parent")) return child;
            var result = displayFile(resources, new ResourceLocation(child.get("parent").getAsString()), chain);
            for (var entry : child.entrySet()) {
                String key = entry.getKey();
                if ((key.equals("clips") || key.equals("extraClips") || key.equals("firstPerson")
                        || key.equals("sounds") || key.equals("soundTracks")) && result.has(key)
                        && result.get(key).isJsonObject() && entry.getValue().isJsonObject()) {
                    var section = result.getAsJsonObject(key);
                    entry.getValue().getAsJsonObject().entrySet().forEach(e -> section.add(e.getKey(), e.getValue()));
                } else result.add(key, entry.getValue());
            }
            return result;
        }
    }

    private static final Map<Item, Definition> definitions = new HashMap<>();
    private static Map<Item, WeaponModels> loaded = Map.of();
    private static final Map<Item, Definition> observerDefinitions = new HashMap<>();
    private static Map<Item, WeaponModels> observers = Map.of();
    private final BakedModel complete;
    private final WeaponRig rig;
    private final BakedModel[] parts;
    private final boolean[] transientParts;
    final WeaponClipBindings bindings;
    final WeaponSounds sounds;
    private final WeaponLayers layers;
    final WeaponCueEffects effects;
    final MuzzleFlash muzzle;
    final boolean chargeIndicator;
    private final ClipSet view, camera;
    private final FirstPersonDisplay firstPerson;

    private WeaponModels(BakedModel complete, WeaponRig rig, BakedModel[] parts, WeaponClipBindings bindings, Definition definition, ClipSet view, ClipSet camera) {
        this.complete = complete;
        this.rig = rig;
        this.parts = parts;
        this.transientParts = new boolean[parts == null ? 0 : parts.length];
        for (int i = 0; i < transientParts.length; i++) transientParts[i] = definition.props().containsKey(rig.parts[i]);
        this.bindings = bindings;
        this.effects = new WeaponCueEffects(definition.markerEffects());
        this.sounds = new WeaponSounds(definition.audio());
        this.muzzle = definition.muzzle();
        this.chargeIndicator = definition.chargeIndicator();
        this.firstPerson = definition.firstPerson();
        layers = rig == null || definition.layers() == null ? null : new WeaponLayers(rig, definition.layers());
        this.view = view;
        this.camera = camera;
    }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        definitions.clear();
        observerDefinitions.clear();
        var resources = Minecraft.getInstance().getResourceManager();
        for (var entry : ForgeRegistries.ITEMS.getEntries()) {
            if (!(entry.getValue() instanceof WeaponItem item)) continue;
            var id = entry.getKey().location();
            Definition definition;
            try {
                var json = displayFile(resources, id, new java.util.LinkedHashSet<>());
                definition = Definition.read(json);
                if (json.has("observer") && json.get("observer").isJsonObject()) {
                    var other = json.deepCopy();
                    json.getAsJsonObject("observer").entrySet().forEach(e -> other.add(e.getKey(), e.getValue()));
                    var observer = Definition.read(other);
                    if (observer.assembly() != null) {
                        observerDefinitions.put(item, observer);
                        event.register(observer.assembly());
                        registerProps(event, observer);
                    }
                }
            } catch (RuntimeException | IOException ex) {
                LogUtils.getLogger().warn("Could not load weapon display {}", id, ex);
                continue;
            }
            if (definition.assembly() == null) continue;
            definitions.put(item, definition);
            event.register(definition.assembly());
            registerProps(event, definition);
        }
    }

    private static void registerProps(ModelEvent.RegisterAdditional event, Definition definition) {
        for (var prop : definition.props().values()) {
            if (prop.model() != null) event.register(prop.model());
        }
    }

    @SubscribeEvent
    public static void baked(ModelEvent.BakingCompleted event) {
        FirstPersonRenderer.invalidateSkinModels();
        Map<Item, WeaponModels> generation = new HashMap<>();
        Map<ResourceLocation, WeaponRig> rigs = new HashMap<>();
        Map<ResourceLocation, ClipSet> views = new HashMap<>();
        definitions.forEach((item, definition) -> {
            var model = bake(event, definition, rigs, views);
            if (model != null) generation.put(item, model);
        });
        Map<Item, WeaponModels> world = new HashMap<>();
        observerDefinitions.forEach((item, definition) -> {
            var model = bake(event, definition, rigs, views);
            if (model != null) world.put(item, model);
        });
        loaded = Map.copyOf(generation);
        observers = Map.copyOf(world);
    }

    private static WeaponModels bake(ModelEvent.BakingCompleted event, Definition definition, Map<ResourceLocation, WeaponRig> rigs, Map<ResourceLocation, ClipSet> views) {
        if (!(event.getModels().get(definition.assembly()) instanceof CompositeModel.Baked assembly)) return null;
        var builder = new SimpleBakedModel.Builder(true, true, true, ItemTransforms.NO_TRANSFORMS, ItemOverrides.EMPTY)
                .particle(assembly.getParticleIcon(ModelData.EMPTY));
        var quads = assembly.getQuads(null, null, RandomSource.create(42), ModelData.EMPTY, null);
        if (quads.isEmpty()) return null;
        quads.forEach(builder::addUnculledFace);
        var complete = builder.build(new RenderTypeGroup(RenderType.solid(), ForgeRenderTypes.ITEM_LAYERED_SOLID.get()));
        var view = definition.view() == null ? ClipSet.IDENTITY : views.computeIfAbsent(definition.view(), id -> ViewmodelClips.read(Minecraft.getInstance().getResourceManager(), id));
        var camera = definition.camera() == null ? ClipSet.IDENTITY : views.computeIfAbsent(definition.camera(),
                id -> ViewmodelClips.read(Minecraft.getInstance().getResourceManager(), id));
        if (definition.motion() == null) return new WeaponModels(complete, null, null, null, definition, view, camera);
        try {
            var rig = rigs.get(definition.motion());
            if (rig == null) {
                try (var reader = Minecraft.getInstance().getResourceManager().openAsReader(definition.motion())) {
                    rig = new WeaponRig(JsonParser.parseReader(reader).getAsJsonObject(), Minecraft.getInstance().getResourceManager()::openAsReader);
                }
                rigs.put(definition.motion(), rig);
            }
            if (definition.extraClips().size() != 0) {
                rig = new WeaponRig(rig, definition.extraClips(), Minecraft.getInstance().getResourceManager()::openAsReader);
            }
            var slices = new BakedModel[rig.parts.length];
            for (int i = 0; i < slices.length; i++) {
                var prop = definition.props().get(rig.parts[i]);
                slices[i] = prop != null && prop.model() != null ? event.getModels().get(prop.model()) : assembly.getPart(rig.parts[i]);
                if (slices[i] == null && prop == null) throw new IOException("Unknown model part " + rig.parts[i]);
            }
            return new WeaponModels(complete, rig, slices, new WeaponClipBindings(rig, definition.slots()), definition, view, camera);
        } catch (RuntimeException | IOException ex) {
            LogUtils.getLogger().warn("Using static model for {}", definition.motion(), ex);
            return new WeaponModels(complete, null, null, null, definition, view, camera);
        }
    }

    ClipSet view() {
        return view;
    }

    static WeaponModels get(Item item) { return loaded.get(item); }

    /** Fetch the current asset generation once per local tick, never cache it across a pack reload. */
    static FirstPersonDisplay.Response response(Item item) {
        var model = loaded.get(item);
        return model == null ? FirstPersonDisplay.Response.DEFAULT : model.firstPerson.response();
    }
    static WeaponModels observer(Item item) { return observers.getOrDefault(item, loaded.get(item)); }
    /** Per-view pose and drawing buffers. Mesh data remains shared across owners. */
    static final class Frame {
        final WeaponRig.Mixer mixer = new WeaponRig.Mixer();
        final WeaponClipBindings.Sample sample = new WeaponClipBindings.Sample();
        private Matrix4f[] transforms = new Matrix4f[0];
        private Matrix4f[] storage = new Matrix4f[0];
        boolean staticMesh;

        private WeaponRig rig;
        private ClipSet view, camera;
        private FirstPersonDisplay firstPerson;
        private WeaponClipBindings bindings;
        private WeaponLayers layers;
        private Playback owner;
        private long segment;
        private Item item;

        /** Publish mesh, bindings, and tracks from the same asset generation. */
        void prepare(WeaponModels model, Item item, Playback playback) {
            long next = playback == null ? 0 : ((long) playback.reload().action() << 32) | (playback.reload().step() & 0xffffffffL);
            if (this.item != item || owner != playback) mixer.reset();
            this.item = item;
            owner = playback;
            segment = next;
            rig = model.rig;
            bindings = model.bindings;
            layers = model.layers;
            firstPerson = model.firstPerson;
            view = model.view;
            camera = model.camera;
        }

        FirstPersonDisplay firstPerson() { return firstPerson; }
        ClipSet view() { return view; }
        ClipSet camera() { return camera; }

        /** The same reload segment identifies the root and rigid-body pose transition. */
        long segment() { return segment; }
        WeaponRig.HipView hipView() { return rig == null ? WeaponRig.HipView.IDENTITY : rig.hip; }
        SightAnchor sight(Playback playback) {
            if (rig == null) return null;
            var iron = rig.sights.get("iron");
            return playback == null ? iron : rig.sights.getOrDefault(playback.sight(), iron);
        }


        /** Captures the clip and clock before the view and mesh consume the frame. */
        void select(Cue cue, ItemStack stack, int tick, float partialTick, float progress) {
            if (bindings == null) sample.clear(owner == null ? "" : owner.actionSlot(), progress);
            else bindings.sample(cue, stack, owner, tick, partialTick, progress, sample);
        }

        private void size(int count) {
            if (storage.length == count) return;
            transforms = new Matrix4f[count];
            storage = new Matrix4f[count];
            java.util.Arrays.setAll(storage, i -> new Matrix4f());
        }

        Matrix4f transform(int part) { return staticMesh || part < 0 ? null : transforms[part]; }
    }

    /** Evaluates one frame before drawing; no Minecraft rendering calls or effects occur here. */
    void evaluate(float aim, Frame output, double now, ItemStack stack) {
        WeaponRig rig = output.rig;
        if (rig == null) { output.staticMesh = true; return; }
        WeaponRig.Clip clip = output.sample.clip();
        float seconds = output.sample.seconds();
        WeaponLayers layers = output.layers;
        var mixer = output.mixer;
        var layerFrame = mixer.layerFrame;
        boolean layered = layers != null && layerFrame.update(layers, (WeaponItem) stack.getItem(), stack, output.owner, now, aim);
        Matrix4f[] mixed = mixer.sample(rig, clip, seconds, now, layerFrame, layered, output.segment, output.firstPerson.blendTicks());
        output.staticMesh = mixed == null && clip == null && !layered;
        if (output.staticMesh) return;
        output.size(parts.length);
        for (int i = 0; i < parts.length; i++) {
            if (parts[i] == null || (clip != null && !clip.visible(i, seconds))) {
                output.transforms[i] = null;
            } else if (!transientParts[i]) {
                output.transforms[i] = mixed[i];
            } else if (clip != null && clip.animates(i)) {
                WeaponRig.samplePart(clip, i, seconds, output.storage[i]);
                output.transforms[i] = output.storage[i];
            } else {
                output.transforms[i] = null;
            }
        }
    }

    /** Submits the prepared mesh pose without selecting actions or changing their clocks. */
    void draw(Frame frame, ItemStack stack, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        if (frame.staticMesh) {
            FirstPersonRenderer.drawModel(complete, stack, poses, buffers, light, overlay);
            return;
        }
        for (int i = 0; i < parts.length; i++) {
            Matrix4f transform = frame.transforms[i];
            if (transform == null) continue;
            // Some source effects collapse to a point while hidden. Singular normals have no visible surface.
            float determinant = transform.determinant3x3();
            if (Math.abs(determinant) < 1e-12F) continue;
            poses.pushPose();
            poses.mulPoseMatrix(transform);
            poses.last().normal().mul(transform.normal(NORMAL).scale((float) Math.cbrt(Math.abs(determinant))));
            FirstPersonRenderer.drawModel(parts[i], stack, poses, buffers, light, overlay);
            poses.popPose();
        }
    }
}
