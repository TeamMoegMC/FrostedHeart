package com.teammoeg.frostedresearch.knowledge;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedresearch.FRContents;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.knowledge.definition.IdeaDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.definition.ProjectDefinition;
import com.teammoeg.frostedresearch.knowledge.definition.ResultDefinition;
import com.teammoeg.frostedresearch.knowledge.game.DraftingSheet;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.network.KnowledgeWorkbenchActionPacket.Action;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.*;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static com.teammoeg.frostedresearch.knowledge.game.DraftingGeometry.*;

@GameTestHolder("frostedresearch_drafting")
@PrefixGameTestTemplate(false)
public final class DraftingGameTests {
    @GameTest(template="empty")
    public static void verifyPumpFromIndependentConstruction(GameTestHelper h) throws Exception {
        var resource=new ResourceLocation("frostedresearch:drafting/four_blade_pump.json");
        try(var reader=h.getLevel().getServer().getResourceManager().openAsReader(resource)) {
            var sheet=DraftingSheet.read(JsonParser.parseReader(reader).getAsJsonObject());
            P origin=new P(0,0);
            h.assertTrue(sheet.datums().equals(List.of(origin, new P(24,0))),"Shaft and blade centre datums");
            h.assertTrue(sheet.gaps(List.of()).size()==10,"Blank drawing has ten missing outlines");
            List<Curve> ink=new ArrayList<>();
            for(double r:new double[]{48,12,24}) ink.add(Curve.arc(origin,r,0,360));
            for(P centre:List.of(new P(-24,0),new P(24,0),new P(0,-24),new P(0,24)))
                ink.add(Curve.arc(centre,20,0,360));
            ink.add(Curve.line(new P(-44,0),new P(44,0)));
            ink.add(Curve.line(new P(0,44),new P(0,-43.5)));
            var gaps=sheet.gaps(ink);
            h.assertTrue(gaps.size()==1 && Math.abs(gaps.get(0).length()-.5)<EPS,"Detect half-millimetre tip gap");
            ink.add(Curve.line(new P(0,-44),new P(0,-43.5)));
            h.assertTrue(sheet.gaps(ink).isEmpty(),"Extra ink, reversed and split lines satisfy coverage");
            var rim=ink.get(3);
            var pieces=split(rim,sheet.targets(),true);
            h.assertTrue(pieces.stream().anyMatch(p->covered(p,sheet.targets())) &&
                pieces.stream().anyMatch(p->!covered(p,sheet.targets())),"Only the required part of a blade circle is green");
            h.succeed();
        }
    }

    private static final ResourceLocation FAN = packId("encased_fan");
    private static final ResourceLocation PUMP = packId("fluid_transport");
    private static final ResourceLocation ROTOR = packId("rotor_design");
    private static final ResourceLocation GEAR = packId("bronze_cogwheel_design");
    private static final ResourceLocation DRAWING = new ResourceLocation("frostedresearch", "drafting/four_blade_pump");
    private static final AcquisitionSource FIXTURE = new AcquisitionSource("test", Optional.empty(), 1);

