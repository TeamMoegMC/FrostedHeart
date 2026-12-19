package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.menu.CBlockEntityMenu;
import com.teammoeg.frostedheart.bootstrap.common.FHMenuTypes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.DataSlot;

/** Only the player inventory holds real items. Frequency pairs belong to the configuration draft. */
public class PlcMenu extends CBlockEntityMenu<Plc> {
    static final int RUN = 0, PAUSE = 1, STEP = 2, RESET = 3;
    private final DataSlot state, line;
    final PlcSource.Upload upload = new PlcSource.Upload();
    private final DataSlot[] signals = new DataSlot[32];

    public PlcMenu(int id, Inventory inventory, Plc plc) {
        super(FHMenuTypes.PLC.get(), plc, id, inventory.player, 0);
        addPlayerInventory(inventory, 10, 136, 194);
        boolean client = inventory.player.level().isClientSide;
        line = addDataSlot(new DataSlot() {
            private int synced;
            @Override public int get() { return client ? synced : plc.lastLine & 0xffff; }
            @Override public void set(int value) { synced = value; }
        });
        state = addDataSlot(new DataSlot() {
            private int synced;
            @Override public int get() {
                return client ? synced : (plc.paused() ? 1 : 0) | (plc.hasProgram() ? 2 : 0) | (plc.stop.ordinal() << 2) | ((plc.lastLine >>> 16) << 5);
            }
            @Override public void set(int value) { synced = value; }
        });
        for (int i = 0; i < signals.length; i++) {
            int pin = i;
            signals[i] = addDataSlot(new DataSlot() {
                private int synced;
                @Override public int get() { return client ? synced : plc.signal(pin); }
                @Override public void set(int value) { synced = value; }
            });
        }
    }


    int lastLine() { return (line.get() & 0xffff) | ((state.get() >>> 5) << 16); }
    Plc.Stop stop() { return Plc.Stop.values()[(state.get() >>> 2) & 7]; }
    boolean paused() { return (state.get() & 1) != 0; }
    boolean hasProgram() { return (state.get() & 2) != 0; }

    @Override
    public boolean clickMenuButton(Player player, int action) {
        if (action < RUN || action > RESET || !player.mayBuild() || !stillValid(player)) return false;
        if (!player.level().isClientSide) blockEntity.control(action);
        return true;
    }

    int input(int pin) { return signals[pin].get() & 15; }
    int output(int pin) { return signals[pin].get() >>> 4; }
    int effective(int pin) { return Math.max(input(pin), output(pin)); }

    @Override
    public boolean stillValid(Player player) {
        return super.stillValid(player) && player.distanceToSqr(blockEntity.getBlockPos().getCenter()) <= 64;
    }
}
