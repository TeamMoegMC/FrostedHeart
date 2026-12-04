package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedheart.content.climate.data.StateTransitionData;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.source.SpatialEnergyBanks;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.message.ResolvedGeometryBatch;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.message.ThermalInputBatch;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import java.util.HashMap;
import java.util.Map;

/** Exercises passage termination against an ice surface through production geometry and the fixed field. */
@GameTestHolder("frostedheart_tiled_ventilation")
@PrefixGameTestTemplate(false)
public final class RoutedSurfaceGameTests {
    @GameTest(template="phase0a_empty", batch="routed_surface", timeoutTicks=1000)
    public static void heatReachesTerminalSurface(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var origin = new BlockPos(289708,192,289696);
        var chunk = level.getChunkAt(origin).getPos();
        boolean forced = level.setChunkForced(chunk.x,chunk.z,true);
        boolean eastForced = level.setChunkForced(chunk.x + 1, chunk.z, true);
        var cache = StateTransitionData.class.getDeclaredField("cache");
        cache.setAccessible(true);
        @SuppressWarnings("unchecked") var previous = (Map<BlockState,StateTransitionData>) cache.get(null);
        try {
            var rule = StateTransitionData.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"block\":{\"Name\":\"minecraft:stone\"},\"face_conductance_w_per_k\":{\"east\":0,\"west\":0,\"up\":0,\"down\":0,\"south\":0,\"north\":0}}")).result().orElseThrow();
            var isolated = new HashMap<>(previous);
            isolated.put(Blocks.STONE.defaultBlockState(),rule);
            for (boolean insulated : new boolean[]{false,true}) {
                cache.set(null,insulated?Map.copyOf(isolated):previous);
                MinecraftThermalInput.closeActiveLevel(level);
                MinecraftThermalProfiles.invalidate();
                for(boolean gap : new boolean[]{false,true}) {
                    for (Block middle : new Block[]{Blocks.AIR,Blocks.TORCH,Blocks.HOPPER,Blocks.LIGHT,Blocks.STONE}) {
                        measure(helper,origin,middle,gap,insulated);
                    }
                }
            }
        } finally {
            cache.set(null,previous); MinecraftThermalInput.closeActiveLevel(level); MinecraftThermalProfiles.invalidate();
            if(forced)level.setChunkForced(chunk.x,chunk.z,false);
            if(eastForced)level.setChunkForced(chunk.x + 1,chunk.z,false);
        }
        helper.succeed();
    }
    /** The contact belongs to the passage face, including across a Section when its owner is replaced. */
    @GameTest(template = "phase0a_empty", batch = "surface_edits")
    public static void directionalFaceAndPassageReplacement(GameTestHelper helper) throws Exception {
        var level = helper.getLevel();
        var origin = new BlockPos(291340, 192, 291328);
        var air = origin.offset(2, 1, 1);
        var passage = air.east();
        var target = passage.east();
        for (var pos : BlockPos.betweenClosed(origin, origin.offset(7, 3, 3))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        level.setBlockAndUpdate(air, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(passage, Blocks.TORCH.defaultBlockState());
        level.setBlockAndUpdate(target, Blocks.IRON_BLOCK.defaultBlockState());
        var cache = StateTransitionData.class.getDeclaredField("cache");
        cache.setAccessible(true);
        @SuppressWarnings("unchecked") var previous = (Map<BlockState, StateTransitionData>) cache.get(null);
        try {
            for (String insulated : new String[]{"west", "east"}) {
                var rule = StateTransitionData.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                        {"block":{"Name":"minecraft:iron_block"},"face_conductance_w_per_k":{"%s":0}}
                        """.formatted(insulated))).result().orElseThrow();
                var rules = new HashMap<>(previous);
                rules.put(level.getBlockState(target), rule);
                cache.set(null, Map.copyOf(rules));
                MinecraftThermalProfiles.invalidate();
                try (var sim = new ThermalMaterialBehaviorGameTests.Simulation(helper, origin, 8, 4, 4, -5)) {
                    double before = sim.airConductance(sim.slot(air), sim.slot(target));
                    helper.assertTrue(insulated.equals("west") ? before == 0 : before > 0, "use target's facing surface");
                    for (var block : new Block[]{Blocks.STONE, Blocks.TORCH}) {
                        var edit = sim.change(passage, block.defaultBlockState(), ResolvedGeometryBatch.MaterialChanges.REPLACE);
                        sim.publish(edit, ThermalInputBatch.NO_PHASE_ACKS);
                        double after = sim.airConductance(sim.slot(air), sim.slot(target));
                        helper.assertTrue(after == (block == Blocks.STONE ? 0 : before), "close and reopen exactly once");
                    }
                    var table = sim.profiles.signatures();
                    var slab = Blocks.STONE_SLAB.defaultBlockState();
                    var ids = sim.profiles.states();
                    int bottom = ids.signatureId(slab);
                    int top = ids.signatureId(slab.setValue(net.minecraft.world.level.block.SlabBlock.TYPE,
                            net.minecraft.world.level.block.state.properties.SlabType.TOP));
                    int wall = ids.signatureId(level.getBlockState(target));
                    helper.assertTrue(table.passageSurfaceFraction(bottom, wall, 2) == 0
                            && table.passageSurfaceFraction(bottom, wall, 3) == 1
                            && table.passageSurfaceFraction(bottom, wall, 1) == .5
                            && table.passageSurfaceFraction(top, wall, 3) == 0, "solid, open and half faces");
                }
            }
        } finally {
            cache.set(null, previous);
            MinecraftThermalProfiles.invalidate();
        }
        helper.succeed();
    }

    private static boolean routed(ThermalMaterialBehaviorGameTests.Simulation sim, BlockPos pos) {
        var layout=sim.page(pos).currentPublication().brickAt(pos.getX()&15,pos.getY()&15,pos.getZ()&15).blockLayout();
        return layout!=null && layout.hasCommittedAirRoute((pos.getX()&3) | ((pos.getZ()&3)<<2) | ((pos.getY()&3)<<4));
    }
    private static void measure(GameTestHelper helper, BlockPos origin, Block middle, boolean gap, boolean insulated) {
        var level=helper.getLevel(); var source=origin.offset(1,1,1); var upstream=source.east(); var throat=upstream.east();
        var face=throat.east(); var ice=gap?face.east():face;
        for(var pos:BlockPos.betweenClosed(origin,origin.offset(7,3,3))) level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(source,Blocks.AIR.defaultBlockState()); level.setBlockAndUpdate(upstream,Blocks.AIR.defaultBlockState());
        if(gap) level.setBlockAndUpdate(face,Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(ice,Blocks.ICE.defaultBlockState()); level.setBlockAndUpdate(throat,middle.defaultBlockState());
        helper.assertTrue(level.getBlockState(throat).is(middle),"verify actual throat state");
        try(var sim=new ThermalMaterialBehaviorGameTests.Simulation(helper,origin,8,4,4,-5);var banks=new SpatialEnergyBanks(sim.budget,8,8,0)) {
            var field=sim.fixed; var s=new TiledThermalField.Sample();
            var table=sim.profiles.signatures(); int throatSig=sim.profiles.states().signatureId(level.getBlockState(throat));
            int iceSig=sim.profiles.states().signatureId(level.getBlockState(ice));
            int stoneSig=sim.profiles.states().signatureId(Blocks.STONE.defaultBlockState());
            double initialTotal = field.totalEnthalpyJ();
            double wallG=sim.profiles.materials().faceConductance(table.materialProfileId(stoneSig),1);
            helper.assertTrue(insulated ? wallG==0 : wallG>0,"verify wall conductance");
            if ((middle == Blocks.TORCH || middle == Blocks.HOPPER) && !gap) {
                for (int side = 0; side < 6; side++) {
                    helper.assertTrue(table.contactFraction(throatSig, iceSig, side) == 1
                            && table.contactFraction(throatSig, stoneSig, side) == 1, "full direct material face on side " + side);
                }
                if (middle == Blocks.TORCH && !insulated) {
                    double torchStoneG = sim.profiles.materials().contactConductance(table.materialProfileId(throatSig),
                            table.materialProfileId(stoneSig), table.contactFraction(throatSig, stoneSig, 1), 0);
                    helper.assertTrue(torchStoneG > 0, "torch body conducts directly to the stone wall");
                }
            }
            if (middle == Blocks.LIGHT) helper.assertTrue(table.isAir(throatSig) && table.materialProfileId(throatSig) == 0,
                    "fully open space without a thermal body participates in normal air exchange");
            boolean iceRouted=routed(sim,ice); boolean throatRouted=routed(sim,throat);
            int routes=field.activeRouteCount();
            boolean airAtTorch=field.read(throat.asLong(),false,s);
            helper.assertTrue(field.read(ice.asLong(),true,s),"initial ice"); double iceStart=s.enthalpyJ();
            long src=banks.retain(new SpatialEnergyBanks.Address(source.asLong(),-1));
            for(int sec=1;sec<=180;sec++) {
                banks.add(src,200);helper.assertTrue(field.begin(banks.seal(sec*20)),"begin");
                long by=System.nanoTime()+5_000_000_000L;
                while(!field.advance(System.nanoTime()+1_000_000L))helper.assertTrue(System.nanoTime()<by,"advance");
                helper.assertTrue(field.commit(),"commit");
            }
            helper.assertTrue(field.read(ice.asLong(),true,s),"final ice"); double gain=s.enthalpyJ()-iceStart;
            helper.assertTrue(field.read(throat.asLong(),!table.isAir(throatSig),s),"throat"); double throatC=s.temperatureC();
            helper.assertTrue(Math.abs(field.totalEnthalpyJ() - initialTotal - 36000) < .001, "field conserves input energy");
            if (insulated) {
                if (middle == Blocks.STONE) helper.assertTrue(gain == 0, "sealed insulated wall");
                else helper.assertTrue(gain > 0, "air and permeable passages conduct to ice");
                if ((middle == Blocks.TORCH || middle == Blocks.HOPPER) && !gap) {
                    helper.assertTrue(routes == 1 && throatRouted && !iceRouted && !airAtTorch,
                            "one exposed wall face across the Section boundary, sharing the existing outlet");
                    helper.assertTrue(throatC > -5, "the passage body also exchanges with air");
                }
            }
        }
    }
}
