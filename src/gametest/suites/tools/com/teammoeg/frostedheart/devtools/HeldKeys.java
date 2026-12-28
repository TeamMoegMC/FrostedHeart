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

package com.teammoeg.frostedheart.devtools;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import org.lwjgl.glfw.GLFW;

/**
 * Keys and mouse buttons the agent bridge keeps down, to walk, dig, sneak or shift-click.
 * <p>
 * Presses and releases go through the same handlers as real input. Vanilla forgets held keys whenever a screen opens or
 * the window loses focus, so in the world they are set again every tick. Code that asks for the key state instead of
 * listening for it, such as {@code Screen.hasShiftDown()}, is answered by {@code SystemInputMixin}. Code that asks GLFW for a
 * mouse button directly cannot see a held button.
 */
public final class HeldKeys {
    private static final Set<InputConstants.Key> HELD = new LinkedHashSet<>();
    /** {@code MouseHandler.mouseGrabbed}. Digging needs it, and setting the field leaves the user's cursor alone. */
    private static final String MOUSE_GRABBED = "f_91520_";
    private static boolean borrowedGrab;

    private HeldKeys() {}

    /** @return whether the bridge holds the keyboard key with this GLFW code */
    public static boolean isHeld(int keyCode) {
        for (InputConstants.Key key : HELD) if (key.getType() == InputConstants.Type.KEYSYM && key.getValue() == keyCode) return true;
        return false;
    }

    static List<String> names() {
        return HELD.stream().map(InputConstants.Key::getName).toList();
    }

    static void set(Minecraft mc, InputConstants.Key key, boolean down) {
        if (down == HELD.contains(key)) return;
        if (down) {
            HELD.add(key);
            claim(mc);
            AgentClientBridge.edge(mc, key, GLFW.GLFW_PRESS);
            return;
        }
        HELD.remove(key);
        AgentClientBridge.edge(mc, key, GLFW.GLFW_RELEASE);
        if (borrowedGrab && !holdsMouse()) {
            borrowedGrab = false;
            ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mc.mouseHandler, false, MOUSE_GRABBED);
        }
        if (HELD.isEmpty())
            mc.setWindowActive(GLFW.glfwGetWindowAttrib(mc.getWindow().getWindow(), GLFW.GLFW_FOCUSED) == GLFW.GLFW_TRUE);
    }

    /** Runs before vanilla reads its key mappings. A screen gets no movement keys, as with real input. */
    static void tick(Minecraft mc) {
        if (HELD.isEmpty() || mc.screen != null || mc.player == null) return;
        claim(mc);
        for (KeyMapping mapping : mc.options.keyMappings)
            if (HELD.contains(mapping.getKey()) && !mapping.isDown()) mapping.setDown(true);
    }

    /** Much input code ignores an unfocused window, and the agent's window usually is one. */
    private static void claim(Minecraft mc) {
        mc.setWindowActive(true);
        if (mc.screen == null && holdsMouse() && !mc.mouseHandler.isMouseGrabbed()) {
            borrowedGrab = true;
            ObfuscationReflectionHelper.setPrivateValue(MouseHandler.class, mc.mouseHandler, true, MOUSE_GRABBED);
        }
    }

    private static boolean holdsMouse() {
        return HELD.stream().anyMatch(key -> key.getType() == InputConstants.Type.MOUSE);
    }
}
