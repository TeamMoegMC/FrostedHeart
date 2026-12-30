package com.teammoeg.frostedresearch.knowledge.client.experiment;

import com.simibubi.create.AllBlocks;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.HidesSidebarButtons;
import com.teammoeg.chorda.client.cui.base.PrimaryLayer;
import com.teammoeg.chorda.client.cui.screenadapter.CUIScreenWrapper;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.FRNetwork;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeClientState;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgePresentation;
import com.teammoeg.frostedresearch.knowledge.client.ui.FieldTrialPage;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalButton;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalDraw;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalIcons;
import com.teammoeg.frostedresearch.knowledge.client.ui.ResearchDossierPage;
import com.teammoeg.frostedresearch.knowledge.experiment.FieldExperiments;
import com.teammoeg.frostedresearch.knowledge.network.FieldActionPacket;
import com.teammoeg.frostedresearch.knowledge.network.FieldActionPacket.Action;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Comparator;
import java.util.List;

import static com.teammoeg.frostedresearch.knowledge.client.ui.FieldTrialPage.role;
import static com.teammoeg.frostedresearch.knowledge.client.ui.FieldTrialPage.text;
import static com.teammoeg.frostedresearch.knowledge.client.ui.KnowledgeUiTheme.*;

/**
 * Pocket notebook. The stack only names the run and any pending replacement.
 * The team snapshot owns the bindings and progress, including changes made by another player.
 */
public final class ExperimentNotebookScreen extends PrimaryLayer implements HidesSidebarButtons {
    private static final int PAD = 16, CONTENT = 62, ROW = 33;
    private final InteractionHand hand;
    private final ResearchDossierPage page = new ResearchDossierPage(this);
    private final ItemStack lever = new ItemStack(Items.LEVER), lamp = new ItemStack(Items.REDSTONE_LAMP);
    private final ItemStack source = new ItemStack(Items.WATER_BUCKET), receiver = new ItemStack(Items.BUCKET);
    private final ItemStack pump = AllBlocks.MECHANICAL_PUMP.asStack();
    private final ItemStack basin = AllBlocks.BASIN.asStack();
    private final ItemStack inlet = new ItemStack(FRContents.Blocks.TRIAL_EXCHANGER.get());
    private final ItemStack sensor = FHBlocks.TEMPERATURE_SENSOR.asStack();
    private CompoundTag trial = new CompoundTag();
    private String run = "", replacement = "", confirm = "";
    private long serial = -1;
    private boolean reading, choosing;
    private List<String> rows = List.of();

    private ExperimentNotebookScreen(InteractionHand hand) {
        this.hand = hand;
        setTheme(INSTANCE);
    }

    /** Called on right-clicking air. Opening or paging through the notebook never operates a device. */
    public static void open(InteractionHand hand) {
        CUIScreenWrapper.open(new ExperimentNotebookScreen(hand));
    }

    @Override
    public boolean onInit() {
        var window = Minecraft.getInstance().getWindow();
        setSize(Math.min(356, window.getGuiScaledWidth() - 16), Math.min(224, window.getGuiScaledHeight() - 16));
        readSelection();
        return super.onInit();
    }

    private boolean readSelection() {
        var player = Minecraft.getInstance().player;
        if (player == null || !player.getItemInHand(hand).is(FRContents.Items.EXPERIMENT_NOTEBOOK.get())) {
            closeGui(false);
            return false;
        }
        var tag = player.getItemInHand(hand).getTag();
        String current = tag == null ? "" : tag.getString("field_run");
        String replacing = tag == null ? "" : tag.getString("field_role");
        if (serial == KnowledgeClientState.serial() && current.equals(run) && replacing.equals(replacement)) return false;
        if (!current.equals(run)) { choosing = false; confirm = ""; }
        run = current;
        replacement = replacing;
        serial = KnowledgeClientState.serial();
        trial = KnowledgeClientState.fieldTrials().getCompound(run);
        if (!trial.getBoolean("active")) reading = false;
        if (!trial.getBoolean("active")) confirm = "";
        return true;
    }

    @Override
    public void tick() {
        if (readSelection()) refresh();
        super.tick();
    }

    private void send(Action action, CompoundTag selected, String role) {
        FRNetwork.INSTANCE.sendToServer(new FieldActionPacket(action, selected.getString("run"), role, hand, selected.getInt("question")));
    }

    private JournalButton button(int x, int y, int width, Component label, Runnable action) {
        var button = new JournalButton(this, label, true, action);
        button.setPosAndSize(x, y, width, 19);
        add(button);
        return button;
    }

    private void view(boolean step, boolean switchRun) {
        reading = step;
        choosing = switchRun;
        confirm = "";
        refresh();
    }

