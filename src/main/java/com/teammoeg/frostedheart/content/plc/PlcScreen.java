package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.kscript.ScriptProgram;
import net.minecraft.Util;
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
    private int helpPage;
    private TextButton toggle, stepButton;

    private void control(int action) {
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
    }

    @Override
    public void containerTick() {
        super.containerTick();
        if (tab == 1 && toggle != null) {
            toggle.setTitle(Component.literal(menu.paused() ? "运行" : "暂停"));
            stepButton.setEnabled(menu.hasProgram());
        }
    }
    private String notice = "";
    private long noticeUntil;

    private void notifyUser(String text) {
        notice = text;
        noticeUntil = Util.getMillis() + 2500;
    }

    private final Plc plc;
    private CompoundTag draft;
    private int x, y, tab, page, budget;
    private String status = "";

    public PlcScreen(PlcMenu menu, Inventory inventory, Component title) {
        super(new Panel(), menu, inventory, title);
        ((Panel) getPrimaryLayer()).owner = this;
        imageWidth = 284;
        imageHeight = 222;
        plc = menu.getBlock();
        draft = plc.config.copy();
        budget = draft.contains("budget") ? Math.min(Plc.limit(), draft.getInt("budget")) : Plc.limit();
    }

    /** CUI owns the page lifecycle. The native multiline editor retains IME and clipboard handling. */
    private static final class Panel extends PrimaryLayer {
        private PlcScreen owner;

        @Override public void addChildUIElements() { owner.buildPage(); }
        @Override public void alignWidgets() { setSize(284, 222); }
        @Override public void drawBackground(GuiGraphics g, int x, int y, int w, int h, RenderingHint hint) {
            owner.drawPanel(g, x, y);
        }
        @Override public void drawForeground(GuiGraphics g, int x, int y, int w, int h) {
            owner.drawStatus(g);
        }
    }

    private TextButton button(int left, int top, int w, String label, Runnable action) {
        var control = new TextButton(getPrimaryLayer(), Component.literal(label), CIcons.nop()) {
            @Override public boolean renderTitleInCenter() { return true; }
            @Override public void onClicked(MouseButton mouse) {
                if (mouse == MouseButton.LEFT) action.run();
            }
        };
        control.setPosAndSize(left, top, w, 18);
        getPrimaryLayer().add(control);
        return control;
    }

    private void buildPage() {
        x = leftPos;
        y = topPos;
        menu.setSlotVisible(tab == 0);
        String[] names = {"IO 控制", "脚本编写", "帮助"};
        for (int i=0; i<3; i++) {
            int index = i;
            button(40+i*79, 7, 77, names[i], () -> { noticeUntil=0; tab=index; rebuildWidgets(); }).setEnabled(tab != i);
        }
        if (tab == 0) {
            for (int i = 0; i < 32; i++) getPrimaryLayer().add(new Channel(i));
            button(180, 121, 94, page==0 ? "PIN 16–31  >" : "<  PIN 00–15", () -> { page ^= 1; rebuildWidgets(); });
        } else if (tab == 1) {
            // Reserve six pixels for the vanilla scroll bar outside the text widget.
            var editor = addRenderableWidget(new CodeEditor(x+10, y+31, 264, 104));
            editor.setCharacterLimit(Math.max(Plc.codeLimit(), draft.getString("code").length()));
            editor.setValue(draft.getString("code"));
            editor.setValueListener(s -> draft.putString("code", s));
            getPrimaryLayer().add(new Budget());
            toggle = button(10,173,46,menu.paused() ? "运行" : "暂停",
                    () -> control(menu.paused() ? PlcMenu.RUN : PlcMenu.PAUSE));
            stepButton = button(58,173,44,"步进", () -> control(PlcMenu.STEP));
            stepButton.setEnabled(menu.hasProgram());
            button(104,173,44,"重置", () -> control(PlcMenu.RESET));
            button(150,173,61,"复制配置",this::copy);
            button(213,173,61,"粘贴配置",this::paste);
        } else {
            button(10,150,76,"上一页", () -> { helpPage--; rebuildWidgets(); }).setEnabled(helpPage > 0);
            button(198,150,76,"下一页", () -> { helpPage++; rebuildWidgets(); }).setEnabled(helpPage+1 < PlcHelp.PAGES.size());
            button(10,173,130,"复制 Agent 提示词", () -> {
                minecraft.keyboardHandler.setClipboard(PlcHelp.prompt());
                notifyUser("已复制 Agent 提示词");
            });
            button(144,173,130,"打开 API 参考",this::reference);
        }
        if (tab != 2) button(180,194,94,"编译并应用",this::apply);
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
            setPosAndSize(10, 151, 264, 18);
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
            g.drawCenteredString(getFont(),budget+" / "+limit+" 指令每 tick",x+w/2,y+5,0xffffff);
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
            boolean applied = getValue().equals(plc.config.getString("code"));
            String marker = applied && menu.lastLine() > 0 ? Integer.toString(menu.lastLine()) : "";
            int accent = menu.stop() == Plc.Stop.ERROR ? 0xffad3232 : 0xff996212;
            if (menu.lastLine() > 0) {
                String info = applied ? "第 " + marker + " 行 · " + menu.stop().label : "草稿已修改，已隐藏执行位置";
                g.drawString(face, info, left, bottom+3, accent, false);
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
            if (!code.isBlank()) ScriptProgram.compile(code);
            draft.putInt("budget", budget);
            PlcApply.send(plc.getBlockPos(), draft);
            status = "";
            notifyUser("编译通过，已提交");
        } catch (RuntimeException e) { noticeUntil=0; status=e.toString(); }
    }
    private void copy() {
        try {
            var bytes = new ByteArrayOutputStream();
            var data = draft.copy();
            data.remove("budget");
            data.putString("code", draft.getString("code"));
            NbtIo.writeCompressed(PlcSource.pack(data),bytes);
            minecraft.keyboardHandler.setClipboard("PLC1:"+Base64.getEncoder().encodeToString(bytes.toByteArray()));
            notifyUser("已复制代码和频道");
        } catch (Exception e) { noticeUntil=0; status=e.toString(); }
    }
    private void paste() {
        try {
            String text = minecraft.keyboardHandler.getClipboard();
            if (!text.startsWith("PLC1:")) throw new IOException();
            var data = NbtIo.readCompressed(new ByteArrayInputStream(Base64.getDecoder().decode(text.substring(5))));
            data = PlcSource.unpack(data);
            if (!data.contains("code",8)) throw new IOException();
            if (data.getString("code").length() > Plc.codeLimit()) {
                noticeUntil = 0;
                status = "代码超过 " + Plc.codeLimit() + " 字符";
                return;
            }
            draft=data;
            rebuildWidgets();
            noticeUntil=0; status="已导入，编译后生效";
        } catch (Exception e) { noticeUntil=0; status="无效的 PLC 配置"; }
    }
    private void reference() {
        try {
            var path = minecraft.gameDirectory.toPath().resolve("plc-api.html");
            Files.writeString(path, PlcHelp.html());
            Util.getPlatform().openFile(path.toFile());
        } catch (Exception e) { noticeUntil=0; status=e.toString(); }
    }
    private int left(int i) { return x + 33 + i / 2 % 4 * 67 + i % 2 * 18; }
    private int top(int i) { return y + 32 + i / 8 * 21; }
    private String key(int i) { return "s" + (page * 32 + i); }

    /** Enumerate only visible frequency slots, in screen coordinates, for optional item browsers. */
    public void forEachChannel(java.util.function.BiConsumer<Rect2i, java.util.function.Consumer<ItemStack>> target) {
        if (tab != 0) return;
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
        status = "尚未应用";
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
        // Keep inventory shortcuts out of script input.
        if (key != 256 && getFocused() instanceof MultiLineEditBox editor) {
            editor.keyPressed(key, scan, modifiers);
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private void drawStatus(GuiGraphics g) {
        g.drawString(font, title, 11, 12, 0x343434, false);
        String msg = message();
        g.drawString(font, font.plainSubstrByWidth(msg, tab == 0 ? 94 : 166),
                tab == 0 ? 180 : 10, tab == 0 ? 180 : 199, 0x713716, false);
    }

    private String message() {
        if (Util.getMillis() < noticeUntil) return notice;
        if (!plc.error.isEmpty()) return plc.error;
        String mode = menu.paused() ? "已暂停" : menu.hasProgram() ? "运行中" : "无程序";
        return status.isEmpty() ? mode : mode + " · " + status;
    }

    private void drawPanel(GuiGraphics g, int x, int y) {
        var theme = getPrimaryLayer().theme();
        theme.drawUIBackground(g, x, y, imageWidth, imageHeight);
        if (tab == 2) {
            var pageText = PlcHelp.PAGES.get(helpPage);
            g.drawString(font, pageText.title(), x+11, y+33, 0x274658, false);
            g.fill(x+10,y+46,x+274,y+47,0xff858585);
            g.drawWordWrap(font, Component.literal(pageText.body()), x+11, y+52, 262, 0x343434);
            String counter = (helpPage+1) + " / " + PlcHelp.PAGES.size();
            g.drawString(font, counter, x+142-font.width(counter)/2, y+155, 0x343434, false);
        }
        if (tab != 0) return;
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
        g.fill(x+9, y+116, x+275, y+117, 0xff858585);
        g.drawString(font, playerInventoryTitle, x+10, y+123, 0x343434, false);
        for (var slot : menu.slots) theme.drawSlot(g, x+slot.x, y+slot.y, 16, 16);
        g.drawString(font, "拿起物品左键复制", x+180, y+146, 0x343434, false);
        g.drawString(font, "右键清空频道格", x+180, y+159, 0x343434, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        renderTooltip(g, mx, my);
        if (tab == 0 && menu.getCarried().isEmpty()) {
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
                lines.add(Component.literal("PIN[" + pin + "]  ·  已应用频道"));
                lines.add(Component.literal("输入  " + menu.input(pin) + " / 15").withStyle(net.minecraft.ChatFormatting.AQUA));
                lines.add(Component.literal("输出  " + menu.output(pin) + " / 15").withStyle(net.minecraft.ChatFormatting.GOLD));
                lines.add(Component.literal("有效强度  " + menu.effective(pin) + " / 15"));
                g.renderComponentTooltip(font, lines, mx, my);
                break;
            }
        }
        if (!message().isEmpty() && (tab == 0 ? isHovering(180, 176, 94, 16, mx, my)
                : isHovering(10, 194, 166, 18, mx, my)))
            g.renderComponentTooltip(font, java.util.List.of(Component.literal(message())), mx, my);
    }
}
