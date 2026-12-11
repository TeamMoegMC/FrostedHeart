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

package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.teammoeg.chorda.client.MouseCaptureUtil;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.client.FHKeyMappings;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.ChargeChannels;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose.Cue;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxActions.Phase;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxDisplay;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxInput;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxItem;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxMotion;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxMotion.InspectionGesture;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxMotion.Playback;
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
public final class GreyboxClient {
    private static final KeyMapping REPLENISH = FHKeyMappings.createKey("firearm_greybox_replenish",
            GLFW.GLFW_KEY_V, KeyConflictContext.IN_GAME).get();
    private static final KeyMapping LOW_READY = FHKeyMappings.createKey("rifle_low_ready",
            GLFW.GLFW_KEY_BACKSLASH, KeyConflictContext.IN_GAME).get();
    private static final KeyMapping AUXILIARY = FHKeyMappings.createKey("firearm_auxiliary",
            GLFW.GLFW_KEY_G, KeyConflictContext.IN_GAME).get();
    private static final int MAX_EDGES = 8;
    private static final int RETURN_TICKS = 7;
    private static final Phase[] PHASES = Phase.values();
    private static final ArrayDeque<Integer> EDGES = new ArrayDeque<>(MAX_EDGES);

    @Nullable private static ClientLevel level;
    @Nullable private static GreyboxItem selection;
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
    private static boolean chargingKeySent, auxiliaryKeySent, releaseInput;
    private static long returnSession;
    private static int returnStart;
    private static final TrackedWeapons.View OWN_VIEW = new TrackedWeapons.View();
    private static final Playback OWN = OWN_VIEW.motion;
    private static final InspectionGesture INSPECTION = new InspectionGesture();
    private static final TrackedWeapons REMOTE = new TrackedWeapons();
    private static boolean aimHeld;
    private static float aim, previousAim;
    private static float lowering, previousLowering;

    private GreyboxClient() {}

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
    private static GreyboxItem controlledItem(Minecraft mc) {
        return controlBlocker(mc) == null ? (GreyboxItem) mc.player.getMainHandItem().getItem() : null;
    }

