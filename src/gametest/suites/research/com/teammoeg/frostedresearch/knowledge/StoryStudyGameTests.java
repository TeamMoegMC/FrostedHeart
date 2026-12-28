package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.bootstrap.common.FHEntityTypes;
import com.teammoeg.frostedheart.content.research.KnowledgeModifiers;
import com.teammoeg.frostedheart.content.research.KnowledgeViews;
import com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedheart.content.town.resident.WanderingRefugee;
import com.teammoeg.frostedheart.content.trade.RelationModifier;
import com.teammoeg.frostedresearch.FHResearch;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.data.ResearchVariant;
import com.teammoeg.frostedresearch.knowledge.definition.KnowledgeDefinitions;
import com.teammoeg.frostedresearch.knowledge.game.DraftingGeometry.Curve;
import com.teammoeg.frostedresearch.knowledge.game.DraftingGeometry.P;
import com.teammoeg.frostedresearch.knowledge.game.FoldlineGame;
import com.teammoeg.frostedresearch.knowledge.game.NestingGame;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeElement;
import com.teammoeg.frostedresearch.knowledge.model.KnowledgeKey;
import com.teammoeg.frostedresearch.knowledge.model.Observation;
import com.teammoeg.frostedresearch.knowledge.model.ObservationValue;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationSampling;
import com.teammoeg.frostedresearch.knowledge.state.KnowledgeState;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.SOURCE;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.id;
import static com.teammoeg.frostedheart.content.research.TwrKnowledgeFixtures.observation;
import static com.teammoeg.frostedresearch.knowledge.MainlineContentGameTests.complete;
import static com.teammoeg.frostedresearch.knowledge.MainlineContentGameTests.stack;
import static com.teammoeg.frostedresearch.knowledge.MainlineContentGameTests.withDesigns;

/**
 * Exercises the companion pack's studies about people: learning the refugees' language, sending relief, the memorial, the
 * changed face and the revolver. Real refugees and villagers answer here, so the tests also hold the talk events, the word
 * a refugee says for what is held up, and what they think of the player.
 */
@GameTestHolder("frostedresearch_story_studies")
@PrefixGameTestTemplate(false)
public final class StoryStudyGameTests {
    private static final String LANGUAGE = "refugee_language", RELIEF = "relief_supplies", MEMORIAL = "memorial", MASK = "changing_mask", GUN = "revolver";
    private static final String GUN_DESIGN = "revolver_design", STEEL = "burning_chamber_design";
    /** Old study to new one. */
    private static final Map<String, String> OLD = Map.of("villager_language", LANGUAGE, "rescue_plan_initiated", RELIEF, "propaganda", MEMORIAL,
            "changing_mask", MASK, "revolver", GUN);
    private static final List<String> LEGACY = List.copyOf(OLD.keySet());

    private static KnowledgeKey idea(String name) {
        return KnowledgeKey.idea(id(name));
    }

    private static ResourceLocation resultId(String name) {
        return id(name.equals(GUN) ? GUN_DESIGN : name);
    }

    private static KnowledgeKey result(String name) {
        return KnowledgeKey.result(resultId(name));
    }

    private static void learn(KnowledgeService service, String result) {
        service.produce(KnowledgeElement.result(id(result)), SOURCE);
    }

    private static TeamDataHolder team(ServerPlayer player) {
        return ResearchDataAPI.getData(player).team();
    }

    private static WanderingRefugee refugee(GameTestHelper h, int age) {
        WanderingRefugee refugee = h.spawn(FHEntityTypes.WANDERING_REFUGEE.get(), new BlockPos(1, 2, 1));
        refugee.setNoAi(true);
        var tag = new CompoundTag();
        refugee.addAdditionalSaveData(tag);
        tag.putInt("age", age);
        refugee.readAdditionalSaveData(tag);
        h.assertTrue(refugee.getAgeGroup() == age, "the refugee has the age asked for");
        return refugee;
    }

    private static void kills(ServerPlayer player, int count) {
        player.getStats().setValue(player, Stats.ENTITY_KILLED.get(FHEntityTypes.WANDERING_REFUGEE.get()), count);
    }

