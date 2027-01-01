package com.teammoeg.frostedheart.content.scenario.npc;

import com.teammoeg.frostedheart.FHMain;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Only the winning resource for an ID is compiled. Existing scenes retain their original generation. */
public final class NpcActionRegistry extends SimplePreparableReloadListener<Map<String, NpcAction>> {
    public static final String DIRECTORY = "scenario/npc_actions";
    private static final FileToIdConverter FILES = FileToIdConverter.json(DIRECTORY);
    private static volatile Map<String, NpcAction> actions = Map.of();

    /** Take this reference once when opening a stage, including stages that start before a reload. */
    public static Map<String, NpcAction> snapshot() { return actions; }

    @Override
    protected Map<String, NpcAction> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Map<String, NpcAction> result = new HashMap<>();
        FILES.listMatchingResources(resources).forEach((file, resource) -> {
            String id = FILES.fileToId(file).toString();
            try (var reader = resource.openAsReader()) {
                NpcAction action = NpcAction.parse(GsonHelper.parse(reader));
                for (var event : action.events()) {
                    if (!ForgeRegistries.SOUND_EVENTS.containsKey(new ResourceLocation(event.sound())))
                        throw new IllegalArgumentException("events.sound: unregistered sound " + event.sound());
                }
                result.put(id, action);
            } catch (IOException | RuntimeException ex) {
                FHMain.LOGGER.error("Invalid NPC action {} in {} ({}) – {}", id, resource.sourcePackId(), file, ex.getMessage());
            }
        });
        return Map.copyOf(result);
    }

    @Override
    protected void apply(Map<String, NpcAction> next, ResourceManager resources, ProfilerFiller profiler) {
        actions = next;
    }
}
