package com.teammoeg.frostedheart.content.space.station;

import net.minecraft.nbt.CompoundTag;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;

/** Paid, reserved construction or same-footprint upgrade; progress advances once per station day. */
public final class ConstructionSite {
    public final SectionDefinition definition;
    public final StationSlot slot;
    public final boolean upgrade;
    private int remaining;
    public ConstructionSite(SectionDefinition definition,StationSlot slot,boolean upgrade){this.definition=definition;this.slot=slot;this.upgrade=upgrade;remaining=definition.days();}
    public int remaining(){return remaining;}
    public boolean advance(){return --remaining<=0;}
    public CompoundTag save(){CompoundTag n=new CompoundTag();n.putString("id",definition.id().toString());n.putString("definition",definition.json());n.putInt("layer",slot.layer());n.putInt("index",slot.index());n.putInt("remaining",remaining);n.putBoolean("upgrade",upgrade);return n;}
    public static ConstructionSite load(CompoundTag n,StationLayout layout){ConstructionSite site=new ConstructionSite(SectionDefinition.parse(new ResourceLocation(n.getString("id")),JsonParser.parseString(n.getString("definition")).getAsJsonObject()),layout.slot(n.getInt("layer"),n.getInt("index")),n.getBoolean("upgrade"));site.remaining=n.getInt("remaining");return site;}
}
