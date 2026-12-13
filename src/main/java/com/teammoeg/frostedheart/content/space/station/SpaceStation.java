package com.teammoeg.frostedheart.content.space.station;

import java.util.*;
import it.unimi.dsi.fastutil.objects.Reference2LongOpenHashMap;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.*;
import net.minecraft.util.RandomSource;

/** Server-owned station simulation. A station day is 1,200 server ticks; all production rates are per station day. */
public final class SpaceStation {
    public static final int DAY_TICKS=1200;
    private final StationLayout layout;
    private final Map<Vec3i,Section> sections=new LinkedHashMap<>();
    private final Map<Vec3i,Section> occupied=new LinkedHashMap<>();
    private final Reference2LongOpenHashMap<SpaceResource> resources=new Reference2LongOpenHashMap<>();
    private final List<ConstructionSite> constructions=new ArrayList<>();
    private final EnumMap<SpaceResource,Long> lastDelta=new EnumMap<>(SpaceResource.class);
    private final List<String> events=new ArrayList<>();
    private int population=8, day, illness, quarantineDays, arrivals;
    private long cargoUsed;
    private String name="Station";
    private int unlockedLayers=1,passengersUsed;
    private long framePower;
    private final Map<String,StationProject> projects=new LinkedHashMap<>();
    private final List<StationProjectOrder> projectQueue=new ArrayList<>();
    private int surveyedRegion=-1,surveyDay=-1;
    private String observedWeather="unknown";
    private double health=100,morale=70;
    private long clock=-1;
    private int availableWorkers;
    private double medicine, protection, comfort;
    public SpaceStation(StationLayout layout){this.layout=Objects.requireNonNull(layout);}
    public SpaceStation(StationShape shape){this(StationLayout.of(shape));}
    public StationLayout getLayout(){return layout;}
    public StationShape getShape(){return layout.shape();}
    /** Compatibility stockpile accessor. Simulation mutations use deposit/consume to enforce capacity and conservation. */
    public Reference2LongOpenHashMap<SpaceResource> getResources(){return resources;}
    public List<ConstructionSite> getConstructions(){return Collections.unmodifiableList(constructions);}
    public String name(){return name;}
    void rename(String name){this.name=name;}
    public int unlockedLayers(){return unlockedLayers;}
    public boolean layerUnlocked(int layer){return layer>=0 && layer<unlockedLayers;}
    public int unlockedSlotCount(){int count=0;for(int i=0;i<unlockedLayers;i++)count+=layout.sectionCount(i);return count;}
    public List<StationProjectOrder> projectQueue(){return List.copyOf(projectQueue);}
    public int projectTier(String id){return projects.containsKey(id)?projects.get(id).tier():0;}
    public double projectEffect(String key){return projects.values().stream().mapToDouble(p->p.effect(key)).sum();}
    public String canStartProject(StationProject project){
        if(project==null)return "unknown_project";
        if(project.tier()!=projectTier(project.id().toString())+1)return "invalid_upgrade";
        if(projectQueue.stream().anyMatch(o->o.project.id().equals(project.id())))return "project_reserved";
        if(project.effect("rings")>0 && unlockedLayers>=Math.min(layout.layerCount(),1+(int)project.effect("rings")))return "rings_complete";
        if(stock(SpaceResource.RESEARCH)<project.research())return "research_required";
        return canConsume(project.materials())?"ok":"materials_required";
    }
    public String startProject(StationProject project){String reason=canStartProject(project);if(!reason.equals("ok"))return reason;consume(project.materials());projectQueue.add(new StationProjectOrder(project));return "ok";}
    public boolean cancelProject(UUID id){for(var it=projectQueue.iterator();it.hasNext();){var order=it.next();if(order.id.equals(id)){it.remove();order.project.materials().forEach(this::deposit);return true;}}return false;}
    public int population(){return population;}
    public int day(){return day;}
    public double health(){return health;}
    public double morale(){return morale;}
    public int illness(){return illness;}
    public int surveyedRegion(){return surveyedRegion;}
    public int surveyDay(){return surveyDay;}
    public String observedWeather(){return observedWeather;}
    public void recordSurvey(String weather){surveyedRegion=Math.max(0,surveyedRegion+1);surveyDay=day;observedWeather=weather;log("weather_region_"+surveyedRegion);}

