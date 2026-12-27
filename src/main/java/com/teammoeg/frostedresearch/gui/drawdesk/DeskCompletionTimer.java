package com.teammoeg.frostedresearch.gui.drawdesk;

import com.teammoeg.chorda.client.ClientUtils;
import com.teammoeg.chorda.client.cui.base.UILayer;
import com.teammoeg.frostedheart.content.health.energy.PlayerEnergy;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalButton;
import com.teammoeg.frostedresearch.knowledge.game.DeskCompletion;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.List;
import java.util.UUID;

/** Keeps the current paper's personal countdown and server-reported delegation across UI refreshes. */
final class DeskCompletionTimer {
    private final DrawDeskScreen desk;
    private final String run, task, round;
    final JournalButton button;
    private UUID request, townRequest;
    private boolean changingTown;
    private int remaining = -1, poll;
    private CompoundTag town;
    private DeskCompletion offer;
    private int points;

    DeskCompletionTimer(UILayer parent, DrawDeskScreen desk,
                        String run, String task, String round) {
        this.desk = desk;
        this.run = run;
        this.task = task;
        this.round = round;
        button = new JournalButton(parent, title(), false, () -> {
            if (remaining >= 0) request = send(Action.AUTO_CANCEL);
            else {
                if (poll == 0 && townRequest == null) queryTown();
                desk.choices.open(this);
            }
        });
        button.setEnabled(false);
    }

    static MutableComponent text(String key, Object... args) {
        return Component.translatable("gui.frostedresearch.auto." + key, args);
    }

    Component title() { return text(round.isEmpty() ? "start" : "round"); }

    private UUID send(Action action) {
        String expected = action == Action.AUTO_TOWN_START ? round : "";
        var packet = new KnowledgeWorkbenchActionPacket(desk.getTile().getBlockPos(), action, List.of(), run, expected, "", task);
        FRNetwork.INSTANCE.sendToServer(packet);
        return packet.requestId();
    }

    private void queryTown() {
        townRequest = send(Action.AUTO_TOWN_STATUS);
        poll = 40;
    }

    void spendEnergy() {
        if (canSpend()) request = send(Action.AUTO_START);
    }

    void changeDelegation(boolean cancel) {
        if (!canDelegate() || cancel != active()) return;
        changingTown = true;
        townRequest = send(cancel ? Action.AUTO_TOWN_CANCEL : Action.AUTO_TOWN_START);
        button.setEnabled(false);
    }

    /** Leaving cancels personal waiting only. The town works independently of this menu. */
    void cancel() {
        desk.choices.close(this);
        if (request != null || remaining >= 0) send(Action.AUTO_CANCEL);
        request = null;
        // A board can be hidden while a reply is in flight. Query the team again when it reopens.
        townRequest = null;
        changingTown = false;
        town = null;
        remaining = -1;
        poll = 0;
    }

    boolean receive(CompoundTag reply) {
        if (!reply.hasUUID("request")) return false;
        UUID id = reply.getUUID("request");
        if (id.equals(townRequest)) {
            townRequest = null;
            changingTown = false;
            town = reply.getCompound("town");
            poll = 40;
            return reply.getBoolean("done");
        }
        if (!id.equals(request)) return false;
        request = null;
        remaining = reply.contains("remaining") ? reply.getInt("remaining") : -1;
        if (reply.contains("shortfall"))
            ClientUtils.getPlayer().displayClientMessage(Component.translatable("gui.frostedresearch.auto.shortfall", reply.getInt("shortfall")), false);
        return reply.getBoolean("done");
    }

    void tick(DeskCompletion offer) {
        this.offer = offer;
        button.setVisible(offer != null);
        if (offer == null) {
            desk.choices.close(this);
            return;
        }
        if (remaining > 0) remaining--;
        if (remaining == 0 && request == null) request = send(Action.AUTO_FINISH);
        if (poll > 0) poll--;
        if (poll == 0 && townRequest == null && (town == null || active() || desk.choices.showing(this))) queryTown();
        points = PlayerEnergy.available(ClientUtils.getPlayer());
        button.setEnabled(request == null && !changingTown);
        button.label(remaining >= 0 ? text("cancel", (remaining + 19) / 20)
                : active() ? text("delegated", percent()) : title());
        button.tooltip(active() ? townTip() : energyTip());
    }

    boolean active() { return town != null && town.getBoolean("active"); }
    boolean canSpend() { return request == null && !changingTown && !active() && offer != null && points >= offer.cost; }
    boolean canDelegate() {
        return !changingTown && town != null && (active() || town.getBoolean("available") && !town.getBoolean("busy"));
    }

    private int percent() { return (int) Math.floor(100 * town.getDouble("progress")); }

    Component energyCost() { return text("cost", offer.cost, offer.seconds); }

    Component energyStatus() {
        if (active()) return text("cancel_first");
        if (points < offer.cost) return text("shortfall", offer.cost - points);
        return text("stay", points);
    }

    Component energyTip() {
        var tip = text("price", points, offer.cost, offer.seconds);
        if (points < offer.cost)
            tip.append(" · ").append(text("shortfall", offer.cost - points));
        return tip;
    }

    private static Component duration(long seconds) {
        if (seconds < 60) return text("seconds", seconds);
        return seconds % 60 == 0 ? text("minutes", seconds / 60) : text("minutes_seconds", seconds / 60, seconds % 60);
    }

    Component townTime() {
        if (town == null || !active() && !town.getBoolean("available")) return Component.empty();
        return text("time", duration((town.getInt("ticks") + 19L) / 20L));
    }

    /** Remaining staffed work time at the present rate, excluding breaks and future crew changes. */
    Component workTime() {
        int assigned = town == null ? 0 : town.getInt("assigned");
        if (assigned <= 0 || !"working".equals(town.getString("reason"))) return townTime();
        double work = (1 - town.getDouble("progress")) * town.getInt("ticks") * town.getInt("workers");
        return text("remaining", duration(Math.max(1, (long) Math.ceil(work / (20.0 * assigned)))));
    }

    Component townCost() {
        if (town == null) return text("loading");
        if (!town.getBoolean("available") && !active()) return text("unavailable");
        int education = town.getInt("education");
        return education == 0 ? text("crew_any", town.getInt("workers"))
                : text("crew", town.getInt("workers"), Component.translatable("gui.frostedheart.town_manager.education_level." + education));
    }

    Component townStatus() {
        if (town == null) return Component.empty();
        if (!active()) {
            if (town.getBoolean("busy")) return text("busy");
            if (!town.getBoolean("available")) return Component.empty();
        }
        String reason = town.getString("reason");
        var status = reason.isEmpty() ? text("away") : text("reason." + reason);
        return active() ? text("working", town.getInt("assigned"), town.getInt("workers"), percent(), status) : status;
    }

    Component townHint() {
        if (active()) return text(town.getBoolean("local") ? "cancel_warning" : "elsewhere");
        if (town == null || !town.getBoolean("available") || town.getBoolean("busy")) return Component.empty();
        return text("slower");
    }

    Component townTip() {
        if (town == null || !active() && !town.getBoolean("available")) return townCost();
        return townCost().copy().append(" · ").append(townTime()).append("\n").append(townStatus());
    }
}
