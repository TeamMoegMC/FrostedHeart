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

package com.teammoeg.frostedheart.mixin.client;

import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.teammoeg.chorda.client.CapturableMouseHandler;

import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.util.Mth;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin_MouseCapture implements CapturableMouseHandler {
	@Shadow
	private Minecraft minecraft;
	@Shadow
	private double xpos;
	@Shadow
	private double ypos;
	@Shadow
	private double accumulatedDX;
	@Shadow
	private double accumulatedDY;
	@Shadow
	private boolean ignoreFirstMove;

	@Unique
	private boolean fh$rdpMode;
	@Unique
	private static final long FH_WARP_GRACE_MS = 250;
	@Unique
	private long fh$warpUntil;
	@Unique
	private boolean fh$warpArmed;
	@Unique
	private double fh$preWarpX;
	@Unique
	private double fh$preWarpY;
	private boolean captureMouse;
	private double capturedX;
	private double capturedY;
	@Override
	public boolean isMouseCaptured() {
		return captureMouse;
	}
	@Override
	public void setCaptureMouse(boolean captureMouse) {
		if (fh$rdpMode && this.captureMouse != captureMouse) {
			fh$resetRdpMotion();
		}
		this.captureMouse = captureMouse;
		capturedX=0;
		capturedY=0;
	}

	
	@Override
	public double getAndResetCapturedX() {
		double cx=capturedX;
		capturedX-=cx;
		return cx;
	}
	@Override
	public double getAndResetCapturedY() {
		double cx=capturedY;
		capturedY-=cx;
		return cx;
	}
	public MouseHandlerMixin_MouseCapture() {

	}
	@Shadow
	public abstract boolean isMouseGrabbed();

	/** Discard pending turns and let the controlling pointer establish a fresh origin after a UI transition. */
	@Unique
	private void fh$resetRdpMotion() {
		fh$warpUntil = 0;
		fh$warpArmed = false;
		accumulatedDX = accumulatedDY = 0;
		capturedX = capturedY = 0;
		ignoreFirstMove = true;
	}

	@Override
	public boolean toggleRdpMode() {
		fh$rdpMode = !fh$rdpMode;
		fh$resetRdpMotion();
		if (isMouseGrabbed() && minecraft.isWindowActive()) {
			var window = minecraft.getWindow();
			long handle = window.getWindow();
			GLFW.glfwSetInputMode(handle, GLFW.GLFW_CURSOR, fh$rdpMode ? GLFW.GLFW_CURSOR_HIDDEN : GLFW.GLFW_CURSOR_DISABLED);
			xpos = window.getScreenWidth() / 2;
			ypos = window.getScreenHeight() / 2;
			GLFW.glfwSetCursorPos(handle, xpos, ypos);
		}
		return fh$rdpMode;
	}

	/** GLFW's disabled mode only warps a virtual cursor. Keep the real pointer movable after closing a screen. */
	@ModifyArg(method = "grabMouse", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/platform/InputConstants;grabOrReleaseMouse(JIDD)V"), index = 1)
	private int fh$grabCursorMode(int mode) {
		if (!fh$rdpMode) return mode;
		fh$resetRdpMotion();
		return GLFW.GLFW_CURSOR_HIDDEN;
	}

	/** Accumulate successive positions without repeatedly counting the distance from the window center. */
	@Inject(method = "onMove", at = @At("HEAD"), cancellable = true)
	private void fh$onRdpMove(long handle, double x, double y, CallbackInfo ci) {
		if (!fh$rdpMode || !isMouseGrabbed()) return;
		var window = minecraft.getWindow();
		if (handle != window.getWindow()) return;
		ci.cancel();
		if (!minecraft.isWindowActive()) {
			fh$resetRdpMotion();
			return;
		}

		int centerX = window.getScreenWidth() / 2;
		int centerY = window.getScreenHeight() / 2;
		if (centerX == 0 || centerY == 0) return;
		if (ignoreFirstMove) {
			// A grab can generate a local center event even when the remote pointer never moved.
			if (x == centerX && y == centerY) return;
			ignoreFirstMove = false;
			fh$warpUntil = 0;
			fh$warpArmed = false;
			xpos = x;
			ypos = y;
		}
		double dx = x - xpos;
		double dy = y - ypos;
		// Delayed samples can still refer to the old pointer position after a local warp.
		// Track both paths independently so a late packet cannot undo the recenter.
		if (fh$warpUntil != 0) {
			// A delayed warp echo must not pull the camera back after new movement.
			if (Util.getMillis() >= fh$warpUntil) {
				fh$warpUntil = 0;
			} else if (x == centerX && y == centerY) {
				return;
			}
			double oldDx = x - fh$preWarpX;
			double oldDy = y - fh$preWarpY;
			if (Mth.lengthSquared(oldDx, oldDy) < Mth.lengthSquared(dx, dy)) {
				if (fh$warpUntil != 0) {
					fh$preWarpX = x;
					fh$preWarpY = y;
					fh$addRdpDelta(oldDx, oldDy);
					return;
				}
				// The controlling pointer stayed on its original path. Resume from there.
				dx = oldDx;
				dy = oldDy;
			}
		}
		fh$addRdpDelta(dx, dy);

		double offsetX = Math.abs(x - centerX);
		double offsetY = Math.abs(y - centerY);
		if (fh$warpArmed && (offsetX >= centerX * 0.5 || offsetY >= centerY * 0.5)) {
			// Some clients never mirror a host-side warp. Only warp once per outward crossing.
			fh$warpArmed = false;
			fh$preWarpX = x;
			fh$preWarpY = y;
			fh$warpUntil = Util.getMillis() + FH_WARP_GRACE_MS;
			xpos = centerX;
			ypos = centerY;
			GLFW.glfwSetCursorPos(handle, xpos, ypos);
		} else {
			xpos = x;
			ypos = y;
			if (offsetX < centerX * 0.4 && offsetY < centerY * 0.4) {
				fh$warpArmed = true;
			}
			// Retire the old position before a continuous sweep reaches it again.
			if (fh$warpUntil != 0 && Math.abs(x - fh$preWarpX) < centerX * 0.25
					&& Math.abs(y - fh$preWarpY) < centerY * 0.25) {
				fh$warpUntil = 0;
			}
		}
	}

	/** Feed exactly one consumer, retaining vanilla sensitivity and inversion for camera movement. */
	@Unique
	private void fh$addRdpDelta(double dx, double dy) {
		if (isMouseCaptured()) {
			capturedX += dx;
			capturedY += dy;
		} else {
			accumulatedDX += dx;
			accumulatedDY += dy;
		}
	}

	@Inject(at = @At(value = "INVOKE", target = "Lnet/minecraft/client/MouseHandler;turnPlayer()V"), method = "Lnet/minecraft/client/MouseHandler;onMove(JDD)V", require = 1)
	private void fh$captureMouse(long pWindowPointer, double pXpos, double pYpos, CallbackInfo cbi) {
		if(isMouseCaptured()) {
			if (this.isMouseGrabbed() && this.minecraft.isWindowActive()) {
				double dxpos = pXpos - xpos;
				double dypos = pYpos - ypos;
				this.accumulatedDX-=dxpos;
				this.accumulatedDY-=dypos;
				this.capturedX+=dxpos;
				this.capturedY+=dypos;
			}
		}
	}
}