    /** The first condition that prevents gameplay input, shared with the development bridge. */
    @Nullable private static String controlBlocker(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) return "outside_world";
        if (!(player.getMainHandItem().getItem() instanceof GreyboxItem)) return "other_item";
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
        result.put("boundToHand", held.getItem() instanceof GreyboxItem item && boundToHeld(mc, item));
        result.put("stackId", GreyboxItem.identity(held));
        result.put("boundId", boundStack);
        result.put("session", session);
        result.put("phase", OWN.phase().name());
        result.put("binding", REPLENISH.getKey().getName());
        result.put("bindingActive", replenishBindingActive());
        result.put("attackDown", mc.options.keyAttack.isDown());
        result.put("useDown", mc.options.keyUse.isDown());
        result.put("aimHeld", aimHeld);
        result.put("aimWeight", aimWeight(1));
        result.put("loweringWeight", loweringWeight(1));
        var display = FrostspineModels.get(held.getItem());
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
        FrostspineHeldRenderer.describeFrame(held, result);
        if (held.getItem() instanceof GreyboxItem item) {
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

    private static boolean boundToHeld(Minecraft mc, GreyboxItem item) {
        return level == mc.level && selection == item && session != 0 && boundStack != null
                && mc.player.getInventory().selected == slot
                && boundStack.equals(GreyboxItem.identity(mc.player.getMainHandItem()));
    }

    private static boolean idleManual(Minecraft mc, GreyboxItem item) {
        return item.profileCode() == GreyboxItem.Profile.MANUAL.ordinal() && OWN.isIdle()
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
        GreyboxItem item = controlledItem(mc);
        if (item == null || !boundToHeld(mc, item)) {
            clearInspection();
            return;
        }
        if (mc.options.keyAttack.isActiveAndMatches(key)) {
            clearInspection();
            if (press) enqueue(GreyboxInput.PRIMARY_DOWN);
            else if (releaseInput) enqueue(GreyboxInput.PRIMARY_UP);
        } else if (item.auxiliaryInputs() && AUXILIARY.isActiveAndMatches(key)) {
            enqueue(press ? GreyboxInput.AUXILIARY_DOWN : GreyboxInput.AUXILIARY_UP);
        } else if (LOW_READY.isActiveAndMatches(key) && item.auxiliaryInputs()) {
            if (press) enqueue(GreyboxInput.SWITCH_MODE);
        } else if (LOW_READY.isActiveAndMatches(key) && item.profileCode() == GreyboxItem.Profile.MANUAL.ordinal()) {
            clearInspection();
            if (press) enqueue(GreyboxInput.TOGGLE_LOW_READY);
        } else if (mc.options.keyUse.isActiveAndMatches(key) || !idleManual(mc, item)
                || !replenishBindingActive()) {
            clearInspection();
        } else if (REPLENISH.isActiveAndMatches(key)) {
            long now = Util.getMillis();
            if (press) INSPECTION.press(now);
            else if (INSPECTION.release(now)) enqueue(GreyboxInput.REPLENISH);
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

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ++clientTick;
        Minecraft mc = Minecraft.getInstance();
        if (level != mc.level) {
            OWN.clearRevision();
            reset(false);
            FrostspineHeldRenderer.clear();
            REMOTE.clear();
            level = mc.level;
            selection = null;
        }
        GreyboxItem item = controlledItem(mc);
        if (item == null || !mc.options.keyUse.isDown()) aimHeld = false;
        previousAim = aim;
        aim = Mth.clamp(aim + (aimHeld ? .24F : -.31F), 0, 1);
        if (item == null) {
            if (selection != null) reset(mc.getConnection() != null);
            selection = null;
            return;
        }
        LocalPlayer player = mc.player;
        ItemStack stack = player.getMainHandItem();
        UUID currentId = GreyboxItem.identity(stack);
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
        previousLowering = lowering;
        float target = 0;
        if (mc.options.getCameraType().isFirstPerson()) {
            target = player.isSprinting() || OWN.phase() == Phase.LOW_READY ? 1 : GreyboxMotion.wallLowering(player);
        }
        lowering = GreyboxMotion.approachLowering(lowering, target);
        if (session == 0 && clientTick >= retryAt && clientTick >= stableFrom) {
            retryAt = clientTick + 10;
            FHNetwork.INSTANCE.sendToServer(GreyboxInput.bind(request, slot, item.profileCode()));
        }
        if (session == 0 || boundStack == null || !boundStack.equals(currentId)) {
            clearInspection();
            EDGES.clear();
            return;
        }
        // The raw press/release edges own this gesture, not KeyMapping's independently
        // updated logical down flag. Clear only on an actual invalidation of this gesture.
        if ((INSPECTION.isTracking() || INSPECTION.isPresenting(Util.getMillis()))
                && (!idleManual(mc, item) || !replenishBindingActive())) {
            clearInspection();
        }
        boolean charge = releaseInput;
        while (!EDGES.isEmpty()) {
            int op = EDGES.removeFirst();
            FHNetwork.INSTANCE.sendToServer(GreyboxInput.action(op, session, ++sequence));
            if (charge && op == GreyboxInput.PRIMARY_DOWN) chargingKeySent = true;
            if (op == GreyboxInput.PRIMARY_UP) chargingKeySent = false;
            if (op == GreyboxInput.AUXILIARY_DOWN) auxiliaryKeySent = true;
            if (op == GreyboxInput.AUXILIARY_UP) auxiliaryKeySent = false;
        }
        if ((chargingKeySent && !mc.options.keyAttack.isDown()) || (auxiliaryKeySent && !AUXILIARY.isDown())) {
            // Focus/modifier loss without a real key-release is an abort, never a release-to-fire.
            reset(true);
            retryAt = clientTick + 1;
        }
    }

    private static void reset(boolean sendCancel) {
        if (sendCancel && session != 0) {
            FHNetwork.INSTANCE.sendToServer(GreyboxInput.action(GreyboxInput.CANCEL, session, ++sequence));
        }
        aimHeld = false;
        cameraMixer.reset();
        aim = previousAim = lowering = previousLowering = 0;
        ++request;
        session = 0;
        sequence = 0;
        boundStack = null;
        OWN_VIEW.releaseFrame();
        seenStack = null;
        lastLocalStack = null;
        OWN.update(0, Phase.UNBOUND, 0, 0, clientTick);
        returnSession = 0;
        clearInspection();
        chargingKeySent = auxiliaryKeySent = false;
        EDGES.clear();
    }

    public static void accept(GreyboxDisplay message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || message.phase() < 0 || message.phase() >= PHASES.length) return;
        boolean own = mc.player.getId() == message.actorId();
        Phase next = PHASES[message.phase()];
        if (own) {
            if (message.kind() == GreyboxDisplay.BOUND) {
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
            releaseInput = message.releaseInput();
            WeaponCueEffects.impact(mc.level, mc.player, message);
            if (next == Phase.UNBOUND) {
                reset(false);
                retryAt = clientTick + 1;
                return;
            }
            boolean cycleComplete = GreyboxMotion.completedCycle(OWN.phase(), next, message.kind());
            updatePlayback(OWN, message, next, mc.player);
            if (!OWN.isIdle()) clearInspection();
            if (cycleComplete) {
                returnSession = session;
                returnStart = clientTick;
            }
            if (message.kind() == GreyboxDisplay.REFUSED) {
                mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                        SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, .28F, 1.2F, false);
            }
        } else if (message.kind() != GreyboxDisplay.BOUND && message.stackId() != null) {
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

    private static void updatePlayback(Playback motion, GreyboxDisplay message, Phase phase, @Nullable net.minecraft.world.entity.Entity actor) {
        int soundGeneration = motion.channelGeneration();
        var previous = motion.reload();
        var next = message.reload();
        if (message.kind() == GreyboxDisplay.STATE && next.action() != 0 && next.action() == previous.action()
                && next.step() == previous.step() && next.markers() > previous.markers()
                && actor instanceof net.minecraft.world.entity.LivingEntity holder
                && holder.getMainHandItem().getItem() instanceof GreyboxItem item
                && message.stackId().equals(GreyboxItem.identity(holder.getMainHandItem()))) {
            var models = FrostspineModels.get(item);
            if (models != null) models.effects.crossed(holder, next, previous.markers());
        }
        motion.setReload(next);
        motion.update(message.session(), phase, message.ticks(), message.duration(), clientTick);
        if (message.kind() == GreyboxDisplay.STATE || message.kind() == GreyboxDisplay.BOUND || message.kind() == GreyboxDisplay.TRACKING) {
            motion.setFields(message.fields(), clientTick);
            if (motion.channelGeneration() != soundGeneration && motion.hasActiveChannel() && actor != null) {
                Minecraft.getInstance().getSoundManager().play(new ChargeLoopSound(actor, motion));
            }
        }
        if (message.kind() == GreyboxDisplay.SHOT || message.kind() == GreyboxDisplay.REFUSED) {
            motion.flash(frostspineClock(Minecraft.getInstance().getFrameTime()), message.kind() == GreyboxDisplay.REFUSED);
        }
    }

    /** Body poses already know the holder and can validate the equipped stack against that session. */
    @Nullable
    static Playback heldPlayback(LivingEntity holder) {
        ItemStack stack = holder.getMainHandItem();
        if (holder == Minecraft.getInstance().player) {
            return OWN.isBound() && boundStack != null && GreyboxItem.hasIdentity(stack, boundStack) ? OWN : null;
        }
        return REMOTE.getHeld(holder.getId(), stack);
    }

    /** Read the existing equipment snapshot for a held view, without attaching state to GUI stacks. */
    static TrackedWeapons.View heldView(ItemStack stack) {
        UUID identity = GreyboxItem.identity(stack);
        if (identity == null) return null;
        var view = identity.equals(boundStack) ? OWN_VIEW : REMOTE.view(identity);
        return view != null && view.motion.isBound() ? view : null;
    }

    @Nullable
    private static ItemStack inspectionStack(Minecraft mc, long now) {
        if (!INSPECTION.isTracking()) return null;
        GreyboxItem item = controlledItem(mc);
        if (item == null || !boundToHeld(mc, item) || !idleManual(mc, item)
                || !replenishBindingActive()) {
            clearInspection();
            return null;
        }
        return INSPECTION.isInspecting(now) ? mc.player.getMainHandItem() : null;
    }

    private static final FrostspineModels.Frame cinematicFrame = new FrostspineModels.Frame();
    private static final FrostspinePose.Mixer cameraMixer = new FrostspinePose.Mixer();

    private static FrostspineModels.Frame lensView(Minecraft mc) {
        if (mc.player == null || !mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != mc.player) return null;
        var item = controlledItem(mc);
        if (item == null || !boundToHeld(mc, item)) return null;
        // Inspection brings the viewmodel to the player. Keep the world projection under player control.
        if (INSPECTION.isPresenting(Util.getMillis())) {
            cameraMixer.reset();
            return null;
        }
        var model = FrostspineModels.get(item);
        if (model == null) return null;
        cinematicFrame.prepare(model, item, ownPlayback(boundStack));
        return cinematicFrame;
    }

    /** Apply an optional authored rotation track to the owner's display camera only. */
    @SubscribeEvent public static void onCamera(net.minecraftforge.client.event.ViewportEvent.ComputeCameraAngles event) {
        var mc = Minecraft.getInstance();
        var frame = lensView(mc);
        if (frame == null || frame.camera() == FrostspinePose.ClipSet.IDENTITY) return;
        var camera = frostspinePose(mc.player.getMainHandItem(), boundStack, (float) event.getPartialTick(), cameraMixer, frame, frame.camera());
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
        double threshold = selection.isBoltAction() ? FHConfig.CLIENT.firearmCrosshairThreshold.get()
                : FHConfig.Client.DEFAULT_CROSSHAIR_THRESHOLD;
        if (weight > threshold) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Post event) {
        if (!INSPECTION.isTracking()) return;
        Minecraft mc = Minecraft.getInstance();
        long now = Util.getMillis();
        ItemStack stack = inspectionStack(mc, now);
        if (stack == null || !INSPECTION.canRead(now) || mc.options.hideGui || !mc.options.getCameraType().isFirstPerson() || !(stack.getItem() instanceof GreyboxItem item)) return;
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

    /** One short, owner-only visual; not an entity, a packet, or a change to the inventory. */
    static float returnProgress(ItemStack displayed, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (returnSession == 0 || returnSession != session || mc.player == null
                || displayed != mc.player.getMainHandItem()) return -1;
        float progress = (clientTick - returnStart + partialTick) / RETURN_TICKS;
        if (progress >= 1) {
            returnSession = 0;
            return -1;
        }
        return Mth.clamp(progress, 0, 1);
    }

    static double frostspineClock(float partialTick) {
        return clientTick + (double) partialTick;
    }

    /** Chooses a visual-only time source. No render frame can start or resolve a gameplay action. */
    static FrostspinePose.Pose frostspinePose(ItemStack stack, UUID displayedId, float partialTick, FrostspinePose.Mixer mixer, FrostspineModels.Frame models, FrostspinePose.ClipSet view) {
        Minecraft mc = Minecraft.getInstance();
        GreyboxItem item = controlledItem(mc);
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
                    if (INSPECTION.isPresenting(now) && idleManual(mc, item) && replenishBindingActive()) {
                        cue = Cue.INSPECT;
                        progress = INSPECTION.poseWeight(now);
                    }
                }
                if (cue == Cue.REST && returnSession != 0) {
                    float recovery = returnProgress(stack, partialTick);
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
        double now = frostspineClock(partialTick);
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
        return Mth.lerp(partialTick, previousAim, aim) * (1 - loweringWeight(partialTick));
    }

    static float loweringWeight(float partialTick) {
        return Mth.lerp(partialTick, previousLowering, lowering);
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
        FrostspineHeldRenderer.clear();
        REMOTE.clear();
        level = null;
        selection = null;
        slot = -1;
    }
}
