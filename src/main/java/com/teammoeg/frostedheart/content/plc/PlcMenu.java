package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.menu.CBlockEntityMenu;
import com.teammoeg.frostedheart.bootstrap.common.FHMenuTypes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;

/** Only the player inventory holds real items. Frequency pairs belong to the configuration draft. */
public class PlcMenu extends CBlockEntityMenu<Plc> {
    public PlcMenu(int id, Inventory inventory, Plc plc) {
        super(FHMenuTypes.PLC.get(), plc, id, inventory.player, 0);
        addPlayerInventory(inventory, 10, 136, 194);
    }


    @Override
    public boolean stillValid(Player player) {
        return super.stillValid(player) && player.distanceToSqr(blockEntity.getBlockPos().getCenter()) <= 64;
    }
}
