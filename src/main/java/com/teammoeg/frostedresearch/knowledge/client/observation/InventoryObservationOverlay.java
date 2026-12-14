/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.client.observation;

import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalDraw;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalIcons;
import com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.item.MagnifyingGlassItem;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationActionPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;

/** Renders above the live container; replacing its Screen would close the menu and return the carried tool. */
@Mod.EventBusSubscriber(modid = FRMain.MODID, value = Dist.CLIENT)
public final class InventoryObservationOverlay {
    private static AbstractContainerScreen<?> host;
    private static ObservationRecordScreen record;
    private static int elapsed, duration;
    private static AbstractContainerScreen<?> rightCaptureHost;
    /**
     * 记录卡片吃掉的那次按下所在的界面与按键。按「留下记录」或「舍弃」时卡片在按下时就关闭，随后的松开仍要吃掉：
     * 生存模式下光标拿着放大镜，松开落到容器界面外会被原版当成丢出光标物品。
     * <p>
     * The screen and button of a press the record card consumed. The card closes on the press of keep or discard, and the
     * release must still be swallowed: in survival the magnifying glass is on the cursor, and a release outside the
     * container would make vanilla throw it.
     */
    private static AbstractContainerScreen<?> swallowedScreen;
    private static int swallowedButton = -1;

    private InventoryObservationOverlay() {
    }

    static void begin(AbstractContainerScreen<?> screen) {
        host = screen;
        elapsed = duration = 0;
    }

    static boolean isHost(AbstractContainerScreen<?> screen) {
        return host == screen;
    }

    static boolean hasRecord() {
        return record != null;
    }

    static void started(int ticks) {
        duration = ticks;
        elapsed = 0;
    }

    static void record(Observation observation) {
        record = new ObservationRecordScreen(observation, InventoryObservationOverlay::clear);
        Minecraft mc = Minecraft.getInstance();
        record.init(mc, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
    }

    static void rejected(String reason) {
        if (record != null) record.rejected(reason);
    }

    static void clear() {
        host = null;
        record = null;
        elapsed = duration = 0;
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isWindowActive() || mc.screen != rightCaptureHost) rightCaptureHost = null;
        if (mc.screen != swallowedScreen) {
            swallowedScreen = null;
            swallowedButton = -1;
        }
        if (host == null) return;
        if (mc.screen != host) {
            if (record != null) {
                FRNetwork.INSTANCE.sendToServer(new ObservationActionPacket(ObservationActionPacket.Action.DISCARD));
            }
            ObservationClient.cancelHeld();
            clear();
        } else if (record != null) {
            record.tick();
        } else if (duration > 0) {
            elapsed++;
        }
    }

    @SubscribeEvent
    public static void render(ScreenEvent.Render.Post event) {
        if (event.getScreen() != host) return;
        var graphics = event.getGuiGraphics();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 500);
        if (record != null) {
            if (record.width != host.width || record.height != host.height) {
                record.resize(Minecraft.getInstance(), host.width, host.height);
            }
            graphics.fill(0, 0, host.width, host.height, 0x880C1216);
            record.render(graphics, event.getMouseX(), event.getMouseY(), event.getPartialTick());
        } else if (duration > 0) {
            var font = Minecraft.getInstance().font;
            var hint = t("observation.hold", ObservationClient.inputHint());
            int cardW = Math.max(176, font.width(hint) + 34);
            int cardH = 30;
            int cx = (host.width - cardW) / 2;
            int cy = host.height - 42;
            float progress = Math.min(1f, (elapsed + event.getPartialTick()) / Math.max(1, duration));
            JournalIcons.COVER.draw(graphics, cx - 3, cy - 3, cardW + 6, cardH + 6);
            JournalIcons.PAGE_CARD.draw(graphics, cx, cy, cardW, cardH);
            JournalIcons.EMBLEM_OBSERVATION.draw(graphics, cx + 6, cy + 4, 12, 12);
            graphics.drawString(font, hint, cx + 22, cy + 6, KnowledgeUiTheme.INK, false);
            JournalDraw.progressBar(graphics, cx + 6, cy + 19, cardW - 12, 7, progress, KnowledgeUiTheme.ACCENT, false);
        }
        graphics.pose().popPose();
    }

    @SubscribeEvent
    public static void mousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getScreen() == host && record != null) {
            swallowedScreen = host;
            swallowedButton = event.getButton();
            record.mouseClicked(event.getMouseX(), event.getMouseY(), event.getButton());
            event.setCanceled(true);
        } else if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT
                && event.getScreen() instanceof AbstractContainerScreen<?> screen
                && screen.getMenu().getCarried().getItem() instanceof MagnifyingGlassItem) {
            Slot slot = screen.getSlotUnderMouse();
            if (slot != null && slot.isActive() && ItemRetrieval.canObserve(slot.getItem())) {
                rightCaptureHost = screen;
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public static void mouseReleased(ScreenEvent.MouseButtonReleased.Pre event) {
        boolean swallowed = event.getScreen() == swallowedScreen && event.getButton() == swallowedButton;
        if (swallowed) {
            swallowedScreen = null;
            swallowedButton = -1;
        }
        if (event.getScreen() == host && record != null) {
            record.mouseReleased(event.getMouseX(), event.getMouseY(), event.getButton());
            event.setCanceled(true);
        } else if (swallowed) {
            // The record closed on this press: the release must not reach the container and throw the cursor item.
            event.setCanceled(true);
        }
        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && event.getScreen() == rightCaptureHost) {
            rightCaptureHost = null;
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void mouseDragged(ScreenEvent.MouseDragged.Pre event) {
        if (event.getScreen() == host && record != null) {
            record.mouseDragged(event.getMouseX(), event.getMouseY(), event.getMouseButton(), event.getDragX(), event.getDragY());
            event.setCanceled(true);
        } else if (event.getScreen() == rightCaptureHost && event.getMouseButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void mouseScrolled(ScreenEvent.MouseScrolled.Pre event) {
        if (event.getScreen() == host && record != null) {
            record.mouseScrolled(event.getMouseX(), event.getMouseY(), event.getScrollDelta());
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void keyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (event.getScreen() == host && record != null) {
            record.keyPressed(event.getKeyCode(), event.getScanCode(), event.getModifiers());
            event.setCanceled(true);
        } else if (event.getScreen() instanceof AbstractContainerScreen<?>
                && ObservationClient.OBSERVE.matches(event.getKeyCode(), event.getScanCode())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void keyReleased(ScreenEvent.KeyReleased.Pre event) {
        if (event.getScreen() == host && record != null) {
            record.keyReleased(event.getKeyCode(), event.getScanCode(), event.getModifiers());
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void typed(ScreenEvent.CharacterTyped.Pre event) {
        if (event.getScreen() == host && record != null) {
            record.charTyped(event.getCodePoint(), event.getModifiers());
            event.setCanceled(true);
        }
    }
}
