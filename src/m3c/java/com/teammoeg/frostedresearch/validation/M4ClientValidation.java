package com.teammoeg.frostedresearch.validation;

import com.google.gson.GsonBuilder;
import com.teammoeg.chorda.client.cui.screenadapter.CUIScreen;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.frostedheart.content.scenario.FHScenario;
import com.teammoeg.frostedheart.content.scenario.client.dialog.ImageScreenDialog;
import com.teammoeg.frostedresearch.*;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedresearch.blocks.DrawingDeskTileEntity;
import com.teammoeg.frostedresearch.gui.archive.ResearchWorkspaceState;
import com.teammoeg.frostedresearch.gui.drawdesk.DrawDeskScreen;
import com.teammoeg.frostedresearch.knowledge.*;
import com.teammoeg.frostedresearch.knowledge.client.*;
import com.teammoeg.frostedresearch.knowledge.client.ui.JournalButton;
import com.teammoeg.frostedresearch.knowledge.item.ItemRetrieval;
import com.teammoeg.frostedresearch.knowledge.model.*;
import com.teammoeg.frostedresearch.knowledge.state.AcquisitionSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import java.nio.file.*;
import java.util.*;

/**
 * Opt-in, loaded-pack M4 client driver. Fixture materials/knowledge are explicit; this is not a survival run.
 * Airflow strokes and research actions travel over the real C2S paths.
 */
public final class M4ClientValidation {
    private static final boolean ENABLED = Boolean.getBoolean("frostedresearch.m4Validation");
    private static final boolean DESK_ONLY = Boolean.getBoolean("frostedresearch.m4DeskOnly");
    private static final Path OUT = Path.of(System.getProperty("frostedresearch.m4Root", ".")).resolve("build/m4-client");
    private static final ResourceLocation PROJECT = id("the_winter_rescue:iron_bloomery");
    private static final ResourceLocation IDEA = id("the_winter_rescue:iron_smelting");
    private static final ResourceLocation BLOOMERY = id("the_winter_rescue:research/main_bloomery");
    private static final ResourceLocation TUYERE = id("the_winter_rescue:research/sandy_tuyere");
    private static final BlockPos DESK = new BlockPos(0, 64, -2);
    private static final long START = System.nanoTime();
    private static final Map<String, Object> checks = Collections.synchronizedMap(new LinkedHashMap<>());
    private static int phase, ticks, readingTicks, strokes, originalScale, originalFps;
    private static boolean captured, originalPause;
    private static volatile boolean busy, finished;
    private static volatile Throwable failure;
    private static long phaseStarted = START;
    private static String originalLanguage;
    private static UUID run;
    private static DrawDeskScreen desk;
    private static KnowledgeLayer layer;
    private static int[] pendingDug;
    private static int[] reopenedDug;
    private static boolean partialReopened;
    private static int airflowCheck;
    private static double firstParticleX, firstParticleY;
    private static java.util.concurrent.CompletableFuture<Void> reload;

