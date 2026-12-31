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

package com.teammoeg.chorda.client.cui.base;

import org.lwjgl.glfw.GLFW;

import com.teammoeg.chorda.client.CInputHelper.Cursor;
import com.teammoeg.chorda.client.ClientUtils;
import com.teammoeg.chorda.client.MouseHelper;
import com.teammoeg.chorda.client.RenderingHint;
import com.teammoeg.chorda.client.StencilHelper;
import com.teammoeg.chorda.client.cui.CUIDebugHelper;
import com.teammoeg.chorda.client.cui.editor.EditorManager;
import com.teammoeg.chorda.client.cui.screenadapter.CUIScreen;
import com.teammoeg.chorda.client.cui.theme.Theme;
import com.teammoeg.chorda.client.cui.theme.VanillaTheme;
import com.teammoeg.chorda.compat.jei.JEICompat;

import lombok.Getter;
import lombok.Setter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;

/**
 * 主层，作为Minecraft Screen与CUI层级基础设施之间的桥梁。
 * 是所有CUI界面的顶层容器，负责焦点管理、GUI生命周期（初始化/关闭/返回上一屏幕）、
 * 编辑器对话框管理以及键盘/鼠标事件的顶层分发。
 * <p>
 * Primary layer serving as the bridge between Minecraft Screen and the CUI layer
 * infrastructure. Acts as the top-level container for all CUI interfaces, handling
 * focus management, GUI lifecycle (init/close/back-to-previous-screen), editor dialog
 * management, and top-level keyboard/mouse event dispatching.
 */
public class PrimaryLayer extends UILayer implements LayerHolder,EditorManager {
	UIElement lastFocused;
	Screen prevScreen;
	@Getter
	@Setter
	private CUIScreen screen;
	int mouseX;
	int mouseY;
	boolean hasBackGradient=true;
	boolean refreshRequested;
	public PrimaryLayer() {
		super(null);
		width = 176;
		height = 166;
		prevScreen = Minecraft.getInstance().screen;
		this.setScissorEnabled(false);
		this.theme = VanillaTheme.INSTANCE;
	}
	@Override
	public Theme theme() {
        return theme;
    }


	public final void initGui() {
		if (onInit()) {
			this.refresh();
			finishInit();
		}
	}

	@Override
	public void focusOn(UIElement elm) {
		if(lastFocused==elm)return;
		if (lastFocused != null) {
			((Focusable) lastFocused).setFocused(false);
		}
		if (elm instanceof Focusable f) {
			f.setFocused(true);
			lastFocused = elm;
		}
	}

	@Override
	public Font getFont() {
		return ClientUtils.getMc().font;
	}



	@Override
	public LayerHolder getLayerHolder() {
		return this;
	}
	@Override
	public boolean shouldRenderGradient() {
		return hasBackGradient;
	}
	public void setRenderGradient(boolean renderGradient) {
		this.hasBackGradient = renderGradient;
	}

	@Override
	public boolean onCloseQuery() {
		return true;
	}

	@Override
	public Screen getPrevScreen() {
		if (prevScreen instanceof ChatScreen) {
			return null;
		}

		return prevScreen;
	}

	@Override
	public final void closeGui(boolean openPrevScreen) {
		var mx = Minecraft.getInstance().mouseHandler.xpos();
		var my = Minecraft.getInstance().mouseHandler.ypos();

		var mc = Minecraft.getInstance();

		if (mc.player != null) {
			mc.player.closeContainer();

			if (mc.screen == null) {
				mc.setWindowActive(true);
			}
		}

		if (openPrevScreen && getPrevScreen() != null) {
			mc.setScreen(getPrevScreen());
			GLFW.glfwSetCursorPos(ClientUtils.getMc().getWindow().getWindow(), mx, my);
		}

		onClosed();
	}

