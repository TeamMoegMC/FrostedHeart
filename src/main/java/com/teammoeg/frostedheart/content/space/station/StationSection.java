package com.teammoeg.frostedheart.content.space.station;

import java.util.Objects;
import com.google.gson.JsonParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** One built room, with persistent fault, wear and staffing state and an immutable specification snapshot. */
public class StationSection implements Section {
    private SectionDefinition definition;
    private final StationSlot slot;
    private int fault, wear;
    private boolean enabled=true, active;
    private String status="idle";
    private int staffed;
    /** Resolves the lowest-tier data-defined room for a role; there are no inert role-only rooms. */
    public StationSection(SectionType role,StationSlot slot){this(SectionDefinitions.all().stream().filter(d->d.role()==role && d.tier()==1).sorted(java.util.Comparator.comparing(d->d.id().toString())).findFirst().orElseThrow(()->new IllegalArgumentException("No room definition for "+role)),slot);}
    public StationSection(SectionDefinition definition,StationSlot slot){this.definition=Objects.requireNonNull(definition);this.slot=Objects.requireNonNull(slot);}
    public SectionDefinition definition(){return definition;}
    @Override public SectionType getType(){return definition.role();}
    @Override public StationSlot getSlot(){return slot;}
    @Override public int getSlotCount(){return definition.slots();}
    @Override public void work(SpaceStation station,int time){station.runRoom(this);}
    public int fault(){return fault;}
    public int wear(){return wear;}
    public boolean enabled(){return enabled;}
    public boolean active(){return active;}
    public int staffed(){return staffed;}
    public String status(){return status;}
    public void setFault(int severity){fault=Math.max(0,Math.min(3,severity));if(fault>0){active=false;status="fault";staffed=0;}}
    public void toggle(){enabled=!enabled;if(!enabled){active=false;status="disabled";staffed=0;}}
    void setWear(int value){wear=Math.max(0,value);}
    void operate(boolean value,String reason,int staff){active=value;status=reason;staffed=staff;}
    void upgrade(SectionDefinition next){definition=next;wear=0;fault=0;}
    /** Serializes the specification together with runtime state for reload-independent saves. */
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putString("role",getType().name());n.putInt("layer",slot.layer());n.putInt("index",slot.index());
        if(definition!=null){n.putString("id",definition.id().toString());n.putString("definition",definition.json());}
        n.putInt("fault",fault);n.putInt("wear",wear);n.putBoolean("enabled",enabled);n.putBoolean("active",active);n.putString("status",status);n.putInt("staffed",staffed);return n;
    }
    public static StationSection load(CompoundTag n,StationLayout layout){
        StationSlot slot=layout.slot(n.getInt("layer"),n.getInt("index"));
        StationSection room=n.contains("definition")?new StationSection(SectionDefinition.parse(new ResourceLocation(n.getString("id")),JsonParser.parseString(n.getString("definition")).getAsJsonObject()),slot):new StationSection(SectionType.valueOf(n.getString("role")),slot);
        room.fault=n.getInt("fault");room.wear=n.getInt("wear");room.enabled=!n.contains("enabled") || n.getBoolean("enabled");room.active=n.getBoolean("active");room.status=n.getString("status");room.staffed=n.getInt("staffed");return room;
    }
}
