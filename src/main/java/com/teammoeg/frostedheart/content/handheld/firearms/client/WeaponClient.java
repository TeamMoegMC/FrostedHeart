/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.handheld.firearms.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.teammoeg.chorda.client.MouseCaptureUtil;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.client.FHKeyMappings;
import com.teammoeg.frostedheart.content.handheld.firearms.ChargeChannels;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose;
import com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Cue;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponActions.Phase;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponSnapshot;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponInput;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponItem;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponMotion;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponMotion.InspectionGesture;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponMotion.Playback;
import com.teammoeg.frostedheart.content.ui.wheelmenu.WheelMenuRenderer;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;

/** Real keyboard/mouse edges and local feedback. Never resolves hits or predicts the reserve. */
@Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT)
public final class WeaponClient {
    private static final KeyMapping REPLENISH = FHKeyMappings.createKey("firearm_greybox_replenish",
            GLFW.GLFW_KEY_V, KeyConflictContext.IN_GAME).get();
    private static final KeyMapping LOW_READY = FHKeyMappings.createKey("rifle_low_ready",
            GLFW.GLFW_KEY_BACKSLASH, KeyConflictContext.IN_GAME).get();
    private static final KeyMapping AUXILIARY = FHKeyMappings.createKey("firearm_auxiliary",
            GLFW.GLFW_KEY_G, KeyConflictContext.IN_GAME).get();
    private static final int MAX_EDGES = 8;
    private static final Phase[] PHASES = Phase.values();
    private static final ArrayDeque<Integer> EDGES = new ArrayDeque<>(MAX_EDGES);

    @Nullable private static ClientLevel level;
    @Nullable private static WeaponItem selection;
    @Nullable private static ItemStack lastLocalStack;
    @Nullable private static UUID seenStack;
    @Nullable private static UUID boundStack;
    private static int slot = -1;
    private static int clientTick;
    private static int stableFrom;
    private static int retryAt;
    private static long request;
    private static long session;
    private static int sequence;
    private static boolean primaryKeySent, auxiliaryKeySent;
    private static final ViewmodelMotion MOTION = new ViewmodelMotion();
    private static final TrackedWeapons.View OWN_VIEW = new TrackedWeapons.View();
    private static final Playback OWN = OWN_VIEW.motion;
    private static final InspectionGesture INSPECTION = new InspectionGesture();
    private static final TrackedWeapons REMOTE = new TrackedWeapons();
    private static boolean aimHeld;

    private WeaponClient() {}

