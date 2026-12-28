package com.teammoeg.frostedheart.content.plc;

import static com.teammoeg.frostedheart.content.plc.PlcHelp.tr;

import net.minecraft.Util;
import com.teammoeg.chorda.kscript.ScriptFormatter;
import com.teammoeg.frostedheart.mixin.client.PlcSelectionAccess;
import org.lwjgl.glfw.GLFW;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.frostedheart.mixin.client.MultilineFieldAccess;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.cui.base.MouseButton;
import com.teammoeg.chorda.client.cui.base.PrimaryLayer;
import com.teammoeg.chorda.client.cui.base.UIElement;
import com.teammoeg.chorda.client.cui.screenadapter.CUIMenuScreenWrapper;
import com.teammoeg.chorda.client.cui.widgets.TextButton;
import com.teammoeg.chorda.client.icon.CIcons;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.io.*;
import java.nio.file.Files;
import java.util.Base64;

/** Client draft shared by all three tabs. */
public class PlcScreen extends CUIMenuScreenWrapper<PlcMenu> {
    private static final int PANEL_HEIGHT = 234, TAB_Y = 19;
    private int helpPage, helpNav;
    private TextButton stepButton;
    private CodeEditor editor;
    private int observedSteps, awaitingSteps;

    private void control(int action) {
        if (action == PlcMenu.STEP) {
            if (awaitingSteps == 0) observedSteps = menu.completedSteps();
            awaitingSteps++;
        } else awaitingSteps = 0;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
    }

    @Override
    public void containerTick() {
        super.containerTick();
        if (draft == null && menu.ready()) {
            draft = menu.initialDraft();
            budget = Math.min(Plc.limit(), draft.getInt("budget"));
            rebuildWidgets();
        }
        if (tab == 1 && stepButton != null) {
            stepButton.setEnabled(menu.hasProgram());
            int completed = menu.completedSteps();
            int delta = (completed - observedSteps) & 0xffff;
            observedSteps = completed;
            if (delta != 0 && awaitingSteps > 0) {
                awaitingSteps = Math.max(0, awaitingSteps - delta);
                if (menu.paused() && editor != null) editor.focusStop(menu.lastLine());
            }
            if (!menu.hasProgram()) awaitingSteps = 0;
        }
    }
    private String notice = "";
    private long noticeUntil;

    private void notifyUser(String text) {
        notice = text;
        noticeUntil = Util.getMillis() + 2500;
    }

    private CompoundTag draft;
    private int x, y, tab, page, budget;
    private String status = "";

    public PlcScreen(PlcMenu menu, Inventory inventory, Component title) {
        super(new Panel(), menu, inventory, title);
        ((Panel) getPrimaryLayer()).owner = this;
        imageWidth = 284;
        imageHeight = PANEL_HEIGHT;

    }

    /** CUI owns the page lifecycle. The native multiline editor retains IME and clipboard handling. */
    private static final class Panel extends PrimaryLayer {
        private PlcScreen owner;

