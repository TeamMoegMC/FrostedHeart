package com.teammoeg.frostedheart.content.space.station;

import java.util.*;
import net.minecraft.nbt.NbtOps;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.gametest.*;

/** Real datapack catalogue and deterministic simulation regressions, excluded from production jars. */
@GameTestHolder("frostedheart_station_simulation")
@PrefixGameTestTemplate(false)
public final class StationSimulationGameTests {
    private static SectionDefinition d(String id){return SectionDefinitions.get("frostedheart:"+id+"@1");}
    private static SpaceStation station(){SpaceStation s=new SpaceStation(StationShape.playerStation());CompoundTag n=s.save();n.putInt("unlockedLayers",3);return SpaceStation.load(n);}
    private static StationSection add(SpaceStation s,String id,int layer,int index){StationSection r=new StationSection(d(id),s.getLayout().slot(layer,index));if(!s.place(r))throw new IllegalStateException("Fixture overlap "+id);return r;}
    private static void supply(SpaceStation s){
        for(var resource:SpaceResource.values()){
            long desired=switch(resource){case RESEARCH->2000;case METAL,COMPONENT->200;case FOODS,WATER,OXYGEN,ELECTRIC->100;case ICE,ORE->24;default->20;};
            s.deposit(resource,Math.max(0,desired-s.stock(resource)));
        }
    }
    @GameTest(template="empty") public static void catalogueAndEveryRoom(GameTestHelper h){
        h.assertTrue(SectionDefinitions.all().size()==90,"Expected 30 types with 3 tiers");
        List<String> inactive=new ArrayList<>();
        for(var def:SectionDefinitions.all()){
            SpaceStation s=station();supply(s);int layer=def.ring().equals("outer")?2:0;
            StationSection room=new StationSection(def,s.getLayout().slot(layer,0));h.assertTrue(s.place(room),"Cannot place "+def.key());
            int index=def.slots();for(String req:def.requires()){
                var neighbour=SectionDefinitions.all().stream().filter(v->v.tier()==1 && v.requires().isEmpty() && (req.startsWith("role:")?v.role().getKey().equals(req.substring(5)):v.tags().contains(req))).findFirst().orElseThrow();
                h.assertTrue(s.place(new StationSection(neighbour,s.getLayout().slot(layer,index))),"Missing required neighbour");index+=neighbour.slots();
            }
            add(s,"battery_bank",1,15);s.deposit(SpaceResource.ELECTRIC,1000);if(def.outputs().containsKey(SpaceResource.ELECTRIC))s.getResources().put(SpaceResource.ELECTRIC,5L);s.work(1);supply(s);s.deposit(SpaceResource.ELECTRIC,1000);if(def.outputs().containsKey(SpaceResource.ELECTRIC))s.getResources().put(SpaceResource.ELECTRIC,5L);s.work(2);
            if(!room.active() && room.fault()==0)inactive.add(def.key()+"="+room.status());
        }h.assertTrue(inactive.isEmpty(),"Inactive catalogue entries: "+inactive);h.succeed();
    }
    @GameTest(template="empty") public static void footprintReservationsAndUpgrade(GameTestHelper h){
        SpaceStation s=station();supply(s);StationSlot seam=s.getLayout().slot(0,s.getLayout().sectionCount(0)-1);
        h.assertTrue(s.build(d("habitat"),seam,false).equals("ok"),"Cannot reserve across seam");
        h.assertTrue(s.build(d("dormitory"),s.getLayout().slot(0,0),false).equals("reserved"),"Queue did not exclude overlap");
        s.work(1);s.work(2);h.assertTrue(s.sectionCount()==1 && s.remainingSlots()==s.getLayout().sectionCount()-2,"Multi-slot count incorrect");
        var room=(StationSection)s.sectionAt(seam.anchor()).orElseThrow();h.assertTrue(s.sectionAt(s.getLayout().slot(0,0).anchor()).orElseThrow()==room,"Secondary slot did not resolve owner");
        SectionDefinition next=SectionDefinitions.get("frostedheart:habitat@2");supply(s);
        h.assertTrue(s.build(next,seam,true).equals("ok"),"Upgrade rejected");s.work(3);s.work(4);s.work(5);
        h.assertTrue(room.definition().tier()==2 && s.sectionCount()==1,"Upgrade stacked another room");
        h.assertTrue(s.getLayout().adjacent(seam,s.getLayout().slot(0,0)),"Seam not adjacent");
        h.assertTrue(!s.getLayout().adjacent(seam,s.getLayout().slot(1,0)),"Radial rings treated as neighbours");
        h.assertTrue(s.build(d("spaceport"),s.getLayout().slot(0,5),false).equals("wrong_ring"),"Inner spaceport accepted");h.succeed();
    }
    @GameTest(template="empty") public static void materialWaterOxygenAndCrewChains(GameTestHelper h){
        SpaceStation s=station();add(s,"solar_array",2,0);add(s,"ice_processor",0,0);add(s,"ore_processor",0,1);add(s,"machine_shop",0,2);add(s,"greenhouse",0,3);add(s,"atmosphere_processor",0,4);
        s.deposit(SpaceResource.ICE,30);s.deposit(SpaceResource.ORE,30);s.deposit(SpaceResource.CARBON_DIOXIDE,8);s.work(1);
        h.assertTrue(s.stock(SpaceResource.COMPONENT)==2 && s.stock(SpaceResource.METAL_PARTS)==4,"Ore/metal/component chain broken");
        h.assertTrue(s.stock(SpaceResource.ORE)==24 && s.stock(SpaceResource.ICE)==18,"Inputs not charged once per room");
        h.assertTrue(s.stock(SpaceResource.WASTEWATER)>0 && s.stock(SpaceResource.ORGANICS)>0 && s.stock(SpaceResource.OXYGEN)>0,"Crew byproducts or oxygen chain broken");
        h.assertTrue(s.workers()>0,"No crew allocated to jobs");h.succeed();
    }
    @GameTest(template="empty") public static void atomicShortageAndElectricBuffer(GameTestHelper h){
        SpaceStation s=station();StationSection shop=add(s,"machine_shop",0,0);s.deposit(SpaceResource.METAL,3);s.deposit(SpaceResource.ELECTRIC,100);s.work(1);
        h.assertTrue(s.stock(SpaceResource.METAL)==3 && s.stock(SpaceResource.COMPONENT)==0 && shop.status().equals("inputs_required"),"Partial production spent inputs");
        SpaceStation energy=station();add(energy,"solar_array",2,0);energy.deposit(SpaceResource.ELECTRIC,55);energy.work(1);
        h.assertTrue(energy.stock(SpaceResource.ELECTRIC)==100,"Solar failed to top up partially full buffer");
        add(energy,"battery_bank",0,0);energy.work(2);h.assertTrue(energy.stock(SpaceResource.ELECTRIC)==200 && energy.capacity(SpaceResource.ELECTRIC)==1100,"Battery generated or failed to buffer power");h.succeed();
    }
    @GameTest(template="empty") public static void mandatoryNeighboursAndCooling(GameTestHelper h){
        SpaceStation s=station();supply(s);
        h.assertTrue(s.canBuild(d("hydroponics"),s.getLayout().slot(0,0),false).equals("adjacency_required"),"Hydroponics accepted without recycler");
        add(s,"water_recycler",0,2);h.assertTrue(s.canBuild(d("hydroponics"),s.getLayout().slot(0,0),false).equals("ok"),"Angular neighbour not found");
        SpaceStation hot=station();add(hot,"battery_bank",0,6);add(hot,"fission_reactor",0,0);hot.deposit(SpaceResource.NUCLEAR_CELL,2);hot.work(1);
        h.assertTrue(hot.stock(SpaceResource.ELECTRIC)==144,"Uncooled reactor did not derate");
        SpaceStation cool=station();add(cool,"battery_bank",0,6);StationSection reactor=add(cool,"fission_reactor",0,0);add(cool,"radiator",0,3);cool.deposit(SpaceResource.NUCLEAR_CELL,3);cool.work(1);long before=cool.stock(SpaceResource.ELECTRIC);cool.work(2);
        h.assertTrue(cool.stock(SpaceResource.ELECTRIC)-before==358 && reactor.active(),"Cooling did not restore reactor output");h.succeed();
    }
    @GameTest(template="empty") public static void faultsRepairAndSaveRoundtrip(GameTestHelper h){
        SpaceStation s=station();supply(s);StationSection first=add(s,"dormitory",0,0);StationSection neighbour=add(s,"dry_storage",0,1);first.setFault(2);
        CompoundTag n=s.save();SpaceStation copy=SpaceStation.load(n);h.assertTrue(copy.save().equals(n),"Roundtrip lost station state");
        h.assertTrue(((StationSection)copy.sections().get(0)).fault()==2,"Fault lost on reload");
        boolean spread=false;for(int i=0;i<50;i++){s.work(i);if(neighbour.fault()>0){spread=true;break;}}
        h.assertTrue(spread,"Fault never propagated across angular edge");
        s.deposit(SpaceResource.COMPONENT,20);h.assertTrue(s.repair(first) && first.fault()==0,"Repair did not spend components and clear fault");h.succeed();
    }
    @GameTest(template="empty") public static void storageSpoilageAndMedical(GameTestHelper h){
        SpaceStation s=station();StationSection power=add(s,"solar_array",2,0);StationSection cold=add(s,"cold_storage",2,1);s.deposit(SpaceResource.FOODS,100);s.deposit(SpaceResource.WATER,100);s.deposit(SpaceResource.OXYGEN,100);s.work(1);
        h.assertTrue(s.stock(SpaceResource.FOODS)==92,"Powered cold storage failed to preserve food");power.toggle();s.work(2);h.assertTrue(s.stock(SpaceResource.FOODS)<84 && !cold.active(),"Unpowered cold storage preserved food");
        SpaceStation treated=station();supply(treated);add(treated,"infirmary",0,0);add(treated,"quarantine",0,1);CompoundTag n=treated.save();n.putDouble("health",50);n.putInt("illness",1);treated=SpaceStation.load(n);
        treated.work(1);treated.work(2);treated.work(3);h.assertTrue(treated.health()>50 && treated.illness()==0,"Medicine and isolation did not treat crew");
        SpaceStation full=station();h.assertTrue(full.deposit(SpaceResource.ORE,3000)==2000 && full.deposit(SpaceResource.ICE,1)==0,"Shared storage capacity exceeded");h.succeed();
    }
    @GameTest(template="empty") public static void researchOrdersAndTeamPersistence(GameTestHelper h){
        SpaceStation s=station();supply(s);add(s,"research_lab",0,0);long before=s.stock(SpaceResource.RESEARCH);s.work(1);h.assertTrue(s.stock(SpaceResource.RESEARCH)==before+10,"Research lab not producing points");
        SpaceStation locked=station();h.assertTrue(locked.canBuild(d("fusion_reactor"),locked.getLayout().slot(0,0),false).equals("research_required"),"Fusion unlock threshold missing");
        TeamStations team=new TeamStations();team.warehouse().receive(Map.of(),1,0);String id=team.create("Test station");CompoundTag encoded=(CompoundTag)TeamStations.CODEC.encodeStart(NbtOps.INSTANCE,team).getOrThrow(false,m->{});
        TeamStations restored=TeamStations.CODEC.parse(NbtOps.INSTANCE,encoded).getOrThrow(false,m->{});h.assertTrue(restored.existing(id).save().equals(team.existing(id).save()),"Team codec lost simulation");h.succeed();
    }
}
