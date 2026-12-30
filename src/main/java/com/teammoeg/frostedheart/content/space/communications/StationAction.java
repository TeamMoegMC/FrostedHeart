package com.teammoeg.frostedheart.content.space.communications;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;

/** A station-specific menu entry. Availability is evaluated again when clicked. */
public record StationAction(Component title, Predicate<StationContact> available, Consumer<StationContact> execute) {
    public StationAction {
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(available, "available");
        Objects.requireNonNull(execute, "execute");
    }
}
