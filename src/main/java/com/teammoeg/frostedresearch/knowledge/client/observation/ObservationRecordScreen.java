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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.client.observation;

import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.PrimaryLayer;
import com.teammoeg.chorda.client.cui.screenadapter.CUIScreenWrapper;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation;
import com.teammoeg.frostedresearch.knowledge.client.ui.*;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationActionPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.*;

import static com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation.t;
import static com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme.*;

/**
 * 野外观察标本卡弹窗：沿用寒冬学者手账的皮革黄铜装订、黄铜标本框、倾斜类型印章与稿纸详情区。
 * <p>
 * Pocket field-note specimen folio using the Winter Scholar's Ledger theme.
 */
public final class ObservationRecordScreen extends CUIScreenWrapper {
    public ObservationRecordScreen(Observation observation) {
        this(observation, () -> Minecraft.getInstance().setScreen(null));
    }

    public ObservationRecordScreen(Observation observation, Runnable close) {
        super(new NoteLayer(observation, close));
    }

    public void rejected(String reason) {
        ((NoteLayer) getPrimaryLayer()).rejected(reason);
    }

    @Override
    public void onClose() {
        ((NoteLayer) getPrimaryLayer()).discard();
    }

    private static final class NoteLayer extends PrimaryLayer {
        private final Observation observation;
        private final ItemStack icon;
        private final Component title;
        private final Component subtypeBadge;
        private final JournalText text;
        private final Runnable close;
        private JournalButton keep;
        private Component status = Component.empty();
        private boolean expanded, waiting;
        private FormattedCharSequence heading = FormattedCharSequence.EMPTY;

        NoteLayer(Observation observation, Runnable close) {
            this.observation = observation;
            this.close = close;
            title = ObservationPresentation.title(observation);
            icon = KnowledgePresentation.icon(KnowledgeElement.observation(observation));
            subtypeBadge = KnowledgePresentation.subtype(observation.type().name());
            text = new JournalText(this);
            setTheme(INSTANCE);
        }

        @Override
        public boolean onInit() {
            var window = Minecraft.getInstance().getWindow();
            setSize(Math.min(352, window.getGuiScaledWidth() - 24), Math.min(252, window.getGuiScaledHeight() - 24));
            return super.onInit();
        }

        @Override
        public void addChildUIElements() {
            int w = getWidth(), h = getHeight();
            heading = JournalDraw.clip(getFont(), title, Math.max(40, w - 120));

            int toggleW = Math.min(108, w - 36);
            JournalButton detail = new JournalButton(this, t(expanded ? "details.hide" : "details.show"), true, () -> {
                expanded = !expanded;
                refresh();
            });
            detail.style(JournalButton.Style.PAPER);
            detail.setPosAndSize(w - 18 - toggleW, 56, toggleW, 15);
            add(detail);

            text.setPosAndSize(18, 75, w - 36, Math.max(24, h - 118));
            text.ruled(true);
            List<Component> lines = new ArrayList<>(ObservationPresentation.summary(observation));
            if (expanded) lines.addAll(ObservationPresentation.details(observation));
            text.text(lines);
            add(text);

            int half = (w - 42) / 2;
            keep = new JournalButton(this, t("observation.keep"), false, () -> {
                waiting = true;
                keep.setEnabled(false);
                FRNetwork.INSTANCE.sendToServer(new ObservationActionPacket(ObservationActionPacket.Action.ACCEPT));
            });
            keep.icon(JournalIcons.EMBLEM_OBSERVATION, 11);
            keep.setPosAndSize(18, h - 35, half, 20);
            keep.setEnabled(!waiting);
            add(keep);

            JournalButton discard = new JournalButton(this, t("observation.discard"), true, this::discard);
            discard.style(JournalButton.Style.PAPER);
            discard.setPosAndSize(18 + half + 6, h - 35, w - 36 - half - 6, 20);
            add(discard);
        }

        @Override
        public void alignWidgets() {
        }

        void rejected(String reason) {
            waiting = false;
            status = KnowledgePresentation.status(reason);
            if (keep != null) keep.setEnabled(true);
        }

        void discard() {
            FRNetwork.INSTANCE.sendToServer(new ObservationActionPacket(ObservationActionPacket.Action.DISCARD));
            close.run();
        }

        @Override
        public void back() {
            discard();
        }

        @Override
        public boolean onCloseQuery() {
            return false;
        }

        @Override
        public Screen getPrevScreen() {
            return null;
        }

        @Override
        public boolean onKeyPressed(int key, int scan, int modifiers) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                discard();
                return true;
            }
            return super.onKeyPressed(key, scan, modifiers);
        }

        @Override
        public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
            drawPaper(g, x, y, w, h);
            // Brass specimen photo-mount with observed block/item/entity icon
            JournalDraw.specimenMount(g, x + 18, y + 17, 28, icon, icon.isEmpty() ? JournalIcons.EMBLEM_OBSERVATION : null);
            g.drawString(getFont(), t("observation.eyebrow"), x + 52, y + 19, ACCENT, false);
            g.drawString(getFont(), heading, x + 52, y + 32, INK, false);

            // Tilted archival stamp on top-right (subtype stamp normally, crimson rejection stamp if rejected)
            boolean hasErr = !status.getString().isBlank();
            JournalDraw.stamp(g, getFont(), hasErr ? status : subtypeBadge, x + w - 18, y + 18,
                    hasErr ? CRIMSON : BRASS_DARK, -3.5f);

            JournalDraw.brassRule(g, x + 18, y + 50, w - 36);
            if (hasErr) {
                g.drawString(getFont(), JournalDraw.clip(getFont(), status, w - 36), x + 18, y + h - 46, CRIMSON, false);
            }
        }
    }
}
