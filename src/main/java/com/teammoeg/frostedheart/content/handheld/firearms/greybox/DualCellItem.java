package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** Development model demonstrating simultaneous inputs with separate, persistent energy cells. */
public final class DualCellItem extends GreyboxItem {
    private static final ChargeChannels CELLS = new ChargeChannels(
            new ChargeChannels.Cell("left", 3, 1, 8), new ChargeChannels.Cell("right", 5, 1, 16));

    public DualCellItem(Properties properties) { super(properties, Profile.CHARGE); }

    @Override public boolean auxiliaryInputs() { return true; }

    @Override public ChargeChannels chargeChannels() { return CELLS; }

    @Override public void onChargeCommitted(ReloadMechanism.Context context, boolean secondary) {
        var player = context.player();
        player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                .5F, secondary ? 1.3F : .85F);
    }

    @Override public int units(net.minecraft.world.item.ItemStack stack) {
        return CELLS.primary().units(stack) + CELLS.auxiliary().units(stack);
    }
}
