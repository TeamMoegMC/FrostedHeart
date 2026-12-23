package com.teammoeg.frostedheart.mixin.client;

import net.minecraft.client.gui.components.MultilineTextField;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Expose the fixed end of the selection without relying on the protected StringView type. */
@Mixin(MultilineTextField.class)
public interface PlcSelectionAccess {
    @Accessor("selectCursor")
    int frostedheart$getSelectionAnchor();
}