    private static ResourceLocation id(String text) { return new ResourceLocation(text); }
    private static void require(boolean yes, String message) { if (!yes) throw new IllegalStateException(message); }
    private static ServerPlayer player() { return Minecraft.getInstance().getSingleplayerServer().getPlayerList().getPlayers().get(0); }
    private static KnowledgeService service() { return KnowledgeService.forPlayer(player()); }
    private static boolean allowed(ResourceLocation recipe) { return TechnologyAccessResolver.isRecipeUnlocked(CTeamDataManager.get(player()).getId(), recipe); }
    private static void server(Runnable action) {
        busy = true;
        Minecraft.getInstance().getSingleplayerServer().execute(() -> {
            try { action.run(); } catch (Throwable error) { failure = error; } finally { busy = false; }
        });
    }
    private static Object read(Object object, String field) throws Exception {
        var member = object.getClass().getDeclaredField(field); member.setAccessible(true); return member.get(object);
    }
    private static void openProject() throws Exception {
        var method = KnowledgeLayer.class.getDeclaredMethod("openResearch", String.class);
        method.setAccessible(true); method.invoke(layer, PROJECT.toString());
    }
    private static KnowledgeJournalData data() { return new KnowledgeJournalData(KnowledgeClientState.snapshot()); }
    private static KnowledgeJournalData.Project project() { return data().projects.stream().filter(p -> p.id().equals(PROJECT.toString())).findFirst().orElseThrow(); }
    private static KnowledgeJournalData.Run current() { return Objects.requireNonNull(data().run(run.toString()), "client run"); }
    private static void next() throws Exception {
        phase++; ticks = readingTicks = 0; phaseStarted = System.nanoTime();
        Files.createDirectories(OUT);
        Files.writeString(OUT.resolve("progress.json"), "{\"phase\":" + phase + "}");
    }
    private static void shot(String name) throws Exception {
        Files.createDirectories(OUT);
        try (var image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) { image.writeToFile(OUT.resolve(name + ".png")); }
    }
    private static void press(JournalButton button) throws Exception {
        require(button.isEnabled(), "disabled UI button: " + button.getTitle().getString());
        ((Runnable) read(button, "action")).run();
    }
    private static JournalButton button(String key) {
        String title = Component.translatable("gui.frostedresearch.journal." + key).getString();
        var surface = desk.getAirflowPanel() == null ? layer : desk.getAirflowPanel();
        return surface.getElements().stream().filter(JournalButton.class::isInstance).map(JournalButton.class::cast)
            .filter(b -> b.getTitle().getString().equals(title)).findFirst().orElseThrow(() -> new IllegalStateException("missing UI button " + title));
    }
    private static void click(String key) throws Exception { press(button(key)); }
    private static void use(BlockPos pos, Direction face) {
        var mc = Minecraft.getInstance();
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false));
    }
    private static boolean openDesk() {
        var mc = Minecraft.getInstance();
        if (mc.screen == null) use(DESK, Direction.UP);
        if (mc.screen instanceof CUIScreen cui && cui.getPrimaryLayer() instanceof DrawDeskScreen view) {
            desk = view; return true;
        }
        return false;
    }
    private static void focusProject() throws Exception { desk.showKnowledge(); layer = desk.getKnowledgeLayer(); openProject(); }
    private static List<String> paragraphs() throws Exception {
        @SuppressWarnings("unchecked") var text = (List<Component>) read(read(layer, "reading"), "paragraphs");
        return text.stream().map(Component::getString).toList();
    }
    private static void translated(String value) {
        require(!value.isBlank() && !value.contains("gui.frostedresearch.") && !value.contains("knowledge.the_winter_rescue.")
            && !value.contains("knowledge.frostedresearch.") && !value.contains("尚未读懂"), "untranslated UI text: " + value);
    }
    private static void checkStageText() throws Exception {
        var stage = current().stage(); var content = paragraphs();
        for (var text : List.of(stage.title(), stage.objective(), stage.method())) {
            translated(text.getString()); require(content.contains(text.getString()), "stage text absent from reading: " + text.getString());
        }
        for (var conclusion : stage.conclusions()) {
            translated(conclusion.getString()); require(content.contains(conclusion.getString()), "conclusion absent from reading");
        }
        checks.put("stage_" + stage.id() + "_ready_" + stage.ready(), content);
    }
    /** Capture top and overlapping scroll pages; does not set a private scroll field. */
    private static boolean readingShots(String name) throws Exception {
        var mc = Minecraft.getInstance();
        if (readingTicks == 0) { shot(name + "-top"); GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 900, 350); }
        readingTicks++;
        if (readingTicks >= 10 && readingTicks <= 50 && readingTicks % 5 == 0) shot(name + "-scroll-" + ((readingTicks - 5) / 5));
        if (readingTicks >= 5 && readingTicks <= 45 && readingTicks % 5 == 0) mc.screen.mouseScrolled(450, 175, -1);
        return readingTicks >= 50;
    }
    private static void recipe(ResourceLocation id, String output, int ingredients) {
        var level = player().serverLevel(); var value = level.getRecipeManager().byKey(id).orElseThrow();
        require(ForgeRegistries.ITEMS.getKey(value.getResultItem(level.registryAccess()).getItem()).toString().equals(output), "recipe output " + id);
        require(value.getResultItem(level.registryAccess()).getCount() == 1 && value.getIngredients().stream().filter(i -> !i.isEmpty()).count() == ingredients, "recipe count/ingredients " + id);
        var aliases = level.getRecipeManager().getRecipes().stream().filter(r -> r.getResultItem(level.registryAccess()).is(value.getResultItem(level.registryAccess()).getItem())).map(r -> r.getId().toString()).sorted().toList();
        require(aliases.equals(List.of(id.toString())), "competing output recipe: " + aliases);
        checks.put("recipe_" + id.getPath(), Map.of("class", value.getClass().getName(), "ingredients", value.getIngredients().stream().map(i -> i.toJson().toString()).toList(), "aliases", aliases));
    }
    private static void prepare() {
        var p = player(); var level = p.serverLevel();
        FHScenario.get(p).pauseAct(); checks.put("fixture_scenario_paused", true);
        level.setDayTime(6000); level.setWeatherParameters(6000, 0, false, false);
        for (int x = -5; x <= 5; x++) for (int z = -4; z <= 7; z++) {
            level.setBlockAndUpdate(new BlockPos(x, 63, z), Blocks.STONE.defaultBlockState());
            for (int y = 64; y <= 68; y++) level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
        }
        recipe(BLOOMERY, "charcoal_pit:main_bloomery", 9);
        recipe(TUYERE, "charcoal_pit:sandy_tuyere", 3);
        require(!allowed(BLOOMERY) && !allowed(TUYERE), "fresh team recipe locks");
        checks.put("initial_production_recipes_locked", true);
        var s = service(); var source = new AcquisitionSource("client_fixture", Optional.of(p.getUUID()), level.getGameTime());
        s.produce(KnowledgeElement.idea(IDEA), source);
        for (var item : List.of(Items.RAW_IRON, Items.COPPER_INGOT, Items.COAL)) s.learn(ItemRetrieval.observe(p, new ItemStack(item)), source, KnowledgeService.Grant.NORMAL);
        p.teleportTo(.5, 64, .5); p.getInventory().clearContent();
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(FRContents.Blocks.DRAWING_DESK.get()));
        require(p.getMainHandItem().useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(DESK.below()), Direction.UP, DESK.below(), false))).consumesAction(), "desk placement");
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        TeamResearchService.send(p, CTeamDataManager.get(p));
    }
    private static CompoundTag board() { return Objects.requireNonNull(desk.getAirflowPanel(), "desk airflow panel").board(); }
    private static boolean onAirflowPath(com.teammoeg.frostedresearch.knowledge.game.AirflowParticles.Particle p,int[] path) {
        for(int i=0;i<path.length-1;i++) {
            double x=path[i]%28+.5,y=path[i]/28+.5;
            int dx=path[i+1]%28-path[i]%28,dy=path[i+1]/28-path[i]/28;
            double along=(p.x-x)*dx+(p.y-y)*dy,across=(p.x-x)*dy-(p.y-y)*dx;
            if(Math.abs(across)<1e-8 && along>=-1e-8 && along<=1+1e-8)return true;
        }
        return false;
    }
    private static void dragCanvas(int... points) throws Exception {
        var canvas=desk.getAirflowPanel().getElements().stream().filter(e -> e.getWidth()==112 && e.getHeight()==112).findFirst().orElseThrow();
        var mc=Minecraft.getInstance();int left=(mc.getWindow().getGuiScaledWidth()-desk.getWidth())/2,top=(mc.getWindow().getGuiScaledHeight()-desk.getHeight())/2;
        double x=left+canvas.getScreenX()+points[0]*4+2,y=top+canvas.getScreenY()+points[1]*4+2;
        desk.updateGui(left,top,x,y,-1);desk.updateMouseOver();
        require(canvas.isMouseOver(),"test hover matches the excavation press before dispatching the screen event");
        require(mc.screen.mouseClicked(x,y,0),"actual canvas accepts excavation press");
        for(int i=2;i<points.length;i+=2) {
            double tx=left+canvas.getScreenX()+points[i]*4+2,ty=top+canvas.getScreenY()+points[i+1]*4+2;
            require(mc.screen.mouseDragged(tx,ty,0,tx-x,ty-y),"actual canvas accepts excavation drag");x=tx;y=ty;
        }
        mc.screen.mouseReleased(x,y,0);
    }
    private static void digNext() throws Exception {
        int[] dug = board().getIntArray("dug");
        if (!board().contains("cells") || (pendingDug != null && Arrays.equals(dug, pendingDug))) return;
        var canvas = desk.getAirflowPanel().getElements().stream().filter(e -> e.getWidth() == 112 && e.getHeight() == 112).findFirst().orElseThrow();
        boolean horizontal = board().getIntArray("cells")[20 * 28 + 18] == com.teammoeg.frostedresearch.knowledge.game.AirflowGame.BRICK;
        int fromX = horizontal ? 0 : 18, fromY = 20, toX = 18, toY = horizontal ? 20 : 14;
        var mc = Minecraft.getInstance();
        int left = (mc.getWindow().getGuiScaledWidth() - desk.getWidth()) / 2;
        int top = (mc.getWindow().getGuiScaledHeight() - desk.getHeight()) / 2;
        double x = left + canvas.getScreenX() + fromX * 4 + 2, y = top + canvas.getScreenY() + fromY * 4 + 2;
        double tx = left + canvas.getScreenX() + toX * 4 + 2, ty = top + canvas.getScreenY() + toY * 4 + 2;
        desk.updateGui(left,top,x,y,-1);desk.updateMouseOver();
        pendingDug = dug.clone();
        require(Minecraft.getInstance().screen.mouseClicked(x,y,0), "actual canvas accepts excavation press");
        require(Minecraft.getInstance().screen.mouseDragged(tx,ty,0,tx-x,ty-y), "actual canvas accepts a fast drag stroke");
        Minecraft.getInstance().screen.mouseReleased(tx,ty,0); strokes++;
        int[] previewDug = ((com.teammoeg.frostedresearch.knowledge.game.AirflowGame)read(desk.getAirflowPanel(),"preview")).save().getIntArray("dug");
        require(previewDug.length > dug.length, "screen input reaches the actual excavation canvas");
        if (DESK_ONLY && !partialReopened) {
            reopenedDug = previewDug; partialReopened = true; pendingDug = null;
            desk.onKeyPressed(GLFW.GLFW_KEY_ESCAPE,1,0); click("research.airflow_start");
            checks.put("partial_stroke_flushed_before_reopen", previewDug.length);
        }
    }
    @SubscribeEvent public static void clientTick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || finished || event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        try {
            require(System.nanoTime() - START < 1_200_000_000_000L, "M4 total timeout");
            if (failure != null) throw new IllegalStateException("server fixture/monitor", failure);
            if (busy || mc.getOverlay() != null) return;
            if (phase >= 3) require(System.nanoTime() - phaseStarted < 120_000_000_000L, "M4 phase timeout " + phase);
            if (mc.screen instanceof ImageScreenDialog) {
                checks.put("fixture_intro_dialog_closed", true);
                Screen dialog = mc.screen;
                for (int i = 0; i < 5; i++) if (dialog.shouldCloseOnEsc()) { dialog.onClose(); break; }
                if (mc.getSingleplayerServer() != null && mc.player != null) server(() -> FHScenario.get(player()).pauseAct());
                return;
            }
            ticks++;
            switch (phase) {
                case 0 -> {
                    if (mc.level != null || mc.screen == null) return;
                    Files.deleteIfExists(OUT.resolve("result.json"));
                    captured = true; originalScale = mc.options.guiScale().get(); originalFps = mc.options.framerateLimit().get();
                    originalPause = mc.options.pauseOnLostFocus; originalLanguage = mc.options.languageCode;
                    mc.options.pauseOnLostFocus = false; mc.options.guiScale().set(2); mc.options.framerateLimit().set(60);
                    GLFW.glfwSetWindowSize(mc.getWindow().getWindow(), 1280, 800); mc.resizeDisplay();
                    mc.options.languageCode = "zh_cn"; mc.getLanguageManager().setSelected("zh_cn"); reload = mc.reloadResourcePacks(); next();
                }
                case 1 -> {
                    if (!reload.isDone()) return;
                    reload.join();
                    mc.createWorldOpenFlows().createFreshLevel("m4-client-" + System.currentTimeMillis(), new LevelSettings("M4 isolated validation", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(755111011717574879L, false, false), registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions()); next();
                }
                case 2 -> { if (mc.player == null || mc.getSingleplayerServer() == null || mc.screen != null || ticks < 30) return; server(M4ClientValidation::prepare); next(); }
                case 3 -> { if (!openDesk()) return; focusProject(); next(); }
                case 4 -> {
                    if (ticks < 15) return; require(project().staged() && project().startStatus().equals("LEARNABLE"), "formal staged project start");
                    translated(project().title().getString()); require(project().accessConditions().size() == 1, "the idea is the only formal start condition");
                    project().accessConditions().forEach(c -> translated(c.title().getString()));
                    if (!DESK_ONLY && !readingShots("01-formal-entry")) return; click("research.start"); next();
                }
                case 5 -> {
                    if (ticks < 15 || project().openRun().isBlank()) return; run = UUID.fromString(project().openRun());
                    require(current().stage().id().equals("airflow") && !current().stage().ready(), "initial airflow stage"); if (!DESK_ONLY) checkStageText();
                    require(!button("research.complete").isEnabled(), "finalization disabled before win");
                    if (!DESK_ONLY && !readingShots("02-airflow-stage")) return; click("research.airflow_start"); next();
                }
                case 6 -> {
                    if(board().getIntArray("cells").length!=784)return;
                    if(airflowCheck==0) {
                        if(ticks<70)return;
                        require(!board().getBoolean("won") && !board().getBoolean("failed"),"new board starts in progress");
                        var cloud=(com.teammoeg.frostedresearch.knowledge.game.AirflowParticles)read(desk.getAirflowPanel(),"gas");
                        require(!cloud.particles().isEmpty() && cloud.particles().stream().anyMatch(p -> p.y>17 && !p.heated),"cold air exists in the inlet pocket before charcoal is reached");
                        require(cloud.particles().size()==cloud.targetCount() && cloud.collisions()>0,"volume-scaled gas has actual inter-particle contacts");
                        checks.put("initial_particle_target",cloud.targetCount());checks.put("particle_contacts",cloud.collisions());
                        require(cloud.targetCount()==6,"initial population counts only the starter pocket at quarter-cell density");
                        require(cloud.particles().stream().noneMatch(p -> com.teammoeg.frostedresearch.knowledge.game.AirflowGame.furnaceCavity((int)p.y*28+(int)p.x)),"unventilated preset furnace contains no random particles");
                        checks.put("preset_cavity_empty_before_ventilation",true);
                        firstParticleX=cloud.particles().get(0).x;firstParticleY=cloud.particles().get(0).y;
                        shot("03-airflow-board");airflowCheck=1;ticks=0;return;
                    }
                    if(airflowCheck==1) {
                        if(ticks<10)return;
                        var cloud=(com.teammoeg.frostedresearch.knowledge.game.AirflowParticles)read(desk.getAirflowPanel(),"gas");
                        require(cloud.particles().get(0).x!=firstParticleX || cloud.particles().get(0).y!=firstParticleY,"cold air moves inside the starter pocket");
                        checks.put("random_air_before_charcoal",true);
                        shot("03a-smolder-and-pocket-air");
                        dragCanvas(3,20,10,20,10,8,18,8);airflowCheck=2;ticks=0;return;
                    }
                    if(airflowCheck==2) {
                        if(ticks<10 || !board().getBoolean("failed"))return;
                        require(!board().getBoolean("won") && !current().stage().ready(),"cold chimney bypass cannot complete research");
                        require(com.teammoeg.frostedresearch.knowledge.game.AirflowGame.chimneyOpening(board().getInt("leak")),"failure points to actual chimney leak");
                        server(() -> require(!allowed(BLOOMERY) && !allowed(TUYERE), "failed airflow cannot grant production recipes"));
                        shot("03b-cold-bypass-failed");click("research.airflow_reset");airflowCheck=3;ticks=0;return;
                    }
                    if(airflowCheck==3) {
                        if(ticks<10 || board().getBoolean("failed") || board().getIntArray("dug").length!=0)return;
                        dragCanvas(3,20,27,20);airflowCheck=4;ticks=0;return;
                    }
                    if(airflowCheck==4) {
                        if(ticks<10 || !board().getBoolean("failed"))return;
                        require(board().getInt("leak")%28==27,"failure highlights the breached outer edge");
                        shot("03c-outer-leak-failed");click("research.airflow_reset");airflowCheck=5;ticks=0;return;
                    }
                    if(ticks<10 || board().getBoolean("failed") || board().getIntArray("dug").length!=0)return;
                    checks.put("cold_bypass_and_outer_leak_reset",true);
                    if(DESK_ONLY) {
                        require(desk.getKnowledgeLayer()==null && desk.getWidth()==387 && desk.getHeight()==203,"drawing-desk surface");
                        var saved=board();reopenedDug=saved.getIntArray("dug");
                        desk.onKeyPressed(GLFW.GLFW_KEY_ESCAPE,1,0);
                        require(desk.getAirflowPanel()==null && desk.getKnowledgeLayer()==layer && (Boolean)read(layer,"projectDetails"),"Esc returns to same details");
                        require((Integer)read(layer,"projectTab")==2,"task tab retained");click("research.airflow_start");
                    }
                    next();
                }
                case 7 -> {
                    if (ticks < 5) return;
                    if (reopenedDug != null) {
                        if (board().getIntArray("cells").length != 784) return;
                        require(Arrays.equals(reopenedDug,board().getIntArray("dug")), "reopening retains the server board");
                        reopenedDug = null; checks.put("board_retained_on_reopen",true);
                    }
                    if (board().getBoolean("won")) {
                        if (!current().stage().ready() || ticks < 100) return;
                        var cloud=(com.teammoeg.frostedresearch.knowledge.game.AirflowParticles)read(desk.getAirflowPanel(),"gas");
                        require(cloud.targetCount()>((Number)checks.get("initial_particle_target")).intValue() && cloud.particles().size()==cloud.targetCount(),"larger excavated volume increases the actual client population");
                        checks.put("completed_particle_target",cloud.targetCount());
                        int[] path=board().getIntArray("path");
                        require(cloud.targetCount()==45 && cloud.lastPairChecks()==0,"completed flow uses halved population and no random collision solver");
                        require(cloud.particles().stream().allMatch(p -> onAirflowPath(p,path)),"all completed particles follow the verified fixed route");
                        require(cloud.particles().stream().anyMatch(p -> p.heated) && cloud.particles().stream().anyMatch(p -> !p.heated),"fixed route preserves cold inlet and heated chimney particles");
                        checks.put("completed_fixed_path",true);
                        firstParticleX=cloud.particles().get(0).x;firstParticleY=cloud.particles().get(0).y;
                        require(Arrays.stream(path).anyMatch(c -> com.teammoeg.frostedresearch.knowledge.game.AirflowGame.terrain(c) == 3), "verified wind route crosses the charcoal bed");
                        checks.put("actual_ui_excavation_strokes", strokes); shot("04-airflow-won"); next();
                    } else { digNext(); ticks = 0; }
                }
                case 8 -> {
                    if (ticks < 25) return; require(current().stage().id().equals("airflow"), "win does not auto-advance");
                    var cloud=(com.teammoeg.frostedresearch.knowledge.game.AirflowParticles)read(desk.getAirflowPanel(),"gas");
                    require(cloud.particles().stream().allMatch(p -> onAirflowPath(p,board().getIntArray("path"))),"gas continues following the route after completion");
                    require(cloud.particles().get(0).x!=firstParticleX || cloud.particles().get(0).y!=firstParticleY,"completed gas visibly advances along the route");
                    checks.put("completed_fixed_path_moving",true);
                    server(() -> require(!allowed(BLOOMERY) && !allowed(TUYERE), "production recipes stay locked until finalization"));
                    click("research.airflow_back"); next();
                }
                case 9 -> { if (ticks < 15) return;
                    if (DESK_ONLY) {
                        require(desk.getAirflowPanel() == null && desk.getKnowledgeLayer() == layer && (Boolean) read(layer,"projectDetails"), "back button returns to same details after winning");
                        require(current().stage().id().equals("airflow") && current().stage().ready(), "server win recorded without auto advance");
                        checks.put("desk_only",true); checks.put("esc_and_button_return",true);
                        shot("05-returned-to-project-tasks"); finish(null); return;
                    }
                    checkStageText();
                    if (!readingShots("05-airflow-ready-to-finalize")) return;
                    click("research.complete"); next();
                }
                case 10 -> {
                    if (ticks < 20 || !current().status().equals("completed")) return;
                    shot("06-airflow-finalized");
                    server(() -> {
                        require(allowed(BLOOMERY) && allowed(TUYERE), "final Design unlocks both production recipes");
                        require(!service().isActive(KnowledgeKey.result(id("the_winter_rescue:effective_airflow"))),
                                "the wind path drawing alone does not grant effective airflow");
                        checks.put("final_two_recipes_allowed", true);
                    });
                    next();
                }
                case 11 -> {
                    server(() -> { var team = CTeamDataManager.get(player()); team.getData(FRSpecialDataTypes.RESEARCH_DATA).getData("iron").setFinished(true); LegacyResearchBridge.reconcile(team, service()); TeamResearchService.send(player(), team); }); next();
                }
                case 12 -> {
                    if (ticks < 20 || !project().startStatus().equals("LEGACY_COMPLETED")) return; openProject(); next();
                }
                case 13 -> {
                    if (ticks < 15) return; var method = KnowledgeLayer.class.getDeclaredMethod("researchState", KnowledgeJournalData.Project.class); method.setAccessible(true);
                    String status = ((Component) method.invoke(layer, project())).getString(); translated(status); require(status.equals("旧研究承接完成"), "Chinese legacy list status");
                    var lines = paragraphs(); lines.forEach(M4ClientValidation::translated); require(lines.contains(status), "Chinese legacy explanation page");
                    checks.put("legacy_status_text", status); checks.put("legacy_reading", lines); shot("13-chinese-legacy-completion");
                    desk.showTechTree(); var workspace = (ResearchWorkspaceState) read(desk, "workspaceState"); workspace.selectResearch("iron"); workspace.setProjectWorkspaceOpen(true); desk.refresh(); next();
                }
                case 14 -> { if (ticks < 20) return; shot("14-old-iron-entry"); LegacyResearchClient.open("iron"); layer = desk.getKnowledgeLayer(); require(PROJECT.toString().equals(read(layer, "focusedProject")), "old iron navigation"); next(); }
                case 15 -> { if (ticks < 15) return; shot("15-legacy-navigation"); finish(null); }
            }
        } catch (Throwable error) { finish(error); }
    }
    private static void finish(Throwable error) {
        if (finished) return; finished = true; var mc = Minecraft.getInstance();
        try {
            Files.createDirectories(OUT); checks.put("status", error == null ? "passed" : "failed"); checks.put("phase", phase);
            if (error != null) {
                Throwable root = error; while (root.getCause() != null) root = root.getCause(); checks.put("failure", root.toString());
                if (desk != null && desk.getAirflowPanel() != null) {
                    checks.put("last_dug_count", board().getIntArray("dug").length);
                    checks.put("last_won", board().getBoolean("won"));
                    checks.put("pending_strokes", ((java.util.Collection<?>)read(desk.getAirflowPanel(),"pending")).size());
                    shot("failed");
                }
            }
            checks.put("mode", "formal-loaded-pack");
            checks.put("input", "UI callbacks and real airflow and research C2S with fixture knowledge");

            synchronized (checks) { Files.writeString(OUT.resolve("result.json"), new GsonBuilder().setPrettyPrinting().create().toJson(checks)); }
            if (error == null) FRMain.LOGGER.info("M4_CLIENT_PASSED {}", OUT); else FRMain.LOGGER.error("M4_CLIENT_FAILED phase=" + phase, error);
        } catch (Exception logging) { FRMain.LOGGER.error("M4 client result", logging); }
        finally {
            if (captured) { mc.options.guiScale().set(originalScale); mc.options.framerateLimit().set(originalFps); mc.options.pauseOnLostFocus = originalPause; mc.options.languageCode = originalLanguage; mc.getLanguageManager().setSelected(originalLanguage); }
            mc.stop();
        }
    }
}
