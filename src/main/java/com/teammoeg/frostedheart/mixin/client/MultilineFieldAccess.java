package com.teammoeg.frostedheart.mixin.client;

import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Expose vanilla's wrapped text model for PLC pointer positioning. */
@Mixin(MultiLineEditBox.class)
public interface MultilineFieldAccess {
    @Accessor("textField")
    MultilineTextField frostedheart$getTextField();
}
