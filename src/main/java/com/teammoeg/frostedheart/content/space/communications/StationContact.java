package com.teammoeg.frostedheart.content.space.communications;
import net.minecraft.resources.ResourceLocation;
/** Immutable communications directory entry, independent of station simulation and UI. */
public record StationContact(String id, String name, String description, ResourceLocation texture,
                             double orbitAngle, boolean reachable) {}