    @GameTest(batch = "drafting_shared_rotor", template = "empty")
    public static void acceptedRotorDrawingIsSharedBeforeEitherMachineIsFinished(GameTestHelper h) throws Exception {
        var previous = KnowledgeDefinitions.current();
        try {
            var projects = Map.of(FAN, fixture(FAN, ProjectDefinition.CODEC), PUMP, fixture(PUMP, ProjectDefinition.CODEC));
            Map<ResourceLocation, ResultDefinition> results = new HashMap<>();
            for (var project : projects.values()) {
                for (var id : project.results()) results.put(id, design(id));
            }
            results.put(GEAR, design(GEAR));
            results.put(ROTOR, fixture(ROTOR, ResultDefinition.CODEC));
            var snapshot = new KnowledgeDefinitions.Snapshot(0, Map.of(FAN, idea(FAN), PUMP, idea(PUMP)), results,
                    Map.of(), Map.of(), projects, List.of());
            h.assertTrue(KnowledgeDefinitions.validate(snapshot).isEmpty(), "pack projects pass definition validation");
            KnowledgeDefinitions.install(snapshot);

            var pos = new BlockPos(1, 1, 1);
            h.setBlock(pos, FRContents.Blocks.DRAWING_DESK.get());
            var desk = (DrawingDeskTileEntity) h.getBlockEntity(pos);
            var otherTeam = team();
            var waiting = otherTeam.startResearch(PUMP).orElseThrow();
            var ink = DraftingSheet.encode(rotorSheet(h).targets());
            for (var first : List.of(FAN, PUMP)) {
                var second = first.equals(FAN) ? PUMP : FAN;
                var team = team();
                var sourceRun = team.startResearch(first).orElseThrow();
                var dependentRun = team.startResearch(second).orElseThrow();
                h.assertTrue(current(team, sourceRun).equals("drawing") && current(team, dependentRun).equals("drawing"),
                        "both open projects start with the drawing when the team lacks the finding");

                desk.draftAction(team, sourceRun, "drawing", Action.OPEN_DRAFT, "", "");
                var blank = desk.draftAction(team, sourceRun, "drawing", Action.CHECK_DRAFT, "0", "");
                h.assertTrue(!blank.getBoolean("done") && !team.isActive(KnowledgeKey.result(ROTOR)),
                        "an empty drawing grants no finding");
                var edit = desk.draftAction(team, sourceRun, "drawing", Action.EDIT_DRAFT,
                        Integer.toString(blank.getInt("revision")), ink);
                var check = Integer.toString(edit.getInt("revision"));
                var accepted = desk.draftAction(team, sourceRun, "drawing", Action.CHECK_DRAFT, check, "");
                h.assertTrue(accepted.getBoolean("done") && team.isActive(KnowledgeKey.result(ROTOR)),
                        "the accepted server drawing immediately grants the team finding");
                checkFollowingStage(h, team, sourceRun, first);
                checkFollowingStage(h, team, dependentRun, second);
                h.assertTrue(team.state().research().get(sourceRun).stageState().completedTasks().contains("drawing")
                        && !team.state().research().get(dependentRun).stageState().completedTasks().contains("drawing"),
                        "only the submitted drawing is credited as work");
                var research = team.snapshot().getList("research", Tag.TAG_COMPOUND);
                for (var entry : research) {
                    var view = (CompoundTag) entry;
                    var resultsShown = KnowledgeKey.CODEC.listOf().parse(NbtOps.INSTANCE, view.get("results"))
                            .getOrThrow(false, message -> {});
                    var expected = view.getString("id").equals(sourceRun.toString())
                            ? List.of(KnowledgeKey.result(ROTOR)) : List.of();
                    h.assertTrue(!view.getBoolean("completed") && resultsShown.equals(expected),
                            "the graph credits the submitted drawing without marking either whole project finished");
                }
                h.assertTrue(!team.isActive(KnowledgeKey.result(packId("encased_fan_design")))
                        && !team.isActive(KnowledgeKey.result(packId("mechanical_pump_design"))),
                        "drawing awards knowledge before either final machine design");
                desk.draftAction(team, sourceRun, "drawing", Action.CHECK_DRAFT, check, "");
                h.assertTrue(team.state().acquisitions().stream().filter(e -> e.element().key().equals(KnowledgeKey.result(ROTOR))).count() == 1,
                        "repeat submission does not award a second finding");
                var reloaded = new KnowledgeService(team.teamId(), KnowledgeState.read(team.state().write()), 2, () -> {});
                reloaded.initialize();
                h.assertTrue(reloaded.isActive(KnowledgeKey.result(ROTOR)) && current(reloaded, dependentRun).equals(current(team, dependentRun)),
                        "the shared finding and each route persist");
            }
            h.assertTrue(current(otherTeam, waiting).equals("drawing") && !otherTeam.isActive(KnowledgeKey.result(ROTOR)),
                    "another team still needs the drawing");
            var known = team();
            known.produce(KnowledgeElement.result(ROTOR), FIXTURE);
            checkFollowingStage(h, known, known.startResearch(FAN).orElseThrow(), FAN);
            checkFollowingStage(h, known, known.startResearch(PUMP).orElseThrow(), PUMP);
            h.succeed();
        } finally {
            KnowledgeDefinitions.install(previous);
        }
    }

    private static void checkFollowingStage(GameTestHelper h, KnowledgeService team, UUID run, ResourceLocation project) {
        var expectedStage = project.equals(FAN) ? "trial" : "assembly";
        var expectedTask = project.equals(FAN) ? "assemble_encased_fan" : "assembly";
        h.assertTrue(current(team, run).equals(expectedStage) && !team.requirementsMet(run)
                && team.requirements(team.state().research().get(run)).stream().anyMatch(task -> task.id().equals(expectedTask)),
                "each project still requires its own next task");
    }

    private static ResourceLocation packId(String path) {
        return new ResourceLocation("the_winter_rescue", path);
    }

    private static DraftingSheet rotorSheet(GameTestHelper h) throws Exception {
        try (var reader = h.getLevel().getServer().getResourceManager().openAsReader(DRAWING.withSuffix(".json"))) {
            return DraftingSheet.read(JsonParser.parseReader(reader).getAsJsonObject());
        }
    }

    private static <T> T fixture(ResourceLocation id, Codec<T> codec) throws Exception {
        var path = "/shared-rotor-fixtures/" + id.getPath() + ".json";
        try (var reader = new InputStreamReader(Objects.requireNonNull(DraftingGameTests.class.getResourceAsStream(path)),
                StandardCharsets.UTF_8)) {
            return codec.parse(JsonOps.INSTANCE, JsonParser.parseReader(reader)).getOrThrow(false, message -> {});
        }
    }

    private static IdeaDefinition idea(ResourceLocation project) {
        return new IdeaDefinition(project.getPath(), "", List.of(), List.of(project), true);
    }

    private static ResultDefinition design(ResourceLocation id) {
        return new ResultDefinition(new ResearchResult.Design(id, List.of(new ResourceLocation("minecraft:stick"))),
                id.getPath(), "", List.of(), true);
    }

    private static KnowledgeService team() {
        var team = new KnowledgeService(UUID.randomUUID(), new KnowledgeState(), 1, () -> {});
        team.produce(KnowledgeElement.idea(FAN), FIXTURE);
        team.produce(KnowledgeElement.idea(PUMP), FIXTURE);
        team.produce(KnowledgeElement.result(GEAR), FIXTURE);
        return team;
    }

    private static String current(KnowledgeService team, UUID run) {
        return team.state().research().get(run).stageState().current();
    }

}
