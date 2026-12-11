package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

/** Two independent held inputs. Their balances persist on the stack and their clocks belong to its held session. */
public record ChargeChannels(Cell primary, Cell auxiliary) {
    private static final MechanismState STORAGE = new MechanismState(
            new net.minecraft.resources.ResourceLocation("frostedheart", "charge_cells"));

    public ChargeChannels {
        if (primary.key().equals(auxiliary.key()) && primary.initial() != auxiliary.initial()) {
            throw new IllegalArgumentException("One shared cell must declare one initial balance");
        }
    }

    /** Routes with the same key share one supply. The first successful release owns the actual debit. */
    public record Cell(String key, int initial, int cost, int holdTicks) {
        public Cell {
            if (key.isBlank() || initial < 0 || cost < 1 || holdTicks < 1) throw new IllegalArgumentException("Invalid charge cell: " + key);
        }
        public int units(ItemStack stack) {
            var state = STORAGE.read(stack);
            return state != null && state.contains(key) ? Math.max(0, state.getInt(key)) : initial;
        }
        boolean spend(ItemStack stack) {
            int available = units(stack);
            if (available < cost) return false;
            STORAGE.edit(stack).putInt(key, available - cost);
            return true;
        }
    }

    /** This mode belongs to the item. Pending gestures are session-local and cancel on a mode change. */
    public boolean swapped(ItemStack stack) {
        var state = STORAGE.read(stack);
        return state != null && state.getBoolean("swapped");
    }

    public Cell cell(boolean secondary) { return secondary ? auxiliary : primary; }

    public static final String PRIMARY_CLOCK = "primary_charge", AUXILIARY_CLOCK = "auxiliary_charge";

    /** Edge-driven clocks. Equipment cancellation discards the entire lease, including both pending releases. */
    public final class Held implements HeldMechanism {
        private long primaryStart = -1, auxiliaryStart = -1;

        public void swapMode(ItemStack stack) {
            primaryStart = auxiliaryStart = -1;
            STORAGE.edit(stack).putBoolean("swapped", !swapped(stack));
        }

        @Override public boolean active() { return primaryStart >= 0 || auxiliaryStart >= 0; }
        public boolean press(ItemStack stack, boolean secondary, long now) {
            Cell cell = cell(secondary);
            if ((secondary ? auxiliaryStart : primaryStart) >= 0 || cell.units(stack) < cell.cost()) return false;
            if (secondary) auxiliaryStart = now;
            else primaryStart = now;
            return true;
        }
        /** Invokes the committed effect after clearing the input and charging its owning cell. */
        public boolean release(ItemStack stack, boolean secondary, long now, Runnable onCommit) {
            long start = secondary ? auxiliaryStart : primaryStart;
            if (start < 0) return false;
            if (secondary) auxiliaryStart = -1;
            else primaryStart = -1;
            Cell cell = cell(secondary);
            if (now - start >= cell.holdTicks() && cell.spend(stack)) onCommit.run();
            return true;
        }
        @Override public Result input(WeaponTrigger.Context context, int input) {
            if (input == GreyboxInput.SWITCH_MODE && context.ready()) {
                swapMode(context.stack());
                return Result.CHANGED;
            }
            boolean secondary = input == GreyboxInput.AUXILIARY_DOWN || input == GreyboxInput.AUXILIARY_UP;
            boolean down = input == GreyboxInput.PRIMARY_DOWN || input == GreyboxInput.AUXILIARY_DOWN;
            if (!down && !secondary && input != GreyboxInput.PRIMARY_UP) return Result.PASS;
            if (!context.ready()) return Result.HANDLED;
            boolean cell = secondary ^ swapped(context.stack());
            boolean changed = down ? press(context.stack(), cell, context.tick()) : release(context.stack(), cell,
                    context.tick(), () -> context.item().onChargeCommitted(context, cell));
            return changed ? Result.CHANGED : Result.HANDLED;
        }

        @Override public CompoundTag snapshot(long now) {
            if (!active()) return null;
            var fields = new CompoundTag();
            if (primaryStart >= 0) fields.putInt(PRIMARY_CLOCK, elapsed(primaryStart, now, primary.holdTicks()));
            if (auxiliaryStart >= 0) fields.putInt(AUXILIARY_CLOCK, elapsed(auxiliaryStart, now, auxiliary.holdTicks()));
            return fields;
        }
        private static int elapsed(long start, long now, int duration) {
            return start < 0 ? -1 : (int) Math.min(duration, Math.max(0, now - start));
        }
    }
}
