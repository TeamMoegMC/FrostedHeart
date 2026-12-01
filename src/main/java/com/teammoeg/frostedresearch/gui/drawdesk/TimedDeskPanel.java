package com.teammoeg.frostedresearch.gui.drawdesk;

import com.teammoeg.chorda.client.ClientUtils;
import com.teammoeg.frostedheart.content.health.energy.PlayerEnergy;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalButton;
import com.teammoeg.frostedresearch.knowledge.game.DeskCompletion;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

/** Shared optional timed completion on an open puzzle, mirror board or drawing sheet. */
abstract class TimedDeskPanel extends DeskMinigamePanel {
    protected final DrawDeskScreen desk;
    protected final String run, task;
    protected final Component title;
    protected boolean done;
    private JournalButton auto;
    private UUID request;
    private int remaining = -1;

    TimedDeskPanel(DrawDeskLayer parent, DrawDeskScreen desk, String run, String task, Component title) {
        super(parent);
        this.desk = desk;
        this.run = run;
        this.task = task;
        this.title = title;
    }

    @Override public Component projectTitle() { return title; }

    /** Available only once the server has opened the actual task paper. */
    protected abstract DeskCompletion offer();

    protected void addAutoButton(int x, int y, int w, int h) {
        auto = new JournalButton(this, label(), false,
                () -> sendAuto(remaining >= 0 ? Action.AUTO_CANCEL : Action.AUTO_START));
        auto.setPosAndSize(x, y, w, h);
        auto.setEnabled(false);
        add(auto);
    }

    private Component label() {
        return remaining < 0 ? Component.translatable("gui.frostedresearch.auto.start")
                : Component.translatable("gui.frostedresearch.auto.cancel", (remaining + 19) / 20);
    }

    private void sendAuto(Action action) {
        var packet = new KnowledgeWorkbenchActionPacket(desk.getTile().getBlockPos(), action, List.of(), run, "", "", task);
        request = packet.requestId();
        FRNetwork.INSTANCE.sendToServer(packet);
    }

    @Override public void flushPending() {
        if (request != null || remaining >= 0) sendAuto(Action.AUTO_CANCEL);
    }

    void receiveAuto(CompoundTag reply) {
        if (!reply.hasUUID("request") || !reply.getUUID("request").equals(request)) return;
        request = null;
        remaining = reply.contains("remaining") ? reply.getInt("remaining") : -1;
        if (reply.contains("shortfall"))
            ClientUtils.getPlayer().displayClientMessage(Component.translatable("gui.frostedresearch.auto.shortfall", reply.getInt("shortfall")), false);
        if (reply.getBoolean("done")) {
            done = true;
            start();
        }
    }

    @Override public void tick() {
        super.tick();
        if (auto == null) return;
        if (remaining > 0) remaining--;
        if (remaining == 0 && request == null && !done) sendAuto(Action.AUTO_FINISH);
        var offer = offer();
        auto.setVisible(offer != null && !done);
        if (offer == null || done) return;
        int points = PlayerEnergy.available(ClientUtils.getPlayer());
        auto.setEnabled(request == null && (remaining >= 0 || points >= offer.cost));
        auto.label(label());
        var tip = Component.translatable("gui.frostedresearch.auto.price", points, offer.cost, offer.seconds);
        if (points < offer.cost)
            tip.append(" · ").append(Component.translatable("gui.frostedresearch.auto.shortfall", offer.cost - points));
        auto.tooltip(tip);
    }
}
