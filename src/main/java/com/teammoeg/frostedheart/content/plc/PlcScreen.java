package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.kscript.ScriptProgram;
import com.teammoeg.frostedheart.FHNetwork;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.io.*;
import java.nio.file.Files;
import java.util.Base64;

/** Client draft shared by all three tabs. */
public class PlcScreen extends Screen {
    private static final String GUIDE = """
            先在 IO 控制页选背包物品，再点频道格。
            给 0 和 1 配置不同频道，编译以下代码
            PIN[1] = 15 - PIN[0];
            KScript 支持 let、if、for 和函数。
            值基于 NBT，数组赋值会复制，没有浏览器 API。
            PIN 固定 32 项，只用下标访问，强度 0 到 15。
            写后立即读到新值，结束或 yield 时才发送。
            yield; 在下一 tick 续跑，结束后下一 tick 重跑。
            预算耗尽仅暂停，未提交的写入会保留。
            """;
    private final Plc plc;
    private CompoundTag draft;
    private int x, y, tab, page, selected = -1, budget;
    private String status = "";

    static void open(Plc plc) { Minecraft.getInstance().setScreen(new PlcScreen(plc)); }
    private PlcScreen(Plc plc) {
        super(Component.literal("PLC"));
        this.plc = plc;
        draft = plc.config.copy();
        budget = draft.contains("budget") ? Math.min(Plc.limit(), draft.getInt("budget")) : Plc.limit();
    }
    public boolean isPauseScreen() { return false; }
    private Button button(int left, int top, int w, String label, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> action.run())
                .bounds(x+left, y+top, w, 18).build());
    }
    protected void init() {
        x = (width-300)/2;
        y = (height-226)/2;
        String[] names = {"IO 控制", "脚本编写", "帮助"};
        for (int i=0; i<3; i++) {
            int index = i;
            button(i*101, 0, 98, names[i], () -> { tab=index; rebuildWidgets(); }).active = tab!=i;
        }
        if (tab == 0) {
            button(213, 23, 87, page==0 ? "下一页  ›" : "‹  上一页", () -> { page ^= 1; rebuildWidgets(); });
        } else if (tab == 1) {
            var editor = addRenderableWidget(new MultiLineEditBox(font,x,y+23,300,125,
                    Component.literal("PIN[1] = PIN[0];"), title));
            editor.setCharacterLimit(16000);
            editor.setValue(draft.getString("code"));
            editor.setValueListener(s -> draft.putString("code", s));
            int steps = Plc.limit()/8-1;
            addRenderableWidget(new AbstractSliderButton(x,y+154,300,18,title,(budget/8-1.0)/Math.max(1,steps)) {
                { updateMessage(); }
                protected void updateMessage() { setMessage(Component.literal(budget+" / "+Plc.limit()+" 指令每 tick")); }
                protected void applyValue() { budget = 8*(1+(int)Math.round(value*steps)); }
            });
            button(0,178,146,"复制配置",this::copy);
            button(154,178,146,"粘贴配置",this::paste);
        } else {
            button(0,175,146,"复制 Agent 提示词", () -> {
                minecraft.keyboardHandler.setClipboard("请为 Minecraft Create 无线 PLC 编写 KScript，只输出可编译的脚本。按以下运行规则，注明频道分配。\n"+GUIDE);
                status="已复制";
            });
            button(154,175,146,"打开 API 参考",this::reference);
        }
        if (tab != 2) button(200,204,100,"编译并应用",this::apply);
    }
    private void apply() {
        try {
            String code = draft.getString("code");
            if (!code.isBlank()) ScriptProgram.compile(code);
            draft.putInt("budget", budget);
            FHNetwork.INSTANCE.sendToServer(new PlcApply(plc.getBlockPos(),draft.copy()));
            status="编译通过，已提交";
        } catch (RuntimeException e) { status=e.toString(); }
    }
    private void copy() {
        try {
            var bytes = new ByteArrayOutputStream();
            var data = draft.copy();
            data.remove("budget");
            data.putString("code", draft.getString("code"));
            NbtIo.writeCompressed(data,bytes);
            minecraft.keyboardHandler.setClipboard("PLC1:"+Base64.getEncoder().encodeToString(bytes.toByteArray()));
            status="已复制代码和频道";
        } catch (Exception e) { status=e.toString(); }
    }
    private void paste() {
        try {
            String text = minecraft.keyboardHandler.getClipboard();
            if (!text.startsWith("PLC1:")) throw new IOException();
            var data = NbtIo.readCompressed(new ByteArrayInputStream(Base64.getDecoder().decode(text.substring(5))));
            if (!data.contains("code",8) || data.getString("code").length()>16000) throw new IOException();
            draft=data;
            rebuildWidgets();
            status="已导入，编译后生效";
        } catch (Exception e) { status="无效的 PLC 配置"; }
    }
    private void reference() {
        try {
            var path = minecraft.gameDirectory.toPath().resolve("plc-api.html");
            Files.writeString(path,"""
                    <!doctype html><meta charset=utf-8><title>PLC · KScript</title>
                    <style>body{max-width:48em;margin:4em auto;font:18px/1.7 system-ui}pre{background:#edf4fa;padding:1em}</style>
                    <h1>PLC · KScript API</h1><pre>""" + GUIDE + """
                    </pre><h2>PIN[index]</h2>
                    <p>索引 0–31。两个物品按顺序组成 Create 频道。双空格表示禁用，输入为 0。
                    每 tick 采样，待发送值优先。写入截为整数并限制到 0–15。同一轮最后一次写入生效。
                    输出持续到改写，写 0 停发。收发共用频道，可能收到自己的信号。</p>
                    <h2>执行控制</h2><p>return; 结束本轮。yield; 提交并暂停一 tick。
                    每档 8 条虚拟机指令，一行可能消耗多条。重新应用或区块重载会重启程序。</p>
                    <h2>示例 · 交替开关</h2><pre>PIN[1] = 15;
                    yield;
                    PIN[1] = 0;</pre>
                    <h2>常用语法</h2><pre>let a = [1, 2];
                    a.push(3);
                    for (let i = 0; i &lt; a.length; i++) { PIN[i] = a[i]; }</pre>
                    """);
            Util.getPlatform().openFile(path.toFile());
        } catch (Exception e) { status=e.toString(); }
    }
    private int left(int i) { return x+(i<32 ? 18+i/2%4*75+i%2*18 : 42+(i-32)%12*18); }
    private int top(int i) { return y+(i<32 ? 44+i/8*19 : 139+(i-32)/12*18); }
    private ItemStack stack(int i) {
        return i<32 ? ItemStack.of(draft.getCompound("s"+(page*32+i))) : minecraft.player.getInventory().getItem(i-32);
    }
    private boolean over(int i,double mx,double my) {
        return mx>=left(i) && mx<left(i)+18 && my>=top(i) && my<top(i)+18;
    }
    public boolean mouseClicked(double mx,double my,int key) {
        if (tab==0) for (int i=0;i<68;i++) if (over(i,mx,my)) {
            String slot="s"+(page*32+i);
            if (i>=32) selected=i;
            else if (key==1) draft.remove(slot);
            else if (selected>=32 && !stack(selected).isEmpty())
                draft.put(slot,stack(selected).copyWithCount(1).save(new CompoundTag()));
            return true;
        }
        return super.mouseClicked(mx,my,key);
    }
    public void render(GuiGraphics g,int mx,int my,float delta) {
        renderBackground(g);
        g.fill(x-5,y-4,x+305,y+226,0xff17232c);
        super.render(g,mx,my,delta);
        if (tab==0) {
            g.drawString(font,"先选背包物品，再点频道格 · 右键清空",x,y+27,0xffb7dfec);
            g.drawString(font,"背包 · 仅复制物品标记",x+42,y+125,0xffb7dfec);
            for (int i=0;i<68;i++) {
                int a=left(i), b=top(i);
                if (i<32 && i%2==0) g.drawString(font,""+(page*16+i/2),a-16,b+5,0xffefc785);
                g.fill(a,b,a+17,b+17,i==selected ? 0xffbd8638 : over(i,mx,my) ? 0xff507486 : 0xff314551);
                g.renderItem(stack(i),a+1,b+1);
            }
        } else if (tab==2) g.drawWordWrap(font,Component.literal(GUIDE),x+5,y+30,290,0xffdcecf0);
        String msg=plc.error.isEmpty() ? status : plc.error;
        g.drawString(font,font.plainSubstrByWidth(msg,193),x,y+209,0xffefc785);
        if (my>=y+204 && mx<x+195 && !msg.isEmpty()) g.renderComponentTooltip(font,java.util.List.of(Component.literal(msg)),mx,my);
    }
}
