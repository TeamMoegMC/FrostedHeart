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
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose.Cue;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxActions.Phase;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxDisplay;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxFeature;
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
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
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
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Real keyboard/mouse edges and local feedback. Never resolves hits or predicts the reserve. */
@Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT)
public final class GreyboxClient {
    @Nullable private static final KeyMapping REPLENISH = GreyboxFeature.ENABLED ? FHKeyMappings.createKey("firearm_greybox_replenish",
            GLFW.GLFW_KEY_V, KeyConflictContext.IN_GAME).get() : null;
    private static final int MAX_EDGES = 8;
    private static final int PREVIEW_GRACE_MILLIS = 180;
    private static final int CASE_TICKS = 7;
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
    private static boolean chargingKeySent;
    private static long previewUntil;
    private static long casingSession;
    private static int casingStart;
    private static final Playback OWN = new Playback();
    private static final InspectionGesture INSPECTION = new InspectionGesture();
    private static final Map<UUID, Playback> REMOTE = new HashMap<>();
    private static final Map<Integer, UUID> TRACKED_ITEM = new HashMap<>();
    private static float aim, previousAim;

    private GreyboxClient() {}

    @Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void registerKeys(RegisterKeyMappingsEvent event) {
            if (REPLENISH != null) event.register(REPLENISH);
        }
    }

    @Nullable
    private static GreyboxItem controlledItem(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || !(player.getMainHandItem().getItem() instanceof GreyboxItem item) || mc.level == null || mc.gameMode == null || mc.screen != null || mc.getOverlay() != null
                || !mc.isWindowActive() || !mc.mouseHandler.isMouseGrabbed() || WheelMenuRenderer.isOpened()
                || MouseCaptureUtil.isMouseCaptured() || !player.isAlive() || player.isSpectator()
                || player.isUsingItem() || player.isHandsBusy()) return null;
        return item;
    }

    /** This Forge event can also fire once per held mining tick; it never emits an intent. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onVanillaInteract(InputEvent.InteractionKeyMappingTriggered event) {
        if (GreyboxFeature.ENABLED && (event.isAttack() || event.isUseItem())
                && controlledItem(Minecraft.getInstance()) != null) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onMouse(InputEvent.MouseButton.Post event) {
        if (GreyboxFeature.ENABLED) {
            edge(InputConstants.Type.MOUSE.getOrCreate(event.getButton()), event.getAction());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onKey(InputEvent.Key event) {
        if (GreyboxFeature.ENABLED) edge(InputConstants.getKey(event.getKey(), event.getScanCode()), event.getAction());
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
        return REPLENISH != null && REPLENISH.isConflictContextAndModifierActive();
    }

    private static boolean enqueue(int op) {
        if (EDGES.size() >= MAX_EDGES) return false;
        EDGES.add(op);
        return true;
    }

    private static void clearInspection() {
        INSPECTION.clear();
        previewUntil = 0;
    }

    private static void edge(InputConstants.Key key, int action) {
        boolean press = action == GLFW.GLFW_PRESS;
        if (!press && action != GLFW.GLFW_RELEASE) return; // Ignore native repeat, not just repeated ticks.
        Minecraft mc = Minecraft.getInstance();
        GreyboxItem item = controlledItem(mc);
        if (item == null || !boundToHeld(mc, item)) {
            clearInspection();
            return;
        }
        if (mc.options.keyAttack.isActiveAndMatches(key)) {
            clearInspection();
            if (press) enqueue(GreyboxInput.PRIMARY_DOWN);
            else if (item.profileCode() == GreyboxItem.Profile.CHARGE.ordinal()) enqueue(GreyboxInput.PRIMARY_UP);
        } else if (mc.options.keyUse.isActiveAndMatches(key) || !idleManual(mc, item)
                || !replenishBindingActive()) {
            clearInspection();
        } else if (REPLENISH.isActiveAndMatches(key)) {
            long now = Util.getMillis();
            if (press) {
                previewUntil = 0;
                INSPECTION.press(now);
            } else if (INSPECTION.release(now) && enqueue(GreyboxInput.REPLENISH)) {
                // Small, reversible preparation only. A rejected/late request never plays success.
                previewUntil = now + PREVIEW_GRACE_MILLIS;
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (GreyboxFeature.ENABLED && event.getNewScreen() != null) clearInspection();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        // An uncanceled hotbar scroll changes selection immediately; observe even an A-B-A between ticks.
        if (GreyboxFeature.ENABLED) clearInspection();
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (!GreyboxFeature.ENABLED || event.phase != TickEvent.Phase.END) return;
        ++clientTick;
        Minecraft mc = Minecraft.getInstance();
        if (level != mc.level) {
            reset(false);
            FrostspineHeldRenderer.clear();
            REMOTE.clear();
            TRACKED_ITEM.clear();
            level = mc.level;
            selection = null;
        }
        GreyboxItem item = controlledItem(mc);
        previousAim = aim;
        aim = Mth.clamp(aim + (item != null && mc.options.keyUse.isDown() ? .24F : -.31F), 0, 1);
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
        if (session == 0 && clientTick >= retryAt && clientTick >= stableFrom) {
            retryAt = clientTick + 10;
            FHNetwork.INSTANCE.sendToServer(GreyboxInput.bind(++request, slot, item.profileCode()));
        }
        if (session == 0 || boundStack == null || !boundStack.equals(currentId)) {
            clearInspection();
            EDGES.clear();
            return;
        }
        // The raw press/release edges own this gesture, not KeyMapping's independently
        // updated logical down flag. Clear only on an actual invalidation of this gesture.
        if (INSPECTION.isTracking() && (!idleManual(mc, item) || !replenishBindingActive())) {
            clearInspection();
        }
        boolean charge = item.profileCode() == GreyboxItem.Profile.CHARGE.ordinal();
        while (!EDGES.isEmpty()) {
            int op = EDGES.removeFirst();
            FHNetwork.INSTANCE.sendToServer(GreyboxInput.action(op, session, ++sequence));
            if (charge && op == GreyboxInput.PRIMARY_DOWN) chargingKeySent = true;
            if (op == GreyboxInput.PRIMARY_UP) chargingKeySent = false;
        }
        if (chargingKeySent && !mc.options.keyAttack.isDown()) {
            // Focus/modifier loss without a real key-release is an abort, never a release-to-fire.
            reset(true);
            retryAt = clientTick + 1;
        }
    }

    private static void reset(boolean sendCancel) {
        if (sendCancel && session != 0) {
            FHNetwork.INSTANCE.sendToServer(GreyboxInput.action(GreyboxInput.CANCEL, session, ++sequence));
        }
        ++request;
        session = 0;
        sequence = 0;
        boundStack = null;
        seenStack = null;
        lastLocalStack = null;
        OWN.update(0, Phase.UNBOUND, 0, clientTick, false);
        casingSession = 0;
        clearInspection();
        chargingKeySent = false;
        EDGES.clear();
    }

    public static void accept(GreyboxDisplay message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || message.phase() < 0 || message.phase() >= PHASES.length) return;
        boolean own = mc.player.getId() == message.actorId();
        Phase next = PHASES[message.phase()];
        if (message.kind() == GreyboxDisplay.SHOT && message.end() != null
                && mc.level.getEntity(message.actorId()) != null && message.result() != 2
                && mc.level.hasChunkAt(net.minecraft.core.BlockPos.containing(message.end()))) {
            // A stationary event cue only, never a traveling or gameplay entity.
            mc.level.addParticle(ParticleTypes.END_ROD, message.end().x, message.end().y, message.end().z, 0, .02, 0);
        }
        if (own) {
            if (message.kind() == GreyboxDisplay.BOUND) {
                if (message.request() != request || controlledItem(mc) != selection || selection == null
                        || mc.player.getInventory().selected != slot || message.stackId() == null) return;
                if (session != message.session()) {
                    sequence = 0;
                    clearInspection();
                }
                session = message.session();
                boundStack = message.stackId();
            } else if (message.session() != session || session == 0) {
                return;
            }
            if (next == Phase.UNBOUND) {
                reset(false);
                retryAt = clientTick + 1;
                return;
            }
            boolean refillComplete = message.kind() == GreyboxDisplay.STATE
                    && OWN.phase() == Phase.REPLENISHING && (next == Phase.READY || next == Phase.NEEDS_CYCLE);
            boolean cycleComplete = GreyboxMotion.completedCycle(OWN.phase(), next, message.kind());
            applyCue(OWN, message, next);
            if (!OWN.isIdle()) clearInspection();
            if (cycleComplete) {
                casingSession = session;
                casingStart = clientTick;
            }
            if (refillComplete || cycleComplete) {
                // One cue on an existing authoritative edge, never the pose, preview, or key.
                mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(),
                        SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, .32F, cycleComplete ? .66F : .92F, false);
            }
        } else if (message.kind() != GreyboxDisplay.BOUND
                && mc.level.getEntity(message.actorId()) instanceof net.minecraft.world.entity.LivingEntity actor) {
            UUID prior = TRACKED_ITEM.get(message.actorId());
            Playback priorMotion = prior == null ? null : REMOTE.get(prior);
            if (priorMotion != null && priorMotion.session() > message.session()) return;
            if (next == Phase.UNBOUND) {
                REMOTE.remove(prior);
                TRACKED_ITEM.remove(message.actorId());
                return;
            }
            UUID id = GreyboxItem.identity(actor.getMainHandItem());
            if (id == null) return;
            if (prior != null && !prior.equals(id)) REMOTE.remove(prior);
            TRACKED_ITEM.put(message.actorId(), id);
            Playback remote = REMOTE.get(id);
            if (remote == null) {
                remote = new Playback();
                REMOTE.put(id, remote);
            }
            applyCue(remote, message, next);
        }
    }

    private static void applyCue(Playback motion, GreyboxDisplay message, Phase phase) {
        motion.update(message.session(), phase, message.ticks(), clientTick, message.kind() == GreyboxDisplay.STATE);
        if (message.kind() == GreyboxDisplay.SHOT || message.kind() == GreyboxDisplay.REFUSED) {
            motion.flash(clientTick, message.kind() == GreyboxDisplay.REFUSED);
        }
    }

    @Nullable
    static GreyboxMotion.Pose heldPose(ItemStack stack, ItemDisplayContext display, float partialTick, boolean hasSupply) {
        if (!display.firstPerson() && display != ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                && display != ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) return null;
        UUID identity = GreyboxItem.identity(stack);
        if (identity == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && identity.equals(boundStack)) {
            return OWN.isBound() ? OWN.sample(clientTick, partialTick, hasSupply) : null;
        }
        Playback motion = REMOTE.get(identity);
        return motion == null ? null : motion.sample(clientTick, partialTick, hasSupply);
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

    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Post event) {
        if (!GreyboxFeature.ENABLED || !INSPECTION.isTracking()) return;
        Minecraft mc = Minecraft.getInstance();
        ItemStack stack = inspectionStack(mc, Util.getMillis());
        if (stack == null || mc.options.hideGui || !(stack.getItem() instanceof GreyboxItem item)) return;
        var graphics = event.getGuiGraphics();
        graphics.drawCenteredString(mc.font, Integer.toString(item.units(stack)),
                graphics.guiWidth() / 2, graphics.guiHeight() / 2 + 18, 0xFFFFFFFF);
    }

    static float inspectionWeight(ItemStack stack) {
        if (!INSPECTION.isTracking()) return 0;
        long now = Util.getMillis();
        return stack == inspectionStack(Minecraft.getInstance(), now) ? INSPECTION.poseWeight(now) : 0;
    }

    /** One short, owner-only visual; not an entity, a packet, or a change to the inventory. */
    static float casingProgress(ItemStack displayed, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (casingSession == 0 || casingSession != session || mc.player == null
                || displayed != mc.player.getMainHandItem()) return -1;
        float progress = (clientTick - casingStart + partialTick) / CASE_TICKS;
        if (progress >= 1) {
            casingSession = 0;
            return -1;
        }
        return Mth.clamp(progress, 0, 1);
    }

    static double frostspineClock(float partialTick) {
        return clientTick + (double) partialTick;
    }

    /** Chooses a visual-only time source. No render frame can start or resolve a gameplay action. */
    static FrostspinePose.Pose frostspinePose(ItemStack stack, float partialTick, FrostspinePose.Mixer mixer) {
        Minecraft mc = Minecraft.getInstance();
        GreyboxItem item = controlledItem(mc);
        boolean current = item != null && stack == mc.player.getMainHandItem();
        Cue cue = Cue.REST;
        float progress = 0;
        if (current) {
            // The end-of-tick observation already read the real item's UUID; don't construct it per frame.
            boolean ownsPlayback = level == mc.level && selection == item && session != 0 && boundStack != null
                    && boundStack.equals(seenStack) && slot == mc.player.getInventory().selected;
            if (ownsPlayback) {
                Phase phase = OWN.phase();
                float flash = OWN.flashWeight(clientTick, partialTick);
                if (phase == Phase.REPLENISHING || phase == Phase.CYCLING) {
                    cue = phase == Phase.REPLENISHING ? Cue.REFILL : Cue.CYCLE;
                    progress = OWN.progress(clientTick, partialTick);
                } else if (flash > 0) {
                    cue = OWN.didRefuse() ? Cue.REFUSED : Cue.ACCEPTED;
                    progress = 1 - flash;
                } else if ((INSPECTION.isTracking() || previewUntil != 0) && idleManual(mc, item)) {
                    long now = Util.getMillis();
                    boolean tracking = INSPECTION.isTracking() && replenishBindingActive();
                    if (tracking && INSPECTION.isInspecting(now)) {
                        cue = Cue.INSPECT;
                        progress = INSPECTION.poseWeight(now);
                    } else if (tracking || now < previewUntil) {
                        cue = Cue.PREPARE;
                        progress = tracking ? INSPECTION.prepareProgress(now) : .55F;
                    }
                    if (previewUntil != 0 && now >= previewUntil) previewUntil = 0;
                }
                if (cue == Cue.REST && phase == Phase.NEEDS_CYCLE) cue = Cue.NEEDS_CYCLE;
            }
            float aimProgress = aimWeight(partialTick);
            if ((cue == Cue.REST || cue == Cue.NEEDS_CYCLE) && aimProgress > .001F) {
                cue = Cue.AIM;
                progress = aimProgress;
            }
        }
        return mixer.sample(FrostspineClips.current(), cue, progress, frostspineClock(partialTick));
    }

    static float aimWeight(float partialTick) {
        return Mth.lerp(partialTick, previousAim, aim);
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (GreyboxFeature.ENABLED && event.getLevel() == level
                && event.getEntity() instanceof net.minecraft.world.entity.LivingEntity actor) {
            REMOTE.remove(TRACKED_ITEM.remove(actor.getId()));
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (!GreyboxFeature.ENABLED) return;
        reset(false);
        FrostspineHeldRenderer.clear();
        REMOTE.clear();
        TRACKED_ITEM.clear();
        aim = previousAim = 0;
        level = null;
        selection = null;
        slot = -1;
    }
}
