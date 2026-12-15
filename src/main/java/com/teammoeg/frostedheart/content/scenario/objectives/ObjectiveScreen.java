package com.teammoeg.frostedheart.content.scenario.objectives;

import java.util.List;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.bootstrap.client.FHKeyMappings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client journal and tracked tasks. The server owns visibility, outcomes and tracking. */
@Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT)
public final class ObjectiveScreen extends Screen {
    private static final int GOLD = 0xffffce83, PAPER = 0xffe9ece4, CYAN = 0xff8adbd6;
    private static CompoundTag data = new CompoundTag();
    private static boolean received;
    private String selected = "";
    private boolean archive;
    private int scroll, detail, maxDetail;
    private int left, top, right, bottom, divider;

    private static Component tr(String key) { return Component.translatable("objectives.frostedheart." + key); }
    private ObjectiveScreen() { super(tr("title")); }
    public static void open() { Minecraft.getInstance().setScreen(new ObjectiveScreen()); }
    public static void install(CompoundTag next) {
        var player = Minecraft.getInstance().player;
        if (received && player != null) for (String id : next.getAllKeys()) {
            var old = data.getCompound(id);
            var row = next.getCompound(id);
            if (!data.contains(id) || !old.getString("stage").equals(row.getString("stage"))
                    || !old.getString("status").equals(row.getString("status")))
                player.displayClientMessage(tr(row.getString("status")).copy().append(" · " + row.getString("name")), true);
        }
        data = next;
        received = true;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        data = new CompoundTag();
        received = false;
    }

    private static String line(CompoundTag goal) {
        String name = goal.getString("name");
        if (name.isBlank()) name = tr(goal.getString("type")).getString() + " " + goal.getString("target");
        return (goal.getBoolean("done") ? "✓ " : "") + name + "  " + goal.getString("progress");
    }

