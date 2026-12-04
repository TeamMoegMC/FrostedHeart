package com.teammoeg.frostedheart.content.town.citizen.nav;

import java.util.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import com.teammoeg.frostedheart.content.town.citizen.sync.S2CCitizenBatchPacket;
import com.teammoeg.frostedheart.content.town.block.blockscanner.TownConnectivity;
import com.teammoeg.frostedheart.content.town.block.blockscanner.LoadedTownWorld;
import com.teammoeg.frostedheart.content.town.citizen.sim.*;
import com.teammoeg.frostedheart.content.town.citizen.sync.S2CCitizenSpawnPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_citizen_roads")
@PrefixGameTestTemplate(false)
public final class CitizenRoadGameTests {
    private static final BlockPos A = new BlockPos(0, 2, 0), B = new BlockPos(8, 2, 0), C = new BlockPos(8, 7, 8);
    private static TownConnectivity.Result graph() {
        return new TownConnectivity.Result(Set.of(A,B,C), List.of(
            new TownConnectivity.Route(A, B, List.of(A.east(), A.east(2), A.east(3)), true),
            // The two B ports are deliberately separated by walls/distance; the building is still one node.
            new TownConnectivity.Route(B, C, List.of(B.south(3), B.south(3).above(), B.south(3).above(2)), true)));
    }
    @GameTest(template="phase0a_empty")
    public static void buildingPortsTransferWithoutIndoorPath(GameTestHelper h) {
        TownRoadNetwork net = new TownRoadNetwork(graph());
        var path = net.between(A,C);
        h.assertTrue(path.size()==6 && path.get(3).buildingTransfer(), "building B must transfer between all its ports without indoor navigation");
        h.assertTrue(!path.get(0).buildingTransfer() && !path.get(2).buildingTransfer() && path.get(5).pos().getY()==4, "only segment boundaries transfer; preserve every 3D point");
        h.assertTrue(net.between(C,A).get(0).pos().equals(path.get(5).pos()), "roads must work in reverse too");
        h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void disconnectedAndInactiveNodesExcluded(GameTestHelper h) {
        var graph = graph(); BlockPos isolated = new BlockPos(500,2,0);
        var net = new TownRoadNetwork(new TownConnectivity.Result(Set.of(A,B,C), Set.of(A,B,C,isolated), graph.routes()));
        h.assertTrue(net.between(A,isolated).isEmpty(), "never make a straight fallback between disconnected components");
        h.assertTrue(net.between(A,new BlockPos(1,1,1)).isEmpty(), "unknown or foreign building is not a road node");
        h.assertTrue(net.wanderTarget(A,123).equals(net.wanderTarget(A,123)), "stable wander selection");
        var inactive = new TownRoadNetwork(new TownConnectivity.Result(Set.of(), Set.of(), graph.routes()));
        h.assertTrue(inactive.between(A,B).isEmpty(), "inactive routes cannot grant movement"); h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void midRoadReplanningKeepsPhysicalSteps(GameTestHelper h) {
        var net = new TownRoadNetwork(graph());
        var path = net.fromPosition(A.east(2), A, C, A.east(), new LoadedTownWorld(h.getLevel()));
        h.assertTrue(!path.isEmpty() && !path.get(0).buildingTransfer() && path.get(0).pos().equals(A.east(2)), "resume on the current road instead of teleporting back home");
        h.assertTrue(path.get(path.size()-1).pos().equals(B.south(3).above(2)), "resume through the correct building port"); h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void stableOffsetsStayWithinOneBlock(GameTestHelper h) {
        var level=h.getLevel(); BlockPos floor=h.absolutePos(new BlockPos(5,2,5));
        for (BlockPos p:BlockPos.betweenClosed(floor.offset(-3,0,-3),floor.offset(3,0,3))) level.setBlock(p,Blocks.STONE.defaultBlockState(),2);
        Set<Integer> offsets=new HashSet<>();
        for(int id=1;id<=32;id++) {
            var pose=RoadPresentation.resolve(level,id,floor.getX()+.5,floor.getY()+1,floor.getZ()+.5,1,0);
            h.assertTrue(Math.abs(pose.z()-floor.getZ()-.5)<=1 && pose.y()==floor.getY()+1,"offset remains supported and within one block");
            h.assertTrue(pose.equals(RoadPresentation.resolve(level,id,floor.getX()+.5,floor.getY()+1,floor.getZ()+.5,1,0)),"no per-frame random jitter");
            offsets.add((int)Math.round((pose.z()-floor.getZ())*100));
        }
        h.assertTrue(offsets.size()>8,"different residents have visibly varied stable lanes"); h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void wallAndSingleBlockBridgeConstrainOffsets(GameTestHelper h) {
        var level=h.getLevel(); BlockPos floor=h.absolutePos(new BlockPos(5,2,5));
        for (int x=-2;x<=2;x++) level.setBlock(floor.offset(x,0,0),Blocks.STONE.defaultBlockState(),2);
        for(int id=1;id<=32;id++) {
            var pose=RoadPresentation.resolve(level,id,floor.getX()+.5,floor.getY()+1,floor.getZ()+.5,1,0);
            h.assertTrue(Math.abs(pose.z()-floor.getZ()-.5)<.24,"do not offset into unsupported air beside the bridge");
        }
        for(int y=1;y<=3;y++) level.setBlock(floor.offset(0,y,1),Blocks.STONE.defaultBlockState(),2);
        var pose=RoadPresentation.resolve(level,5,floor.getX()+.5,floor.getY()+1,floor.getZ()+.5,1,0);
        h.assertTrue(RoadPresentation.clearBody(level,pose.x(),pose.y(),pose.z()),"a chosen offset cannot intersect the wall"); h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void ladderCentersAndFacesSupport(GameTestHelper h) {
        var level=h.getLevel(); BlockPos pos=h.absolutePos(new BlockPos(5,3,5));
        level.setBlock(pos.south(),Blocks.STONE.defaultBlockState(),2);
        level.setBlock(pos,Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.NORTH),2);
        var a=RoadPresentation.resolve(level,1,pos.getX()+.5,pos.getY()+.25,pos.getZ()+.5,1,0);
        var b=RoadPresentation.resolve(level,27,pos.getX()+.5,pos.getY()+.25,pos.getZ()+.5,1,0);
        h.assertTrue(a.equals(b)&&a.climbing()&&a.ladderYaw()==0,"ladder ignores side preference and faces its supporting south wall");
        h.assertTrue(a.y()==pos.getY()+.25,"preserve vertical progress instead of snapping to the floor"); h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void stairsUseLocalCollisionSurface(GameTestHelper h) {
        var level=h.getLevel(); BlockPos pos=h.absolutePos(new BlockPos(5,3,5));
        level.setBlock(pos,Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.EAST).setValue(StairBlock.HALF,Half.BOTTOM),2);
        Double low=RoadPresentation.surface(level,pos.getX()+.2,pos.getY()+1,pos.getZ()+.5);
        Double high=RoadPresentation.surface(level,pos.getX()+.8,pos.getY()+1,pos.getZ()+.5);
        h.assertTrue(low!=null&&high!=null&&low==pos.getY()+.5&&high==pos.getY()+1,"stair foot height follows the correct half, not the column top");
        level.setBlock(pos.above(6),Blocks.STONE.defaultBlockState(),2);
        h.assertTrue(low.equals(RoadPresentation.surface(level,pos.getX()+.2,pos.getY()+1,pos.getZ()+.5)),"an overhead roof must not move feet upstairs"); h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void roadSpawnMetadataRoundTrips(GameTestHelper h) {
        UUID owner=UUID.randomUUID();
        var packet=new S2CCitizenSpawnPacket(List.of(new S2CCitizenSpawnPacket.Entry(1,512,2048,-512,(byte)1,(byte)2,"Resident",owner),
                new S2CCitizenSpawnPacket.Entry(2,512,2048,-512,(byte)1,(byte)2,"Unmanaged")));
        var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try { packet.encode(buf); new S2CCitizenSpawnPacket(buf); h.assertTrue(!buf.isReadable(),"owned and unmanaged metadata must consume precisely the packet"); }
        finally { buf.release(); } h.succeed();
    }
    /** Exercises old and new readers against the same complete position groups. */
    @GameTest(template="phase0a_empty")
    public static void transfersRoundTripAlongsideWalking(GameTestHelper h) {
        var groups = List.of(new S2CCitizenBatchPacket.Group(-3, 4, List.of(
                        new S2CCitizenBatchPacket.Entry(1, 254, -37, 4, (byte) 4),
                        new S2CCitizenBatchPacket.Entry(512, 0, -42, 251, (byte) 4, true))),
                new S2CCitizenBatchPacket.Group(7, -9, List.of(
                        new S2CCitizenBatchPacket.Entry(2, 3, 7, 41, (byte) 0x84, true))));
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        var encodedAgain = new FriendlyByteBuf(Unpooled.buffer());
        try {
            new S2CCitizenBatchPacket(groups).encode(wire);
            h.assertTrue(wire.readVarInt() == groups.size(), "legacy group count");
            for (var group : groups) {
                h.assertTrue(wire.readVarInt() == group.cx() && wire.readVarInt() == group.cz()
                        && wire.readVarInt() == group.entries().size(), "legacy group header");
                for (var entry : group.entries()) {
                    h.assertTrue(wire.readVarInt() == entry.id() && wire.readUnsignedByte() == entry.lx()
                            && wire.readShort() == entry.ly() && wire.readUnsignedByte() == entry.lz()
                            && wire.readByte() == entry.stateDir(), "legacy reader sees the actual position and state");
                }
            }
            int bodyLength = wire.readerIndex();
            h.assertTrue(wire.readVarInt() == 0 && wire.readVarInt() == 1 && wire.readVarInt() == 1
                    && wire.readVarInt() == 0 && !wire.isReadable(), "only the two transfers follow the position groups");
            wire.readerIndex(0);
            var decoded = new S2CCitizenBatchPacket(wire);
            decoded.encode(encodedAgain);
            wire.readerIndex(0);
            h.assertTrue(wire.equals(encodedAgain), "transfer locations survive the round trip");
            wire.writerIndex(bodyLength);
            encodedAgain.clear();
            new S2CCitizenBatchPacket(wire).encode(encodedAgain);
            wire.readerIndex(0);
            h.assertTrue(wire.equals(encodedAgain), "a packet from the old writer stays byte-identical");
            h.succeed();
        } finally {
            wire.release();
            encodedAgain.release();
        }
    }

    /** A stranded worker resumes on foot when two bridge blocks return, even with the same road version. */
    @GameTest(template="phase0a_empty", batch="citizen_road_rejoin")
    public static void rejoinAfterBridgeRepairPreservesPosition(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos port = h.absolutePos(new BlockPos(2, 10, 2));
        BlockPos home = port.north(), job = port.south(5), start = port.south(2).east(3);
        List<BlockPos> steps = new ArrayList<>();
        for (int z = 0; z <= 4; z++) {
            BlockPos step = port.south(z);
            steps.add(step);
            level.setBlock(step.below(), Blocks.STONE.defaultBlockState(), 2);
        }
        level.setBlock(start.below(), Blocks.STONE.defaultBlockState(), 2);
        var view = new TownConnectivity.Result(Set.of(home, job), List.of(new TownConnectivity.Route(home, job, steps, true)));
        var nav = new TownRoadNavigation();
        nav.update(UUID.randomUUID(), view);
        var scheduler = CitizenSimScheduler.get(level);
        var sim = new CitizenSim(1);
        int i = sim.add(scheduler.allocId(level), (start.getX() << 10) + 512, start.getY() << 10, (start.getZ() << 10) + 512);
        sim.homePos[i] = home.asLong();
        CitizenContainer container = new CitizenContainer() {
            public CitizenSim sim() { return sim; }
            public String getCitizenName(int id) { return "Worker"; }
            public com.teammoeg.frostedheart.content.trade.FHVillagerData getTradeData(int id) { return null; }
            public BlockPos workBuildingPosition(int index) { return job; }
            public long homeEntrancePosition(int index) { return port.asLong(); }
        };
        int x = sim.px[i], z = sim.pz[i];
        sim.state[i] = CitizenState.IDLE;
        nav.tick(scheduler, container, sim, level, i, 0);
        nav.update(UUID.randomUUID(), view);
        nav.tick(scheduler, container, sim, level, i, 1);
        h.assertTrue(sim.px[i] == x && sim.pz[i] == z, "idle position survives a road version change");
        sim.state[i] = CitizenState.WORK;
        nav.tick(scheduler, container, sim, level, i, 2);
        h.assertTrue(sim.px[i] == x && sim.pz[i] == z && sim.halt[i] != 0 && !nav.arrived(sim, i),
                "a disconnected worker waits on the existing platform");
        level.setBlock(start.west().below(), Blocks.STONE.defaultBlockState(), 2);
        level.setBlock(start.west(2).below(), Blocks.STONE.defaultBlockState(), 2);
        for (int tick = 3; tick < 200; tick++) {
            if (tick == 135) nav.update(UUID.randomUUID(), view);
            int oldX = sim.px[i], oldZ = sim.pz[i];
            nav.tick(scheduler, container, sim, level, i, tick);
            h.assertTrue(Math.hypot(sim.px[i] - oldX, sim.pz[i] - oldZ) <= CitizenState.SPEED[CitizenState.WORK] + 1,
                    "joining and mid-road replanning must respect walking speed on every tick");
        }
        h.assertTrue(nav.arrived(sim, i) && (sim.px[i] >> 10) == port.getX() && (sim.pz[i] >> 10) == job.getZ() - 1,
                "the worker rejoined the restored road and reached the job port");
        h.succeed();
    }

    /** Restarting navigation partway up a one-block step uses the actual reachable upper foot cell. */
    @GameTest(template="phase0a_empty", batch="citizen_road_step_replan")
    public static void replanOnRaisedHalfStepFinishesOnFoot(GameTestHelper h) {
        var level = h.getLevel();
        BlockPos low = h.absolutePos(new BlockPos(2, 10, 2)), high = low.east().above(), end = high.east();
        for (BlockPos step : List.of(low, high, end)) level.setBlock(step.below(), Blocks.STONE.defaultBlockState(), 2);
        BlockPos home = low.west(), goal = end.east();
        var view = new TownConnectivity.Result(Set.of(home, goal), List.of(new TownConnectivity.Route(home, goal, List.of(low, high, end), true)));
        var nav = new TownRoadNavigation();
        nav.update(UUID.randomUUID(), view);
        var scheduler = CitizenSimScheduler.get(level);
        var sim = new CitizenSim(1);
        int i = sim.add(scheduler.allocId(level), (low.getX() << 10) + 512, low.getY() << 10, (low.getZ() << 10) + 512);
        sim.homePos[i] = home.asLong();
        sim.state[i] = CitizenState.WANDER;
        CitizenContainer container = new CitizenContainer() {
            public CitizenSim sim() { return sim; }
            public String getCitizenName(int id) { return "Walker"; }
            public com.teammoeg.frostedheart.content.trade.FHVillagerData getTradeData(int id) { return null; }
        };
        boolean replanned = false;
        for (int tick = 0; tick < 80; tick++) {
            if (!replanned && (sim.px[i] >> 10) == high.getX() && (sim.py[i] >> 10) == low.getY()) {
                nav.update(UUID.randomUUID(), view);
                replanned = true;
            }
            int x = sim.px[i], y = sim.py[i];
            nav.tick(scheduler, container, sim, level, i, tick);
            h.assertTrue(Math.hypot(sim.px[i] - x, sim.py[i] - y) <= CitizenState.SPEED[CitizenState.WANDER] + 1,
                    "walk through a mid-step replan at the normal speed");
        }
        h.assertTrue(replanned && nav.arrived(sim, i) && sim.py[i] == high.getY() << 10, "the raised foot cell rejoins the road");
        h.succeed();
    }

    private record FlatRoute(TownRoadNavigation nav, CitizenContainer container, CitizenSim sim, int index,
            List<BlockPos> steps, CitizenSimScheduler scheduler) {}

    /** A worker at the first step of a route laid on a stone floor; {@code walls} fills the floor's other cells. */
    private static FlatRoute flatRoute(GameTestHelper h, List<BlockPos> relativeSteps, boolean walls) {
        var level = h.getLevel();
        List<BlockPos> steps = relativeSteps.stream().map(h::absolutePos).toList();
        Set<BlockPos> onRoute = new HashSet<>(steps);
        int minX = steps.stream().mapToInt(BlockPos::getX).min().orElseThrow();
        int maxX = steps.stream().mapToInt(BlockPos::getX).max().orElseThrow();
        int minZ = steps.stream().mapToInt(BlockPos::getZ).min().orElseThrow();
        int maxZ = steps.stream().mapToInt(BlockPos::getZ).max().orElseThrow();
        int y = steps.get(0).getY();
        for (BlockPos cell : BlockPos.betweenClosed(minX - 2, y, minZ - 2, maxX + 2, y, maxZ + 2)) {
            level.setBlock(cell.below(), Blocks.STONE.defaultBlockState(), 2);
            if (walls && !onRoute.contains(cell)) level.setBlock(cell, Blocks.STONE.defaultBlockState(), 2);
        }
        BlockPos home = steps.get(0).north(), job = steps.get(steps.size() - 1).south();
        var nav = new TownRoadNavigation();
        nav.update(UUID.randomUUID(), new TownConnectivity.Result(Set.of(home, job),
                List.of(new TownConnectivity.Route(home, job, steps, true))));
        var scheduler = CitizenSimScheduler.get(level);
        var sim = new CitizenSim(1);
        BlockPos start = steps.get(0);
        int i = sim.add(scheduler.allocId(level), (start.getX() << 10) + 512, start.getY() << 10, (start.getZ() << 10) + 512);
        sim.homePos[i] = home.asLong();
        sim.state[i] = CitizenState.WORK;
        CitizenContainer container = new CitizenContainer() {
            public CitizenSim sim() { return sim; }
            public String getCitizenName(int id) { return "Walker"; }
            public com.teammoeg.frostedheart.content.trade.FHVillagerData getTradeData(int id) { return null; }
            public BlockPos workBuildingPosition(int index) { return job; }
            public long homeEntrancePosition(int index) { return start.asLong(); }
        };
        return new FlatRoute(nav, container, sim, i, steps, scheduler);
    }

    /** Ten alternating east/south steps from (2,10,2): a one-block-wide diagonal staircase. */
    private static List<BlockPos> staircase() {
        List<BlockPos> steps = new ArrayList<>();
        BlockPos step = new BlockPos(2, 10, 2);
        steps.add(step);
        for (int k = 0; k < 10; k++) steps.add(step = k % 2 == 0 ? step.east() : step.south());
        return steps;
    }

    /** Across open ground a staircase route is walked as one straight diagonal at an even speed. */
    @GameTest(template="phase0a_empty", batch="citizen_road_straight")
    public static void staircaseRouteWalksStraightOnOpenGround(GameTestHelper h) {
        var f = flatRoute(h, staircase(), false);
        BlockPos end = f.steps.get(f.steps.size() - 1);
        int endX = (end.getX() << 10) + 512, endZ = (end.getZ() << 10) + 512;
        Set<Integer> headings = new HashSet<>();
        int ticks = 0, reachedEnd = -1;
        int speed = CitizenState.SPEED[CitizenState.WORK];
        while (!f.nav.arrived(f.sim, f.index) && ticks < 120) {
            int x = f.sim.px[f.index], z = f.sim.pz[f.index];
            f.nav.tick(f.scheduler, f.container, f.sim, h.getLevel(), f.index, ticks++);
            if (reachedEnd >= 0) continue; // stepping aside to stand off the road
            double moved = Math.hypot(f.sim.px[f.index] - x, f.sim.pz[f.index] - z);
            if (moved > 0) headings.add((int) f.sim.dir[f.index]);
            if (f.sim.px[f.index] == endX && f.sim.pz[f.index] == endZ) reachedEnd = ticks;
            else h.assertTrue(Math.abs(moved - speed) <= 2, "every tick before the end covers the full step, got " + moved);
        }
        h.assertTrue(reachedEnd >= 0 && f.nav.arrived(f.sim, f.index), "the worker reaches the last route cell, then stands");
        h.assertTrue(headings.size() == 1, "one straight heading instead of alternating east/south, got " + headings);
        h.assertTrue(reachedEnd <= 40, "the diagonal is shorter than the ten-block staircase, took " + reachedEnd + " ticks");
        h.succeed();
    }

    /** Between walls the same staircase is followed cell by cell and never cuts through a wall. */
    @GameTest(template="phase0a_empty", batch="citizen_road_walled")
    public static void walledStaircaseStaysOnRouteCells(GameTestHelper h) {
        var f = flatRoute(h, staircase(), true);
        Set<Long> cells = new HashSet<>();
        for (BlockPos step : f.steps) cells.add(BlockPos.asLong(step.getX(), 0, step.getZ()));
        int ticks = 0;
        while (!f.nav.arrived(f.sim, f.index) && ticks < 120) {
            int x = f.sim.px[f.index], z = f.sim.pz[f.index];
            f.nav.tick(f.scheduler, f.container, f.sim, h.getLevel(), f.index, ticks++);
            h.assertTrue(cells.contains(BlockPos.asLong(f.sim.px[f.index] >> 10, 0, f.sim.pz[f.index] >> 10)),
                    "the resident stays on route cells between walls");
            h.assertTrue(Math.hypot(f.sim.px[f.index] - x, f.sim.pz[f.index] - z) <= CitizenState.SPEED[CitizenState.WORK] + 1,
                    "carrying the step around corners never exceeds the walking speed");
        }
        h.assertTrue(f.nav.arrived(f.sim, f.index) && ticks <= 60, "the walled staircase is still finished, took " + ticks);
        h.succeed();
    }

    /** Starting a trip past the first waypoint's centre continues forward instead of stepping back to it. */
    @GameTest(template="phase0a_empty", batch="citizen_road_start")
    public static void tripStartNeverStepsBackToTheCellCentre(GameTestHelper h) {
        List<BlockPos> line = new ArrayList<>();
        for (int x = 0; x <= 5; x++) line.add(new BlockPos(2 + x, 10, 2));
        var f = flatRoute(h, line, false);
        f.sim.px[f.index] += 400;
        int x = f.sim.px[f.index];
        f.nav.tick(f.scheduler, f.container, f.sim, h.getLevel(), f.index, 0);
        h.assertTrue(f.sim.px[f.index] > x && f.sim.halt[f.index] == 0, "the first step of a new trip goes forward");
        h.succeed();
    }

    /** A block placed on a straight segment stops the resident before it; removing it resumes the walk. */
    @GameTest(template="phase0a_empty", batch="citizen_road_obstacle")
    public static void obstacleOnStraightSegmentStopsAndResumes(GameTestHelper h) {
        List<BlockPos> line = new ArrayList<>();
        for (int x = 0; x <= 6; x++) line.add(new BlockPos(2 + x, 10, 2));
        var f = flatRoute(h, line, false);
        BlockPos blocked = f.steps.get(4);
        int tick = 0;
        f.nav.tick(f.scheduler, f.container, f.sim, h.getLevel(), f.index, tick++);
        h.getLevel().setBlock(blocked, Blocks.STONE.defaultBlockState(), 2);
        for (; tick < 60; tick++) {
            f.nav.tick(f.scheduler, f.container, f.sim, h.getLevel(), f.index, tick);
            h.assertTrue((f.sim.px[f.index] >> 10) < blocked.getX(), "the resident never enters the blocked cell");
        }
        h.assertTrue(f.sim.halt[f.index] != 0 && !f.nav.arrived(f.sim, f.index), "it waits in front of the obstacle");
        h.getLevel().setBlock(blocked, Blocks.AIR.defaultBlockState(), 2);
        for (int end = tick + 60; tick < end && !f.nav.arrived(f.sim, f.index); tick++)
            f.nav.tick(f.scheduler, f.container, f.sim, h.getLevel(), f.index, tick);
        h.assertTrue(f.nav.arrived(f.sim, f.index), "the walk resumes once the obstacle is gone");
        h.succeed();
    }

    /** Four workers stacked on the first cell of a straight road that ends in a house doorway. */
    private static FlatRoute crowdRoute(GameTestHelper h, int residents) {
        List<BlockPos> line = new ArrayList<>();
        for (int x = 0; x <= 6; x++) line.add(new BlockPos(2 + x, 10, 4));
        var f = flatRoute(h, line, false);
        BlockPos door = f.steps.get(f.steps.size() - 1);
        var doorState = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.WEST);
        h.getLevel().setBlock(door, doorState.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), 2);
        h.getLevel().setBlock(door.above(), doorState.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 2);
        for (int n = 1; n < residents; n++) {
            int i = f.sim.add(f.scheduler.allocId(h.getLevel()), f.sim.px[f.index], f.sim.py[f.index], f.sim.pz[f.index]);
            f.sim.homePos[i] = f.sim.homePos[f.index];
            f.sim.state[i] = CitizenState.WORK;
        }
        return f;
    }

    /** Residents heading to one doorway stop in front of it and stand on separate cells instead of one point. */
    @GameTest(template="phase0a_empty", batch="citizen_road_crowd")
    public static void arrivalsSpreadOutInFrontOfTheDoor(GameTestHelper h) {
        var f = crowdRoute(h, 4);
        BlockPos door = f.steps.get(f.steps.size() - 1);
        for (int tick = 0; tick < 200; tick++)
            for (int i = 0; i < f.sim.size(); i++) f.nav.tick(f.scheduler, f.container, f.sim, h.getLevel(), i, tick);
        Set<Long> cells = new HashSet<>();
        for (int i = 0; i < f.sim.size(); i++) {
            h.assertTrue(f.nav.arrived(f.sim, i), "every resident finished its trip");
            BlockPos cell = new BlockPos(f.sim.px[i] >> 10, f.sim.py[i] >> 10, f.sim.pz[i] >> 10);
            h.assertTrue(!cell.equals(door), "nobody stands in the doorway");
            h.assertTrue(!f.steps.contains(cell), "with room beside the road, nobody waits on it: " + cell);
            h.assertTrue(cells.add(cell.asLong()), "each resident stands on its own cell, two share " + cell);
        }
        h.succeed();
    }

    /** Housemates placed at the home exit (spawn, waking) take separate free cells around it. */
    @GameTest(template="phase0a_empty", batch="citizen_road_home_spots")
    public static void housematesTakeSeparateExitCells(GameTestHelper h) {
        var f = crowdRoute(h, 4);
        BlockPos home = BlockPos.of(f.sim.homePos[f.index]);
        Set<Long> cells = new HashSet<>();
        for (int i = 0; i < f.sim.size(); i++) {
            BlockPos spot = f.nav.homeRoadSpot(h.getLevel(), home, f.sim, i);
            h.assertTrue(spot != null, "the home has a road exit");
            f.sim.px[i] = (spot.getX() << 10) + 512; f.sim.py[i] = spot.getY() << 10; f.sim.pz[i] = (spot.getZ() << 10) + 512;
            h.assertTrue(cells.add(spot.asLong()), "each housemate gets its own exit cell, two share " + spot);
        }
        h.succeed();
    }

    private record NavigationFixture(TownRoadNavigation nav, CitizenContainer container, CitizenSim sim,
            int index, BlockPos ladder, CitizenSimScheduler scheduler) {}
    private static NavigationFixture verticalFixture(GameTestHelper h) {
        var level=h.getLevel(); BlockPos ladder=h.absolutePos(new BlockPos(5,3,5));
        for(int y=0;y<=5;y++) {
            level.setBlock(ladder.above(y).south(),Blocks.STONE.defaultBlockState(),2);
            level.setBlock(ladder.above(y),Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.NORTH),2);
        }
        BlockPos home=ladder.west(), goal=ladder.above(4).east();
        List<BlockPos> steps=new ArrayList<>(); for(int y=0;y<=4;y++)steps.add(ladder.above(y));
        var nav=new TownRoadNavigation();
        nav.update(UUID.randomUUID(),new TownConnectivity.Result(Set.of(home,goal),List.of(new TownConnectivity.Route(home,goal,steps,true))));
        var scheduler=CitizenSimScheduler.get(level); var sim=new CitizenSim(4);
        int i=sim.add(scheduler.allocId(level),(home.getX()<<10)+512,home.getY()<<10,(home.getZ()<<10)+512);
        sim.homePos[i]=home.asLong();sim.state[i]=CitizenState.WANDER;
        CitizenContainer container=new CitizenContainer() {
            public CitizenSim sim(){return sim;}
            public String getCitizenName(int id){return "Road test";}
            public com.teammoeg.frostedheart.content.trade.FHVillagerData getTradeData(int id){return null;}
            public long homeEntrancePosition(int index){return ladder.asLong();}
        };
        return new NavigationFixture(nav,container,sim,i,ladder,scheduler);
    }
    @GameTest(template="phase0a_empty")
    public static void verticalNavigationUsesYUntilTrueArrival(GameTestHelper h) {
        var f=verticalFixture(h); int start=f.sim.py[f.index];
        for(int tick=0;tick<80;tick++) f.nav.tick(f.scheduler,f.container,f.sim,h.getLevel(),f.index,tick);
        h.assertTrue(f.sim.py[f.index]==start+4096 && f.nav.arrived(f.sim,f.index),
                "same X/Z on a ladder is not arrival until the full four-block vertical route finishes");
        h.succeed();
    }
    @GameTest(template="phase0a_empty")
    public static void newWallStopsAndRemovedWallResumes(GameTestHelper h) {
        var f=verticalFixture(h);
        int tick = 0;
        int baseX = (f.ladder.getX() << 10) + 512, baseY = f.ladder.getY() << 10;
        int baseZ = (f.ladder.getZ() << 10) + 512;
        while (tick < 60 && (f.sim.px[f.index] != baseX || f.sim.py[f.index] != baseY || f.sim.pz[f.index] != baseZ))
            f.nav.tick(f.scheduler, f.container, f.sim, h.getLevel(), f.index, tick++);
        h.assertTrue(tick < 60, "the resident physically reached the bottom of the ladder");
        h.getLevel().setBlock(f.ladder.above(2),Blocks.STONE.defaultBlockState(),2);
        int stopped=f.sim.py[f.index];
        int blockedUntil = tick + 20;
        for (; tick < blockedUntil; tick++) f.nav.tick(f.scheduler, f.container, f.sim, h.getLevel(), f.index, tick);
        h.assertTrue(f.sim.py[f.index]==stopped&&!f.nav.arrived(f.sim,f.index),"new obstacle must stop progress, never fall back to a straight path");
        h.getLevel().setBlock(f.ladder.above(2),Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.NORTH),2);
        for (int end = tick + 80; tick < end; tick++) f.nav.tick(f.scheduler, f.container, f.sim, h.getLevel(), f.index, tick);
        h.assertTrue(f.nav.arrived(f.sim,f.index),"restored terrain allows the existing route to resume");h.succeed();
    }

}
