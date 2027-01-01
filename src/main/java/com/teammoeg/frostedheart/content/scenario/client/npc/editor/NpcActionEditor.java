package com.teammoeg.frostedheart.content.scenario.client.npc.editor;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction.Event;
import com.teammoeg.frostedheart.content.scenario.npc.NpcAction.Handoff;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Client-only action workbench. Previewing and exporting never spawn an entity or edit the current save. */
@Mod.EventBusSubscriber(modid = FHMain.MODID, value = Dist.CLIENT)
public final class NpcActionEditor extends Screen {
    private static final int PAPER = 0xffe6edf0, MUTED = 0xff9eb5c3, GOLD = 0xffffc469, TEAL = 0xff92e5d6;
    private static final int[] AXIS = {0xffff9487, 0xff9ed39a, 0xff86c8fa};
    private static final String[] PARTS = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"};
    private enum Page {
        POSE("pose"), REACH("reach"), SOUND("sound"), HANDOFF("handoff");
        final String key;
        Page(String key) { this.key = key; }
    }
    private Page page = Page.POSE;
    private final ActionAudio audio = new ActionAudio();
    private final List<Runnable> buttonStates = new ArrayList<>();
    private int eventIndex, panelTop;
    private String giver = "who.right_arm", receiver = "other.left_arm";
    private static final int LILAC = 0xffcdb0ff;
    private enum Drag { NONE, TIME, TURN, JOINT, AXIS }
    private Drag drag = Drag.NONE;
    private int axis;
    private double originX, originY;
    private Vec3 originPose;
    private final ActionPreview preview = new ActionPreview();
    /** A sound can change its sorted index when moved across another event. */
    private record Revision(NpcAction action, int eventIndex) {}
    private final Deque<Revision> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private NpcAction action = ActionDraft.blank(32), saved = action;
    private int left, top, right, bottom, stageTop, inspector, row, timeline;
    private String bone = "who.right_arm", name;
    private EditBox id;
    private Button play, curve, repeat, insert, delete;
    private float position = 8;
    private boolean playing, error;
    private long startTime, messageUntil;
    private Component message = Component.empty();
    private int cycles;

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("fh_npc_editor")
                .executes(context -> open(ActionDraft.DEFAULT_ID))
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .executes(context -> open(ResourceLocationArgument.getId(context, "id").toString()))));
    }

    private static int open(String name) {
        Minecraft mc = Minecraft.getInstance();
        // Chat closes its own screen after sending a command, so open on the following client turn.
        mc.tell(() -> mc.setScreen(new NpcActionEditor(name)));
        return 1;
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("gui.frostedheart.npc_editor." + key, args);
    }

    private NpcActionEditor(String name) {
        super(tr("title"));
        this.name = name;
        load();
    }

    private static Path root() { return Minecraft.getInstance().gameDirectory.toPath(); }
    private int frame() { return Math.round(position); }
    private boolean endpoint() { return frame() == 0 || frame() == action.duration(); }
    private boolean reach() { return action.tracks().containsKey(bone) && !action.tracks().get(bone).reach().isEmpty(); }
    private boolean other() { return bone.startsWith("other."); }
    private String role() { return other() ? "other." : "who."; }
    private Vec3 sample() { return ActionDraft.sample(action, bone, position); }

    @Override
    protected void init() {
        int w = Math.min(width - 10, 630), h = Math.min(height - 10, 390);
        left = (width - w) / 2;
        top = (height - h) / 2;
        right = left + w;
        bottom = top + h;
        stageTop = top + 28;
        timeline = bottom - 70;
        inspector = right - Mth.clamp(w / 3, 123, 184);
        panelTop = stageTop + 20;
        row = (timeline - panelTop - 2) / 8;
        buttonStates.clear();
        int field = left + (w < 370 ? 70 : 94);
        id = addRenderableWidget(new EditBox(font, field, top + 6, right - field - 126, 16, tr("id")));
        id.setMaxLength(256);
        id.setValue(name);
        id.setResponder(s -> name = s);
        button(right - 120, top + 5, 34, 18, "new", () -> confirmDirty(() -> {
            choose(ActionDraft.blank(32));
            id.setValue("custom:gesture/new");
        }));
        button(right - 83, top + 5, 34, 18, "open", () -> confirmDirty(this::load));
        button(right - 46, top + 5, 41, 18, "save", this::save, () -> true);
        int tabWidth = (right - inspector - 6) / 4;
        for (Page tab : Page.values()) {
            button(inspector + 4 + tab.ordinal() * tabWidth, stageTop, tabWidth - 2, 17,
                    tab.key, () -> show(tab), () -> page == tab);
        }
        switch (page) {
            case POSE -> {
                for (int i = 0; i < PARTS.length; i++) {
                    String part = PARTS[i];
                    cell(i / 2, i % 2, part, () -> bone = role() + part, () -> bone.equals(role() + part));
                }
            }
            case REACH -> reachControls();
            case SOUND -> soundControls();
            case HANDOFF -> handoffControls();
        }
        if (editingPose()) {
            curve = cell(7, 0, "smooth", () -> settings(true), () -> false);
            repeat = cell(7, 1, "repeat", () -> settings(false), () -> action.repeatable());
        }
        if (page == Page.POSE) {
            button(left + 8, stageTop + 4, 41, 15, "who", () -> selectRole("who."), () -> !other());
            button(left + 52, stageTop + 4, 41, 15, "other", () -> selectRole("other."), this::other);
        }
        button(inspector - 50, stageTop + 4, 42, 15, "view", () -> preview.angle = -18);
        int y = timeline + 4;
        button(left + 6, y, 17, 17, "prev", () -> seek(frame() - 1));
        play = button(left + 25, y, 38, 17, "play", this::togglePlay, () -> playing);
        button(left + 65, y, 17, 17, "next", () -> seek(frame() + 1));
        int center = (left + right) / 2;
        if (editingPose()) {
            insert = button(center - 30, y, 47, 17, "insert", () -> key(sample()));
            delete = button(center + 20, y, 46, 17, "delete", () -> key(null));
        }
        button(right - 81, y, 17, 17, "minus", () -> resizeAction(-1));
        button(right - 23, y, 17, 17, "plus", () -> resizeAction(1));
    }

    private boolean editingPose() { return page == Page.POSE || page == Page.REACH; }
    private boolean grip() { return reach() && action.tracks().get(bone).reach().equals("grip"); }
    private boolean handoffTick() { return frame() >= 2 && frame() <= action.duration() - 2; }
    private boolean leftArm() { return bone.endsWith("left_arm"); }

    /** Rebuild the inspector only when its controls change, leaving timeline scrubbing continuous. */
    private void show(Page next) {
        seek(frame());
        if (next == Page.REACH && !bone.endsWith("_arm")) bone = role() + "right_arm";
        if (next == Page.HANDOFF && page != next && action.handoff() == null) {
            giver = bone.endsWith("_arm") ? bone : role() + "right_arm";
            receiver = (other() ? "who." : "other.") + (leftArm() ? "right_arm" : "left_arm");
        }
        page = next;
        refresh();
    }

    private void refresh() {
        eventIndex = Mth.clamp(eventIndex, 0, Math.max(0, action.events().size() - 1));
        if (action.handoff() != null) {
            giver = action.handoff().from();
            receiver = action.handoff().to();
        }
        if (id != null) rebuildWidgets();
    }

    private Button cell(int line, int column, String key, Runnable click, BooleanSupplier selected) {
        int w = (right - inspector - 11) / 2;
        return button(inspector + 4 + column * (w + 3), panelTop + line * row + 1, w, row - 2, key, click, selected);
    }

    private Button full(int line, String key, Runnable click) {
        return button(inspector + 4, panelTop + line * row + 1, right - inspector - 9, row - 2, key, click);
    }

    private void enable(Button button, BooleanSupplier condition) {
        buttonStates.add(() -> button.active = condition.getAsBoolean());
    }

    private void selectRole(String prefix) {
        bone = prefix + bone.substring(bone.indexOf('.') + 1);
        if (page == Page.REACH) refresh();
    }

    private void reachControls() {
        cell(0, 0, "who", () -> selectRole("who."), () -> !other());
        cell(0, 1, "other", () -> selectRole("other."), this::other);
        cell(1, 0, "left_hand", () -> { bone = role() + "left_arm"; refresh(); }, this::leftArm);
        cell(1, 1, "right_hand", () -> { bone = role() + "right_arm"; refresh(); }, () -> !leftArm());
        if (action.handoff() != null) {
            full(3, "go_grip", () -> {
                bone = giver.startsWith(role()) ? giver : receiver;
                seek(action.handoff().at());
                refresh();
            });
            full(6, "edit_handoff", () -> show(Page.HANDOFF));
        } else {
            enable(full(3, reach() ? "touch_here" : "create_reach", this::addReach), () -> !endpoint());
            if (reach()) full(6, "remove_reach", () -> confirm(tr("remove_reach_confirm"), () -> {
                change(() -> ActionDraft.removeTrack(action, bone));
                refresh();
            }));
        }
        if (reach()) {
            cell(5, 0, "previous_key", () -> adjacentKey(-1), () -> false);
            cell(5, 1, "next_key", () -> adjacentKey(1), () -> false);
        }
    }

    private void adjacentKey(int direction) {
        int next = direction < 0 ? 0 : action.duration();
        for (var k : action.tracks().get(bone).keys()) {
            if (direction < 0 && k.at() < frame()) next = k.at();
            if (direction > 0 && k.at() > frame()) { next = k.at(); break; }
        }
        seek(next);
    }

    private void addReach() {
        seek(frame());
        if (endpoint()) { notify(tr("locked"), true); return; }
        if (reach()) key(new Vec3(1, 0, 0));
        else replaceTracks(ActionDraft.reach(action, bone, frame()), bone);
    }

    /** Name the exact tracks a conversion would replace before committing one undoable edit. */
    private void replaceTracks(NpcAction next, String selected) {
        List<String> replaced = new ArrayList<>();
        action.tracks().forEach((name, track) -> {
            if (track.equals(next.tracks().get(name)) || track.reach().equals("grip")) return;
            if (track.reach().isEmpty() && track.keys().size() == 2) return;
            replaced.add(name);
        });
        if (action.repeatable() && !next.repeatable()) replaced.add(tr("repeat").getString());
        Runnable apply = () -> {
            change(() -> next);
            bone = selected;
            if (next.handoff() != null) seek(next.handoff().at());
            refresh();
        };
        int clipped = ActionDraft.clippedGripKeys(action, next);
        if (clipped > 0) confirm(tr("clip_grip_keys", clipped), apply);
        else if (replaced.isEmpty()) apply.run();
        else confirm(tr("replace_tracks", String.join(", ", replaced)), apply);
    }

    private Event event() { return action.events().get(eventIndex); }

    private void soundControls() {
        if (!action.events().isEmpty()) {
            int w = Math.min(26, (right - inspector) / 6);
            button(inspector + 4, panelTop + 1, w, row - 2, "prev", () -> selectEvent(eventIndex - 1));
            button(right - w - 5, panelTop + 1, w, row - 2, "next", () -> selectEvent(eventIndex + 1));
            cell(2, 0, "replace_sound", () -> pickSound(false), () -> false);
            cell(2, 1, "sound_preview", () -> {
                seek(frame());
                if (ActionAudio.registered(event().sound())) audio.audition(event().sound());
                else notify(tr("unknown_sound", event().sound()), true);
            }, () -> false);
            String[] sources = {"who", "other", "target", "grip"};
            for (int i = 0; i < sources.length; i++) {
                String source = sources[i];
                Button sourceButton = cell(4 + i / 2, i % 2, source,
                        () -> editEvent(eventIndex, new Event(event().at(), event().sound(), source)),
                        () -> event().source().equals(source));
                sourceButton.active = !source.equals("grip") || action.handoff() != null;
            }
            Button locate = cell(6, 0, "locate", () -> seek(event().at()), () -> false);
            buttonStates.add(() -> locate.setMessage(tr("locate", event().at())));
            enable(cell(6, 1, "move_here", this::moveSound, () -> false), () -> frame() < action.duration() && frame() != event().at());
        }
        enable(cell(7, 0, "add_sound", () -> pickSound(true), () -> false), () -> frame() < action.duration());
        cell(7, 1, "remove_sound", this::deleteEvent, () -> false).active = !action.events().isEmpty();
    }

    private void pickSound(boolean add) {
        seek(frame());
        if (add && frame() == action.duration()) { notify(tr("sound_end"), true); return; }
        int index = add ? -1 : eventIndex;
        int at = add ? frame() : event().at();
        String source = !add ? event().source() : action.handoff() != null && action.handoff().at() == at ? "grip"
                : reach() && !grip() ? "target" : other() ? "other" : "who";
        minecraft.setScreen(new SoundPicker(this, add ? "" : event().sound(),
                sound -> editEvent(index, new Event(at, sound, source))));
    }

    private void moveSound() {
        if (frame() < action.duration()) editEvent(eventIndex, new Event(frame(), event().sound(), event().source()));
    }

    /** Re-select by identity after the stable time sort, even when two events have identical values. */
    private void editEvent(int index, Event updated) {
        seek(frame());
        change(() -> ActionDraft.event(action, index, updated));
        for (int i = 0; i < action.events().size(); i++) if (action.events().get(i) == updated) eventIndex = i;
        refresh();
    }

    private void deleteEvent() {
        if (!action.events().isEmpty()) editEvent(eventIndex, null);
    }

    private void selectEvent(int index) {
        eventIndex = Math.floorMod(index, action.events().size());
        seek(event().at());
    }

    private void handoffControls() {
        for (int i = 0; i < 2; ++i) {
            boolean from = i == 0;
            cell(1 + i * 2, 0, "left_hand", () -> hand(from, "left_arm"),
                    () -> (from ? giver : receiver).endsWith("left_arm"));
            cell(1 + i * 2, 1, "right_hand", () -> hand(from, "right_arm"),
                    () -> (from ? giver : receiver).endsWith("right_arm"));
        }
        full(4, "reverse", () -> pair(receiver, giver));
        var swap = action.handoff();
        if (swap != null) {
            full(5, "locate", () -> seek(swap.at())).setMessage(tr("locate", swap.at()));
            cell(7, 0, "edit_weight", () -> { bone = giver; show(Page.REACH); }, () -> false);
            cell(7, 1, "remove_handoff", this::removeHandoff, () -> false);
        }
        enable(full(6, swap == null ? "create_handoff" : "move_here", this::placeHandoff),
                () -> handoffTick() && (swap == null || swap.at() != frame()));
    }

    private void hand(boolean from, String part) {
        String hand = ((from ? giver : receiver).startsWith("who.") ? "who." : "other.") + part;
        pair(from ? hand : giver, from ? receiver : hand);
    }

    private void pair(String from, String to) {
        seek(frame());
        if (action.handoff() == null) { giver = from; receiver = to; }
        else replaceTracks(ActionDraft.handoff(action, new Handoff(action.handoff().at(), from, to)), from);
    }

    private void placeHandoff() {
        seek(frame());
        if (!handoffTick()) { notify(handoffHint(), true); return; }
        replaceTracks(ActionDraft.handoff(action, new Handoff(frame(), giver, receiver)), giver);
    }

    private Component handoffHint() {
        return action.duration() < 4 ? tr("too_short") : tr("handoff_range", action.duration() - 2);
    }

    private void removeHandoff() {
        if (action.handoff() == null) return;
        long count = action.events().stream().filter(e -> e.source().equals("grip")).count();
        confirm(tr("remove_handoff_confirm", count), () -> {
            change(() -> ActionDraft.handoff(action, null));
            refresh();
        });
    }

    private Button button(int x, int y, int w, int h, String label, Runnable handler) {
        return button(x, y, w, h, label, handler, () -> false);
    }

    private Button button(int x, int y, int w, int h, String label, Runnable handler, BooleanSupplier selected) {
        return addRenderableWidget(new Button(x, y, w, h, tr(label), b -> handler.run(), s -> s.get()) {
            @Override public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
                boolean on = selected.getAsBoolean(), hot = isHoveredOrFocused() && active;
                g.fill(x, y, x + w, y + h, hot ? 0xff43606b : on ? 0xff315653 : 0xff273b48);
                if (on || hot) g.fill(x, y + h - 1, x + w, y + h, hot ? GOLD : TEAL);
                fit(g, getMessage().getString(), x + w / 2, y + (h - 8) / 2, w - 3,
                        !active ? 0xff708591 : hot ? GOLD : on ? TEAL : PAPER);
            }
        });
    }

    private void fit(GuiGraphics g, String text, int x, int y, int space, int color) {
        int length = font.width(text);
        float scale = Math.min(1, space / (float)Math.max(1, length));
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, -length / 2, 0, color, false);
        g.pose().popPose();
    }

    private void notify(Component text, boolean failed) {
        message = text;
        messageUntil = Util.getMillis() + 5000;
        error = failed;
    }

    private void choose(NpcAction clip) {
        action = saved = clip;
        page = Page.POSE;
        eventIndex = 0;
        undo.clear();
        redo.clear();
        bone = clip.tracks().keySet().iterator().next();
        var keys = clip.tracks().get(bone).keys();
        seek(clip.handoff() != null ? clip.handoff().at() : keys.size() > 2 ? keys.get(1).at() : clip.duration() / 2);
        messageUntil = 0;
        refresh();
    }

    private void load() {
        try { choose(ActionDraft.load(root(), name)); }
        catch (IOException | RuntimeException ex) { notify(tr("load_error", ex.getMessage()), true); }
    }

    private void save() {
        try {
            if (Files.exists(ActionDraft.file(root(), name))) {
                confirm(tr("overwrite", name), this::write);
            } else write();
        } catch (IllegalArgumentException ex) { notify(tr("id"), true); }
    }

    private void write() {
        try {
            Path result = ActionDraft.save(root(), name, action);
            saved = action;
            notify(tr("saved", result.toString()), false);
            minecraft.gui.getChat().addMessage(message);
        } catch (IOException | RuntimeException ex) { notify(tr("save_error", ex.getMessage()), true); }
    }

    private void confirm(Component prompt, Runnable yes) {
        seek(frame());
        minecraft.setScreen(new ConfirmScreen(answer -> {
            minecraft.setScreen(this);
            if (answer) yes.run();
        }, title, prompt));
    }

    private void confirmDirty(Runnable operation) {
        if (!saved.equals(action)) confirm(tr("discard"), operation);
        else operation.run();
    }

    @Override public void onClose() { confirmDirty(super::onClose); }
    @Override public void removed() { audio.stop(); super.removed(); }

    /** Store one undo step per gesture, not one per mouse event. */
    private void change(Supplier<NpcAction> operation) {
        try {
            NpcAction next = operation.get();
            if (action.equals(next)) return;
            if (drag != Drag.AXIS && drag != Drag.JOINT || originPose != null && !editedDrag) {
                undo.push(new Revision(action, eventIndex));
                if (undo.size() > 64) undo.removeLast();
                editedDrag = true;
            }
            redo.clear();
            action = next;
            messageUntil = 0;
        } catch (IllegalArgumentException ex) { notify(Component.literal(ex.getMessage()), true); }
    }

    private boolean editedDrag;

    private void history(Deque<Revision> from, Deque<Revision> to) {
        if (from.isEmpty()) return;
        to.push(new Revision(action, eventIndex));
        Revision revision = from.pop();
        action = revision.action();
        eventIndex = revision.eventIndex();
        seek(frame());
        refresh();
    }

    private void settings(boolean curve) {
        seek(frame());
        change(() -> new NpcAction(action.duration(), curve ? action.repeatable() : !action.repeatable(),
                curve ? !action.smooth() : action.smooth(), action.tracks(), action.events(), action.handoff()));
    }

    private void resizeAction(int direction) {
        int ticks = action.duration();
        int newTicks = Math.max(2, ticks + direction * (hasShiftDown() ? 10 : 1));
        change(() -> action.scaled(newTicks));
        seek(Math.round(position * action.duration() / ticks));
        refresh();
    }

    private void key(Vec3 value) {
        seek(frame());
        if (endpoint()) { notify(tr("locked"), false); return; }
        if (page == Page.REACH && !reach()) { notify(tr("reach_hint"), false); return; }
        if (grip() && Math.abs(frame() - action.handoff().at()) <= 1 && value != null && value.x != 1) {
            notify(tr("grip_lock"), true);
            return;
        }
        change(() -> ActionDraft.edit(action, bone, frame(), value));
    }

    private void seek(int time) {
        audio.stop();
        playing = false;
        position = Mth.clamp(time, 0, action.duration());
    }

    private void togglePlay() {
        if (playing) { seek(frame()); return; }
        if (frame() >= action.duration()) position = 0;
        cycles = action.repeatable() ? 3 : 1;
        position = frame();
        startTime = Util.getMillis() - (long)position * 50;
        audio.start(action, frame());
        playing = true;
    }

    @Override public void tick() { id.tick(); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        if (playing) {
            long millis = Util.getMillis() - startTime;
            audio.advance(millis / 50);
            playing = millis / 50 < (long)action.duration() * cycles;
            position = playing ? (float)(millis / 50d % action.duration()) : action.duration();
        }
        g.fill(0, 0, width, height, 0x990b1219);
        g.fill(left - 1, top - 1, right + 1, bottom + 1, 0xff506977);
        g.fill(left, top, right, bottom, 0xff15222d);
        g.fill(left, top, right, top + 25, 0xff203441);
        g.fill(left, top, left + 2, top + 25, GOLD);
        fit(g, title.getString(), (left + id.getX()) / 2, top + 9, id.getX() - left - 10, GOLD);
        int x = left + 4, w = inspector - x - 4, h = timeline - stageTop - 3;
        g.fillGradient(x, stageTop, x + w, stageTop + h, 0xff223846, 0xff111f28);
        for (int i = x + w / 2 % 16; i < x + w; i += 16) g.fill(i, stageTop, i + 1, stageTop + h, 0x22598d9d);
        for (int j = stageTop + 12; j < stageTop + h; j += 16) g.fill(x, j, x + w, j + 1, 0x22598d9d);
        g.fill(x, stageTop + h - 7, x + w, stageTop + h - 6, 0xff3a5261);
        preview.render(g, x, stageTop + 20, w, h - 20, action, bone, position, playing);
        g.fill(inspector, stageTop, inspector + 1, timeline - 3, 0xff344a56);
        drawInspector(g);
        drawTimeline(g);
        play.setMessage(tr(playing ? "pause" : "play"));
        if (editingPose()) {
            curve.setMessage(tr(action.smooth() ? "smooth" : "linear"));
            repeat.active = action.handoff() == null;
            repeat.setMessage(tr(action.repeatable() ? "repeat" : "once"));
            boolean keyed = action.tracks().containsKey(bone) && action.tracks().get(bone).keys().stream().anyMatch(k -> k.at() == frame());
            boolean editable = !playing && !endpoint() && (page == Page.POSE || reach());
            insert.active = editable && !keyed;
            delete.active = editable && keyed;
        }
        buttonStates.forEach(Runnable::run);
        super.render(g, mx, my, partial);
        boolean notice = Util.getMillis() < messageUntil;
        Component text = notice ? message : playing ? tr("playing") : hint();
        int size = right - left - 14;
        g.drawString(font, font.plainSubstrByWidth(text.getString(), size), left + 7, bottom - 13,
                notice ? error ? AXIS[0] : TEAL : MUTED, false);
        if (my > bottom - 17 && font.width(text) > size) g.renderTooltip(font, font.split(text, size - 18), mx, my);
        if (page == Page.SOUND && !action.events().isEmpty() && mx > inspector && mx < right
                && my >= panelTop + row && my < panelTop + 2 * row)
            g.renderTooltip(font, Component.literal(event().sound()), mx, my);
    }

    private Component hint() {
        return switch (page) {
            case POSE -> tr(endpoint() ? "locked" : "help");
            case REACH -> tr(endpoint() ? "locked" : grip() ? "grip_lock" : reach() ? "weight_help"
                    : action.handoff() == null ? "reach_hint" : "paired_hint");
            case SOUND -> tr(frame() == action.duration() ? "sound_end" : "sound_help");
            case HANDOFF -> !handoffTick() ? handoffHint() : tr(action.handoff() == null ? "pair_help" : "handoff_help");
        };
    }

    private void caption(GuiGraphics g, int line, Component text, int color) {
        fit(g, text.getString(), (inspector + right) / 2, panelTop + line * row + (row - 8) / 2,
                right - inspector - 12, color);
    }

    private void drawInspector(GuiGraphics g) {
        switch (page) {
            case POSE -> drawAxes(g);
            case REACH -> {
                caption(g, 2, tr(grip() ? "grip" : reach() ? "target" : "no_reach"), reach() ? TEAL : MUTED);
                if (reach()) drawAxes(g);
                else caption(g, 5, tr(action.handoff() == null ? "select_tick" : "paired"), MUTED);
            }
            case SOUND -> {
                if (action.events().isEmpty()) {
                    caption(g, 2, tr("no_events"), PAPER);
                    caption(g, 3, tr("select_tick"), MUTED);
                } else {
                    caption(g, 0, Component.literal((eventIndex + 1) + " / " + action.events().size()), PAPER);
                    String sound = event().sound();
                    String shortId = font.plainSubstrByWidth(sound, right - inspector - 18);
                    caption(g, 1, Component.literal(shortId.equals(sound) ? sound : shortId + "…"), TEAL);
                    caption(g, 3, tr("source"), MUTED);
                }
            }
            case HANDOFF -> {
                caption(g, 0, tr("giver", tr(giver.startsWith("who.") ? "who" : "other")), GOLD);
                caption(g, 2, tr("receiver", tr(receiver.startsWith("who.") ? "who" : "other")), TEAL);
                if (action.handoff() == null) {
                    caption(g, 5, handoffHint(), MUTED);
                    caption(g, 7, tr("auto_grip"), MUTED);
                }
            }
        }
    }

    private void drawAxes(GuiGraphics g) {
        var pose = sample();
        boolean weight = reach();
        int mid = (inspector + right) / 2;
        if (page == Page.POSE) fit(g, tr(weight ? "weight" : "rotation").getString(), mid, panelTop + 3 * row + (row - 8) / 2,
                right - inspector - 10, MUTED);
        for (int i = 0; i < (weight ? 1 : 3); i++) {
            int y = panelTop + (4 + i) * row + row / 2;
            int a = inspector + 19, b = right - 39;
            float value = (float)(i == 0 ? pose.x : i == 1 ? pose.y : pose.z);
            int px = a + Math.round((b - a) * (weight ? value : Mth.clamp(value / 360 + .5f, 0, 1)));
            int color = weight ? GOLD : AXIS[i];
            g.drawString(font, weight ? "W" : "XYZ".substring(i, i + 1), inspector + 6, y - 4, color, false);
            g.fill(a, y - 1, b, y + 2, 0xff354a58);
            g.fill((a+b)/2, y - 3, (a+b)/2 + 1, y + 4, 0xff698191);
            g.fill(px - 2, y - 4, px + 2, y + 5, color);
            fit(g, Math.round(weight ? value * 100 : value) + (weight ? "%" : "°"), right - 20, y - 4, 34, PAPER);
        }
        if (weight && page == Page.POSE) fit(g, tr(grip() ? "grip" : "target").getString(), mid,
                panelTop + 6 * row - 4, right - inspector - 10, TEAL);
    }

    private int timeX(int tick) {
        return left + 12 + Math.round((right - left - 24) * ((float)tick / action.duration()));
    }

    private void drawTimeline(GuiGraphics g) {
        g.fill(left + 1, timeline, right - 1, bottom - 17, 0xff1c303d);
        fit(g, frame() + " t", left + 102, timeline + 9, 36, TEAL);
        fit(g, action.duration() + " t", right - 44, timeline + 9, 38, PAPER);
        int y = timeline + 38;
        g.fill(left + 12, y, right - 11, y + 1, 0xff728b97);
        int stride = Math.max(1, (int)Math.ceil(action.duration() * 6d / (right-left-24)));
        for (long i = 0; i <= action.duration(); i += stride) {
            int x = timeX((int)i);
            g.fill(x, y - (i % 5 == 0 ? 6 : 3), x + 1, y + 1, 0xff728b97);
        }
        var track = action.tracks().get(bone);
        if (track != null) for (var key : track.keys()) {
            int x = timeX(key.at());
            for (int j = -3; j <= 3; j++) g.fill(x - 3 + Math.abs(j), y + j, x + 4 - Math.abs(j), y + j + 1, GOLD);
        }
        if (!editingPose()) {
            String label = page == Page.SOUND ? action.events().isEmpty() ? tr("no_events").getString()
                    : tr(event().source()).getString() + " · " + event().at() + " t"
                    : action.handoff() == null ? tr("handoff").getString() : tr("handoff").getString() + " · " + action.handoff().at() + " t";
            fit(g, label, (left + right) / 2 + 10, timeline + 9, right - left - 230, page == Page.SOUND ? TEAL : LILAC);
        }
        for (int i = 0; i < action.events().size(); i++) {
            int x = timeX(action.events().get(i).at());
            int r = page == Page.SOUND && eventIndex == i ? 3 : 2;
            g.fill(x-r, y+5, x+r+1, y+10, TEAL);
        }
        if (action.handoff() != null) {
            int x = timeX(action.handoff().at());
            g.fill(x-3, y-10, x+4, y-5, LILAC);
        }
        int cursor = timeX(frame());
        g.fill(cursor, y - 12, cursor + 1, y + 11, PAPER);
        g.fill(cursor - 2, y - 12, cursor + 3, y - 9, PAPER);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button != 0 || super.mouseClicked(x, y, button)) return button == 0;
        setFocused(null);
        originX = x;
        originY = y;
        editedDrag = false;
        if (y >= timeline + 23 && y < bottom - 17 && x >= left && x < right) {
            if (marker(x, y)) return true;
            drag = Drag.TIME;
            scrub(x);
        } else if ((page == Page.POSE || page == Page.REACH && reach()) && x > inspector && x < right
                && y >= panelTop + 4 * row && y < panelTop + (reach() ? 5 : 7) * row) {
            seek(frame());
            axis = (int)((y - panelTop) / row) - 4;
            drag = Drag.AXIS;
            originPose = sample();
            slider(x);
        } else if (x > left && x < inspector && y >= stageTop + 19 && y < timeline) {
            String picked = playing || !editingPose() ? null : preview.pick(x, y);
            if (page == Page.REACH && picked != null && !picked.endsWith("_arm")) picked = null;
            if (picked == null) drag = Drag.TURN;
            else {
                bone = picked;
                if (page == Page.REACH) {
                    refresh();
                    if (!reach()) return true;
                }
                drag = Drag.JOINT;
                originPose = sample();
            }
        }
        return drag != Drag.NONE;
    }

    /** Separate hit lanes keep a sound and a handoff at the same instant independently selectable. */
    private boolean marker(double x, double y) {
        double offset = y - timeline - 38;
        if (offset <= -4 && action.handoff() != null && Math.abs(x - timeX(action.handoff().at())) <= 4) {
            show(Page.HANDOFF);
            seek(action.handoff().at());
            return true;
        }
        if (offset >= 4) {
            int start = page == Page.SOUND ? eventIndex + 1 : 0;
            int size = action.events().size();
            for (int i = 0; i < size; i++) {
                int index = (start + i) % size;
                if (Math.abs(x - timeX(action.events().get(index).at())) > 4) continue;
                show(Page.SOUND);
                selectEvent(index);
                return true;
            }
        }
        return false;
    }

    private void slider(double x) {
        double f = Mth.clamp((x - inspector - 19) / (right - inspector - 58), 0, 1);
        if (reach()) key(new Vec3(Math.round(f * 100) / 100d, 0, 0));
        else {
            double value = Math.round(360 * f - 180);
            key(new Vec3(axis == 0 ? value : originPose.x, axis == 1 ? value : originPose.y, axis == 2 ? value : originPose.z));
        }
    }

    private void scrub(double x) { seek(Math.round((float)((x - left - 12) / (right - left - 24) * action.duration()))); }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        switch (drag) {
            case TIME -> scrub(x);
            case TURN -> preview.angle += (float)dx;
            case AXIS -> slider(x);
            case JOINT -> {
                double u = Math.round((x - originX) * 1.5), v = Math.round((y - originY) * 1.5);
                if (reach()) key(new Vec3(Mth.clamp(originPose.x - v / 100, 0, 1), 0, 0));
                else key(originPose.add(v, hasShiftDown() ? 0 : u, hasShiftDown() ? u : 0));
            }
            default -> { return super.mouseDragged(x, y, button, dx, dy); }
        }
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        boolean handled = drag != Drag.NONE;
        drag = Drag.NONE;
        return super.mouseReleased(x, y, button) || handled;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (id.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            setFocused(null);
            confirmDirty(this::load);
            return true;
        }
        if (id.isFocused()) return super.keyPressed(key, scan, modifiers);
        if (hasControlDown()) {
            if (key == GLFW.GLFW_KEY_Z) history(undo, redo);
            else if (key == GLFW.GLFW_KEY_Y) history(redo, undo);
            else if (key == GLFW.GLFW_KEY_S) save();
            else return super.keyPressed(key, scan, modifiers);
        } else switch (key) {
            case GLFW.GLFW_KEY_LEFT -> seek(frame() - 1);
            case GLFW.GLFW_KEY_RIGHT -> seek(frame() + 1);
            case GLFW.GLFW_KEY_SPACE -> togglePlay();
            case GLFW.GLFW_KEY_INSERT -> {
                if (page == Page.SOUND) pickSound(true);
                else if (page == Page.HANDOFF) placeHandoff();
                else if (page == Page.REACH && !reach() && action.handoff() == null) addReach();
                else key(sample());
            }
            case GLFW.GLFW_KEY_DELETE -> {
                if (page == Page.SOUND) deleteEvent();
                else if (page == Page.HANDOFF) removeHandoff();
                else key(null);
            }
            default -> { return super.keyPressed(key, scan, modifiers); }
        }
        return true;
    }
}
