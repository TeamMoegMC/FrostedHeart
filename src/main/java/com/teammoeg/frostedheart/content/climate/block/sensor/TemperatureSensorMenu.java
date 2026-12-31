/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.block.sensor;

import com.teammoeg.chorda.menu.CBlockEntityMenu;
import com.teammoeg.chorda.menu.CCustomMenuSlot;
import com.teammoeg.chorda.menu.CCustomMenuSlot.CDataSlot;
import com.teammoeg.frostedheart.bootstrap.common.FHMenuTypes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

public class TemperatureSensorMenu extends CBlockEntityMenu<TemperatureSensorBlockEntity> {
    // Vanilla menu properties travel as signed 16-bit values: split the IEEE float bits.
    private static final CCustomMenuSlot.MultipleDataSlotConverter<Float> TEMPERATURE_SLOT =
            new CCustomMenuSlot.MultipleDataSlotConverter<>() {
                @Override public void encode(Float value, int[] data) {
                    int bits = Float.floatToIntBits(value);
                    data[0] = bits & 0xFFFF;
                    data[1] = bits >>> 16;
                }
                @Override public Float decode(int[] data) {
                    return Float.intBitsToFloat((data[0] & 0xFFFF) | ((data[1] & 0xFFFF) << 16));
                }
                @Override public int getCount() { return 2; }
                @Override public Float getDefault() { return 0F; }
            };
    private final CDataSlot<Float> target;
    private final CDataSlot<Float> current;
    private final CDataSlot<Boolean> inverted, measureBlock;
    private final CDataSlot<Integer> powered;
    private final CDataSlot<Integer> start, end;
    private final Validator validity;
    public TemperatureSensorMenu(int id, Inventory inventory, TemperatureSensorBlockEntity entity) {
        super(FHMenuTypes.TEMPERATURE_SENSOR.get(), entity, id, inventory.player, 0);
        validity = buildValidator(new Validator());
        target = TEMPERATURE_SLOT.create(this);
        current = TEMPERATURE_SLOT.create(this);
        inverted = CCustomMenuSlot.SLOT_BOOL.create(this);
        measureBlock = CCustomMenuSlot.SLOT_BOOL.create(this);
        start = CCustomMenuSlot.SLOT_INT.create(this);
        end = CCustomMenuSlot.SLOT_INT.create(this);
        powered = CCustomMenuSlot.SLOT_INT.create(this);
        if (!getPlayer().level().isClientSide) {
            start.bind(entity::getStartHour);
            end.bind(entity::getEndHour);
            target.bind(entity::getTargetTemperature);
            current.bind(entity::getTemperature);
            inverted.bind(entity::isInverted);
            measureBlock.bind(entity::measuresBlock);
            powered.bind(() -> entity.isPowered() ? 15 : 0);
        }
    }
    private int value(CDataSlot<Integer> slot) { return slot.getValue() == null ? 0 : slot.getValue(); }
    public float getTarget() { return target.getValue(); }
    public float getCurrent() { return current.getValue(); }
    public boolean isInverted() { return inverted.getValue(); }
    public boolean measuresBlock() { return measureBlock.getValue(); }
    public boolean canSelectSource() { return blockEntity.canSelectSource(); }
    public void toggleSource() { sendMessage(2, 0); }
    public boolean isForecast() { return blockEntity.isForecast(); }
    public int hour(boolean first) { return value(first ? start : end); }
    public void setHour(boolean first, int hour) { sendMessage(first ? 3 : 4, hour); }
    public int getPower() { return value(powered); }
    public void setTarget(float temperature) { sendMessage(0, temperature); }
    public void toggleInverted() { sendMessage(1, 0); }
    @Override public boolean stillValid(Player user) {
        return validity.test(user);
    }
    @Override public void receiveMessage(short id, int value) {
        if (getPlayer().level().isClientSide || !stillValid(getPlayer())) return;
        if (id == 0) blockEntity.configure(Float.intBitsToFloat(value), blockEntity.isInverted());
        else if (id == 1) blockEntity.configure(blockEntity.getTargetTemperature(), !blockEntity.isInverted());
        else if (id == 2) blockEntity.toggleSource();
        else if (isForecast() && (id == 3 || id == 4)) {
            int a = blockEntity.getStartHour(), b = blockEntity.getEndHour();
            if (id == 3) blockEntity.setWindow(Math.max(0, Math.min(b, value)), b);
            else blockEntity.setWindow(a, Math.max(a, Math.min(48, value)));
        }
    }
}
