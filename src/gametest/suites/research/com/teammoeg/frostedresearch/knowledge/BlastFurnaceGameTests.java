package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.data.TeamKnowledgeData;
import com.teammoeg.frostedresearch.knowledge.definition.IdeaDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.experiment.BlastTrialBlock;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Focused checks for the blast-furnace prototype's material gate and cracked-shell discovery. */
@GameTestHolder("frostedresearch_m2")
@PrefixGameTestTemplate(false)
public final class BlastFurnaceGameTests {
    private static final ResourceLocation IDEA = new ResourceLocation(
        "the_winter_rescue:refractory_firing");
    private static final ResourceLocation BRICK = new ResourceLocation(
        "the_winter_rescue:controlled_refractory_production");
    private static final ResourceLocation SAND = new ResourceLocation(
        "the_winter_rescue:research/sandy_blast_trial");
    private static final ResourceLocation REFRACTORY = new ResourceLocation(
        "the_winter_rescue:research/refractory_blast_trial");
    private static final AcquisitionSource SOURCE = new AcquisitionSource(
        "test", Optional.empty(), 42);

    private static void install() {
        var idea = new IdeaDefinition("Refractory firing", "", List.of(), List.of(), true);
        var result = new ResultDefinition(
            new com.teammoeg.frostedresearch.knowledge.ResearchResult.Finding(BRICK, List.of()),
            "Controlled refractory production", "", List.of(), true);
        var snapshot = new KnowledgeDefinitions.Snapshot(0, Map.of(IDEA, idea), Map.of(BRICK, result),
            Map.of(), Map.of(), Map.of(), List.of());
        var errors = KnowledgeDefinitions.validate(snapshot);
        if (!errors.isEmpty()) throw new IllegalStateException(errors.toString());
        KnowledgeDefinitions.install(snapshot);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void prototypeMaterialGateFollowsCurrentTeamKnowledge(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            install();
            var data = new TeamKnowledgeData();
            var service = new KnowledgeService(UUID.randomUUID(), data, 42, () -> {});
            h.assertTrue(BlastTrialBlock.recipeAvailable(SAND, data)
                    && !BlastTrialBlock.recipeAvailable(REFRACTORY, data),
                "a team without either knowledge can only craft the sandy prototype");

            service.produce(KnowledgeElement.idea(IDEA), SOURCE);
            h.assertTrue(!BlastTrialBlock.recipeAvailable(SAND, data)
                    && !BlastTrialBlock.recipeAvailable(REFRACTORY, data),
                "knowing refractory firing closes the sandy recipe until refractory research finishes");

            service.produce(KnowledgeElement.result(BRICK), SOURCE);
            h.assertTrue(!BlastTrialBlock.recipeAvailable(SAND, data)
                    && BlastTrialBlock.recipeAvailable(REFRACTORY, data),
                "the refractory research result opens only the refractory prototype");
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void crackedShellGrantsRefractoryIdeaOnce(GameTestHelper h) {
        var previous = KnowledgeDefinitions.current();
        try {
            install();
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                BlockPos local = new BlockPos(1, 1, 1);
                BlockPos desk = h.absolutePos(local);
                h.setBlock(local, FRContents.Blocks.DRAWING_DESK.get());
                ItemStack shell = new ItemStack(FRContents.Blocks.CRACKED_BLAST_TRIAL.get());
                actor.player.setItemInHand(InteractionHand.MAIN_HAND, shell);
                var result = actor.player.gameMode.useItemOn(actor.player, h.getLevel(), shell,
                    InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(desk), Direction.UP,
                        desk, false));
                h.assertTrue(result.consumesAction() && shell.isEmpty(),
                    "the first cracked-shell submission is consumed by the drawing desk");
                h.assertTrue(service.isActive(KnowledgeKey.idea(IDEA)),
                    "the granted idea is active for the player's team");
                ItemStack duplicate = new ItemStack(FRContents.Blocks.CRACKED_BLAST_TRIAL.get());
                actor.player.setItemInHand(InteractionHand.MAIN_HAND, duplicate);
                actor.player.gameMode.useItemOn(actor.player, h.getLevel(), duplicate,
                    InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(desk), Direction.UP,
                        desk, false));
                h.assertTrue(duplicate.getCount() == 1 && !BlastTrialBlock.discoverBrick(actor.player),
                    "a second cracked-shell inspection does not repeat the grant");
            }
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }
}
