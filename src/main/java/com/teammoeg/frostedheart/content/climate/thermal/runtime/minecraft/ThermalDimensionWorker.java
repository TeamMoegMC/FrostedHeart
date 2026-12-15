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

package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.thermal.solver.ThermalDiagnostics;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Single daemon worker thread per active dimension; main thread owns frame swaps and directory edits. */
public final class ThermalDimensionWorker implements AutoCloseable {
    private static final int STATE_OPEN = 0;
    private static final int STATE_CLOSING = 1;
    private static final int STATE_ABANDONED = 2;
    private static final int STATE_CLOSED = 3;
    private static final int STATE_FAILED = 4;
    private static final int STEP_IDLE = 0;
    private static final int STEP_RUNNING = 1;
    private static final int STEP_READY = 2;
    private static final long CLOSE_JOIN_MS = 50L;

    private final String dimensionName;
    private final TiledThermalField field;
    private final Object wakeLock = new Object();
    private final AtomicInteger lifecycle = new AtomicInteger(STATE_OPEN);
    private final AtomicInteger stepState = new AtomicInteger(STEP_IDLE);
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private final Thread thread;
    private volatile long completedSteps;
    private volatile long totalStepNanos;

    public ThermalDimensionWorker(String dimensionName, TiledThermalField field) {
        this.dimensionName = dimensionName;
        this.field = field;
        this.thread = new Thread(this::workerLoop, "frosted-heart-thermal-" + dimensionName);
        this.thread.setDaemon(true);
        this.thread.start();
    }

    public boolean isStepInFlight() {
        return stepState.get() == STEP_RUNNING;
    }

    public boolean isStepReady() {
        return stepState.get() == STEP_READY;
    }

    public Throwable failure() {
        return failure.get();
    }

    public long completedSteps() {
        return completedSteps;
    }

    public long totalStepNanos() {
        return totalStepNanos;
    }

    public boolean submitStep() {
        if (lifecycle.get() != STATE_OPEN || failure.get() != null) {
            return false;
        }
        if (!stepState.compareAndSet(STEP_IDLE, STEP_RUNNING)) {
            return false;
        }
        synchronized (wakeLock) {
            wakeLock.notify();
        }
        return true;
    }

    public boolean consumeReady() {
        return stepState.compareAndSet(STEP_READY, STEP_IDLE);
    }

    private void workerLoop() {
        try {
            while (lifecycle.get() == STATE_OPEN) {
                if (stepState.get() != STEP_RUNNING) {
                    synchronized (wakeLock) {
                        while (lifecycle.get() == STATE_OPEN && stepState.get() != STEP_RUNNING) {
                            try {
                                wakeLock.wait(250L);
                            } catch (InterruptedException interrupted) {
                                if (lifecycle.get() != STATE_OPEN) {
                                    break;
                                }
                            }
                        }
                    }
                    if (lifecycle.get() != STATE_OPEN) {
                        break;
                    }
                }
                if (stepState.get() != STEP_RUNNING) {
                    continue;
                }
                long started = System.nanoTime();
                boolean readyToPublish = false;
                try {
                    while (lifecycle.get() == STATE_OPEN && !field.advance(Long.MAX_VALUE)) {
                        if (field.idle()) {
                            break;
                        }
                    }
                    if (lifecycle.get() == STATE_OPEN && field.ready()) {
                        completedSteps++;
                        readyToPublish = true;
                    }
                } catch (Throwable error) {
                    failure.compareAndSet(null, error);
                    FHMain.LOGGER.error("Thermal worker failed for dimension {}", dimensionName, error);
                    break;
                } finally {
                    totalStepNanos += System.nanoTime() - started;
                    stepState.set(readyToPublish ? STEP_READY : STEP_IDLE);
                    if (readyToPublish) {
                        ThermalDiagnostics.Observer observer = ThermalDiagnostics.observer;
                        if (observer != null) {
                            observer.roundFinished();
                        }
                    }
                }
            }
        } finally {
            if (failure.get() != null) {
                if (!lifecycle.compareAndSet(STATE_OPEN, STATE_FAILED)) {
                    int state = lifecycle.getAndSet(STATE_CLOSED);
                    if (state == STATE_ABANDONED) {
                        try {
                            field.cancel();
                            field.close();
                        } catch (Throwable ignored) {
                        }
                    }
                }
            } else {
                int state = lifecycle.getAndSet(STATE_CLOSED);
                if (state == STATE_ABANDONED) {
                    try {
                        field.cancel();
                        field.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }

    /** Non-blocking shutdown: signals abort, joins briefly, and transfers field cleanup to worker if abandoned. */
    @Override
    public void close() {
        while (true) {
            int current = lifecycle.get();
            if (current == STATE_CLOSING || current == STATE_ABANDONED || current == STATE_CLOSED) {
                return;
            }
            if (lifecycle.compareAndSet(current, STATE_CLOSING)) {
                break;
            }
        }
        field.requestAbort();
        synchronized (wakeLock) {
            wakeLock.notifyAll();
        }
        thread.interrupt();
        try {
            thread.join(CLOSE_JOIN_MS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        if (thread.isAlive()) {
            // Worker is still unwinding; transfer field.close() ownership so main thread never races with it.
            if (lifecycle.compareAndSet(STATE_CLOSING, STATE_ABANDONED)) {
                return;
            }
        }
        lifecycle.set(STATE_CLOSED);
        field.cancel();
        field.close();
    }
}
