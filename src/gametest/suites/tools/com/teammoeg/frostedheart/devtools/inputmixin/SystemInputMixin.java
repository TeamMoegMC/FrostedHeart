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

package com.teammoeg.frostedheart.devtools.inputmixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.teammoeg.frostedheart.devtools.AgentClientBridge;
import com.teammoeg.frostedheart.devtools.HeldKeys;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWCharModsCallbackI;
import org.lwjgl.glfw.GLFWCursorPosCallbackI;
import org.lwjgl.glfw.GLFWKeyCallbackI;
import org.lwjgl.glfw.GLFWMouseButtonCallbackI;
import org.lwjgl.glfw.GLFWScrollCallbackI;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Stands between the game and the system's keyboard and mouse. Targets are listed under their packaged and development names. */
@Mixin(value = InputConstants.class, remap = false)
public abstract class SystemInputMixin {
    /** Keys held by the agent bridge are down. */
    @Inject(method = {"m_84830_", "isKeyDown"}, at = @At("HEAD"), cancellable = true)
    private static void frostedheart$held(long window, int key, CallbackInfoReturnable<Boolean> callback) {
        if (HeldKeys.isHeld(key)) callback.setReturnValue(true);
    }

    /** Someone may be working on this computer: their cursor is neither captured nor moved while an agent plays. */
    @Inject(method = {"m_84833_", "grabOrReleaseMouse"}, at = @At("HEAD"), cancellable = true)
    private static void frostedheart$leaveCursor(long window, int mode, double x, double y, CallbackInfo callback) {
        if (AgentClientBridge.driving()) callback.cancel();
    }

    // Real input arrives through the callbacks below. The bridge calls the game's own handlers and does not pass here. While an agent
    // plays, real input is ignored, or a stray click or Escape in the window would spoil its test. Releases always count, so that no
    // key stays down.

    @ModifyVariable(method = {"m_84844_", "setupKeyboardCallbacks"}, at = @At("HEAD"), argsOnly = true)
    private static GLFWKeyCallbackI frostedheart$keys(GLFWKeyCallbackI game) {
        return (window, key, scancode, action, modifiers) -> {
            if (action == GLFW.GLFW_RELEASE || AgentClientBridge.acceptsRealInput("key", key)) game.invoke(window, key, scancode, action, modifiers);
        };
    }

    @ModifyVariable(method = {"m_84844_", "setupKeyboardCallbacks"}, at = @At("HEAD"), argsOnly = true)
    private static GLFWCharModsCallbackI frostedheart$characters(GLFWCharModsCallbackI game) {
        return (window, character, modifiers) -> {
            if (!AgentClientBridge.driving()) game.invoke(window, character, modifiers);
        };
    }

    @ModifyVariable(method = {"m_84838_", "setupMouseCallbacks"}, at = @At("HEAD"), argsOnly = true)
    private static GLFWMouseButtonCallbackI frostedheart$buttons(GLFWMouseButtonCallbackI game) {
        return (window, button, action, modifiers) -> {
            if (action == GLFW.GLFW_RELEASE || AgentClientBridge.acceptsRealInput("mouse button", button)) game.invoke(window, button, action, modifiers);
        };
    }

    @ModifyVariable(method = {"m_84838_", "setupMouseCallbacks"}, at = @At("HEAD"), argsOnly = true)
    private static GLFWCursorPosCallbackI frostedheart$moves(GLFWCursorPosCallbackI game) {
        return (window, x, y) -> {
            if (!AgentClientBridge.driving()) game.invoke(window, x, y);
        };
    }

    @ModifyVariable(method = {"m_84838_", "setupMouseCallbacks"}, at = @At("HEAD"), argsOnly = true)
    private static GLFWScrollCallbackI frostedheart$scrolls(GLFWScrollCallbackI game) {
        return (window, x, y) -> {
            if (!AgentClientBridge.driving()) game.invoke(window, x, y);
        };
    }
}
