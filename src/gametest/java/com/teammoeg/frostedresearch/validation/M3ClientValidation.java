package com.teammoeg.frostedresearch.validation;

import com.google.gson.*;
import com.mojang.serialization.*;
import com.teammoeg.chorda.client.cui.base.*;
import com.teammoeg.chorda.client.cui.screenadapter.CUIScreen;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedresearch.*;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.gui.archive.ResearchWorkspaceState;
import com.teammoeg.frostedresearch.gui.drawdesk.DrawDeskScreen;
import com.teammoeg.frostedresearch.knowledge.*;
import com.teammoeg.frostedresearch.knowledge.client.*;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalButton;
import com.teammoeg.frostedresearch.knowledge.definition.*;
import com.teammoeg.frostedresearch.knowledge.experiment.*;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.observation.ObservationActionPacket;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import java.nio.file.*;
import java.util.*;

/** Opt-in client rendering and real C2S desk actions. Never part of the production JAR. */
@Mod.EventBusSubscriber(modid = FRMain.MODID, value = Dist.CLIENT)
public final class M3ClientValidation {
    private static final boolean ENABLED = Boolean.getBoolean("frostedresearch.m3cValidation");
    private static final boolean FORMAL = Boolean.getBoolean("frostedresearch.m3cFormal");
    private static final boolean MODELS_ONLY = Boolean.getBoolean("frostedresearch.m3cModelsOnly");
    private static final Path ROOT = Path.of(System.getProperty("frostedresearch.m3cRoot", "."));
    private static final Path OUT = ROOT.resolve("build/m3c-" + (FORMAL ? "formal" : "dev"));
    private static final ResourceLocation PROJECT = new ResourceLocation("the_winter_rescue:earthen_smelter");
    private static final ResourceLocation IDEA = new ResourceLocation("the_winter_rescue:earthen_smelting");
    private static final ResourceLocation RECIPE = new ResourceLocation("the_winter_rescue:research/alloybrick");
    private static final ResourceLocation MULTIBLOCK = new ResourceLocation("immersiveengineering:multiblocks/alloy_smelter");
    private static final BlockPos DESK = new BlockPos(0, 64, -2);
    private static final List<BlockPos> KILNS = List.of(new BlockPos(-2,64,4),new BlockPos(0,64,4),new BlockPos(2,64,4));
    private static final ResourceLocation TUYERE = FRMain.rl("prototype_tuyere");
    private static final ResourceLocation PRIVATE_TEXTURE = FRMain.rl("prototypes/textures/validation");
    private static final BlockPos DUPLICATE_KILN = new BlockPos(-1, 64, 6);
    private static final long START = System.nanoTime();
    private static final Map<String,Object> checks = new LinkedHashMap<>();
    private static int stage, ticks, originalScale, originalFps;
    private static boolean finished, originalPause, captured, readyCaptured;
    private static String originalLanguage;
    private static volatile boolean busy;
    private static volatile Throwable failure;
    private static java.util.concurrent.CompletableFuture<Void> reload;
    private static UUID run;
    private static DrawDeskScreen desk;
    private static KnowledgeLayer layer;
    private static int observationIndex;

