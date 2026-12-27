/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.item.townmanager;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.HidesSidebarButtons;
import com.teammoeg.chorda.client.cui.base.PrimaryLayer;
import com.teammoeg.chorda.client.cui.screenadapter.CUIScreenWrapper;
import com.teammoeg.frostedheart.content.town.client.board.BoardDraw;
import com.teammoeg.frostedheart.content.town.client.board.HitArea;
import com.teammoeg.frostedheart.content.town.client.board.NoticeBoardTheme;
import com.teammoeg.frostedheart.content.town.network.TownSealReviewPacket;
import com.teammoeg.frostedheart.content.town.network.TownSealReviewPacket.Entry;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;

/** Administrator previews. Each decision names the exact proposal shown beside the public seal. */
public final class TownSealReviewScreen extends PrimaryLayer implements HidesSidebarButtons {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    private TownSealReviewPacket review;

    private TownSealReviewScreen(TownSealReviewPacket review) {
        this.review = review;
        setTheme(NoticeBoardTheme.INSTANCE);
        setSize(310, 224);
    }

    /** Page changes reuse the open screen so Esc always exits the review. */
    public static void open(TownSealReviewPacket review) {
        if (Minecraft.getInstance().screen instanceof CUIScreenWrapper wrapper
                && wrapper.getPrimaryLayer() instanceof TownSealReviewScreen screen) {
            screen.review = review;
            screen.refreshElements();
        } else {
            CUIScreenWrapper.open(new TownSealReviewScreen(review));
        }
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("commands.frostedheart.seal." + key, args);
    }

    @Override
    public void addChildUIElements() {
        int top = 25;
        for (var entry : review.entries()) {
            addRow(entry, top);
            top += 57;
        }
        if (review.page() > 1) button(10, 197, Component.literal("←"), () -> page(review.page() - 1));
        if (review.page() < review.pages()) button(248, 197, Component.literal("→"), () -> page(review.page() + 1));
    }

    private void page(int number) {
        String range = review.pendingOnly() ? "pending" : review.hours() == 0 ? "all" : "list " + review.hours() + " " + review.offsetHours();
        Minecraft.getInstance().player.connection.sendCommand("town seal " + range + " " + number);
    }

    private void decide(Entry entry, String action) {
        Minecraft.getInstance().player.connection.sendCommand("town seal " + action + " " + entry.teamId()
                + " " + entry.modifiedAt() + " " + review.page());
    }

    private void addRow(Entry entry, int top) {
        Component names = Component.literal(entry.teamName() + " / " + entry.townName());
        Component id = Component.literal(entry.teamId().toString());
        Component time = entry.modifiedAt() == 0 ? label("undated") : Component.literal(TIME.format(Instant.ofEpochMilli(entry.modifiedAt())));
        if (review.pendingOnly()) {
            add(new HitArea(this, 10, top, 290, 54).painter((g, x, y, w, h) -> {
                g.fill(x, y, x + w, y + h, 0x55FFF9E9);
                if (entry.pixels().isEmpty()) BoardDraw.nameSeal(g, entry.townName(), x + 9, y + 9, 36);
                else BoardDraw.pixelSeal(g, entry.pixels(), x + 3, y + 3, 48);
                g.fill(x + 54, y + 3, x + 55, y + 51, 0x405A3D25);
                BoardDraw.pixelSeal(g, entry.pending(), x + 58, y + 3, 48);
                BoardDraw.text(g, names, x + 114, y + 5, w - 118, NoticeBoardTheme.INK);
                BoardDraw.text(g, time, x + 114, y + 19, w - 118, NoticeBoardTheme.MUTED);
            }));
            add(new HitArea(this, 10, top, 54, 54).tooltip(List.of(label("public"))));
            add(new HitArea(this, 65, top, 54, 54).tooltip(List.of(label("candidate"))));
            add(new HitArea(this, 122, top, 174, 31).tooltip(List.of(names, id, time)));
            button(124, top + 32, label("approve"), () -> decide(entry, "approve"));
            button(184, top + 32, label("reject"), () -> decide(entry, "reject"));
            button(244, top + 32, label("clear"), () -> clear(entry)).tooltip(List.of(label("confirm")));
            return;
        }
        add(new HitArea(this, 10, top, 290, 54).painter((g, x, y, w, h) -> {
            g.fill(x, y, x + w, y + h, 0x55FFF9E9);
            if (entry.pixels().isEmpty()) BoardDraw.nameSeal(g, entry.townName(), x + 9, y + 9, 36);
            else BoardDraw.pixelSeal(g, entry.pixels(), x + 3, y + 3, 48);
            BoardDraw.text(g, names, x + 58, y + 7, w - 62, NoticeBoardTheme.INK);
            BoardDraw.text(g, id, x + 58, y + 22, w - 62, NoticeBoardTheme.MUTED);
            BoardDraw.text(g, time, x + 58, y + 37, w - 116, NoticeBoardTheme.RED_DARK);
            if (entry.pixels().isEmpty() && entry.pending().isEmpty())
                BoardDraw.textRight(g, label("default"), x + w - 6, y + 37, NoticeBoardTheme.MUTED);
        }));
        add(new HitArea(this, 10, top, 290, 31).tooltip(List.of(names, id, time)));
        if (!entry.pending().isEmpty()) button(184, top + 32, label("candidate"),
                () -> Minecraft.getInstance().player.connection.sendCommand("town seal pending"));
        if (!entry.pixels().isEmpty() || !entry.pending().isEmpty())
            button(244, top + 32, label("clear"), () -> clear(entry)).tooltip(List.of(label("confirm")));
    }

    private void clear(Entry entry) {
        Minecraft.getInstance().setScreen(new ChatScreen("/town seal clear " + entry.teamId()));
    }

    private HitArea button(int x, int y, Component text, Runnable action) {
        HitArea button = new HitArea(this, x, y, 52, 17);
        button.painter((g, left, top, w, h) -> {
            NoticeBoardTheme.INSTANCE.drawButton(g, left, top, w, h, button.isMouseOver(), true);
            BoardDraw.textCentered(g, text, left + w / 2, top + 5, NoticeBoardTheme.RED_DARK);
        }).onClick(action);
        add(button);
        return button;
    }

    @Override
    public void alignWidgets() {
        // Keep the three-row sheet the same size on the last page.
    }

    @Override
    public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        NoticeBoardTheme.INSTANCE.drawPanel(g, x, y, w, h);
        Component title = review.pendingOnly() ? label("review") : review.hours() == 0 ? label("all")
                : review.offsetHours() == 0 ? label("recent", review.hours())
                : label("range", (long) review.offsetHours() + review.hours(), review.offsetHours());
        if (review.pendingOnly() && !review.entries().isEmpty()) {
            BoardDraw.textCentered(g, label("public"), x + 37, y + 10, NoticeBoardTheme.MUTED);
            BoardDraw.textCentered(g, label("candidate"), x + 92, y + 10, NoticeBoardTheme.RED_DARK);
            BoardDraw.textCentered(g, title, x + 210, y + 10, NoticeBoardTheme.RED_DARK);
        } else BoardDraw.textCentered(g, title, x + w / 2, y + 10, NoticeBoardTheme.RED_DARK);
        if (review.entries().isEmpty())
            BoardDraw.textCentered(g, label("done"), x + w / 2, y + h / 2 - 4, NoticeBoardTheme.MUTED);
        BoardDraw.textCentered(g, Component.literal(review.page() + " / " + review.pages()), x + w / 2, y + 202, NoticeBoardTheme.INK);
    }
}