    /** What refugees think of a player: "language/charm/deaths=sum". */
    private static String opinion(WanderingRefugee refugee, ServerPlayer player) {
        var list = refugee.getFHData().getRelationShip(player);
        return (list.get(RelationModifier.KNOWN_LANGUAGE) + list.get(RelationModifier.UNKNOWN_LANGUAGE)) + "/" + list.get(RelationModifier.CHARM)
                + "/" + list.get(RelationModifier.KILLED_HISTORY) + "=" + list.sum();
    }

    /** Four ways a talk can go, and the idea each one gives. A child too young to trade gives none. */
    @GameTest(template = "empty", batch = "story_studies")
    public static void everyTalkLeavesItsIdea(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            var adult = refugee(h, Resident.AGE_ADULT);
            var infant = refugee(h, Resident.AGE_INFANT);
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                h.assertTrue(!infant.openTradingScreen(actor.player) && !service.isActive(idea(LANGUAGE)), "an infant does not start this");
                kills(actor.player, 1);
                h.assertTrue(!adult.openTradingScreen(actor.player) && service.isActive(idea(LANGUAGE)), "the first talk gives the wish to understand");
                for (var later : List.of(RELIEF, MEMORIAL, MASK)) h.assertTrue(!service.isActive(idea(later)), later + " needs the language");

                learn(service, LANGUAGE);
                kills(actor.player, 0);
                h.assertTrue(adult.openTradingScreen(actor.player) && service.isActive(idea(RELIEF)), "whoever is welcome hears of the others");
                h.assertTrue(!service.isActive(idea(MEMORIAL)) && !service.isActive(idea(MASK)), "nobody accuses a player without blood on their hands");
                kills(actor.player, 1);
                h.assertTrue(adult.openTradingScreen(actor.player) && service.isActive(idea(MEMORIAL)) && !service.isActive(idea(MASK)), "one death is remembered");
                kills(actor.player, 6);
                h.assertTrue(!adult.openTradingScreen(actor.player) && service.isActive(idea(MASK)), "six deaths end the trade");
            }
            // Villagers open their screen in any case, but they are understood no better.
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                var villager = h.spawn(EntityType.VILLAGER, new BlockPos(1, 2, 1));
                villager.setNoAi(true);
                h.assertTrue(villager.mobInteract(actor.player, InteractionHand.MAIN_HAND).consumesAction() && service.isActive(idea(LANGUAGE))
                        && !service.isActive(idea(RELIEF)), "a villager gives the same idea");
                actor.player.closeContainer();
                learn(service, LANGUAGE);
                villager.setTradingPlayer(null);
                villager.mobInteract(actor.player, InteractionHand.MAIN_HAND);
                h.assertTrue(service.isActive(idea(RELIEF)), "and speaks of the others afterwards");
                villager.discard();
            }
            adult.discard();
            infant.discard();
        });
    }

    /** Held up in either hand, food, drink and fuel each have a word. */
    @GameTest(template = "empty", batch = "story_studies")
    public static void refugeesNameWhatWeHoldUp(GameTestHelper h) {
        var adult = refugee(h, Resident.AGE_ADULT);
        var infant = refugee(h, Resident.AGE_INFANT);
        var villager = h.spawn(EntityType.VILLAGER, new BlockPos(1, 2, 1));
        var cow = h.spawn(EntityType.COW, new BlockPos(1, 2, 1));
        try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
            var stone = new ItemStack(Items.STONE);
            var bread = new ItemStack(Items.BREAD);
            var water = PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER);
            var full = stack("frostedheart:thermos", 1);
            var tank = full.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).orElseThrow(IllegalStateException::new);
            h.assertTrue(tank.fill(new FluidStack(Fluids.WATER, 250), IFluidHandler.FluidAction.EXECUTE) > 0, "the flask takes water");
            hold(h, actor.player, adult, "bread", bread, ItemStack.EMPTY);
            hold(h, actor.player, adult, "bread", stack("frostedheart:rye_bread", 1), ItemStack.EMPTY);
            hold(h, actor.player, adult, "water", water, ItemStack.EMPTY);
            hold(h, actor.player, adult, "water", tank.getContainer(), ItemStack.EMPTY);
            hold(h, actor.player, adult, "fire", new ItemStack(Items.CHARCOAL), ItemStack.EMPTY);
            hold(h, actor.player, adult, "none", ItemStack.EMPTY, ItemStack.EMPTY);
            hold(h, actor.player, adult, "none", stone, ItemStack.EMPTY);
            hold(h, actor.player, adult, "none", stack("frostedheart:thermos", 1), ItemStack.EMPTY);
            hold(h, actor.player, adult, "bread", stone, bread);
            hold(h, actor.player, adult, "fire", new ItemStack(Items.CHARCOAL), bread);
            hold(h, actor.player, villager, "bread", bread, ItemStack.EMPTY);
            hold(h, actor.player, infant, "too_young", bread, ItemStack.EMPTY);
            villager.setBaby(true);
            hold(h, actor.player, villager, "too_young", bread, ItemStack.EMPTY);
            h.assertTrue(!ObservationSampling.entity(actor.player, cow).values().containsKey("context.refugee_word"), "a cow has no word for it");
        }
        List.<Mob>of(adult, infant, villager, cow).forEach(Mob::discard);
        h.succeed();
    }

    private static Observation hold(GameTestHelper h, ServerPlayer player, Mob target, String word, ItemStack main, ItemStack off) {
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        player.setItemInHand(InteractionHand.OFF_HAND, off);
        var note = ObservationSampling.entity(player, target);
        h.assertTrue(ObservationValue.known(word).equals(note.values().get("context.refugee_word")), main + " and " + off + " should be " + word + ": " + note.values());
        return note;
    }

    /**
     * What each study is worth when they add up what they think of us. The larger of the new and the old numbers counts, and
     * no study forgives more people than died.
     */
    @GameTest(template = "empty", batch = "story_studies")
    public static void opinionsFollowWhatWeDid(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            var adult = refugee(h, Resident.AGE_ADULT);
            try (var actor = new TrialKilnGameTests.PlayerFixture(h); var other = new TrialKilnGameTests.PlayerFixture(h)) {
                var player = actor.player;
                var service = KnowledgeService.forPlayer(player);
                var team = team(player);
                says(h, adult, player, "-20/0/0=-30", "a stranger who understands nothing");
                learn(service, LANGUAGE);
                h.assertTrue(KnowledgeViews.speaksRefugeeLanguage(player) && !KnowledgeViews.speaksRefugeeLanguage(other.player), "only the team that studied understands");
                says(h, adult, player, "10/0/0=0", "a stranger who speaks to them");
                learn(service, RELIEF);
                says(h, adult, player, "10/10/0=10", "relief is remembered");
                kills(player, 14);
                says(h, adult, player, "10/10/-70=-60", "so are the dead");
                learn(service, MEMORIAL);
                says(h, adult, player, "10/10/-45=-35", "the memorial settles five");
                learn(service, MASK);
                says(h, adult, player, "10/10/-20=-10", "the mask five more");
                kills(player, 3);
                says(h, adult, player, "10/10/0=10", "nobody is forgiven twice");
                says(h, adult, other.player, "-20/0/0=-30", "another team starts from nothing");

                var old = team.getData(FRSpecialDataTypes.RESEARCH_DATA);
                old.putVariantDouble(ResearchVariant.VILLAGER_RELATION, 25);
                old.putVariantDouble(ResearchVariant.VILLAGER_FORGIVENESS, 12);
                kills(player, 14);
                says(h, adult, player, "10/25/-10=15", "a higher old number stays");
                old.putVariantDouble(ResearchVariant.VILLAGER_FORGIVENESS, 5);
                says(h, adult, player, "10/25/-20=5", "a lower one is not added");
                h.assertTrue(KnowledgeModifiers.villagerRelationship(team) == 25 && KnowledgeModifiers.villagerForgiveness(team) == 10, "both read the larger number");
                service.forget(result(LANGUAGE));
                h.assertTrue(!KnowledgeViews.speaksRefugeeLanguage(player), "a language can be forgotten");
            }
            adult.discard();
        });
    }

    private static void says(GameTestHelper h, WanderingRefugee refugee, ServerPlayer player, String expected, String label) {
        var actual = opinion(refugee, player);
        h.assertTrue(actual.equals(expected), label + ": expected " + expected + ", got " + actual);
    }

    /** Three real words and one round of cards open the language. */
    @GameTest(template = "empty", batch = "story_studies")
    public static void threeWordsAndTheCardsOpenTheLanguage(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            var adult = refugee(h, Resident.AGE_ADULT);
            try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                adult.openTradingScreen(actor.player);
                var run = service.startResearch(id(LANGUAGE)).orElseThrow();
                show(h, service, actor.player, adult, run, "none", new ItemStack(Items.STONE));
                show(h, service, actor.player, adult, run, "bread", new ItemStack(Items.BREAD));
                show(h, service, actor.player, adult, run, "bread", stack("frostedheart:rye_bread", 1));
                show(h, service, actor.player, adult, run, "water", PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
                service.observeResearchTarget(actor.player, hold(h, actor.player, adult, "fire", new ItemStack(Items.CHARCOAL), ItemStack.EMPTY), null, ItemStack.EMPTY);
                h.assertTrue(service.advanceStage(run, "ask").succeeded() && !service.requirementsMet(run) && !KnowledgeViews.speaksRefugeeLanguage(actor.player),
                        "three words are heard, but they are not a language yet");
                h.assertTrue(service.calculationLevel(run, "match_the_cards").orElse(-1) == 4 && service.recordCalculation(run, "match_the_cards", 4).succeeded(),
                        "the cards are one easy calculation");
                service.finishResearch(run);
                h.assertTrue(service.isActive(result(LANGUAGE)) && KnowledgeViews.speaksRefugeeLanguage(actor.player), "now we understand them");
            }
            adult.discard();
        });
    }

    /** Holds something up and hears its word, which is not the last one missing. */
    private static void show(GameTestHelper h, KnowledgeService service, ServerPlayer player, WanderingRefugee refugee, UUID run, String word, ItemStack held) {
        service.observeResearchTarget(player, hold(h, player, refugee, word, held, ItemStack.EMPTY), null, ItemStack.EMPTY);
        h.assertTrue(!service.advanceStage(run, "ask").succeeded(), "some words are still missing after " + word);
    }

    /** The bundle, the stone and the mask: a desk game each, then something real that is used up or left standing. */
    @GameTest(template = "empty", batch = "story_studies")
    public static void bundleStoneAndMaskAreMade(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            for (var name : List.of(RELIEF, MEMORIAL, MASK)) {
                try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                    var service = KnowledgeService.forPlayer(actor.player);
                    service.produce(KnowledgeElement.idea(id(name)), SOURCE);
                    h.assertTrue(service.startResearch(id(name)).isEmpty(), name + " needs the language");
                    learn(service, LANGUAGE);
                    var run = service.startResearch(id(name)).orElseThrow();
                    switch (name) {
                        case RELIEF -> {
                            play(h, service, run, "bundle", "pack_the_bundle", NestingGame.PACK, 0);
                            lab(h, service, run, "load_the_bundles", 2000, Map.of("#frostedheart:refugee_needs", 32, "#minecraft:wool", 8));
                        }
                        case MASK -> {
                            play(h, service, run, "mirror", "light_the_face", FoldlineGame.ID, 2);
                            lab(h, service, run, "make_the_mask", 1000, Map.of("minecraft:leather_helmet", 1, "minecraft:white_dye", 4, "minecraft:red_dye", 4));
                        }
                        default -> {
                            play(h, service, run, "names", "place_the_names", NestingGame.FILL, 0);
                            for (var stone : List.of("minecraft:stone_bricks", "minecraft:chiseled_stone_bricks")) {
                                h.assertTrue(!service.requirementsMet(run), "the stone still has to stand");
                                service.observeResearchTarget(actor.player, observation(Observation.Type.BLOCK, stone, Map.of()).observation().orElseThrow(), null, ItemStack.EMPTY);
                            }
                        }
                    }
                    h.assertTrue(service.requirementsMet(run) && !service.isActive(result(name)), name + " can be finished");
                    service.finishResearch(run);
                    h.assertTrue(service.isActive(result(name)), name + " is finished");
                }
            }
        });
    }

    private static void play(GameTestHelper h, KnowledgeService service, UUID run, String stage, String task, ResourceLocation game, int level) {
        h.assertTrue(service.minigameLevel(run, task, game).orElse(-1) == level && service.recordMinigameWin(run, task, game).succeeded()
                && service.advanceStage(run, stage).succeeded(), task + " is one desk game");
    }

    private static void lab(GameTestHelper h, KnowledgeService service, UUID run, String task, int ticks, Map<String, Integer> expected) {
        var work = service.experimentRequirement(run, task).orElseThrow();
        var materials = new HashMap<String, Integer>();
        work.materials().forEach(material -> materials.put(material.item().map(ResourceLocation::toString)
                .orElseGet(() -> "#" + material.tag().orElseThrow()), material.count()));
        h.assertTrue(work.duration() == ticks && materials.equals(expected) && work.materials().stream().noneMatch(material -> material.returnOnComplete()),
                task + " uses up " + materials + " in " + work.duration());
        h.assertTrue(!service.requirementsMet(run) && service.recordExperiment(run, task).succeeded(), task + " is done at the experiment table");
    }

    private static List<ResourceLocation> gunRecipes() {
        return ((ResearchResult.Design) KnowledgeDefinitions.current().results().get(id(GUN_DESIGN)).result()).recipes();
    }

    private static boolean gunOpen(ServerPlayer player) {
        var access = TechnologyAccessResolver.project(team(player));
        long allowed = gunRecipes().stream().filter(recipe -> access.recipe(recipe).allowed()).count();
        if (allowed != 0 && allowed != gunRecipes().size()) throw new IllegalStateException("only " + allowed + " revolver recipes are open");
        return allowed > 0;
    }

    /** A found revolver gives the idea and is taken apart. The drawing lends the parts, and a gun of our own keeps them. */
    @GameTest(template = "empty", batch = "story_studies")
    public static void theFoundRevolverIsCopied(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            try (var actor = new TrialKilnGameTests.PlayerFixture(h); var other = new TrialKilnGameTests.PlayerFixture(h)) {
                var service = KnowledgeService.forPlayer(actor.player);
                KnowledgeBehaviorBridge.obtained(actor.player, List.of(stack("immersiveengineering:revolver", 1)));
                h.assertTrue(service.isActive(idea(GUN)) && service.startResearch(id(GUN)).isEmpty() && gunRecipes().size() == 6, "found early, it waits for steel");
                learn(service, STEEL);
                var dropped = taken(h, service);
                h.assertTrue(!gunOpen(actor.player), "looking inside is not enough");
                draw(h, service, dropped);
                h.assertTrue(gunOpen(actor.player) && !gunOpen(other.player), "the drawing lends the parts to this team");
                h.assertTrue(service.abandonResearch(dropped).succeeded() && !gunOpen(actor.player), "giving up takes them back");

                var run = taken(h, service);
                draw(h, service, run);
                h.assertTrue(service.advanceStage(run, "cylinder").succeeded(), "on to our own gun");
                for (var made : List.of("immersiveengineering:gunpart_drum", "immersiveengineering:revolver")) {
                    h.assertTrue(!service.requirementsMet(run), "parts are not a gun");
                    var note = ItemRetrieval.sample(stack(made, 1), new HashMap<>(), Observation.Source.command());
                    service.observeResearchTarget(actor.player, note.observation().orElseThrow(), null, ItemStack.EMPTY);
                }
                h.assertTrue(service.requirementsMet(run), "the finished gun counts");
                service.finishResearch(run);
                h.assertTrue(service.isActive(result(GUN)) && gunOpen(actor.player) && !gunOpen(other.player), "kept");
            }
        });
    }

    private static UUID taken(GameTestHelper h, KnowledgeService service) {
        var run = service.startResearch(id(GUN)).orElseThrow();
        lab(h, service, run, "strip_the_gun", 1000, Map.of("immersiveengineering:revolver", 1));
        h.assertTrue(service.advanceStage(run, "strip").succeeded(), "the parts lie on the table");
        return run;
    }

    private static void draw(GameTestHelper h, KnowledgeService service, UUID run) {
        var task = KnowledgeDefinitions.current().projects().get(id(GUN)).stages().get(1).tasks().get(0).requirement().id();
        var sheet = id("drafting/revolver_cylinder");
        h.assertTrue(service.minigameLevel(run, task, sheet).orElse(-1) == 0 && service.recordMinigameWin(run, task, sheet).succeeded(), "the cylinder is drawn");
    }

    /** Two notes give the first two ideas at the desk, for those who look before they talk. */
    @GameTest(template = "empty", batch = "story_studies")
    public static void notesGiveTheFirstTwoIdeas(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> {
            for (var person : List.of("frostedheart:wandering_refugee", "minecraft:villager"))
                for (var pair : Map.of(LANGUAGE, "minecraft:book", RELIEF, "minecraft:baked_potato").entrySet()) {
                    var service = TwrKnowledgeFixtures.service(new KnowledgeState());
                    var notes = List.of(observation(Observation.Type.ENTITY, person, Map.of()), observation(Observation.Type.ITEM, pair.getValue(), Map.of()));
                    notes.forEach(note -> service.produce(note, SOURCE));
                    var keys = notes.stream().map(KnowledgeElement::key).toList();
                    h.assertTrue(keys.stream().allMatch(key -> service.matchLink(id(pair.getKey()), List.of(key)).isEmpty()), pair.getKey() + " needs both notes");
                    h.assertTrue(service.link(id(pair.getKey()), keys).succeeded() && service.isActive(idea(pair.getKey())), pair.getKey() + " with " + person);
                }
        });
    }

    /** Finished old studies are worth their result, single old effects too, and what was only paid for gives the idea. */
    @GameTest(template = "empty", batch = "story_studies")
    public static void oldProgressCarriesOver(GameTestHelper h) throws IOException {
        withDesigns(h, LEGACY, () -> OLD.forEach((old, name) -> {
            h.assertTrue(id(name).equals(LegacyResearchBridge.replacements().get(old)), old + " is replaced by " + name);
            var mapped = KnowledgeDefinitions.current().projects().get(id(name)).legacyReplacements().get(0).effects();
            var steps = new ArrayList<String>();
            FHResearch.getResearch(old).getEffects().forEach(effect -> steps.add(effect.getNonce()));
            h.assertTrue(!mapped.isEmpty() && steps.containsAll(mapped.keySet()) && mapped.values().stream().allMatch(resultId(name)::equals),
                    old + " maps " + mapped + " of " + steps);
            steps.add("paid");
            steps.add("finished");
            for (var step : steps) {
                try (var actor = new TrialKilnGameTests.PlayerFixture(h)) {
                    var data = ResearchDataAPI.getData(actor.player);
                    var service = KnowledgeService.forPlayer(actor.player);
                    var raw = data.get().getData(old);
                    raw.setActive();
                    if (step.equals("finished")) raw.setFinished(true);
                    else if (!step.equals("paid")) raw.setEffectGranted(step, true);
                    LegacyResearchBridge.reconcile(data.team(), service);
                    LegacyResearchBridge.reconcile(data.team(), service);
                    boolean kept = step.equals("finished") || mapped.containsKey(step);
                    h.assertTrue(service.isActive(result(name)) == kept && (kept || service.isActive(idea(name))) && service.state().research().isEmpty(), old + " " + step);
                }
            }
        }));
    }

    /** Six R5 chambers on a ring of R15, the R24 cylinder around them and the R3 axle. The compass finds the chambers by itself. */
    @GameTest(template = "empty", batch = "story_studies")
    public static void theCylinderFollowsItsDimensions(GameTestHelper h) throws IOException {
        var ink = new ArrayList<Curve>();
        ink.add(Curve.arc(new P(0, 0), 24, 0, 360));
        ink.add(Curve.arc(new P(0, 0), 3, 0, 360));
        for (int step = 0; step < 6; step++)
            ink.add(Curve.arc(new P(15 * Math.cos(Math.toRadians(60 * step)), 15 * Math.sin(Math.toRadians(60 * step))), 5, 0, 360));
        complete(h, "revolver_cylinder", ink);
        h.succeed();
    }
}