    private static ResourceLocation id(String value) { return new ResourceLocation(value); }
    private static void require(boolean yes, String text) { if (!yes) throw new IllegalStateException(text); }
    private static boolean formingEventAllowed() {
        var multiblock=blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler.getByUniqueName(MULTIBLOCK);
        require(multiblock!=null,"actual IE alloy smelter registration");
        var hammer=new ItemStack(Objects.requireNonNull(net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(id("immersiveengineering:hammer"))));
        var event=new blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler.MultiblockFormEvent(player(),multiblock,DESK,hammer);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event);
        return !event.isCanceled();
    }
    private static void next() { stage++; ticks = 0; }
    private static ServerPlayer player() { return Minecraft.getInstance().getSingleplayerServer().getPlayerList().getPlayers().get(0); }
    private static KnowledgeService service() { return KnowledgeService.forPlayer(player()); }
    private static void server(Runnable action) {
        busy = true;
        Minecraft.getInstance().getSingleplayerServer().execute(() -> { try { action.run(); } catch (Throwable e) { failure=e; } finally { busy=false; } });
    }
    private static <T> T fixture(String path, Codec<T> codec) {
        try (var reader = new java.io.InputStreamReader(Objects.requireNonNull(M3ClientValidation.class.getResourceAsStream("/"+path+".json")), java.nio.charset.StandardCharsets.UTF_8)) {
            return codec.parse(JsonOps.INSTANCE,JsonParser.parseReader(reader)).getOrThrow(false, e -> {});
        } catch (Exception e) { throw new IllegalStateException(path,e); }
    }
    private static void prepare() {
        var p=player(); var level=p.serverLevel(); p.setGameMode(GameType.CREATIVE);
        level.setDayTime(6000); level.setWeatherParameters(6000,0,false,false);
        for(int x=-5;x<=5;x++) for(int z=-4;z<=7;z++) {
            level.setBlockAndUpdate(new BlockPos(x,63,z),Blocks.STONE.defaultBlockState());
            for(int y=64;y<=68;y++) level.setBlockAndUpdate(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState());
        }
        var block = FRContents.Blocks.FIRING_PROTOTYPE.get();
        var variants = TrialKilnVariant.values();
        for (int i = 0; i < variants.length; i++) {
            BlockPos pos = KILNS.get(i);
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            block.setPlacedBy(level, pos, level.getBlockState(pos), p, variants[i].rawStack());
        }
        if (MODELS_ONLY) {
            level.setBlockAndUpdate(DUPLICATE_KILN, block.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(1, 64, 6), FRContents.Blocks.FLUID_PROTOTYPE.get().defaultBlockState());
            p.teleportTo(.5, 64, .5);
            return;
        }
        if(!FORMAL) {
            // Dev exercises the exact formal codec contract with a clearly labelled stand-in recipe target.
            var recipes=new ArrayList<>(level.getRecipeManager().getRecipes());
            recipes.removeIf(r -> r.getId().equals(RECIPE));
            recipes.add(new net.minecraft.world.item.crafting.ShapelessRecipe(RECIPE,"",net.minecraft.world.item.crafting.CraftingBookCategory.BUILDING,
                new ItemStack(net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(id("immersiveengineering:alloybrick")),4),
                NonNullList.of(net.minecraft.world.item.crafting.Ingredient.EMPTY,net.minecraft.world.item.crafting.Ingredient.of(Items.BRICK))));
            level.getRecipeManager().replaceRecipes(recipes);
            Map<ResourceLocation,IdeaDefinition> ideas=new HashMap<>();
            Map<ResourceLocation,ResultDefinition> results=new HashMap<>();
            Map<ResourceLocation,ProjectDefinition> projects=new HashMap<>();
            ideas.put(IDEA,fixture("m3b-formal-fixtures/ideas/earthen_smelting",IdeaDefinition.CODEC));
            for(String name:List.of("earthen_smelter_design","earthen_smelter_construction")) results.put(id("the_winter_rescue:"+name),fixture("m3b-formal-fixtures/results/"+name,ResultDefinition.CODEC));
            projects.put(PROJECT,fixture("m3b-formal-fixtures/projects/earthen_smelter",ProjectDefinition.CODEC));
            for(String name:List.of("i","j")) ideas.put(id("example:"+name),fixture("m1-fixtures/ideas/"+name,IdeaDefinition.CODEC));
            results.put(id("example:joint_finding"),fixture("m1-fixtures/results/joint_finding",ResultDefinition.CODEC));
            projects.put(id("example:joint_study"),fixture("m1-fixtures/projects/joint_study",ProjectDefinition.CODEC));
            var definitions=new KnowledgeDefinitions.Snapshot(0,ideas,results,Map.of(),Map.of(),projects,List.of());
            require(KnowledgeDefinitions.validate(definitions).isEmpty(),"dev fixture definitions invalid");
            KnowledgeDefinitions.install(definitions); LegacyResearchBridge.refreshDefinitions();
        }
        var recipe=level.getRecipeManager().byKey(RECIPE).orElseThrow(() -> new IllegalStateException("formal stable alloybrick recipe missing"));
        checks.put("recipe_id",recipe.getId().toString()); checks.put("recipe_class",recipe.getClass().getName());
        checks.put("recipe_ingredients",recipe.getIngredients().stream().map(i -> i.toJson().toString()).toList());
        checks.put("recipe_count",recipe.getResultItem(level.registryAccess()).getCount());
        if(FORMAL) {
            require(recipe.getResultItem(level.registryAccess()).getCount()==4,"alloybrick output count");
            require(recipe.getIngredients().stream().filter(i -> !i.isEmpty()).count()==8,"formal recipe needs four bricks and four plates");
            var ids=level.getRecipeManager().getRecipes().stream().filter(r -> r.getResultItem(level.registryAccess()).getItem()==recipe.getResultItem(level.registryAccess()).getItem()).map(r -> r.getId().toString()).toList();
            checks.put("alloybrick_recipe_ids",ids); require(ids.size()==1 && ids.contains(RECIPE.toString()),"unexpected competing alloybrick recipes");
        }
        var team=CTeamDataManager.get(p); var s=service();
        checks.put("recipe_before",TechnologyAccessResolver.isRecipeUnlocked(team.getId(),RECIPE));
        checks.put("forming_before",TechnologyAccessResolver.canFormMultiblock(team.getId(),MULTIBLOCK));
        require(!TechnologyAccessResolver.isRecipeUnlocked(team.getId(),RECIPE),"fresh team recipe should be locked");
        require(!TechnologyAccessResolver.canFormMultiblock(team.getId(),MULTIBLOCK),"fresh team forming should be locked");
        boolean formBefore=formingEventAllowed();checks.put("ie_form_event_before",formBefore);
        require(!formBefore,"actual IE form event should cancel before completion");
        s.produce(KnowledgeElement.idea(IDEA),new AcquisitionSource("client_fixture",Optional.of(p.getUUID()),level.getGameTime()));
        s.learn(ItemRetrieval.observe(p,new ItemStack(Items.CLAY_BALL)),new AcquisitionSource("client_fixture",Optional.empty(),0),KnowledgeService.Grant.NORMAL);
        s.learn(ItemRetrieval.observe(p,new ItemStack(Items.RAW_COPPER)),new AcquisitionSource("client_fixture",Optional.empty(),0),KnowledgeService.Grant.NORMAL);
        if(!FORMAL) {
            s.learn(KnowledgeElement.idea(id("example:i")),new AcquisitionSource("client_fixture",Optional.empty(),0),KnowledgeService.Grant.NORMAL);
            s.learn(ItemRetrieval.observe(p,new ItemStack(Items.CHARCOAL)),new AcquisitionSource("client_fixture",Optional.empty(),0),KnowledgeService.Grant.NORMAL);
        }
        p.teleportTo(.5,64,.5); p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(FRContents.Blocks.DRAWING_DESK.get()));
        require(p.getMainHandItem().useOn(new UseOnContext(p,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(DESK.below()),Direction.UP,DESK.below(),false))).consumesAction(),"desk placement");
        p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);

        TeamResearchService.send(p,team);
    }
    private static void installAppearancePack(Minecraft mc) throws Exception {
        var pack = ROOT.resolve("resourcepacks/prototype-validation");
        var assets = pack.resolve("assets/frostedresearch");
        var model = assets.resolve("prototypes/appearance/prototype_tuyere.json");
        var png = assets.resolve("prototypes/textures/validation.png");
        Files.createDirectories(model.getParent());
        Files.createDirectories(png.getParent());
        Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\":{\"pack_format\":15,\"description\":\"Prototype validation\"}}");
        try (var reader = mc.getResourceManager().openAsReader(FRMain.rl("prototypes/appearance/prototype_tuyere.json"))) {
            var json = JsonParser.parseReader(reader).getAsJsonObject();
            json.getAsJsonObject("textures").addProperty("all", PRIVATE_TEXTURE.toString());
            Files.writeString(model, json.toString());
        }
        try (var image = new com.mojang.blaze3d.platform.NativeImage(16, 16, false)) {
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
                image.setPixelRGBA(x, y, ((x + y) / 4 % 2 == 0) ? 0xFF33A85A : 0xFF21883F);
            }
            image.writeToFile(png);
        }
        mc.getResourcePackRepository().reload();
        require(mc.getResourcePackRepository().addPack("file/prototype-validation"), "select appearance override pack");
    }

    private static Map<?, ?> appearances() throws Exception {
        var field = PrototypeAppearances.class.getDeclaredField("CACHE");
        field.setAccessible(true);
        return (Map<?, ?>) field.get(null);
    }

    private static Object mesh(ResourceLocation appearance) throws Exception {
        var entry = appearances().get(appearance);
        return entry == null ? null : read(entry, "mesh");
    }

    private static Map<?, ?> registeredTextures(Minecraft mc) throws Exception {
        return (Map<?, ?>) read(mc.getTextureManager(), "byPath");
    }

    private static ResourceLocation verifyTuyere(Minecraft mc) throws Exception {
        var mesh = mesh(TUYERE);
        if (mesh == null) return null;
        var quads = (List<?>) read(mesh, "dedicated");
        require(quads.size() == 24, "resource pack override baked 24 independent texture quads");
        var sprite = ((net.minecraft.client.renderer.block.model.BakedQuad) quads.get(0)).getSprite();
        require(sprite.contents().name().equals(PRIVATE_TEXTURE), "override uses the private texture");
        var key = (ResourceLocation) read(appearances().get(TUYERE), "atlasId");
        var texture = (net.minecraft.client.renderer.texture.AbstractTexture) registeredTextures(mc).get(key);
        require(texture != null && org.lwjgl.opengl.GL11.glIsTexture(texture.getId()), "private texture uploaded to GL");
        return key;
    }

    private static void verifyPrivateRelease(Minecraft mc, String check) throws Exception {
        require(appearances().isEmpty(), "appearance cache cleared: " + check);
        require(!registeredTextures(mc).containsKey(privateSlot) && !org.lwjgl.opengl.GL11.glIsTexture(privateGlId),
            "private texture removed and GL handle deleted: " + check);
        checks.put(check, true);
    }

    private static void recordPrivateTexture(Minecraft mc, ResourceLocation key) throws Exception {
        privateSlot = key;
        privateGlId = ((net.minecraft.client.renderer.texture.AbstractTexture) registeredTextures(mc).get(key)).getId();
    }

    private static void facePrototypes(Minecraft mc) {
        mc.player.setYRot(0);
        mc.player.setXRot(17);
    }

    private static ResourceLocation privateSlot;
    private static int privateGlId;

    private static boolean verifyKilnModels(int phase) throws Exception {
        var mc = Minecraft.getInstance();
        var sprites = new ArrayList<String>();
        for (var variant : TrialKilnVariant.values()) {
            BlockPos pos = KILNS.get(variant.ordinal());
            var state = mc.level.getBlockState(pos);
            require(state.is(FRContents.Blocks.FIRING_PROTOTYPE.get())
                && mc.level.getBlockEntity(pos) instanceof TrialKilnBlockEntity kiln && kiln.variant() == variant,
                "synced block entity variant for " + variant);
            int expectedPhase = phase == 2 && variant != TrialKilnVariant.BALANCED ? 3 : phase;
            require(state.getValue(TrialKilnBlock.PHASE) == expectedPhase, "client phase for " + variant);
            String expectedWall = switch (expectedPhase) {
                case 0 -> List.of("clay", "sand", "sandstone").get(variant.ordinal());
                case 3 -> "cracked_stone_bricks";
                default -> "terracotta";
            };
            var mesh = mesh(FRMain.rl(switch (expectedPhase) {
                case 0 -> variant.itemPath() + "_raw";
                case 1 -> "trial_kiln_burning";
                case 2 -> "trial_kiln_fired";
                default -> "trial_kiln_cracked";
            }));
            if (mesh == null) return false;
            var quads = (List<?>) read(mesh, "shared");
            require(quads.size() == 30, "real kiln geometry retained");
            var textures = quads.stream().map(q -> ((net.minecraft.client.renderer.block.model.BakedQuad) q)
                .getSprite().contents().name().getPath()).toList();
            require(textures.contains("block/" + expectedWall), "baked wall texture for " + variant + " at phase " + expectedPhase);
            if (phase == 1) require(textures.contains("block/furnace_front_on"), "burning front for " + variant);
            sprites.add(expectedWall);
        }
        checks.put("phase_" + phase + "_wall_textures", sprites);
        return true;
    }

    private static void openDesk() {
        var mc=Minecraft.getInstance();
        if(mc.screen==null && mc.level.getBlockEntity(DESK) instanceof DrawingDeskTileEntity)
            mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(DESK),Direction.UP,DESK,false));
    }
    private static boolean deskReady() {
        if(Minecraft.getInstance().screen instanceof CUIScreen cui && cui.getPrimaryLayer() instanceof DrawDeskScreen view) {desk=view; return true;} return false;
    }
    private static Object read(Object target,String name) throws Exception { var f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target); }
    private static void invoke(Object target,String name) throws Exception {var m=target.getClass().getDeclaredMethod(name);m.setAccessible(true);m.invoke(target);}
    private static void openProject(String value) throws Exception {var m=KnowledgeLayer.class.getDeclaredMethod("openResearch",String.class);m.setAccessible(true);m.invoke(layer,value);}
    private static void button(String key) throws Exception {
        String title=Component.translatable("gui.frostedresearch.journal."+key).getString();
        JournalButton button=layer.getElements().stream().filter(JournalButton.class::isInstance).map(JournalButton.class::cast).filter(b -> b.getTitle().getString().equals(title)).findFirst().orElseThrow(() -> new IllegalStateException("button missing "+title));
        require(button.isEnabled(),"disabled button "+title); ((Runnable)read(button,"action")).run();
    }
    private static KnowledgeJournalData.Project project() {return new KnowledgeJournalData(KnowledgeClientState.snapshot()).projects.stream().filter(p -> p.id().equals(PROJECT.toString())).findFirst().orElseThrow();}
    private static void shot(String name) throws Exception {Files.createDirectories(OUT);try(var image=Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())){image.writeToFile(OUT.resolve(name+".png"));}}
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if(!ENABLED||finished||event.phase!=TickEvent.Phase.END)return;
        var mc=Minecraft.getInstance();
        try {
            require(System.nanoTime()-START<1_200_000_000_000L,"M3 client timeout at stage "+stage);
            if(failure!=null)throw new IllegalStateException("server action",failure);
            if(busy||mc.getOverlay()!=null)return;
            ticks++;
            switch(stage) {
                case 0 -> {
                    if(mc.level!=null||mc.screen==null)return;
                    Files.deleteIfExists(OUT.resolve("result.json"));
                    captured=true; originalScale=mc.options.guiScale().get();originalFps=mc.options.framerateLimit().get();originalPause=mc.options.pauseOnLostFocus;originalLanguage=mc.options.languageCode;
                    mc.options.pauseOnLostFocus=false;mc.options.guiScale().set(2);mc.options.framerateLimit().set(60);
                    GLFW.glfwSetWindowSize(mc.getWindow().getWindow(),1280,800);mc.resizeDisplay();
                    mc.options.languageCode="zh_cn";mc.getLanguageManager().setSelected("zh_cn");
                    if (MODELS_ONLY) installAppearancePack(mc);
                    reload=mc.reloadResourcePacks(); next();
                }
                case 1 -> {
                    if(!reload.isDone())return;
                    mc.createWorldOpenFlows().createFreshLevel("m3c-"+(FORMAL?"formal-":"dev-")+System.currentTimeMillis(),new LevelSettings("M3 isolated validation",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,new GameRules(),WorldDataConfiguration.DEFAULT),
                        new WorldOptions(755111011717574879L,false,false),registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());next();
                }
                case 2 -> {
                    if(mc.player==null||mc.getSingleplayerServer()==null||mc.screen!=null||ticks<30)return;
                    if (MODELS_ONLY) {
                        var icons = List.of(TrialKilnVariant.CLAY_RICH.rawStack(), TrialKilnVariant.SAND_RICH.rawStack(),
                            TrialKilnVariant.BALANCED.rawStack(), FRContents.Items.FIRED_TRIAL_KILN.get().getDefaultInstance(),
                            FRContents.Items.CRACKED_TRIAL_KILN.get().getDefaultInstance(),
                            FRContents.Blocks.FLUID_PROTOTYPE.get().asItem().getDefaultInstance());
                        var sprites = new ArrayList<String>();
                        for (var stack : icons) {
                            var model = mc.getItemRenderer().getModel(stack, mc.level, mc.player, 0);
                            var icon = model.getQuads(null, null, net.minecraft.util.RandomSource.create(0));
                            require(!model.isCustomRenderer() && icon.size() == 24, "simplified static item model for " + stack);
                            sprites.add(icon.get(0).getSprite().contents().name().getPath());
                        }
                        require(sprites.equals(List.of("block/clay", "block/sand", "block/sandstone", "block/terracotta",
                            "block/cracked_stone_bricks", "block/terracotta")), "all six icon materials resolve");
                        checks.put("static_icons", sprites);
                        require(appearances().isEmpty(), "empty world and item models request zero detailed appearances");
                        require(registeredTextures(mc).keySet().stream().noneMatch(k -> k.toString().contains("runtime/prototype_atlas")),
                            "empty world uploads no private texture");
                        var blockAtlas = mc.getModelManager().getAtlas(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
                        require(!blockAtlas.getTextureLocations().contains(PRIVATE_TEXTURE), "private PNG excluded from shared atlas");
                        checks.put("empty_world_detailed_requests", 0);
                        checks.put("empty_world_private_uploads", 0);
                    }
                    server(M3ClientValidation::prepare);next();
                }
                case 3 -> {
                    if (MODELS_ONLY) {
                        if (ticks < 30) return;
                        facePrototypes(mc);
                        if (!verifyKilnModels(0)) return;
                        var key = verifyTuyere(mc);
                        if (key == null) return;
                        recordPrivateTexture(mc, key);
                        require(mc.level.getBlockEntity(DUPLICATE_KILN) instanceof TrialKilnBlockEntity
                            && appearances().size() == 4, "five instances share four appearances");
                        checks.put("five_instances_four_appearances", true);
                        checks.put("private_pack_override_uploaded", true);
                        shot("trial-kiln-raw");
                        server(() -> {
                            for (BlockPos pos : KILNS) {
                                var kiln = (TrialKilnBlockEntity) player().level().getBlockEntity(pos);
                                require(kiln.start(service(), new ItemStack(Items.CHARCOAL)) == TrialKilnBlockEntity.Start.STARTED,
                                    "start the live firing timer");
                            }
                        });
                        stage = 21;
                        ticks = 0;
                        return;
                    }
                    openDesk();if(!deskReady())return;desk.showKnowledge();layer=desk.getKnowledgeLayer();openProject(FORMAL?PROJECT.toString():"example:joint_study");next();}
                case 4 -> {if(ticks<20)return;
                    if(!FORMAL){var p=new KnowledgeJournalData(KnowledgeClientState.snapshot()).projects.stream().filter(x->x.id().equals("example:joint_study")).findFirst().orElseThrow();require(p.accessConditions().size()==5&&p.accessConditions().stream().filter(KnowledgeJournalData.AccessCondition::hidden).count()==2,"J/C individual placeholders");shot("01-m1-two-hidden");}
                    openProject(PROJECT.toString());next();}
                case 5 -> {if(ticks<15)return;require(project().startStatus().equals("NOT_UNDERSTOOD"),"missing sand status");shot("02-missing-sand");server(()->service().learn(ItemRetrieval.observe(player(),new ItemStack(Items.SAND)),new AcquisitionSource("client_fixture",Optional.empty(),0),KnowledgeService.Grant.NORMAL));next();}
                case 6 -> {
                    if(ticks<20||!project().startStatus().equals("LEARNABLE"))return;
                    if(!readyCaptured) {
                        readyCaptured=true;ticks=20;
                        shot("03-ready");
                        if(FORMAL) {
                            checks.put("translated_project_title",project().title().getString());
                            checks.put("translated_project_body",project().body().getString());
                            var titles=project().accessConditions().stream().map(c->c.title().getString()).toList();
                            checks.put("translated_access_conditions",titles);
                            require(project().title().getString().equals("土制冶炼炉") && project().body().getString().contains("逐一观察"),"formal project translations");
                            require(titles.size()==4 && titles.stream().noneMatch(t->t.contains("尚未读懂")||t.startsWith("knowledge.")),"formal four condition translations");
                            GLFW.glfwSetCursorPos(mc.getWindow().getWindow(),900,350);
                        }
                    }
                    if(FORMAL) {
                        if(ticks>=30 && ticks<=70 && ticks%5==0) shot("03-ready-scroll-"+((ticks-25)/5));
                        if(ticks>=25 && ticks<=65 && ticks%5==0) mc.screen.mouseScrolled(450,175,-1);
                        if(ticks<71)return;
                        checks.put("reading_scroll_lines",read(read(layer,"reading"),"scroll"));
                    }
                    button("research.start");next();}
                case 7 -> {if(ticks<20||project().openRun().isBlank())return;run=UUID.fromString(project().openRun());shot("04-started");mc.player.closeContainer();next();}
                case 8 -> {if(ticks<20||mc.screen!=null)return;mc.player.setYRot(0);mc.player.setXRot(17);shot("05-three-raw-models");server(()->{for(var pos:KILNS){player().setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.CHARCOAL));var state=player().level().getBlockState(pos);state.use(player().level(),player(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));}});next();}
                case 9 -> {if(ticks<20)return;shot("06-three-burning-models");next();}
                case 10 -> {if(ticks<410)return;require(mc.level.getBlockState(KILNS.get(2)).getValue(TrialKilnBlock.PHASE)==2,"intact client model state");require(mc.level.getBlockState(KILNS.get(0)).getValue(TrialKilnBlock.PHASE)==3,"broken client model state");shot("07-two-bad-one-good");server(()->{
                    int selected=player().getInventory().selected;
                    for(var pos:KILNS) {
                        int empty=-1;for(int slot=0;slot<9;slot++) if(player().getInventory().items.get(slot).isEmpty()){empty=slot;break;}
                        require(empty>=0,"empty hotbar slot for sample collection");player().getInventory().selected=empty;
                        player().level().getBlockState(pos).use(player().level(),player(),InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));
                    }
                    player().getInventory().selected=selected;player().inventoryMenu.broadcastChanges();
                });next();}
                case 11 -> {if(ticks<20)return;server(() -> {
                    var inventory=player().getInventory();String variant=TrialKilnSamples.VARIANTS.get(observationIndex);
                    for(int i=0;i<inventory.items.size();i++) if(TrialKilnSamples.variant(inventory.items.get(i)).equals(variant)) {
                        ItemStack selected=inventory.items.get(inventory.selected),sample=inventory.items.get(i);
                        inventory.items.set(i,selected);inventory.items.set(inventory.selected,sample);player().inventoryMenu.broadcastChanges();return;
                    }
                    throw new IllegalStateException("missing actual sample "+variant);
                });next();}
                case 12 -> {if(ticks<20)return;FRNetwork.INSTANCE.sendToServer(new ObservationActionPacket(ObservationActionPacket.Action.HELD_ITEM,BlockPos.ZERO,0));next();}
                case 13 -> {if(ticks<90)return;shot("08-observed-"+TrialKilnSamples.VARIANTS.get(observationIndex));
                    FRNetwork.INSTANCE.sendToServer(new ObservationActionPacket(ObservationActionPacket.Action.DISCARD));
                    observationIndex++;if(observationIndex<3){stage=11;ticks=0;}else next();}
                case 14 -> {if(ticks<20)return;openDesk();if(!deskReady())return;desk.showKnowledge();layer=desk.getKnowledgeLayer();openProject(PROJECT.toString());button("research.tab.tasks");next();}
                case 15 -> {if(ticks<20)return;require(project().requirements().size()==3,"three observation requirements visible");
                    server(() -> {require(service().requirementsMet(run),"actual timed C2S observations completed all tasks");
                        long samples=player().getInventory().items.stream().filter(s -> s.is(FRContents.Items.FIRED_TRIAL_KILN.get())||s.is(FRContents.Items.CRACKED_TRIAL_KILN.get())).mapToInt(ItemStack::getCount).sum();
                        require(samples==3,"all three samples retained");checks.put("three_samples_retained",true);checks.put("observed_without_archiving",true);});shot("09-three-observations-ready");next();}
                case 16 -> {if(ticks<20)return;button("research.complete");next();}
                case 17 -> {if(ticks<25)return;shot("11-completed");server(()->{var team=CTeamDataManager.get(player());checks.put("recipe_after",TechnologyAccessResolver.isRecipeUnlocked(team.getId(),RECIPE));checks.put("forming_after",TechnologyAccessResolver.canFormMultiblock(team.getId(),MULTIBLOCK));require(TechnologyAccessResolver.isRecipeUnlocked(team.getId(),RECIPE)&&TechnologyAccessResolver.canFormMultiblock(team.getId(),MULTIBLOCK),"both real access gates after normal completion");boolean formAfter=formingEventAllowed();checks.put("ie_form_event_after",formAfter);require(formAfter,"actual IE form event should allow after completion");
                        for(var result:KnowledgeDefinitions.current().projects().get(PROJECT).results())service().forget(KnowledgeKey.result(result));
                        UUID retained=service().startResearch(PROJECT).orElseThrow();team.getData(FRSpecialDataTypes.RESEARCH_DATA).getData("alloy_kiln").setFinished(true);LegacyResearchBridge.reconcile(team,service());require(service().state().research().get(retained).open(),"legacy takeover retains server history");checks.put("retained_run",retained.toString());TeamResearchService.send(player(),team);});next();}
                case 18 -> {if(ticks<25||!project().startStatus().equals("LEGACY_COMPLETED"))return;var retained=new KnowledgeJournalData(KnowledgeClientState.snapshot()).run((String)checks.get("retained_run"));require(retained!=null && retained.status().equals("legacy_superseded"),"retained run projects as superseded");openProject(PROJECT.toString());shot("12-legacy-completed-with-open-run");checks.put("legacy_list_status",invokeStatus());desk.showTechTree();var state=(ResearchWorkspaceState)read(desk,"workspaceState");state.selectResearch("alloy_kiln");state.setProjectWorkspaceOpen(true);desk.refresh();next();}
                case 19 -> {if(ticks<20)return;shot("13-old-entry-replacement");LegacyResearchClient.open("alloy_kiln");layer=desk.getKnowledgeLayer();require(layer!=null && PROJECT.toString().equals(read(layer,"focusedProject")),"old replacement navigation callback");checks.put("old_navigation_callback",true);next();}
                case 20 -> {if(ticks<15)return;shot("14-knowledge-navigation");finish(null);}
                case 21 -> { if (ticks < 20 || !verifyKilnModels(1)) return; shot("trial-kiln-burning"); next(); }
                case 22 -> {
                    if (ticks < 405 || !verifyKilnModels(2)) return;
                    shot("trial-kiln-fired");
                    server(() -> player().teleportTo(.5, 64, -120.5));
                    next();
                }
                case 23 -> {
                    if (ticks < 220 || !appearances().isEmpty()) return;
                    verifyPrivateRelease(mc, "idle_eviction_releases_gl_texture");
                    server(() -> player().teleportTo(.5, 64, .5));
                    next();
                }
                case 24 -> {
                    if (ticks < 40) return;
                    facePrototypes(mc);
                    var key = verifyTuyere(mc);
                    if (key == null) return;
                    recordPrivateTexture(mc, key);
                    server(() -> player().teleportTo(.5, 64, -120.5));
                    next();
                }
                case 25 -> {
                    if (ticks < 15) return;
                    require(registeredTextures(mc).containsKey(privateSlot), "texture still resident before reload");
                    reload = mc.reloadResourcePacks();
                    next();
                }
                case 26 -> {
                    if (!reload.isDone()) return;
                    reload.join();
                    verifyPrivateRelease(mc, "resource_reload_releases_gl_texture");
                    server(() -> player().teleportTo(.5, 64, .5));
                    next();
                }
                case 27 -> {
                    if (ticks < 40) return;
                    facePrototypes(mc);
                    var key = verifyTuyere(mc);
                    if (key == null) return;
                    recordPrivateTexture(mc, key);
                    next();
                    // Match the pause menu: disconnect the integrated server before waiting for it.
                    mc.level.disconnect();
                    mc.clearLevel(new net.minecraft.client.gui.screens.GenericDirtMessageScreen(
                        Component.translatable("menu.savingLevel")));
                    verifyPrivateRelease(mc, "logout_releases_gl_texture");
                    finish(null);
                }
            }
        }catch(Throwable e){finish(e);}
    }
    private static String invokeStatus() throws Exception {
        var method=KnowledgeLayer.class.getDeclaredMethod("researchState",KnowledgeJournalData.Project.class);method.setAccessible(true);
        String text=((Component)method.invoke(layer,project())).getString();checks.put("legacy_status_text",text);return text;
    }
    private static void finish(Throwable error) {
        if(finished)return;finished=true;var mc=Minecraft.getInstance();
        try {Files.createDirectories(OUT);checks.put("status",error==null?"passed":"failed");checks.put("mode",MODELS_ONLY ? "trial-kiln-models" : FORMAL?"formal-loaded-pack":"dev-formal-codec-with-stand-in-recipe");checks.put("stage",stage);checks.put("failure",error==null?null:error.toString());checks.put("input",MODELS_ONLY ? "live client block entity renderer, resource override, and GL texture lifetime" : "JournalButton callbacks and timed held-item observation C2S; no physical keyboard/mouse");Files.writeString(OUT.resolve("result.json"),new GsonBuilder().setPrettyPrinting().create().toJson(checks));if(error!=null)FRMain.LOGGER.error("M3C_FAILED stage="+stage,error);else FRMain.LOGGER.info("M3C_PASSED {}",OUT);
        }catch(Exception e){FRMain.LOGGER.error("M3C result",e);}finally {if(captured){mc.options.guiScale().set(originalScale);mc.options.framerateLimit().set(originalFps);mc.options.pauseOnLostFocus=originalPause;mc.options.languageCode=originalLanguage;mc.getLanguageManager().setSelected(originalLanguage);}mc.stop();}
    }
}