    @Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void registerKeys(RegisterKeyMappingsEvent event) {
            event.register(REPLENISH);
            event.register(LOW_READY);
            event.register(AUXILIARY);
        }
    }

    @Nullable
    private static WeaponItem controlledItem(Minecraft mc) {
        return controlBlocker(mc) == null ? (WeaponItem) mc.player.getMainHandItem().getItem() : null;
    }

    /** The first condition that prevents gameplay input, shared with the development bridge. */
    @Nullable private static String controlBlocker(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) return "outside_world";
        if (!(player.getMainHandItem().getItem() instanceof WeaponItem)) return "other_item";
        if (mc.screen != null || mc.getOverlay() != null) return "screen";
        if (!mc.isWindowActive()) return "window_inactive";
        if (!mc.mouseHandler.isMouseGrabbed()) return "mouse_released";
        if (WheelMenuRenderer.isOpened() || MouseCaptureUtil.isMouseCaptured()) return "mouse_captured_by_ui";
        if (!player.isAlive() || player.isSpectator()) return "player_inactive";
        if (player.isUsingItem() || player.isHandsBusy()) return "hands_busy";
        return null;
    }

    /** Captures the actual input gate and HUD clock on demand on the client thread. */
    public static Map<String, Object> inspectionDiagnostics() {
        Minecraft mc = Minecraft.getInstance();
        String blocked = controlBlocker(mc);
        ItemStack held = mc.player == null ? ItemStack.EMPTY : mc.player.getMainHandItem();
        var result = new java.util.LinkedHashMap<String, Object>();
        result.put("input", blocked == null ? "available" : blocked);
        result.put("boundToHand", held.getItem() instanceof WeaponItem item && boundToHeld(mc, item));
        result.put("stackId", WeaponItem.identity(held));
        result.put("boundId", boundStack);
        result.put("session", session);
        result.put("clientTick", clientTick);
        result.put("phase", OWN.phase().name());
        result.put("binding", REPLENISH.getKey().getName());
        result.put("bindingActive", replenishBindingActive());
        result.put("attackDown", mc.options.keyAttack.isDown());
        result.put("useDown", mc.options.keyUse.isDown());
        result.put("aimHeld", aimHeld);
        result.put("aimWeight", aimWeight(1));
        result.put("loweringWeight", loweringWeight(1));
        var display = WeaponModels.get(held.getItem());
        result.put("authoredView", display != null && display.view().has("aim"));
        result.put("tracking", INSPECTION.isTracking());
        result.put("readable", INSPECTION.canRead(Util.getMillis()));
        result.put("action", OWN.reload().action());
        result.put("slot", OWN.reload().slot());
        result.put("step", OWN.reload().step());
        result.put("markers", OWN.reload().markers());
        result.put("transferred", OWN.reload().transferred());
        if (OWN.reload().markers() < OWN.reload().markerNames().size()) {
            result.put("nextMarker", OWN.reload().markerNames().get(OWN.reload().markers()));
        }
        FirstPersonRenderer.describeFrame(held, result);
        if (held.getItem() instanceof WeaponItem item) {
            result.put("idleSlot", item.idleSlot(held));
            result.put("inspectionSlot", item.inspection(held).slot);
            result.put("chargeActive", OWN.hasActiveChannel());
        }
        result.put("firstPerson", mc.options.getCameraType().isFirstPerson());
        result.put("hideGui", mc.options.hideGui);
        return result;
    }

    /** Latch only a use gesture which reached the held item's vanilla fallback. */
    public static void beginAim(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        if (controlledItem(mc) != null && stack == mc.player.getMainHandItem()) aimHeld = true;
    }

    /** This Forge event can also fire once per held mining tick; it never emits an intent. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onVanillaInteract(InputEvent.InteractionKeyMappingTriggered event) {
        if ((event.isAttack() || (event.isUseItem() && aimHeld))
                && controlledItem(Minecraft.getInstance()) != null) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onMouse(InputEvent.MouseButton.Post event) {
        edge(InputConstants.Type.MOUSE.getOrCreate(event.getButton()), event.getAction());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onKey(InputEvent.Key event) {
        edge(InputConstants.getKey(event.getKey(), event.getScanCode()), event.getAction());
    }

    private static boolean boundToHeld(Minecraft mc, WeaponItem item) {
        return level == mc.level && selection == item && session != 0 && boundStack != null
                && mc.player.getInventory().selected == slot
                && boundStack.equals(WeaponItem.identity(mc.player.getMainHandItem()));
    }

    private static boolean canInspect(Minecraft mc, WeaponItem item) {
        return item.supportsInspection() && OWN.isIdle()
                && !mc.options.keyAttack.isDown() && !mc.options.keyUse.isDown();
    }

    private static boolean replenishBindingActive() {
        return REPLENISH.isConflictContextAndModifierActive();
    }

    private static boolean enqueue(int op) {
        if (EDGES.size() >= MAX_EDGES) return false;
        EDGES.add(op);
        return true;
    }

    private static void clearInspection() {
        INSPECTION.clear();
    }

    private static void edge(InputConstants.Key key, int action) {
        boolean press = action == GLFW.GLFW_PRESS;
        if (!press && action != GLFW.GLFW_RELEASE) return; // Ignore native repeat, not just repeated ticks.
        Minecraft mc = Minecraft.getInstance();
        if (!press && mc.options.keyUse.isActiveAndMatches(key)) aimHeld = false;
        WeaponItem item = controlledItem(mc);
        if (item == null || !boundToHeld(mc, item)) {
            clearInspection();
            return;
        }
        if (mc.options.keyAttack.isActiveAndMatches(key)) {
            clearInspection();
            // A pack reload may change the server rule between the two edges of a short press.
            enqueue(press ? WeaponInput.PRIMARY_DOWN : WeaponInput.PRIMARY_UP);
        } else if (item.auxiliaryInputs() && AUXILIARY.isActiveAndMatches(key)) {
            enqueue(press ? WeaponInput.AUXILIARY_DOWN : WeaponInput.AUXILIARY_UP);
        } else if (LOW_READY.isActiveAndMatches(key) && item.auxiliaryInputs()) {
            if (press) enqueue(WeaponInput.SWITCH_MODE);
        } else if (LOW_READY.isActiveAndMatches(key) && item.supportsLowReady()) {
            clearInspection();
            if (press) enqueue(WeaponInput.TOGGLE_LOW_READY);
        } else if (mc.options.keyUse.isActiveAndMatches(key) || !canInspect(mc, item)
                || !replenishBindingActive()) {
            clearInspection();
        } else if (REPLENISH.isActiveAndMatches(key)) {
            long now = Util.getMillis();
            if (press) INSPECTION.press(now);
            else if (INSPECTION.release(now)) enqueue(WeaponInput.REPLENISH);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (event.getNewScreen() != null) clearInspection();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        // An uncanceled hotbar scroll changes selection immediately; observe even an A-B-A between ticks.
        clearInspection();
    }

    /** Sub-tick sound scheduling is independent of hand rendering and camera passes. */
    @SubscribeEvent
    public static void onAudioFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START && !Minecraft.getInstance().isPaused()) {
            WeaponSounds.advance(clientTick, event.renderTickTime);
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isPaused()) ++clientTick;
        if (level != mc.level) {
            OWN.clearRevision();
            reset(false);
            FirstPersonRenderer.clear();
            WeaponSounds.clear();
            REMOTE.clear();
            level = mc.level;
            selection = null;
        }
        if (!mc.isPaused()) WeaponSounds.advance(clientTick, 0);
        WeaponItem item = controlledItem(mc);
        if (item == null || !mc.options.keyUse.isDown()) aimHeld = false;
        if (item == null) {
            if (selection != null) reset(mc.getConnection() != null);
            selection = null;
            return;
        }
        LocalPlayer player = mc.player;
        ItemStack stack = player.getMainHandItem();
        UUID currentId = WeaponItem.identity(stack);
        int selected = player.getInventory().selected;
        boolean different = item != selection || selected != slot
                || (seenStack != null && !seenStack.equals(currentId))
                || (seenStack == null && currentId == null && lastLocalStack != stack);
        if (different) {
            reset(true);
            selection = item;
            slot = selected;
            // The next completed client tick follows the vanilla carried-slot sync, even when
            // the hotbar changed after MultiPlayerGameMode.tick in the current tick.
            stableFrom = clientTick + 1;
            retryAt = stableFrom;
        }
        seenStack = currentId;
        lastLocalStack = stack;
        if (different) return;
        MOTION.tick(WeaponModels.response(item), player, mc.options.getCameraType().isFirstPerson(),
                aimHeld, OWN.phase() == Phase.LOW_READY);
        if (session == 0 && clientTick >= retryAt && clientTick >= stableFrom) {
            retryAt = clientTick + 10;
            FHNetwork.INSTANCE.sendToServer(WeaponInput.bind(request, slot, item));
        }
        if (session == 0 || boundStack == null || !boundStack.equals(currentId)) {
            clearInspection();
            EDGES.clear();
            return;
        }
        // The raw press/release edges own this gesture, not KeyMapping's independently
        // updated logical down flag. Clear only on an actual invalidation of this gesture.
        if ((INSPECTION.isTracking() || INSPECTION.isPresenting(Util.getMillis()))
                && (!canInspect(mc, item) || !replenishBindingActive())) {
            clearInspection();
        }
        while (!EDGES.isEmpty()) {
            int op = EDGES.removeFirst();
            FHNetwork.INSTANCE.sendToServer(WeaponInput.action(op, session, ++sequence));
            if (op == WeaponInput.PRIMARY_DOWN) primaryKeySent = true;
            if (op == WeaponInput.PRIMARY_UP) primaryKeySent = false;
            if (op == WeaponInput.AUXILIARY_DOWN) auxiliaryKeySent = true;
            if (op == WeaponInput.AUXILIARY_UP) auxiliaryKeySent = false;
        }
        if ((primaryKeySent && !mc.options.keyAttack.isDown()) || (auxiliaryKeySent && !AUXILIARY.isDown())) {
            // Focus/modifier loss without a real key-release is an abort, never a release-to-fire.
            reset(true);
            retryAt = clientTick + 1;
        }
    }

    private static void reset(boolean sendCancel) {
        if (sendCancel && session != 0) {
            FHNetwork.INSTANCE.sendToServer(WeaponInput.action(WeaponInput.CANCEL, session, ++sequence));
        }
        aimHeld = false;
        cameraMixer.reset();
        MOTION.reset();
        ++request;
        session = 0;
        sequence = 0;
        boundStack = null;
        OWN_VIEW.releaseFrame();
        seenStack = null;
        lastLocalStack = null;
        WeaponSounds.stop(OWN);
        OWN.update(0, Phase.UNBOUND, 0, 0, clientTick);
        clearInspection();
        primaryKeySent = auxiliaryKeySent = false;
        EDGES.clear();
    }

    public static void accept(WeaponSnapshot message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || message.phase() < 0 || message.phase() >= PHASES.length) return;
        boolean own = mc.player.getId() == message.actorId();
        Phase next = PHASES[message.phase()];
        if (own) {
            if (message.kind() == WeaponSnapshot.BOUND) {
                if (message.request() != request || controlledItem(mc) != selection || selection == null
                        || mc.player.getInventory().selected != slot || message.stackId() == null) return;
                if (!OWN.acceptRevision(message.session(), message.revision())) return;
                if (session != message.session()) {
                    OWN_VIEW.releaseFrame();
                    sequence = 0;
                    clearInspection();
                }
                session = message.session();
                boundStack = message.stackId();
            } else if (message.session() != session || session == 0 || !OWN.acceptRevision(message.session(), message.revision())) {
                return;
            }
            WeaponCueEffects.impact(mc.level, mc.player, message);
            if (next == Phase.UNBOUND) {
                reset(false);
                retryAt = clientTick + 1;
                return;
            }
            boolean cycleComplete = WeaponMotion.completedCycle(OWN.phase(), next, message.kind());
            updatePlayback(OWN, message, next, mc.player);
            if (!OWN.isIdle()) clearInspection();
            if (cycleComplete) {
                MOTION.recover(session, clientTick, WeaponModels.response(selection).recoveryTicks());
            }
            if (message.kind() == WeaponSnapshot.REFUSED) {
                mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                        SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, .28F, 1.2F, false);
            }
        } else if (message.kind() != WeaponSnapshot.BOUND && message.stackId() != null) {
            // State can arrive before the tracked equipment. Playback starts on the packet clock;
            // the renderer finds it by stack UUID as soon as the equipment update lands.
            var remote = REMOTE.accept(message.actorId(), message.stackId(), message.session(), message.revision(), next, clientTick);
            if (remote == null) return;
            var actor = mc.level.getEntity(message.actorId());
            WeaponCueEffects.impact(mc.level, actor, message);
            updatePlayback(remote, message, next, actor);
        }
    }

    static Playback ownPlayback(UUID id) { return id != null && id.equals(boundStack) ? OWN : null; }

    private static void updatePlayback(Playback motion, WeaponSnapshot message, Phase phase, @Nullable net.minecraft.world.entity.Entity actor) {
        if (actor instanceof LivingEntity holder) {
            WeaponSounds.transition(holder, motion, message, phase);
        }
        int soundGeneration = motion.channelGeneration();
        var previous = motion.reload();
        var next = message.reload();
        if (message.kind() == WeaponSnapshot.STATE && next.action() != 0 && next.action() == previous.action()
                && next.step() == previous.step() && next.markers() > previous.markers()
                && actor instanceof net.minecraft.world.entity.LivingEntity holder
                && holder.getMainHandItem().getItem() instanceof WeaponItem item
                && message.stackId().equals(WeaponItem.identity(holder.getMainHandItem()))) {
            var models = WeaponModels.get(item);
            if (models != null) {
                models.effects.crossed(holder, next, previous.markers());
                for (int i = previous.markers(); i < next.markers() && i < next.markerNames().size(); ++i) {
                    models.sounds.play(next.markerNames().get(i), holder);
                }
            }
        }
        motion.setReload(next);
        motion.update(message.session(), phase, message.ticks(), message.duration(), clientTick);
        if (message.kind() == WeaponSnapshot.STATE || message.kind() == WeaponSnapshot.BOUND || message.kind() == WeaponSnapshot.TRACKING) {
            motion.setFields(message.fields(), clientTick);
            if (motion.channelGeneration() != soundGeneration && motion.hasActiveChannel() && actor != null) {
                Minecraft.getInstance().getSoundManager().play(new ChargeLoopSound(actor, motion));
            }
        }
        if (message.kind() == WeaponSnapshot.SHOT || message.kind() == WeaponSnapshot.REFUSED) {
            motion.flash(animationClock(Minecraft.getInstance().getFrameTime()), message.kind() == WeaponSnapshot.REFUSED);
        }
    }

    /** Body poses already know the holder and can validate the equipped stack against that session. */
    @Nullable
    static Playback heldPlayback(LivingEntity holder) {
        ItemStack stack = holder.getMainHandItem();
        if (holder == Minecraft.getInstance().player) {
            return OWN.isBound() && boundStack != null && WeaponItem.hasIdentity(stack, boundStack) ? OWN : null;
        }
        return REMOTE.getHeld(holder.getId(), stack);
    }

    /** Read the existing equipment snapshot for a held view, without attaching state to GUI stacks. */
    static TrackedWeapons.View heldView(ItemStack stack) {
        UUID identity = WeaponItem.identity(stack);
        if (identity == null) return null;
        var view = identity.equals(boundStack) ? OWN_VIEW : REMOTE.view(identity);
        return view != null && view.motion.isBound() ? view : null;
    }

    @Nullable
    private static ItemStack inspectionStack(Minecraft mc, long now) {
        if (!INSPECTION.isTracking()) return null;
        WeaponItem item = controlledItem(mc);
        if (item == null || !boundToHeld(mc, item) || !canInspect(mc, item)
                || !replenishBindingActive()) {
            clearInspection();
            return null;
        }
        return INSPECTION.isInspecting(now) ? mc.player.getMainHandItem() : null;
    }

    private static final WeaponModels.Frame cinematicFrame = new WeaponModels.Frame();
    private static final ViewmodelPose.Mixer cameraMixer = new ViewmodelPose.Mixer();

    private static WeaponModels.Frame lensView(Minecraft mc) {
        if (mc.player == null || !mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != mc.player) return null;
        var item = controlledItem(mc);
        if (item == null || !boundToHeld(mc, item)) return null;
        // Inspection brings the viewmodel to the player. Keep the world projection under player control.
        if (INSPECTION.isPresenting(Util.getMillis())) {
            cameraMixer.reset();
            return null;
        }
        var model = WeaponModels.get(item);
        if (model == null) return null;
        cinematicFrame.prepare(model, item, ownPlayback(boundStack));
        return cinematicFrame;
    }

    /** Apply an optional authored rotation track to the owner's display camera only. */
    @SubscribeEvent public static void onCamera(net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        var frame = lensView(mc);
        if (frame == null || frame.camera() == ViewmodelPose.ClipSet.IDENTITY) return;
        var camera = viewmodelPose(mc.player.getMainHandItem(), boundStack, (float) event.getPartialTick(), cameraMixer, frame, frame.camera());
        event.setPitch(event.getPitch() + camera.pitch());
        event.setYaw(event.getYaw() + camera.yaw());
        event.setRoll(event.getRoll() + camera.roll());
    }

    /** Apply configured sight zoom to the world pass. */
    @SubscribeEvent public static void onSightFov(net.minecraftforge.client.event.ViewportEvent.ComputeFov event) {
        if (!event.usedConfiguredFov()) return;
        var frame = lensView(Minecraft.getInstance());
        if (frame == null) return;
        var sight = frame.sight(ownPlayback(boundStack));
        if (sight == null || sight.fovScale == 1) return;
        event.setFOV(event.getFOV() * Mth.lerp(aimWeight((float) event.getPartialTick()), 1F, sight.fovScale));
    }

    /** Give the mesh its own sight picture only while a visible first-person rifle is aiming. */
    @SubscribeEvent
    public static void onCrosshair(RenderGuiOverlayEvent.Pre event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())) return;
        float weight = aimWeight(event.getPartialTick());
        if (weight <= 0) return;
        var frame = lensView(Minecraft.getInstance());
        if (frame == null || frame.sight(ownPlayback(boundStack)) == null) return;
        double threshold = FHConfig.CLIENT.firearmCrosshairThreshold.get();
        if (weight > threshold) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Post event) {
        if (!INSPECTION.isTracking()) return;
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        ItemStack stack = inspectionStack(mc, now);
        if (stack == null || !INSPECTION.canRead(now) || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson() || !(stack.getItem() instanceof WeaponItem item)) return;
        var graphics = event.getGuiGraphics();
        var chamber = item.inspection(stack);
        var readout = net.minecraft.network.chat.Component.translatable(chamber.translationKey, chamber.stored(item.units(stack)));
        graphics.drawCenteredString(mc.font, readout,
                graphics.guiWidth() / 2, graphics.guiHeight() / 4, 0xFFFFFFFF);
    }

    static float inspectionWeight(ItemStack stack) {
        if (!INSPECTION.isTracking()) return 0;
        long now = Util.getMillis();
        return stack == inspectionStack(Minecraft.getInstance(), now) ? INSPECTION.poseWeight(now) : 0;
    }

    static double animationClock(float partialTick) {
        return clientTick + (double) partialTick;
    }

    /** Chooses a visual-only time source. No render frame can start or resolve a gameplay action. */
    static ViewmodelPose.Pose viewmodelPose(ItemStack stack, UUID displayedId, float partialTick, ViewmodelPose.Mixer mixer, WeaponModels.Frame models, ViewmodelPose.ClipSet view) {
        Minecraft mc = Minecraft.getInstance();
        WeaponItem item = controlledItem(mc);
        boolean current = item != null && stack.is(item) && (stack == mc.player.getMainHandItem()
                || (displayedId != null && displayedId.equals(boundStack) && boundStack.equals(seenStack)));
        Cue cue = Cue.REST;
        float progress = 0;
        if (current) {
            // The end-of-tick observation already read the real item's UUID; don't construct it per frame.
            boolean ownsPlayback = level == mc.level && selection == item && session != 0 && boundStack != null
                    && boundStack.equals(seenStack) && slot == mc.player.getInventory().selected;
            if (ownsPlayback) {
                Phase phase = OWN.phase();
                float flash = OWN.flashWeight(clientTick, partialTick);
                if (phase == Phase.REPLENISHING || phase == Phase.CYCLING || phase == Phase.CHARGING) {
                    cue = phaseCue(phase);
                    progress = OWN.progress(clientTick, partialTick);
                } else if (flash > 0 && (!OWN.didRefuse() || view.has("refused"))) {
                    cue = OWN.didRefuse() ? Cue.REFUSED : Cue.ACCEPTED;
                    progress = 1 - flash;
                } else {
                    long now = Util.getMillis();
                    if (INSPECTION.isPresenting(now) && canInspect(mc, item) && replenishBindingActive()) {
                        cue = Cue.INSPECT;
                        progress = INSPECTION.poseWeight(now);
                    }
                }
                if (cue == Cue.REST && stack == mc.player.getMainHandItem()) {
                    float recovery = MOTION.recovery(session, clientTick, partialTick);
                    if (recovery >= 0) { cue = Cue.RECOVER; progress = recovery; }
                }
                if (cue == Cue.REST && phase == Phase.NEEDS_CYCLE) cue = Cue.NEEDS_CYCLE;
            }
            float aimProgress = aimWeight(partialTick);
            if ((cue == Cue.REST || cue == Cue.NEEDS_CYCLE) && aimProgress > .001F) {
                cue = Cue.AIM;
                progress = aimProgress;
            }
        }
        double now = animationClock(partialTick);
        models.select(cue, stack, clientTick, partialTick, progress);
        var selected = models.sample;
        var track = view == models.view() ? selected.view() : null;
        float viewProgress = track == null ? selected.cueProgress() : selected.viewProgress();
        return mixer.sample(view, selected.restingView() ? Cue.REST : cue, selected.slot(), selected.cueProgress(), viewProgress, now,
                current ? aimWeight(partialTick) : 0, models.segment(), track, models.firstPerson().blendTicks());
    }

    static Cue phaseCue(Phase phase) {
        return switch (phase) {
            case CYCLING -> Cue.CYCLE;
            case CHARGING -> Cue.CHARGE;
            case REPLENISHING -> Cue.REFILL;
            default -> Cue.REST;
        };
    }

    static float aimWeight(float partialTick) {
        return MOTION.aimWeight(partialTick);
    }

    static float loweringWeight(float partialTick) {
        return MOTION.loweringWeight(partialTick);
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() == level
                && event.getEntity() instanceof net.minecraft.world.entity.LivingEntity actor) {
            REMOTE.leave(actor.getId(), clientTick);
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        OWN.clearRevision();
        reset(false);
        FirstPersonRenderer.clear();
        WeaponSounds.clear();
        REMOTE.clear();
        level = null;
        selection = null;
        slot = -1;
    }
}