    public List<String> events(){return List.copyOf(events);}
    public Map<SpaceResource,Long> lastDelta(){return Map.copyOf(lastDelta);}
    public long stock(SpaceResource r){return Math.max(0,resources.getLong(r));}
    public List<Section> sections(){return List.copyOf(sections.values());}
    public int sectionCount(){return sections.size();}
    public int remainingSlots(){return unlockedSlotCount()-occupied.size()-reservedSlots();}
    private int reservedSlots(){return constructions.stream().filter(s->!s.upgrade).mapToInt(s->s.definition.slots()).sum();}
    public Optional<Section> sectionAt(Vec3i anchor){return Optional.ofNullable(occupied.get(anchor));}
    public Optional<Section> place(SectionType type,int layer,int index){StationSection room=new StationSection(type,layout.slot(layer,index));return place(room)?Optional.of(room):Optional.empty();}
    public boolean place(Section section){
        List<StationSlot> footprint=layout.footprint(section.getSlot(),section.getSlotCount());
        if(footprint.isEmpty() || !layerUnlocked(section.getSlot().layer()) || footprint.stream().anyMatch(s->occupied.containsKey(s.anchor()) || reserved(s)))return false;
        sections.put(section.getSlot().anchor(),section);footprint.forEach(s->occupied.put(s.anchor(),section));return true;
    }
    private boolean reserved(StationSlot slot){return constructions.stream().filter(s->!s.upgrade).anyMatch(s->layout.footprint(s.slot,s.definition.slots()).contains(slot));}
    public int count(SectionType type){return (int)sections.values().stream().filter(s->s.getType()==type).count();}
    public Set<SectionType> missingTypes(){EnumSet<SectionType> result=EnumSet.allOf(SectionType.class);sections.values().forEach(s->result.remove(s.getType()));return result;}
    public List<Section> neighbours(Section section){return neighbours(section.getSlot(),section.getSlotCount()).stream().filter(s->s!=section).toList();}
    private List<Section> neighbours(StationSlot start,int count){
        var footprint=layout.footprint(start,count);
        return sections.values().stream().filter(s->layout.footprint(s.getSlot(),s.getSlotCount()).stream().anyMatch(b->!footprint.contains(b) && footprint.stream().anyMatch(a->layout.adjacent(a,b)))).toList();
    }
    private boolean matches(SectionDefinition d,String condition){return condition.startsWith("role:")?d.role().getKey().equals(condition.substring(5)):d.tags().contains(condition);}
    private boolean adjacent(StationSection room,String condition,boolean operational){return neighbours(room).stream().anyMatch(s->s instanceof StationSection r && r.definition()!=null && matches(r.definition(),condition) && (!operational || r.enabled() && r.fault()==0 && r.active()));}
    /** Placement preflight is shared with the client, including queued reservations and neighbouring planned frames. */
    public String canBuild(SectionDefinition d,StationSlot start,boolean upgrade){return placement(d,start,upgrade,false);}
    /** Prefabs skip manufacture costs, construction time and research, while obeying frame and neighbour constraints. */
    public String canDeploy(SectionDefinition d,StationSlot start){return placement(d,start,false,true);}
    private String placement(SectionDefinition d,StationSlot start,boolean upgrade,boolean prefab){
        if(d==null)return "unknown_type";
        var footprint=layout.footprint(start,d.slots());if(footprint.isEmpty())return "invalid_footprint";
        if(!layerUnlocked(start.layer()))return "ring_locked";
        if(d.ring().equals("inner") && start.layer()!=0 || d.ring().equals("outer") && start.layer()!=layout.layerCount()-1)return "wrong_ring";
        if(!prefab && stock(SpaceResource.RESEARCH)<d.research())return "research_required";
        StationSection existing=sectionAt(start.anchor()).filter(s->s instanceof StationSection).map(s->(StationSection)s).orElse(null);
        if(upgrade && (existing==null || existing.definition()==null || !existing.getSlot().equals(start) || !existing.definition().id().equals(d.id()) || d.tier()!=existing.definition().tier()+1 || d.slots()!=existing.getSlotCount()))return "invalid_upgrade";
        if(!prefab && !upgrade && d.tier()!=1)return "invalid_upgrade";
        for(ConstructionSite site:constructions)if(layout.footprint(site.slot,site.definition.slots()).stream().anyMatch(footprint::contains))return "reserved";
        if(footprint.stream().anyMatch(s->occupied.containsKey(s.anchor()) && (!upgrade || occupied.get(s.anchor())!=existing)))return "occupied";
        for(String condition:d.requires()){
            boolean found=neighbours(start,d.slots()).stream().anyMatch(s->s instanceof StationSection r && r.definition()!=null && matches(r.definition(),condition));
            if(!found && !prefab)found=constructions.stream().anyMatch(site->matches(site.definition,condition) && layout.footprint(site.slot,site.definition.slots()).stream().anyMatch(b->!footprint.contains(b) && footprint.stream().anyMatch(a->layout.adjacent(a,b))));
            if(!found)return "adjacency_required";
        }
        if(!prefab && !canConsume(d.materials()))return "materials_required";
        return "ok";
    }
    public String build(SectionDefinition d,StationSlot slot,boolean upgrade){String result=canBuild(d,slot,upgrade);if(!result.equals("ok"))return result;consume(d.materials());constructions.add(new ConstructionSite(d,slot,upgrade));return "ok";}
    public boolean cancel(int index){if(index<0 || index>=constructions.size())return false;ConstructionSite site=constructions.remove(index);site.definition.materials().forEach(this::deposit);return true;}
    public String demolish(StationSection room){
        if(sections.get(room.getSlot().anchor())!=room)return "unknown_room";
        if(constructions.stream().anyMatch(s->s.slot.equals(room.getSlot())))return "reserved";
        sections.remove(room.getSlot().anchor());occupied.values().removeIf(s->s==room);
        if(room.definition()!=null)room.definition().materials().forEach((r,n)->deposit(r,n/2));trimStorage();return "ok";
    }
    public boolean repair(StationSection room){
        if(room.definition()==null || room.fault()==0 && room.wear()==0)return false;
        Map<SpaceResource,Long> cost=Map.of(SpaceResource.COMPONENT,(long)Math.max(1,room.getSlotCount()*2));
        if(!consume(cost))return false;room.setFault(0);room.setWear(0);return true;
    }
    public boolean canConsume(Map<SpaceResource,Long> amounts){return amounts.entrySet().stream().allMatch(e->e.getValue()>=0 && stock(e.getKey())>=e.getValue());}
    public boolean consume(Map<SpaceResource,Long> amounts){if(!canConsume(amounts))return false;amounts.forEach((r,n)->resources.put(r,stock(r)-n));return true;}
    private boolean stored(SpaceResource r){return r!=SpaceResource.ELECTRIC && r!=SpaceResource.RESEARCH && r!=SpaceResource.INTELLIGENCE;}
    public long inventoryCapacity(){return 2000+(long)effect("storage",false)+(long)projectEffect("storage");}
    public long inventoryUsed(){long result=0;for(SpaceResource r:SpaceResource.values())if(stored(r))result+=stock(r);return result;}
    public long capacity(SpaceResource r){
        if(r==SpaceResource.RESEARCH || r==SpaceResource.INTELLIGENCE)return Long.MAX_VALUE;
        long base=r==SpaceResource.ELECTRIC?100+(long)projectEffect("battery"):inventoryCapacity();
        for(Section s:sections.values())if(s instanceof StationSection room && room.definition()!=null && room.enabled() && room.fault()==0)base+=room.definition().capacity().getOrDefault(r,0L);
        return base;
    }
    public long roomFor(SpaceResource r){return Math.max(0,Math.min(capacity(r)-stock(r),stored(r)?inventoryCapacity()-inventoryUsed():Long.MAX_VALUE));}
    public long deposit(SpaceResource r,long amount){long added=Math.max(0,Math.min(amount,roomFor(r)));resources.put(r,stock(r)+added);return added;}
    private double effect(String key,boolean active){return sections.values().stream().filter(s->s instanceof StationSection).map(s->(StationSection)s).filter(r->r.definition()!=null && r.enabled() && r.fault()==0 && (!active || r.active())).mapToDouble(r->r.definition().effect(key)).sum();}
    public double statistic(String key){return effect(key,true);}
    public long beds(){return (long)effect("beds",true);}
    public int workers(){return (int)sections.values().stream().filter(s->s instanceof StationSection).map(s->(StationSection)s).mapToInt(StationSection::staffed).sum();}
    public double discount(){return Math.min(.25,effect("discount",true));}
    public long cargoCapacity(){return (long)effect("cargo",true);}
    /** Imports require a functioning port, spare storage and the caller's server-owned payment transaction. */
    public String canImport(SpaceResource resource,long amount){if(!stored(resource) || amount<=0)return "invalid_resource";if(cargoCapacity()-cargoUsed<amount)return "cargo_required";if(roomFor(resource)<amount)return "storage_full";return "ok";}
    public long cargoUsed(){return cargoUsed;}
    public void useCargo(long amount){cargoUsed+=Math.max(0,amount);}
    public String receivePeople(int count){
        if(count<1 || effect("passengers",true)-passengersUsed<count)return "passengers_required";
        if((long)population+count>beds())return "beds_required";
        if(!consume(Map.of(SpaceResource.FOODS,2L*count,SpaceResource.WATER,2L*count,SpaceResource.OXYGEN,2L*count)))return "inputs_required";
        population+=count;arrivals+=count;passengersUsed+=count;return "ok";
    }
    /** No offline catch-up: construction and production pause with the server, not with the terminal. */
    public void tick(long now){if(clock<0 || now<clock){clock=now;return;}if(now-clock>=DAY_TICKS){clock=now;work(day+1);}}
    /** Settles one day in deterministic role order; each multi-slot room runs exactly once. */
    public void work(int time){
        day++;cargoUsed=0;passengersUsed=0;var before=new EnumMap<SpaceResource,Long>(SpaceResource.class);for(var r:SpaceResource.values())before.put(r,stock(r));
        for(var iterator=constructions.iterator();iterator.hasNext();){ConstructionSite site=iterator.next();if(site.advance()){
            iterator.remove();if(site.upgrade){sectionAt(site.slot.anchor()).filter(s->s instanceof StationSection).ifPresent(s->((StationSection)s).upgrade(site.definition));}
            else place(new StationSection(site.definition,site.slot));
        }}
        for(var it=projectQueue.iterator();it.hasNext();){StationProjectOrder order=it.next();if(order.advance()){
            projects.put(order.project.id().toString(),order.project);it.remove();
            unlockedLayers=Math.max(unlockedLayers,Math.min(layout.layerCount(),1+(int)projectEffect("rings")));log("project_completed");
        }}
        deposit(SpaceResource.ELECTRIC,framePower+(long)projectEffect("power"));
        availableWorkers=Math.max(0,(int)Math.floor(population*Math.max(.25,health/100)));medicine=0;protection=0;comfort=0;
        var rooms=new ArrayList<>(sections.values());rooms.sort(Comparator.comparingInt(s->priority(s.getType())));
        for(Section room:rooms)room.work(this,time);
        settlePopulation();settleFaults();trimStorage();
        for(var r:SpaceResource.values())lastDelta.put(r,stock(r)-before.get(r));
    }
    private int priority(SectionType role){return switch(role){case POWER->0;case LIFE_SUPPORT->1;case REFINING->2;case AGRICULTURE->3;case RESIDENTIAL->4;case MEDICAL->5;case STORAGE->6;case PORT->7;case MANUFACTURING->8;case RESEARCH->9;};}
    /** Executes data-defined rates, mandatory neighbours, cooling, illumination and crew allocation. */
    void runRoom(StationSection room){
        SectionDefinition d=room.definition();if(d==null){room.operate(false,"no_definition",0);return;}
        if(!room.enabled()){room.operate(false,"disabled",0);return;}if(room.fault()>0){room.operate(false,"fault",0);return;}
        if(constructions.stream().anyMatch(s->s.upgrade && s.slot.equals(room.getSlot()))){room.operate(false,"upgrading",0);return;}
        for(String requirement:d.requires())if(!adjacent(room,requirement,true)){room.operate(false,"adjacency_required",0);return;}
        if(availableWorkers<d.workers()){room.operate(false,"workers_required",0);return;}
        double efficiency=1;
        if(d.effect("solar")>0)efficiency=room.getSlot().layer()==layout.layerCount()-1?1:room.getSlot().layer()==0?.03:.45;
        if(d.effect("heat")>0 && !adjacent(room,"cooling",true))efficiency*=.4;
        Map<SpaceResource,Long> inputs=new EnumMap<>(SpaceResource.class);inputs.putAll(d.inputs());
        if(d.effect("recycle")>0 && stock(SpaceResource.WASTEWATER)==0){room.operate(false,"inputs_required",0);return;}
        if(!canConsume(inputs)){room.operate(false,"inputs_required",0);return;}
        boolean produces=d.outputs().values().stream().anyMatch(n->n>0) || d.effect("recycle")>0;
        boolean space=d.outputs().entrySet().stream().anyMatch(e->e.getKey()!=SpaceResource.CARBON_DIOXIDE && e.getValue()>0 && roomFor(e.getKey())>0);
        if(produces && !space && !(d.effect("recycle")>0 && roomFor(SpaceResource.WATER)>0)){room.operate(false,"storage_full",0);return;}
        consume(inputs);availableWorkers-=d.workers();room.operate(true,efficiency<1?"reduced":"working",d.workers());
        for(var output:d.outputs().entrySet())deposit(output.getKey(),(long)Math.floor(output.getValue()*efficiency));
        if(d.effect("recycle")>0){long wastewater=Math.min(stock(SpaceResource.WASTEWATER),(long)d.effect("recycle"));resources.put(SpaceResource.WASTEWATER,stock(SpaceResource.WASTEWATER)-wastewater);deposit(SpaceResource.WATER,(long)Math.floor(wastewater*d.effect("recovery")));}
        medicine+=d.effect("healing");protection+=d.effect("protection");comfort+=d.effect("morale");
        if(d.effect("community")>0 && (adjacent(room,"role:agriculture",true)||adjacent(room,"community",true)))comfort+=d.effect("community");
        if(d.effect("quarantine")>0 && illness>0){if(++quarantineDays>=Math.max(1,4-(int)d.effect("quarantine"))){illness=Math.max(0,illness-1);quarantineDays=0;log("disease_treated");}}
    }
    private void settlePopulation(){
        int shortage=0;
        for(SpaceResource resource:List.of(SpaceResource.FOODS,SpaceResource.WATER,SpaceResource.OXYGEN)){
            long used=Math.min(stock(resource),population);resources.put(resource,stock(resource)-used);shortage+=population-used;
            if(resource==SpaceResource.WATER)deposit(SpaceResource.WASTEWATER,used);
            if(resource==SpaceResource.OXYGEN)deposit(SpaceResource.CARBON_DIOXIDE,used);
            if(resource==SpaceResource.FOODS)deposit(SpaceResource.ORGANICS,used/2);
        }
        health=Math.max(0,Math.min(100,health+medicine-(shortage>0?shortage*2:0)-illness*3));
        double target=70+comfort-(population>beds()?15:0)-(shortage>0?20:0)-illness*5;
        morale=Math.max(0,Math.min(100,morale+(target-morale)*.25));
        if(health<15 && population>0){int deaths=Math.max(0,1-(int)protection);if(deaths>0){population-=deaths;log("crew_lost");}}
        long coldCapacity=sections.values().stream().filter(s->s instanceof StationSection).map(s->(StationSection)s)
            .filter(r->r.active() && r.fault()==0 && r.definition().effect("cold_storage")>0)
            .mapToLong(r->r.definition().capacity().getOrDefault(SpaceResource.FOODS,0L)).sum();
        long perishable=Math.max(0,stock(SpaceResource.FOODS)-coldCapacity);
        if(perishable>0)resources.put(SpaceResource.FOODS,stock(SpaceResource.FOODS)-Math.max(1,perishable/20));
    }
    private void settleFaults(){
        RandomSource random=RandomSource.create(7919L*day+arrivals);
        Set<StationSection> prior=new HashSet<>();for(Section s:sections.values())if(s instanceof StationSection room && room.fault()>0)prior.add(room);
        for(Section section:sections.values())if(section instanceof StationSection room && room.definition()!=null){
            if(room.active())room.setWear(room.wear()+1);
            double risk=room.definition().effect("failure")+room.wear()*.00003;
            if(room.definition().effect("community")>0 && (adjacent(room,"community",true)||adjacent(room,"role:agriculture",true)))risk*=.5;
            if(room.definition().effect("heat")>0 && !adjacent(room,"cooling",true))risk+=.04;
            if(room.definition().effect("hazard")>0 && adjacent(room,"reactor",false))risk+=.06;
            if(room.active() && random.nextDouble()<risk){room.setFault(1);log("room_fault");if(random.nextDouble()<.2 && protection<1 && population>0){population--;log("accident");}}
            if(room.fault()==0 && neighbours(room).stream().anyMatch(prior::contains) && random.nextDouble()<.2){room.setFault(1);log("fault_spread");}
        }
        if(population>0 && random.nextDouble()<.02){illness=Math.min(5,illness+1);log("disease");}
    }
    private void trimStorage(){
        for(SpaceResource r:SpaceResource.values())if(stock(r)>capacity(r))resources.put(r,capacity(r));
        long excess=inventoryUsed()-inventoryCapacity();
        if(excess>0)for(SpaceResource r:SpaceResource.values())if(stored(r)){long removed=Math.min(excess,stock(r));resources.put(r,stock(r)-removed);excess-=removed;if(excess==0)break;}
    }
    private void log(String event){events.add(day+":"+event);while(events.size()>12)events.remove(0);}
    /** Starting habitat includes ice processing, recycling and the material chain; further raw material arrives through cargo trade. */
    public static SpaceStation starter(){
        SpaceStation station=new SpaceStation(StationShape.playerStation());
        String[] ids={"dormitory","ice_processor","atmosphere_processor","water_recycler","greenhouse","ore_processor","machine_shop","dry_storage","cargo_port"};
        int index=0;for(String id:ids){SectionDefinition d=SectionDefinitions.get("frostedheart:"+id+"@1");if(d!=null){station.place(new StationSection(d,station.layout.slot(0,index)));index+=d.slots();}}
        station.framePower=60;
        for(var r:List.of(SpaceResource.FOODS,SpaceResource.WATER,SpaceResource.OXYGEN,SpaceResource.ICE,SpaceResource.ORE,SpaceResource.METAL,SpaceResource.COMPONENT))station.deposit(r,160);
        station.deposit(SpaceResource.ELECTRIC,100);station.work(0);return station;
    }
    /** Full state, including frozen room specifications and in-progress reservations. */
    public CompoundTag save(){
        CompoundTag n=new CompoundTag();n.putString("name",name);n.putInt("unlockedLayers",unlockedLayers);n.putLong("framePower",framePower);n.putInt("passengersUsed",passengersUsed);
        ListTag completed=new ListTag();projects.values().forEach(p->completed.add(p.save()));n.put("projects",completed);
        ListTag projectOrders=new ListTag();projectQueue.forEach(o->projectOrders.add(o.save()));n.put("projectQueue",projectOrders);
        StationShape shape=getShape();n.putInt("radius",shape.innerRadius());n.putInt("layers",shape.layerCount());n.putInt("depth",shape.layerDepth());n.putDouble("arc",shape.sectionArcLength());n.putDouble("phase",shape.phaseRadians());
        CompoundTag stocks=new CompoundTag();for(var r:SpaceResource.values())stocks.putLong(r.name(),stock(r));n.put("resources",stocks);
        ListTag rooms=new ListTag();sections.values().forEach(s->{if(s instanceof StationSection room)rooms.add(room.save());});n.put("rooms",rooms);
        ListTag queue=new ListTag();constructions.forEach(s->queue.add(s.save()));n.put("queue",queue);
        n.putInt("surveyedRegion",surveyedRegion);n.putInt("surveyDay",surveyDay);n.putString("observedWeather",observedWeather);n.putLong("cargoUsed",cargoUsed);n.putInt("population",population);n.putInt("day",day);n.putInt("illness",illness);n.putInt("quarantine",quarantineDays);n.putInt("arrivals",arrivals);n.putDouble("health",health);n.putDouble("morale",morale);n.putLong("clock",clock);
        CompoundTag delta=new CompoundTag();lastDelta.forEach((r,v)->delta.putLong(r.name(),v));n.put("delta",delta);
        ListTag history=new ListTag();events.forEach(e->history.add(StringTag.valueOf(e)));n.put("events",history);return n;
    }
    public static SpaceStation load(CompoundTag n){
        SpaceStation station=new SpaceStation(new StationShape(n.getInt("radius"),n.getInt("layers"),n.getInt("depth"),n.getDouble("arc"),n.getDouble("phase")));
        station.name=n.contains("name")?n.getString("name"):"Station";
        station.unlockedLayers=n.contains("unlockedLayers")?Math.max(1,Math.min(station.layout.layerCount(),n.getInt("unlockedLayers"))):station.layout.layerCount();
        station.framePower=n.getLong("framePower");station.passengersUsed=n.getInt("passengersUsed");
        ListTag completed=n.getList("projects",Tag.TAG_COMPOUND);for(int i=0;i<completed.size();i++){StationProject project=StationProject.load(completed.getCompound(i));station.projects.put(project.id().toString(),project);}
        ListTag projectOrders=n.getList("projectQueue",Tag.TAG_COMPOUND);for(int i=0;i<projectOrders.size();i++)station.projectQueue.add(StationProjectOrder.load(projectOrders.getCompound(i)));
        CompoundTag stock=n.getCompound("resources");for(var r:SpaceResource.values())station.resources.put(r,Math.max(0,stock.getLong(r.name())));
        ListTag rooms=n.getList("rooms",Tag.TAG_COMPOUND);for(int i=0;i<rooms.size();i++)station.place(StationSection.load(rooms.getCompound(i),station.layout));
        ListTag queue=n.getList("queue",Tag.TAG_COMPOUND);for(int i=0;i<queue.size();i++)station.constructions.add(ConstructionSite.load(queue.getCompound(i),station.layout));
        station.surveyedRegion=n.contains("surveyedRegion")?n.getInt("surveyedRegion"):-1;station.surveyDay=n.contains("surveyDay")?n.getInt("surveyDay"):-1;station.observedWeather=n.getString("observedWeather");station.cargoUsed=n.getLong("cargoUsed");station.population=n.getInt("population");station.day=n.getInt("day");station.illness=n.getInt("illness");station.quarantineDays=n.getInt("quarantine");station.arrivals=n.getInt("arrivals");station.health=n.getDouble("health");station.morale=n.getDouble("morale");station.clock=n.getLong("clock");
        CompoundTag delta=n.getCompound("delta");for(var r:SpaceResource.values())if(delta.contains(r.name()))station.lastDelta.put(r,delta.getLong(r.name()));
        ListTag history=n.getList("events",Tag.TAG_STRING);for(int i=0;i<history.size();i++)station.events.add(history.getString(i));return station;
    }
}