        @Override public void addChildUIElements() { owner.buildPage(); }
        @Override public void alignWidgets() { setSize(284, owner.imageHeight); }
        @Override public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
            owner.drawPanel(g, x, y);
        }
        @Override public void drawForeground(GuiGraphics g, int x, int y, int w, int h) {
            owner.drawStatus(g);
        }
    }

    private TextButton button(int left, int top, int w, String label, Runnable action) {
        return button(left, top, w, label, action, -1);
    }

    private TextButton button(int left, int top, int w, String label, Runnable action, int controlId) {
        var control = new TextButton(getPrimaryLayer(), Component.literal(label), CIcons.nop()) {
            @Override public void render(GuiGraphics g, int x, int y, int width, int h, RenderingHint hint) {
                boolean active = top == TAB_Y && !isEnabled();
                boolean hover = isEnabled() && isMouseOver();
                int edge = active ? 0xffcb984d : hover ? 0xff99e3cc : 0xff435765;
                int color = active ? 0xffffe4ad : !isEnabled() ? 0xff81919b : 0xffe1e9ec;
                g.fill(x,y,x+width,y+h,edge);
                g.fill(x+1,y+1,x+width-1,y+h-1,hover ? 0xff395762 : active ? 0xff493b2a : 0xff223039);
                if (controlId < 0) {
                    g.drawString(getFont(),getTitle(),x+(width-getFont().width(getTitle()))/2,y+5,color,false);
                } else {
                    int mode = controlId == PlcMenu.RUN && !menu.paused() ? PlcMenu.PAUSE : controlId;
                    PlcScreen.drawIcon(g, x+width/2, y+h/2, mode, isEnabled());
                }
            }
            @Override public void getTooltip(TooltipBuilder tooltip) {
                // setTitle triggers Chorda auto-sizing, so resolve the toggle tooltip on demand.
                if (controlId == PlcMenu.RUN) tooltip.add(Component.literal(menu.paused() ? tr("run") : tr("pause")));
                else if (controlId >= 0) tooltip.add(getTitle());
            }
            @Override public void onClicked(MouseButton mouse) {
                if (mouse == MouseButton.LEFT) action.run();
            }
        };
        control.setPosAndSize(left, top, w, 18);
        getPrimaryLayer().add(control);
        return control;
    }

    private static final int FORMAT = 4;

    /** Pixel icons keep the controls independent of installed font packs. */
    private static void drawIcon(GuiGraphics g, int x, int y, int mode, boolean enabled) {
        int ink = !enabled ? 0xff788994 : switch (mode) {
            case PlcMenu.RUN -> 0xff99e3cc;
            case PlcMenu.PAUSE -> 0xffffcb78;
            case FORMAT -> 0xffb8ddf2;
            case PlcMenu.STEP -> 0xffacd9ff;
            default -> 0xffffab93;
        };
        if (mode == FORMAT) {
            for (int row = 0; row < 4; row++) {
                int top = y - 5 + row * 3;
                g.fill(x - 6 + (row == 1 || row == 2 ? 4 : 0), top, x + 6, top + 2, ink);
            }
        } else if (mode == PlcMenu.PAUSE) {
            g.fill(x-5,y-5,x-2,y+5,ink);
            g.fill(x+2,y-5,x+5,y+5,ink);
        } else if (mode == PlcMenu.RESET) {
            g.fill(x-2,y-5,x+3,y-3,ink);
            g.fill(x+2,y-4,x+4,y-2,ink);
            g.fill(x+3,y-3,x+5,y+3,ink);
            g.fill(x+2,y+2,x+4,y+4,ink);
            g.fill(x-3,y+3,x+3,y+5,ink);
            g.fill(x-4,y+2,x-2,y+4,ink);
            g.fill(x-5,y+1,x-3,y+3,ink);
            g.fill(x-4,y-4,x-2,y-2,ink);
            for (int i=0;i<4;i++) g.fill(x-5,y-4+i,x-4+i,y-3+i,ink);
        } else {
            boolean step = mode == PlcMenu.STEP;
            for (int i=0;i<5;i++) {
                int width = step ? 2+i : 2+i*2;
                g.fill(x-5,y-5+i,x-5+width,y-4+i,ink);
                g.fill(x-5,y+4-i,x-5+width,y+5-i,ink);
            }
            if (step) g.fill(x+3,y-5,x+5,y+5,ink);
        }
    }

    private void buildPage() {
        if (tab == 2) {
            int lines = font.split(Component.literal(PlcHelp.PAGES.get(helpPage).body()), 262).size();
            helpNav = 72 + lines * font.lineHeight;
        }
        imageHeight = tab == 2 ? helpNav + 62 : PANEL_HEIGHT;
        topPos = (height - imageHeight) / 2;
        x = leftPos;
        y = topPos;
        editor = null;
        awaitingSteps = 0;
        menu.setSlotVisible(draft != null && tab == 0);
        if (draft == null) return;
        String[] names = {tr("io"), tr("script"), tr("help")};
        for (int i=0; i<names.length; i++) {
            int index = i;
            button(10 + i * 89, TAB_Y, 86, names[i], () -> { noticeUntil=0; tab=index; rebuildWidgets(); }).setEnabled(tab != i);
        }
        if (tab == 0) {
            for (int i = 0; i < 32; i++) getPrimaryLayer().add(new Channel(i));
            button(180, 133, 94, page==0 ? "PIN 16–31  >" : "<  PIN 00–15", () -> { page ^= 1; rebuildWidgets(); });
        } else if (tab == 1) {
            // Reserve six pixels for the vanilla scroll bar outside the text widget.
            editor = addRenderableWidget(new CodeEditor(x+10, y+43, 264, 104));
            editor.setCharacterLimit(Math.max(Plc.codeLimit(), draft.getString("code").length()));
            editor.setValue(draft.getString("code"));
            editor.setValueListener(s -> draft.putString("code", s));
            getPrimaryLayer().add(new Budget());
            button(10,185,28,menu.paused() ? tr("run") : tr("pause"),
                    () -> control(menu.paused() ? PlcMenu.RUN : PlcMenu.PAUSE), PlcMenu.RUN);
            stepButton = button(42,185,28,tr("step"), () -> control(PlcMenu.STEP), PlcMenu.STEP);
            stepButton.setEnabled(menu.hasProgram());
            button(74,185,28,tr("reset"), () -> control(PlcMenu.RESET), PlcMenu.RESET);
            button(106,185,24,tr("format"),editor::formatCode, FORMAT);
            button(134,185,68,tr("copy"),this::copy);
            button(206,185,68,tr("paste"),this::paste);
        } else {
            button(10,helpNav,76,tr("previous"), () -> { helpPage--; rebuildWidgets(); }).setEnabled(helpPage > 0);
            button(198,helpNav,76,tr("next"), () -> { helpPage++; rebuildWidgets(); }).setEnabled(helpPage+1 < PlcHelp.PAGES.size());
            button(10,helpNav+22,130,tr("prompt"), () -> {
                minecraft.keyboardHandler.setClipboard(PlcHelp.prompt());
                notifyUser(tr("copied_prompt"));
            });
            button(144,helpNav+22,130,tr("open"),this::reference);
        }
        if (tab == 1) button(180,206,94,tr("apply"),this::apply);
    }
    private final class Channel extends UIElement {
        private final int index;

        Channel(int index) {
            super(PlcScreen.this.getPrimaryLayer());
            this.index = index;
            setPosAndSize(left(index) - PlcScreen.this.x - 1, top(index) - PlcScreen.this.y - 1, 18, 18);
        }

        @Override public boolean onMousePressed(MouseButton button) {
            if (!isMouseOver()) return false;
            if (button == MouseButton.RIGHT) setChannel(key(index), ItemStack.EMPTY);
            else if (button == MouseButton.LEFT && !menu.getCarried().isEmpty())
                setChannel(key(index), menu.getCarried());
            return true;
        }

        @Override public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
            hint.theme(this).drawSlot(g, x+1, y+1, 16, 16);
            g.fill(x+1, y+1, x+17, y+17, index % 2 == 0 ? 0xffffc6c6 : 0xffc2e1ff);
            g.renderItem(ItemStack.of(draft.getCompound(key(index))), x+1, y+1);
            if (isMouseOver()) g.fill(x+1, y+1, x+17, y+17, 0x80ffffff);
        }
    }

    /** Discrete slider with matching pointer and keyboard increments. */
    private final class Budget extends UIElement {
        private boolean sliding;
        private boolean selected;

        Budget() {
            super(PlcScreen.this.getPrimaryLayer());
            setPosAndSize(10, 163, 264, 18);
        }

        private void adjust() {
            double fraction = Math.max(0, Math.min(1, (getMouseX()-4)/(getWidth()-8.0)));
            budget = 8 + 8 * (int) Math.round(fraction * (Plc.limit()/8-1));
        }

        @Override public boolean onMousePressed(MouseButton button) {
            selected = isMouseOver() && button == MouseButton.LEFT;
            if (!selected) return false;
            PlcScreen.this.setFocused(null);
            sliding = true;
            adjust();
            return true;
        }
        @Override public boolean onMouseDragged(MouseButton button, double dx, double dy) {
            if (sliding) adjust();
            return sliding;
        }
        @Override public void onMouseReleased(MouseButton button) { sliding = false; }
        @Override public boolean onKeyPressed(int key, int scan, int mods) {
            if (!selected || (key != 263 && key != 262)) return false;
            budget = Math.max(8, Math.min(Plc.limit(), budget + (key == 263 ? -8 : 8)));
            return true;
        }
        @Override public void render(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
            int limit = Plc.limit();
            int pos = (int) Math.round((w-8.0)*(budget-8)/Math.max(1, limit-8));
            g.fill(x,y,x+w,y+h,0xff26333a);
            g.fill(x+1,y+1,x+pos+4,y+h-1,0xff396e74);
            hint.theme(this).drawButton(g,x+pos,y,8,h,isMouseOver() || sliding,true);
            g.drawCenteredString(getFont(),tr("budget", budget, limit),x+w/2,y+5,0xffffff);
        }
    }

    /** The gutter follows the same visual rows as the vanilla text field. */
    private final class CodeEditor extends MultiLineEditBox {
        private static final int GUTTER = 21;
        private final java.util.List<String> labels = new java.util.ArrayList<>();
        private String numbered;

        CodeEditor(int left, int top, int width, int height) {
            super(PlcScreen.this.font, left + GUTTER, top, width - GUTTER - 6, height,
                    Component.literal("PIN[1] = PIN[0];"), PlcScreen.this.title);
        }

        private boolean selecting;

        /** Keep the active end of a backward selection when shifting a block. */
        @Override public boolean keyPressed(int key, int scan, int modifiers) {
            boolean enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
            if (!enter && key != GLFW.GLFW_KEY_TAB) return super.keyPressed(key, scan, modifiers);
            var field = ((MultilineFieldAccess) (Object) this).frostedheart$getTextField();
            int anchor = ((PlcSelectionAccess) (Object) field).frostedheart$getSelectionAnchor();
            int cursor = field.cursor();
            boolean backwards = cursor < anchor;
            var edit = PlcIndent.edit(field.value(), Math.min(anchor, cursor), Math.max(anchor, cursor),
                    enter, (modifiers & GLFW.GLFW_MOD_SHIFT) != 0);
            replaceText(field, edit, backwards);
            return true;
        }

        private void formatCode() {
            var field = ((MultilineFieldAccess) (Object) this).frostedheart$getTextField();
            String source = field.value();
            String text = ScriptFormatter.format(source, field.characterLimit());
            if (text.equals(source)) return;
            int anchor = ((PlcSelectionAccess) (Object) field).frostedheart$getSelectionAnchor();
            int cursor = field.cursor();
            replaceText(field, new PlcIndent(text,
                    ScriptFormatter.position(source, text, Math.min(anchor, cursor)),
                    ScriptFormatter.position(source, text, Math.max(anchor, cursor))), cursor < anchor);
        }

        private void replaceText(MultilineTextField field, PlcIndent edit, boolean backwards) {
            if (edit.text().length() > field.characterLimit()) return;
            field.setSelecting(false);
            double scroll = scrollAmount();
            field.setValue(edit.text());
            field.seekCursor(Whence.ABSOLUTE, backwards ? edit.end() : edit.start());
            field.setSelecting(true);
            setScrollAmount(scroll);
            field.seekCursor(Whence.ABSOLUTE, backwards ? edit.start() : edit.end());
            field.setSelecting(false);
        }

        private void positionCursor(double mx, double my, boolean extend) {
            var field = ((MultilineFieldAccess) (Object) this).frostedheart$getTextField();
            field.setSelecting(extend);
            field.seekCursorToPoint(Math.max(0, mx - getX() - innerPadding()),
                    my - getY() - innerPadding() + scrollAmount());
            field.setSelecting(false);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            // The 1.20.1 scroll widget consumes content clicks before the editor can seek.
            selecting = button == 0 && withinContentAreaPoint(mx, my) && mx < getX() + getWidth();
            if (!selecting) return super.mouseClicked(mx, my, button);
            positionCursor(mx, my, hasShiftDown());
            return true;
        }

        @Override
        public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
            if (!selecting || button != 0) return super.mouseDragged(mx, my, button, dx, dy);
            positionCursor(mx, my, true);
            return true;
        }

        @Override
        public boolean mouseReleased(double mx, double my, int button) {
            selecting = false;
            return super.mouseReleased(mx, my, button);
        }

        /** Use the gutter's wrapped row mapping. A step never moves the caret in an edited draft. */
        private void focusStop(int line) {
            String text = getValue();
            if (line <= 0 || !text.equals(menu.source())) return;
            if (!text.equals(numbered)) numberRows(text);
            int row = labels.indexOf(Integer.toString(line));
            if (row < 0) return;
            var field = ((MultilineFieldAccess) (Object) this).frostedheart$getTextField();
            field.setSelecting(false);
            field.seekCursorToPoint(0, row * PlcScreen.this.font.lineHeight);
            int centered = innerPadding() + row * PlcScreen.this.font.lineHeight
                    - (getHeight() - PlcScreen.this.font.lineHeight) / 2;
            setScrollAmount(Math.max(0, Math.min(centered, getMaxScrollAmount())));
            PlcScreen.this.setFocused(this);
        }

        private void numberRows(String text) {
            numbered = text;
            labels.clear();
            int[] line = {1};
            PlcScreen.this.font.getSplitter().splitLines(text, getWidth() - totalInnerPadding(),
                    net.minecraft.network.chat.Style.EMPTY, false, (style, start, end) -> {
                        boolean first = start == 0 || text.charAt(start - 1) == '\n';
                        labels.add(first ? Integer.toString(line[0]++) : "");
                    });
            if (labels.isEmpty() || text.endsWith("\n")) labels.add(Integer.toString(line[0]));
        }

        @Override
        protected void renderDecorations(GuiGraphics g) {
            super.renderDecorations(g);
            if (!getValue().equals(numbered)) numberRows(getValue());
            int left = getX() - GUTTER;
            int bottom = getY() + getHeight();
            g.fill(left, getY(), getX(), bottom, 0xff25313a);
            var face = PlcScreen.this.font;
            boolean applied = getValue().equals(menu.source());
            String marker = applied && menu.lastLine() > 0 ? Integer.toString(menu.lastLine()) : "";
            int accent = menu.stop() == Plc.Stop.ERROR ? 0xffad3232 : 0xff996212;
            if (menu.lastLine() > 0) {
                String info = applied ? tr("line", marker, tr("stop." + menu.stop().name())) : tr("edited");
                g.drawString(face, info, left, bottom+3, menu.stop() == Plc.Stop.ERROR ? 0xffffab93 : 0xffffcb78, false);
            }
            int first = (int) scrollAmount() / face.lineHeight;
            g.enableScissor(left, getY()+1, getX(), bottom-1);
            for (int row = first; row < labels.size(); row++) {
                int top = getY() + innerPadding() + row * face.lineHeight - (int) scrollAmount();
                if (top >= bottom) break;
                String label = labels.get(row);
                if (label.isEmpty()) continue;
                boolean stopped = label.equals(marker);
                if (stopped) g.fill(left, top-1, getX(), top+face.lineHeight-1, accent);
                int width = face.width(label);
                float scale = Math.min(1f, (GUTTER - 3f) / width);
                g.pose().pushPose();
                g.pose().translate(getX()-2, top + (1-scale)*face.lineHeight/2, 0);
                g.pose().scale(scale, scale, 1);
                g.drawString(face, label, -width, 0, stopped ? 0xffffffff : 0xffb7c9d3, false);
                g.pose().popPose();
            }
            g.disableScissor();
        }
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (getFocused() instanceof CodeEditor editor && button == 0) {
            editor.mouseReleased(mx, my, button);
            setDragging(false);
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (tab == 1 && button == 0 && isDragging()
                && getFocused() instanceof CodeEditor)
            return getFocused().mouseDragged(mx, my, button, dx, dy);
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    private void apply() {
        try {
            String code = draft.getString("code");
            Plc.checkLength(code);
            Plc.compile(code);
            draft.putInt("budget", budget);
            awaitingSteps = 0;
            PlcApply.send(menu.getBlock().getBlockPos(), draft);
            status = "";
            notifyUser(tr("submitted"));
        } catch (RuntimeException e) { noticeUntil=0; status=PlcSource.diagnostic(PlcSource.message(e)).getString(); }
    }
    private void copy() {
        try {
            var bytes = new ByteArrayOutputStream();
            var data = draft.copy();
            data.remove("budget");
            data.putString("code", draft.getString("code"));
            PlcSource.channels(data);
            NbtIo.writeCompressed(PlcSource.pack(data),bytes);
            minecraft.keyboardHandler.setClipboard("PLC1:"+Base64.getEncoder().encodeToString(bytes.toByteArray()));
            notifyUser(tr("copied"));
        } catch (Exception e) { noticeUntil=0; status=PlcSource.diagnostic(PlcSource.message(e)).getString(); }
    }
    private void paste() {
        try {
            String text = minecraft.keyboardHandler.getClipboard();
            var data = PlcSource.clipboard(text);
            if (data.getString("code").length() > Plc.codeLimit()) {
                noticeUntil = 0;
                status = tr("limit", Plc.codeLimit());
                return;
            }
            draft=data;
            rebuildWidgets();
            noticeUntil=0; status=tr("imported");
        } catch (Exception e) { noticeUntil=0; status=tr("invalid"); }
    }
    private void reference() {
        try {
            var path = minecraft.gameDirectory.toPath().resolve("plc-api.html");
            Files.writeString(path, PlcHelp.html());
            Util.getPlatform().openFile(path.toFile());
        } catch (Exception e) { noticeUntil=0; status=PlcSource.diagnostic(PlcSource.message(e)).getString(); }
    }
    private int left(int i) { return x + 33 + i / 2 % 4 * 67 + i % 2 * 18; }
    private int top(int i) { return y + 44 + i / 8 * 21; }
    private String key(int i) { return "s" + (page * 32 + i); }

    /** Enumerate only visible frequency slots, in screen coordinates, for optional item browsers. */
    public void forEachChannel(java.util.function.BiConsumer<Rect2i, java.util.function.Consumer<ItemStack>> target) {
        if (draft == null || tab != 0) return;
        int currentPage = page;
        for (int i = 0; i < 32; i++) {
            String slot = key(i);
            target.accept(new Rect2i(left(i)-1, top(i)-1, 18, 18), stack -> {
                if (tab == 0 && page == currentPage && !stack.isEmpty()) setChannel(slot, stack);
            });
        }
    }

    private void setChannel(String slot, ItemStack stack) {
        if (stack.isEmpty()) draft.remove(slot);
        else draft.put(slot, stack.copyWithCount(1).save(new CompoundTag()));
        noticeUntil = 0;
        status = tr("pending");
    }

    private int channelAt(double mx, double my) {
        if (tab == 0) {
            for (int i = 0; i < 32; i++) {
                if (mx >= left(i)-1 && mx < left(i)+17 && my >= top(i)-1 && my < top(i)+17) return i;
            }
        }
        return -1;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (editor != null && key == GLFW.GLFW_KEY_L
                && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && (modifiers & GLFW.GLFW_MOD_ALT) != 0) {
            editor.formatCode();
            return true;
        }
        // Keep inventory shortcuts out of script input.
        if (key != 256 && getFocused() instanceof MultiLineEditBox editor) {
            editor.keyPressed(key, scan, modifiers);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private void drawStatus(GuiGraphics g) {
        g.drawString(font, font.substrByWidth(title, imageWidth - 20).getString(), 10, 6, 0xffe1e9ec, false);
        String msg = message();
        if (tab == 0) {
            var lines = font.split(Component.literal(msg), 94);
            int color = menu.error().isEmpty() ? 0xffffcb78 : 0xffffab93;
            for (int i = 0; i < Math.min(4, lines.size()); i++)
                g.drawString(font, lines.get(i), 180, 189 + i * font.lineHeight, color, false);
        } else {
            g.drawString(font, font.plainSubstrByWidth(msg, 166), 10, imageHeight-15, 0xffffcb78, false);
        }
    }

    private String message() {
        if (draft == null) return menu.error().isEmpty() ? tr("loading") : PlcSource.diagnostic(menu.error()).getString();
        if (Util.getMillis() < noticeUntil) return notice;
        if (!menu.error().isEmpty()) return PlcSource.diagnostic(menu.error()).getString();
        String mode = !menu.hasProgram() ? tr("empty") : menu.paused() ? tr("paused") : tr("running");
        return status.isEmpty() ? mode : mode + " (" + status + ")";
    }

    private void drawPanel(GuiGraphics g, int x, int y) {
        int right = x + imageWidth, bottom = y + imageHeight;
        g.fill(x-5,y-5,right+5,bottom+5,0xff081119);
        g.fill(x-4,y-4,right+4,bottom+4,0xff435765);
        g.fill(x-4,y-4,right+4,y-3,0xff607785);
        g.fill(x-2,y-2,right+2,bottom+2,0xff111c24);
        g.fill(x,y,right,y+39,0xff273943);
        g.fill(x,y+39,right,y+40,0xffcb984d);
        g.fill(x,y+(tab == 0 ? 129 : tab == 1 ? 161 : helpNav-4),right,bottom,0xff223039);
        if (tab == 2) {
            var pageText = PlcHelp.PAGES.get(helpPage);
            g.drawString(font, pageText.title(), x+11, y+45, 0xffffe4ad, false);
            g.fill(x+10,y+58,x+274,y+59,0xff435765);
            g.drawWordWrap(font, Component.literal(pageText.body()), x+11, y+64, 262, 0xffe1e9ec);
            String counter = (helpPage+1) + " / " + PlcHelp.PAGES.size();
            g.drawString(font, counter, x+142-font.width(counter)/2, y+helpNav+5, 0xffe1e9ec, false);
        }
        if (draft == null || tab != 0) return;
        for (int i = 0; i < 32; i += 2) {
            int a = left(i), b = top(i);
            int pin = page * 16 + i / 2;
            int strength = menu.effective(pin);
            int background = net.minecraft.util.FastColor.ARGB32.lerp(strength / 15f, 0xff444b50, 0xffbc2026);
            g.fill(a-23, b-1, a-1, b+17, background);
            // One pixel per level. A full bar is fifteen pixels long.
            g.fill(a-20, b, a-20+menu.input(pin), b+2, 0xff80eaff);
            g.fill(a-20, b+14, a-20+menu.output(pin), b+16, 0xffffc052);
            g.drawString(font, pin < 10 ? "0"+pin : ""+pin, a-18, b+4, 0xfff0cd86, false);
        }
        g.fill(x+9, y+128, x+275, y+129, 0xff435765);
        g.drawString(font, playerInventoryTitle, x+10, y+135, 0xffe1e9ec, false);
        for (var slot : menu.slots) {
            int sx = x + slot.x, sy = y + slot.y;
            g.fill(sx-1, sy-1, sx+17, sy+17, 0xff435765);
            g.fill(sx, sy, sx+16, sy+16, 0xff111c24);
        }
        g.drawString(font, tr("set"), x+180, y+158, 0xffe1e9ec, false);
        g.drawString(font, tr("clear"), x+180, y+171, 0xffe1e9ec, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        renderTooltip(g, mx, my);
        if (draft != null && tab == 0 && menu.getCarried().isEmpty()) {
            int slot = channelAt(mx, my);
            for (int i = 0; i < 32; i += 2) {
                int a = left(i), b = top(i);
                if (mx < a-23 || mx >= a+35 || my < b-1 || my >= b+17) continue;
                int pin = page * 16 + i / 2;
                var lines = new java.util.ArrayList<Component>();
                if (slot >= 0) {
                    ItemStack item = ItemStack.of(draft.getCompound(key(slot)));
                    if (!item.isEmpty()) lines.addAll(getTooltipFromItem(minecraft, item));
                }
                lines.add(Component.literal(tr("pin", pin)));
                lines.add(Component.literal(tr("input", menu.input(pin))).withStyle(net.minecraft.ChatFormatting.AQUA));
                lines.add(Component.literal(tr("output", menu.output(pin))).withStyle(net.minecraft.ChatFormatting.GOLD));
                lines.add(Component.literal(tr("effective", menu.effective(pin))));
                g.renderComponentTooltip(font, lines, mx, my);
                break;
            }
        }
        if (!message().isEmpty() && (tab == 0 ? isHovering(180, 188, 94, 40, mx, my)
                : isHovering(10, imageHeight-20, 166, 18, mx, my)))
            g.renderComponentTooltip(font, java.util.List.of(Component.literal(message())), mx, my);
    }
}
