package com.teammoeg.frostedheart.content.space.station;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** Paid project reservation with a stable cancellation identity and frozen specification. */
public final class StationProjectOrder {
    public final UUID id;
    public final StationProject project;
    private int remaining;
    public StationProjectOrder(StationProject project){this(UUID.randomUUID(),project,project.days());}
    private StationProjectOrder(UUID id,StationProject project,int remaining){this.id=id;this.project=project;this.remaining=remaining;}
    public int remaining(){return remaining;}
    public boolean advance(){return --remaining<=0;}
    public CompoundTag save(){CompoundTag n=project.save();n.putUUID("order",id);n.putInt("remaining",remaining);return n;}
    public static StationProjectOrder load(CompoundTag n){return new StationProjectOrder(n.getUUID("order"),StationProject.load(n),n.getInt("remaining"));}
}
