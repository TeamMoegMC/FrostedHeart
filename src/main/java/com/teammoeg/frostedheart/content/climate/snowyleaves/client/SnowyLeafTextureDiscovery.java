/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.climate.snowyleaves.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.snowyleaves.SnowyLeaves;
import com.teammoeg.frostedheart.content.climate.snowyleaves.texture.SnowyLeafSpriteIds;
import java.io.Reader;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Discovers block atlas leaf texture IDs referenced by registered {@link LeavesBlock} blockstates and models.
 */
@OnlyIn(Dist.CLIENT)
public final class SnowyLeafTextureDiscovery {
    private SnowyLeafTextureDiscovery() {
    }

    /**
     * Scans all registered snowable {@link LeavesBlock} definitions and resolves their concrete texture sprite IDs.
     */
    public static Set<ResourceLocation> discoverLeafTextures(ResourceManager resourceManager) {
        Set<ResourceLocation> discoveredTextures = new TreeSet<>(Comparator.comparing(ResourceLocation::toString));
        Set<ResourceLocation> rootModels = new HashSet<>();

        for (Map.Entry<net.minecraft.resources.ResourceKey<Block>, Block> entry : ForgeRegistries.BLOCKS.getEntries()) {
            Block block = entry.getValue();
            if (!(block instanceof LeavesBlock)) {
                continue;
            }
            if (!SnowyLeaves.isSnowableLeaf(block.defaultBlockState())) {
                continue;
            }
            ResourceLocation blockId = entry.getKey().location();
            collectModelsFromBlockstate(resourceManager, blockId, rootModels);
        }

        Map<ResourceLocation, Optional<JsonObject>> modelCache = new HashMap<>();
        Set<ResourceLocation> visitedModels = new HashSet<>();
        for (ResourceLocation modelId : rootModels) {
            collectTexturesFromModel(resourceManager, modelId, modelCache, visitedModels, discoveredTextures);
        }

        return discoveredTextures;
    }

    private static void collectModelsFromBlockstate(
            ResourceManager resourceManager,
            ResourceLocation blockId,
            Set<ResourceLocation> modelIds
    ) {
        ResourceLocation blockstatePath = ModelBakery.BLOCKSTATE_LISTER.idToFile(blockId);
        Optional<Resource> resource = resourceManager.getResource(blockstatePath);
        if (resource.isEmpty()) {
            return;
        }

        try (Reader reader = resource.get().openAsReader()) {
            JsonObject root = GsonHelper.parse(reader);
            if (root.has("variants") && root.get("variants").isJsonObject()) {
                JsonObject variants = root.getAsJsonObject("variants");
                for (Map.Entry<String, JsonElement> variantEntry : variants.entrySet()) {
                    extractVariantModels(variantEntry.getValue(), modelIds);
                }
            }
            if (root.has("multipart") && root.get("multipart").isJsonArray()) {
                JsonArray parts = root.getAsJsonArray("multipart");
                for (JsonElement partElement : parts) {
                    if (partElement.isJsonObject()) {
                        JsonObject partObject = partElement.getAsJsonObject();
                        if (partObject.has("apply")) {
                            extractVariantModels(partObject.get("apply"), modelIds);
                        }
                    }
                }
            }
        } catch (Exception exception) {
            FHMain.LOGGER.warn("Failed to inspect leaf blockstate {} for snowy leaf sprites", blockstatePath, exception);
        }
    }