	public void back() {
		closeGui(true);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public final void refreshElements() {
		refreshRequested = true;
	}

	@Override
	public final void updateGui(int offX,int offY,double mx, double my, float pt) {
		this.updateRenderInfo(offX,offY,mx, my, pt);
	}
	public void onBeforeRender() {
		if (refreshRequested) {
			refresh();
			refreshRequested = false;
		}
	}
	@Override
	public final void render(GuiGraphics graphics, int x, int y, int w, int h, RenderingHint hint) {
		StencilHelper.resetStencilState();
		hint.themeDefault=this.theme;
		super.render(graphics, x, y, w, h, hint);
		StencilHelper.clearStencil();
		CUIDebugHelper.renderDebug(graphics, x, y, hint, getManager());
	}

	@Override
	public void onClosed() {
		super.onClosed();
		Cursor.reset();
	}

	@Override
	public void drawBackground(GuiGraphics graphics, int x, int y, int w, int h, RenderingHint hint) {
		//CGuiHelper.drawUIBackground(graphics, x, y, w, h);
	}

	public void drawForeground(GuiGraphics graphics, int x, int y, int w, int h) {
	}

	/**
	 * 没有元素要处理的点击会让焦点元素失去焦点；点在物品上时，再像 JEI 自己的列表那样，左键查配方，右键查用途。
	 * <p>
	 * A click that no element handles takes the keyboard focus away. On an item it also does what it does in JEI's own
	 * list: the left button looks up recipes, the right one uses.
	 */
	@Override
	public boolean onMousePressed(MouseButton button) {
		if(super.onMousePressed(button)) {
			return true;
		}
		this.focusOn(null);
		Object ingredient = getIngredientUnderMouse();
		if (ingredient == null) {
			return false;
		}
		switch (button) {
			case LEFT -> JEICompat.showJEIFor(ingredient);
			case RIGHT -> JEICompat.showJEIUsageFor(ingredient);
			default -> {
				return false;
			}
		}
		return true;
	}

	/** An item that can be looked up is something to click, so it gets the hand. */
	@Override
	public Cursor getCursor() {
		Cursor cursor = super.getCursor();
		return cursor == null && getIngredientUnderMouse() != null ? Cursor.HAND : cursor;
	}

	@Override
	public int getX() {
		return 0;
	}

	@Override
	public int getY() {
		return 0;
	}

	/**
	 * 焦点元素；若它已在重建中被移出元素树，则先清除焦点，避免按键落到看不见的旧元素上。
	 * <p>
	 * The focused element. One that a rebuild has removed from the element tree loses focus first, so keys never
	 * go to an element that is no longer on screen.
	 */
	private UIElement focused() {
		if (lastFocused != null && !isAttached(lastFocused)) {
			((Focusable) lastFocused).setFocused(false);
			lastFocused = null;
		}
		return lastFocused;
	}

	/** 键盘是否正由某个元素占着，例如正在输入的文本框。 / Whether an element, such as a text box being typed in, has the keyboard. */
	public boolean isTyping() {
		return focused() instanceof Focusable element && element.isFocused();
	}

	/** Whether every ancestor of {@code element} up to this layer still lists it among its elements. */
	private boolean isAttached(UIElement element) {
		UIElement child = element;
		while (child != this) {
			if (!(child.parent instanceof UILayer layer) || !layer.elements.contains(child)) return false;
			child = layer;
		}
		return true;
	}

	@Override
	public boolean onKeyPressed(int keyCode, int scanCode, int modifiers) {
		UIElement target = focused();
		if (target != null && target.onKeyPressed(keyCode, scanCode, modifiers)) {
			return true;
		} else if (super.onKeyPressed(keyCode, scanCode, modifiers)) {
			return true;
		}
		if(keyCode==GLFW.GLFW_KEY_F12) {
			CUIDebugHelper.toggleDebug();
		}
		return false;
	}

	@Override
	public boolean onMouseScrolled(double scroll) {
		UIElement target = focused();
		if (target != null && target.onMouseScrolled(scroll)) {
			return true;
		}
		return super.onMouseScrolled(scroll);
	}

	@Override
	public boolean onIMEInput(char c, int modifiers) {
		UIElement target = focused();
		if (target != null && target.onIMEInput(c, modifiers)) {
			return true;
		}
		return super.onIMEInput(c, modifiers);
	}

	public boolean isMouseOver(UIElement widget) {
		return MouseHelper.isMouseIn(mouseX, mouseY, widget.getScreenX(), widget.getScreenY(), width, height);

	}

	@Override
	public final void addUIElements() {
		if(dialog!=null)
			add(dialog);
		addChildUIElements();
	}
	public void addChildUIElements() {
		
	};
	@Override
	public void alignWidgets() {
		setSizeToContentSize();
	}

	@Override
	public int getScreenX() {
		return getX();
	}

	@Override
	public int getScreenY() {
		return getY();
	}


	public boolean onInit() {
		return true;
	}

	void finishInit() {
	}

	@Getter
    UIElement dialog;
    public void closeDialog(boolean quit) {
        this.dialog = null;
        if (quit) {
            closeGui();
        }

    }

    public void openDialog(UIElement dialog, boolean refresh) {
        this.dialog = dialog;
        if (refresh)
            this.refreshElements();
    }

	@Override
	public void closeGui() {
		closeGui(true);
		
	}

	@Override
	public CUIScreen getManager() {
		return screen;
	}

	@Override
	public void getTooltip(TooltipBuilder list) {
		super.getTooltip(list);
		CUIDebugHelper.getDebugTooltip(list, getFont(), getManager());
	}


}
