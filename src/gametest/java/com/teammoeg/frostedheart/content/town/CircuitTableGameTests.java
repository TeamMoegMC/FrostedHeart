package com.teammoeg.frostedheart.content.town;

import com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.Fixture;
import com.teammoeg.frostedresearch.knowledge.KnowledgeService;
import com.teammoeg.frostedresearch.knowledge.SteamPowerGameTests;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.SOURCE;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.id;
import static com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.await;
import static com.teammoeg.frostedheart.content.town.ExperimentOfflineRunGameTests.guard;
import static com.teammoeg.frostedheart.content.town.ExperimentSitePreparationGameTests.*;

/** One institute, one worker, only the reusable components. No prebuilt circuit or player readings. */
@GameTestHolder("frostedresearch_circuits")
@PrefixGameTestTemplate(false)
public final class CircuitTableGameTests {
    @GameTest(template = "phase0a_empty", batch = "circuit_worker", timeoutTicks = 1500)
    public static void researcherBuildsTestsAndReturnsAllThreeCircuits(GameTestHelper h) {
        var f = new Fixture(h, "circuit-table", 80, 1, ROOM);
        guard(f, () -> {
            var town = town(f, true);
            var level = f.level;
            level.setDayTime(6000);
            var pos = high(80).offset(8, 0, 8);
            f.force(pos, true);
            for (var floor : BlockPos.betweenClosed(pos.offset(-4, -1, -4), pos.offset(4, -1, 4)))
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
            var table = f.table(pos);
            f.player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5);
            try { SteamPowerGameTests.install(); } catch (java.io.IOException e) { throw new IllegalStateException(e); }
            var service = KnowledgeService.forTeam(f.team, level.getGameTime());
            service.produce(KnowledgeElement.result(id("redstone_miniaturization")), SOURCE);
            var study = service.startResearch(id("electron_tube")).orElseThrow();
            java.util.function.Supplier<net.minecraft.nbt.CompoundTag> page =
                    () -> service.fieldTrials().getCompound(study.toString());
            java.util.function.Supplier<String> problem = () -> table.message() + "/" + table.reason() + "/" + table.rigFault()
                    + " " + page.get() + preparation(f, pos).map(p -> p.reason() + p.shortfalls());
            town.stock(Items.LEVER, 2);
            town.stock(Items.REDSTONE_TORCH, 3);
            town.stock(Items.REDSTONE, 8);
            town.stock(Items.STONE, 3);
            h.assertTrue(table.select(f.player, study, "circuits"), "select circuits");
            h.assertTrue(!table.start(f.player), "a manual circuit is controlled by the notebook");
            table.authorize(f.player, table.selection());
            await(f, 350, () -> f.record(pos).map(r -> r.reason().equals("rig_stock")).orElse(false), problem, () -> {
                var shortages = page.get().getList("shortfalls", Tag.TAG_COMPOUND);
                h.assertTrue(shortages.size() == 1 && shortages.getCompound(0).getString("item").equals("minecraft:redstone_lamp"),
                        "tell the team which part is missing " + shortages);
                town.stock(Items.REDSTONE_LAMP, 1);
                await(f, 370, () -> page.get().getInt("verified") == 2 && page.get().getInt("question") == 1, problem, () -> {
                    var session = f.record(pos).orElseThrow().session();
                    asTeamMember(f, () -> ExperimentRunClock.setManual(f.player, pos, session, true));
                    h.assertTrue(!page.get().getBoolean("staffed") && page.get().getInt("verified") == 2, "take over a live rig");
                    h.assertTrue(level.getBlockState(BlockPos.of(page.get().getLong("lamp"))).is(Blocks.REDSTONE_LAMP),
                            "real lamp installed");
                    asTeamMember(f, () -> ExperimentRunClock.setManual(f.player, pos, session, false));
                    h.assertTrue(page.get().getBoolean("staffed") && page.get().getInt("verified") == 2, "hand back without reset");
                    await(f, 630, () -> service.experimentRequirement(study, "assemble").isPresent() && f.record(pos).isEmpty(),
                            problem, () -> {
                                var reports = page.get().getList("readings", Tag.TAG_COMPOUND);
                                h.assertTrue(reports.size() == 10 && reports.stream().allMatch(t -> {
                                    var entry = (net.minecraft.nbt.CompoundTag)t;
                                    return entry.getString("operator").isEmpty() && entry.getString("outcome").equals("pass");
                                }), "ten physical measurements, all delegated " + reports);
                                h.assertTrue(town.held(Items.LEVER) == 2 && town.held(Items.STONE) == 3
                                        && town.held(Items.REDSTONE_TORCH) == 3 && town.held(Items.REDSTONE) == 8
                                        && town.held(Items.REDSTONE_LAMP) == 1, "recover the exact components");
                                for (var cell : BlockPos.betweenClosed(pos.offset(-4, 0, -4), pos.offset(4, 0, 4)))
                                    if (!cell.equals(pos)) h.assertTrue(level.getBlockState(cell).isAir(), "remove paid hardware " + cell);
                                finish(f);
                            });
                });
            });
        });
    }
}