    @Override
    public void addChildUIElements() {
        var trials = KnowledgeClientState.fieldTrials();
        var options = trials.getAllKeys().stream().map(trials::getCompound).filter(t -> t.getBoolean("active"))
                .sorted(Comparator.comparing((CompoundTag t) -> t.getString("title")).thenComparingInt(t -> t.getInt("run_number"))).toList();
        boolean selected = trial.getBoolean("active") && !choosing;
        int width = getWidth() - 2 * PAD;
        int half = (width - 4) / 2;
        button(PAD, 35, half, text("settings"), () -> view(false, false))
                .style(JournalButton.Style.SUB_TAB).selected(!reading).icon(JournalIcons.MINI_SITE_CUBE, 10);
        button(PAD + half + 4, 35, half, text("step"), () -> view(true, false))
                .style(JournalButton.Style.SUB_TAB).selected(reading).icon(JournalIcons.EMBLEM_RESEARCH, 11).setEnabled(selected);
        if (selected && options.size() > 1)
            button(getWidth() - PAD - 72, 12, 72, text("switch"), () -> view(false, true));

        page.begin(selected ? run + "/" + trial.getInt("question") + "/" + reading : "choose");
        int top = CONTENT;
        rows = List.of();
        if (!selected) {
            if (options.isEmpty()) {
                page.paragraph(text("empty"), MUTED);
            } else {
                page.heading(text("choose"), JournalIcons.EMBLEM_RESEARCH);
                for (var option : options) {
                    var label = title(option);
                    page.buttons(List.of(new ResearchDossierPage.Button(label, JournalIcons.EMBLEM_EXPERIMENT, true,
                            true, List.of(label), () -> {
                        send(Action.SELECT, option, "");
                        view(false, false);
                    })));
                }
            }
        } else if (reading) {
            FieldTrialPage.step(page, trial);
        } else {
            rows = roles(trial);
            boolean staffed = trial.getBoolean("staffed");
            for (var name : rows) {
                if ((trial.contains(name, Tag.TAG_LONG) || replacement.equals(name)) && !staffed) controls(name, top + 5);
                top += ROW;
            }
            if (staffed) page.paragraph(text(trial.getBoolean("operator") ? "operating" : "staffed"), ACCENT);
            else if (!replacement.isEmpty() && rows.contains(replacement)) {
                page.paragraph(text("replacing", role(trial.getInt("question"), replacement)), BRASS_DARK);
            } else if (trial.contains("setup")) {
                page.paragraph(text("message." + trial.getString("setup")), MUTED);
            } else {
                boolean ready = rows.stream().allMatch(name -> trial.contains(name, Tag.TAG_LONG));
                page.paragraph(text(ready ? "ready" : "register"), MUTED);
            }
        }
        page.setPosAndSize(PAD, top, width, Math.max(12, getHeight() - top - PAD));
        add(page);
    }

    private static Component title(CompoundTag trial) {
        var title = KnowledgePresentation.text(trial.getString("title"));
        return trial.getInt("run_copies") > 1 ? title.copy().append(" · ")
                .append(KnowledgePresentation.t("research.run_number", trial.getInt("run_number"))) : title;
    }

    /** The lists follow registration order and are also used by the world labels. */
    static List<String> roles(CompoundTag trial) {
        return switch (trial.getString("kind")) {
            case "water" -> FieldExperiments.WATER_ROLES;
            case "heat" -> FieldExperiments.HEAT_ROLES;
            case "basin_fire", "basin_burner" -> FieldExperiments.BASIN_ROLES;
            default -> roles(trial.getInt("question"));
        };
    }

    private ItemStack icon(String role) {
        return switch (role) {
            case "source" -> source;
            case "pump" -> pump;
            case "basin" -> basin;
            case "receiver" -> receiver;
            case "inlet" -> inlet;
            case "sensor" -> sensor;
            case "lamp" -> lamp;
            default -> lever;
        };
    }

    /** The second input becomes available only once the first circuit is complete. */
    static List<String> roles(int question) {
        return question == 1 ? List.of("a", "lamp") : List.of("a", "b", "lamp");
    }

    private void controls(String name, int y) {
        int right = getWidth() - PAD;
        boolean cancelling = replacement.equals(name);
        button(right - 118, y, 57, text(cancelling ? "cancel" : "replace"), () -> {
            send(Action.SELECT, trial, cancelling ? "" : name);
            if (!cancelling) closeGui(false);
        }).tooltip(text(trial.contains("kind") ? "device_replace" : "replace_help"));
        if (!trial.contains(name, Tag.TAG_LONG)) return;
        boolean confirming = confirm.equals(name);
        var remove = button(right - 57, y, 57, text(confirming ? "confirm" : "remove"), () -> {
            if (confirming || trial.getInt("verified") == 0 && trial.getInt("progress") == 0) {
                send(Action.REMOVE, trial, name);
                confirm = "";
            } else confirm = name;
            refresh();
        }).tooltip(text(trial.contains("kind") ? "device_remove" : "remove_help"));
        if (confirming) remove.danger();
    }

    @Override
    public void alignWidgets() {
    }

    @Override
    public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
        drawPaper(g, x, y, w, h);
        JournalIcons.EMBLEM_EXPERIMENT.draw(g, x + PAD, y + 13, 16, 16);
        var heading = trial.getBoolean("active") && !choosing ? title(trial) : Component.translatable("item.frostedresearch.experiment_notebook");
        g.drawString(getFont(), JournalDraw.clip(getFont(), heading, w - 2 * PAD - 96), x + PAD + 20, y + 17, INK, false);
        JournalDraw.brassRule(g, x + PAD, y + 30, w - 2 * PAD);
        int top = y + CONTENT;
        for (var name : rows) {
            boolean bound = trial.contains(name, Tag.TAG_LONG);
            JournalDraw.specimenMount(g, x + PAD, top + 2, 22, icon(name), null);
            var label = role(trial.getInt("question"), name).copy().append("  ·  ").append(text(bound ? "bound" : "unbound"));
            int labelWidth = w - 2 * PAD - ((bound || replacement.equals(name)) && !trial.getBoolean("staffed") ? 150 : 28);
            g.drawString(getFont(), JournalDraw.clip(getFont(), label, labelWidth), x + PAD + 27, top + (bound ? 3 : 8), bound ? PINE : INK, false);
            if (bound) {
                var pos = BlockPos.of(trial.getLong(name));
                g.drawString(getFont(), JournalDraw.clip(getFont(), Component.literal(pos.toShortString()), labelWidth),
                        x + PAD + 27, top + 15, MUTED, false);
            }
            rule(g, x + PAD, top + ROW - 5, w - 2 * PAD);
            top += ROW;
        }
    }
}
