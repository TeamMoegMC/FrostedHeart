package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.gui.drawdesk.DrawDeskContainer;
import com.teammoeg.frostedresearch.gui.drawdesk.game.*;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.link.LinkRule;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchReplyPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Per-player idea-link puzzles; no timer, offline work or persistent board. */
@Mod.EventBusSubscriber(modid = FRMain.MODID)
public final class KnowledgeLinkSessions {
    public record Session(UUID team, int menu, BlockPos desk, ResourceLocation rule, List<KnowledgeKey> keys,
            ResourceLocation output, String title, int missing, int numbers, ResearchGame game, InspirationLinks.Attempt attempt) {
        public Session { keys = List.copyOf(keys); desk = desk.immutable(); }
    }
    public record Update(String state, Session session) {
        public CompoundTag payload() {
            var tag = new CompoundTag();
            tag.putString("action", "LINK_GAME"); tag.putString("link_state", state);
            if (session != null) {
                tag.putInt("link_missing", session.missing); tag.putInt("link_numbers", session.numbers);
                tag.putString("link_title", session.title); tag.put("link_game", session.game.serialize());
            }
            return tag;
        }
    }
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    public static Optional<Session> session(UUID player) { return Optional.ofNullable(SESSIONS.get(player)); }

    /** Link-specific optional conditions override behavior conditions, including an explicit empty list. */
    public static int missingOptional(KnowledgeService service, LinkRule rule) {
        var optional = service.linkOptionalKnowledge(rule);
        return (int) optional.stream().filter(condition -> service.matchKnowledge(condition).isEmpty()).count();
    }
    public static int numbers(KnowledgeService service, LinkRule rule) {
        return Math.min(7, missingOptional(service, rule));
    }
    public static KnowledgeService.Status start(UUID player, int menu, BlockPos desk, KnowledgeService service,
            ResourceLocation rule, List<KnowledgeKey> keys) {
        return start(player, menu, desk, service, rule, keys, List.of());
    }
    /** Starts one player-owned game, reserving its singleton inputs and output type. */
    public static KnowledgeService.Status start(UUID player, int menu, BlockPos desk, KnowledgeService service,
            ResourceLocation rule, List<KnowledgeKey> keys, List<ResourceLocation> inspirations) {
        if (SESSIONS.containsKey(player)) return KnowledgeService.Status.ACTIVE;
        var definition = com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions.current().links().get(rule);
        if (definition != null && !definition.manualOnly() && inspirations.isEmpty() && service.matchLink(rule, keys).isPresent()) {
            var existing = service.query(KnowledgeKey.idea(definition.output()));
            if (existing.inArchive()) return KnowledgeService.Status.ALREADY_OWNED;
            if (existing.inInbox()) return KnowledgeService.Status.ALREADY_RECEIVED;
        }
        var match = InspirationLinks.match(service, rule, keys, inspirations, null).orElse(null);
        if (match == null) return KnowledgeService.Status.NO_MATCH;
        var attempt = InspirationLinks.begin(service, match).orElse(null);
        if (attempt == null) return KnowledgeService.Status.NO_MATCH;
        int missing = missingOptional(service, match.rule()), numbers = Math.min(7, missing);
        var game = new ResearchGame(); int level = GenerateInfo.levelForNumbers(numbers);
        try { game.init(GenerateInfo.all[level], new Random()); game.setLvl(level); }
        catch (RuntimeException invalid) { InspirationLinks.refund(attempt); throw invalid; }
        SESSIONS.put(player, new Session(service.teamId(), menu, desk, rule, match.knowledge(), match.rule().output(),
                InspirationLinks.title(match.rule()), missing, numbers, game, attempt));
        return KnowledgeService.Status.SUCCESS;
    }
    public static boolean cancel(UUID player) {
        var session = SESSIONS.remove(player);
        if (session != null) InspirationLinks.refund(session.attempt);
        return session != null;
    }
    public static Update check(UUID player, KnowledgeService service) {
        Session session = SESSIONS.get(player);
        if (session == null) return new Update("idle", null);
        if (!InspirationLinks.valid(session.attempt, service)) {
            cancel(player); return new Update("cancelled", null);
        }
        return new Update("running", session);
    }
    public static Update play(UUID player, KnowledgeService service, CardPos first, CardPos second) {
        return play(player, service, first, second, false);
    }
    private static Update play(UUID player, KnowledgeService service, CardPos first, CardPos second, boolean cheat) {
        Update update = check(player, service);
        if (update.session == null) return update;
        Session session = update.session;
        if (first == null || !first.isWithinBoard() || second != null && !second.isWithinBoard()) return update;
        if (cheat && second == null && ResearchGame.FINAL_CARD.equals(first)) session.game.forceWin();
        else session.game.tryCombine(first, second);
        if (!session.game.isFinished()) {
            if (!session.game.hasAvailableMove()) {
                SESSIONS.remove(player); InspirationLinks.finish(session.attempt, false, false);
                return new Update("failed", null);
            }
            return update;
        }
        SESSIONS.remove(player);
        boolean completed;
        if (session.attempt.match().rule().manualOnly()) completed = InspirationLinks.finish(session.attempt, true, false);
        else {
            InspirationLinks.refund(session.attempt);
            service.link(session.rule, session.keys);
            var output = service.query(KnowledgeKey.idea(session.output));
            completed = output.inArchive() || output.inInbox();
        }
        return new Update(completed ? "completed" : "cancelled", null);
    }
    public static Update reset(UUID player, KnowledgeService service) {
        Update update = check(player, service);
        if (update.session == null) return update;
        Session session = update.session;
        SESSIONS.remove(player);
        InspirationLinks.finish(session.attempt, false, false);
        var started = start(player, session.menu, session.desk, service, session.rule, session.keys, session.attempt.match().inspirations());
        return started == KnowledgeService.Status.SUCCESS ? check(player, service) : new Update("failed", null);
    }
    /** Reuses the existing desk card-operation packet; legacy boards and paper/ink stay independent. */
    public static void handleDeskOperation(ServerPlayer player, BlockPos desk, int operation, CardPos first, CardPos second) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null) { send(player, new Update("idle", null)); return; }
        if (session.menu != player.containerMenu.containerId || !session.desk.equals(desk)) {
            cancel(player.getUUID()); send(player, new Update("cancelled", null)); return;
        }
        var service = KnowledgeService.forPlayer(player);
        Update update = operation == 0 ? reset(player.getUUID(), service)
                : play(player.getUUID(), service, first, second, player.hasPermissions(2));
        send(player, update);
        if (update.state.equals("completed"))
            player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("knowledge.frostedresearch.link.completed"));
    }
    public static void send(ServerPlayer player, Update update) {
        FRNetwork.INSTANCE.sendPlayer(player, new KnowledgeWorkbenchReplyPacket(update.payload()));
    }
    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        Session session = SESSIONS.get(player.getUUID()); if (session == null) return;
        if (!(player.containerMenu instanceof DrawDeskContainer desk) || desk.containerId != session.menu
                || !desk.getBlock().getBlockPos().equals(session.desk) || !desk.stillValid(player)) {
            cancel(player.getUUID()); send(player, new Update("cancelled", null)); return;
        }
        if (player.level().getGameTime() % 20 == 0) {
            Update update = check(player.getUUID(), KnowledgeService.forPlayer(player));
            if (!update.state.equals("running")) send(player, update);
        }
    }
    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { cancel(event.getEntity().getUUID()); }
    public static void clear() { List.copyOf(SESSIONS.keySet()).forEach(KnowledgeLinkSessions::cancel); }
}