    @SubscribeEvent public static void hud(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || mc.options.hideGui) return;
        var g = event.getGuiGraphics();
        int y = 12, x = g.guiWidth() - 150;
        for (String id : data.getAllKeys()) {
            var row = data.getCompound(id);
            if (!row.getBoolean("tracked")) continue;
            String text = row.getString("stage");
            for (Tag tag : row.getList("lines", Tag.TAG_COMPOUND)) {
                var goal = (CompoundTag)tag;
                if (!goal.getBoolean("done")) { text = line(goal); break; }
            }
            g.fill(x, y, x + 144, y + 28, 0xb013202b);
            g.fill(x, y, x + 2, y + 28, GOLD);
            g.drawString(mc.font, mc.font.plainSubstrByWidth(row.getString("name"), 132), x + 6, y + 4, GOLD);
            g.drawString(mc.font, mc.font.plainSubstrByWidth(text, 132), x + 6, y + 16, PAPER);
            y += 31;
        }
    }

    @Override protected void init() {
        left = Math.max(6, (width - 430) / 2);
        top = Math.max(6, (height - 270) / 2);
        right = width - left;
        bottom = height - top;
        divider = left + (right - left) * 2 / 5;
    }

    private List<String> entries() {
        return data.getAllKeys().stream().filter(id -> data.getCompound(id).getBoolean("archived") == archive).sorted().toList();
    }
    private int capacity() { return (bottom - top - 32) / 27; }
    private boolean ended(CompoundTag row) {
        return row.getString("status").equals("completed") || row.getString("status").equals("failed");
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        g.fill(left - 1, top - 1, right + 1, bottom + 1, 0xff647681);
        g.fill(left, top, right, bottom, 0xff12212c);
        g.fill(left, top, right, top + 24, 0xff293d4b);
        g.fill(divider, top + 24, divider + 1, bottom, 0xff465965);
        g.drawString(font, title, left + 10, top + 8, GOLD);
        g.drawString(font, tr(archive ? "back" : "archives"), right - 82, top + 8, CYAN);
        g.drawString(font, "×", right - 14, top + 8, PAPER);
        List<String> ids = entries();
        if (ids.isEmpty()) {
            g.drawCenteredString(font, tr("empty"), width / 2, height / 2, PAPER);
            return;
        }
        if (!ids.contains(selected)) { selected = ids.get(0); detail = 0; }
        scroll = Mth.clamp(scroll, 0, Math.max(0, ids.size() - capacity()));
        for (int i = 0; i < capacity() && i + scroll < ids.size(); i++) {
            String id = ids.get(i + scroll);
            var row = data.getCompound(id);
            int y = top + 28 + i * 27;
            boolean focus = id.equals(selected);
            if (focus || mx >= left && mx < divider && my >= y && my < y + 26)
                g.fill(left + 3, y, divider - 3, y + 26, focus ? 0xff34515e : 0xff263944);
            if (focus) g.fill(left + 3, y, left + 5, y + 26, GOLD);
            icon(g, row, left + 8, y + 5);
            g.drawString(font, font.plainSubstrByWidth(row.getString("name"), divider - left - 34), left + 28, y + 3, PAPER);
            String status = (row.getBoolean("tracked") ? "◆ " : "") + tr(row.getString("status")).getString();
            g.drawString(font, font.plainSubstrByWidth(status, divider - left - 34), left + 28, y + 15, CYAN);
        }
        var row = data.getCompound(selected);
        int x = divider + 10, w = right - x - 9;
        int y = top + 34 - detail;
        g.enableScissor(divider + 1, top + 27, right, bottom - 29);
        y = wrap(g, row.getString("name"), x, y, w, GOLD);
        y = wrap(g, row.getString("category"), x, y, w, CYAN);
        y = wrap(g, row.getString("description"), x, y + 4, w, PAPER);
        if (!row.getString("hint").isBlank()) {
            y += 5;
            var notes = font.split(Component.literal(row.getString("hint")), w - 14);
            g.fill(x, y, x + w, y + 19 + notes.size() * 12, 0xff223b45);
            g.fill(x, y, x + 2, y + 19 + notes.size() * 12, CYAN);
            g.drawString(font, tr("hint"), x + 7, y + 5, CYAN);
            y += 18;
            for (var note : notes) {
                g.drawString(font, note, x + 7, y, PAPER, false);
                y += 12;
            }
        }
        y = wrap(g, row.getString("stage"), x, y + 9, w, GOLD);
        y = wrap(g, tr("conditions").getString(), x, y + 5, w, CYAN);
        y = conditions(g, row.getList("lines", Tag.TAG_COMPOUND), x, y, w);
        g.disableScissor();
        maxDetail = Math.max(0, y + detail - bottom + 34);
        detail = Math.min(detail, maxDetail);
        g.fill(x, bottom - 25, right - 9, bottom - 5, 0xff355563);
        String action = ended(row) ? archive ? "restore" : "archive" : row.getBoolean("tracked") ? "untrack" : "track";
        g.drawCenteredString(font, tr(action), x + w / 2, bottom - 19, PAPER);
    }

    private void icon(GuiGraphics g, CompoundTag entry, int x, int y) {
        var id = ResourceLocation.tryParse(entry.getString("icon"));
        var item = id == null ? net.minecraft.world.item.Items.BOOK : BuiltInRegistries.ITEM.get(id);
        if (item == net.minecraft.world.item.Items.AIR) item = net.minecraft.world.item.Items.BOOK;
        g.renderItem(item.getDefaultInstance(), x, y);
    }

    private int conditions(GuiGraphics g, ListTag list, int x, int y, int w) {
        for (Tag tag : list) {
            var goal = (CompoundTag) tag;
            boolean done = goal.getBoolean("done");
            g.fill(x, y + 2, x + 19, y + 21, done ? 0xff315850 : 0xff293d4b);
            icon(g, goal, x + 2, y + 3);
            y = Math.max(y + 23, wrap(g, line(goal), x + 24, y + 6, w - 24, done ? CYAN : PAPER));
            int indent = w > 100 ? 12 : 0;
            y = conditions(g, goal.getList("children", Tag.TAG_COMPOUND), x + indent, y, w - indent);
        }
        return y;
    }

    private int wrap(GuiGraphics g, String value, int x, int y, int width, int color) {
        if (!value.isBlank()) for (var line : font.split(Component.literal(value), width)) {
            g.drawString(font, line, x, y, color, false);
            y += 12;
        }
        return y;
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button != 0 || x < left || x >= right || y < top || y >= bottom) return false;
        if (y < top + 24) {
            if (x >= right - 20) onClose();
            else if (x >= right - 86) { archive = !archive; scroll = detail = 0; }
        } else if (x < divider && y >= top + 28) {
            int index = (int)(y - top - 28) / 27;
            var ids = entries();
            if (index < capacity() && scroll + index < ids.size()) { selected = ids.get(scroll + index); detail = 0; }
        } else if (x >= divider + 10 && x < right - 9 && y >= bottom - 25 && y < bottom - 5 && entries().contains(selected)) {
            FHNetwork.INSTANCE.sendToServer(new ObjectivePackets.Action(selected, ended(data.getCompound(selected)) ? "archive" : "track"));
        }
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double delta) {
        if (x < divider) scroll -= (int)Math.signum(delta);
        else detail = Mth.clamp(detail - (int)Math.signum(delta) * 12, 0, maxDetail);
        return true;
    }
    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (FHKeyMappings.objectives.get().matches(key, scan)) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }
    @Override public boolean isPauseScreen() { return false; }
}
