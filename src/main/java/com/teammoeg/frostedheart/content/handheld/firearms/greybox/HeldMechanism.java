package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/** Optional model-specific controls owned by one equipment session, with edge-driven replication. */
public interface HeldMechanism {
    enum Result { PASS, HANDLED, CHANGED }

    /** Consume an input edge, or allow the ordinary trigger/reload rules to process it. */
    Result input(WeaponTrigger.Context context, int input);
    boolean active();

    /** New snapshot owned by this message. Null represents an idle mechanism with no public fields. */
    @Nullable CompoundTag snapshot(long tick);

    /** Release transient ownership when the item leaves the hand. */
    default void cancel(WeaponTrigger.Context context) {}
}