    private static void extractVariantModels(JsonElement element, Set<ResourceLocation> modelIds) {
        if (element.isJsonObject()) {
            extractSingleModel(element.getAsJsonObject(), modelIds);
        } else if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (JsonElement item : array) {
                if (item.isJsonObject()) {
                    extractSingleModel(item.getAsJsonObject(), modelIds);
                }
            }
        }
    }

    private static void extractSingleModel(JsonObject variantObject, Set<ResourceLocation> modelIds) {
        if (!variantObject.has("model")) {
            return;
        }
        JsonElement modelElement = variantObject.get("model");
        if (!modelElement.isJsonPrimitive() || !modelElement.getAsJsonPrimitive().isString()) {
            return;
        }
        ResourceLocation modelId = ResourceLocation.tryParse(modelElement.getAsString());
        if (modelId != null) {
            modelIds.add(modelId);
        }
    }

    private static void collectTexturesFromModel(
            ResourceManager resourceManager,
            ResourceLocation modelId,
            Map<ResourceLocation, Optional<JsonObject>> modelCache,
            Set<ResourceLocation> visitedModels,
            Set<ResourceLocation> discoveredTextures
    ) {
        if (!visitedModels.add(modelId)) {
            return;
        }
        Optional<JsonObject> modelJson = loadModelJson(resourceManager, modelId, modelCache);
        if (modelJson.isEmpty()) {
            return;
        }
        collectTexturesFromModelObject(
                resourceManager,
                modelJson.get(),
                modelCache,
                visitedModels,
                discoveredTextures
        );
    }

    private static void collectTexturesFromModelObject(
            ResourceManager resourceManager,
            JsonObject modelObject,
            Map<ResourceLocation, Optional<JsonObject>> modelCache,
            Set<ResourceLocation> visitedModels,
            Set<ResourceLocation> discoveredTextures
    ) {
        if (modelObject.has("textures") && modelObject.get("textures").isJsonObject()) {
            JsonObject textures = modelObject.getAsJsonObject("textures");
            for (Map.Entry<String, JsonElement> textureEntry : textures.entrySet()) {
                JsonElement value = textureEntry.getValue();
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
                    continue;
                }
                String textureString = value.getAsString();
                if (textureString.isEmpty() || textureString.charAt(0) == '#') {
                    continue;
                }
                ResourceLocation textureId = ResourceLocation.tryParse(textureString);
                if (textureId != null
                        && !SnowyLeafSpriteIds.isGeneratedSprite(textureId)
                        && !MissingTextureAtlasSprite.getLocation().equals(textureId)) {
                    discoveredTextures.add(textureId);
                }
            }
        }

        if (modelObject.has("parent")) {
            JsonElement parentElement = modelObject.get("parent");
            if (parentElement.isJsonPrimitive() && parentElement.getAsJsonPrimitive().isString()) {
                ResourceLocation parentId = ResourceLocation.tryParse(parentElement.getAsString());
                if (parentId != null) {
                    collectTexturesFromModel(resourceManager, parentId, modelCache, visitedModels, discoveredTextures);
                }
            }
        }

        if (modelObject.has("children") && modelObject.get("children").isJsonObject()) {
            JsonObject children = modelObject.getAsJsonObject("children");
            for (Map.Entry<String, JsonElement> childEntry : children.entrySet()) {
                if (childEntry.getValue().isJsonObject()) {
                    collectTexturesFromModelObject(
                            resourceManager,
                            childEntry.getValue().getAsJsonObject(),
                            modelCache,
                            visitedModels,
                            discoveredTextures
                    );
                }
            }
        }
    }

    private static Optional<JsonObject> loadModelJson(
            ResourceManager resourceManager,
            ResourceLocation modelId,
            Map<ResourceLocation, Optional<JsonObject>> modelCache
    ) {
        Optional<JsonObject> cached = modelCache.get(modelId);
        if (cached != null) {
            return cached;
        }

        ResourceLocation modelPath = ModelBakery.MODEL_LISTER.idToFile(modelId);
        Optional<Resource> resource = resourceManager.getResource(modelPath);
        if (resource.isEmpty()) {
            modelCache.put(modelId, Optional.empty());
            return Optional.empty();
        }

        try (Reader reader = resource.get().openAsReader()) {
            Optional<JsonObject> parsed = Optional.of(GsonHelper.parse(reader));
            modelCache.put(modelId, parsed);
            return parsed;
        } catch (Exception exception) {
            FHMain.LOGGER.warn("Failed to parse leaf model {} for snowy leaf sprites", modelPath, exception);
            modelCache.put(modelId, Optional.empty());
            return Optional.empty();
        }
    }
}
