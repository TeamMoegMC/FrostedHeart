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

package com.teammoeg.frostedheart.content.research;

import com.teammoeg.chorda.dataholders.team.AbstractTeam;
import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.dataholders.team.TeamsAPI;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedresearch.knowledge.KnowledgeEditMode;
import com.teammoeg.frostedresearch.knowledge.KnowledgeInfoLocks;
import com.teammoeg.frostedresearch.knowledge.KnowledgeProjection;
import com.teammoeg.frostedresearch.knowledge.TechnologyAccessResolver;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;

/**
 * 知识 {@code Finding#views} 驱动的玩法信息视野解析中心（服务端/双端安全纯逻辑）：
 * <ul>
 *   <li>天气预报天数（声明基础视野 {@code days_1} 时未掌握不显示，否则默认 1 天 → {@code days_3} 3 天 → {@code days_5} 5 天）；</li>
 *   <li>作物耐寒与温区透视（支持通配、方块标签系列、单方块视图）；</li>
 *   <li>食物精确营养占比与城镇住宅营养诊断/菜单推荐（{@code frostedheart:food_nutrition}）；</li>
 *   <li>红外热成像扫描半径（默认 8 → 16 → 32 → 64 格，可通过服务端配置调整）；</li>
 *   <li>能否听懂难民和村民的话（{@code frostedheart:refugee_language}）。</li>
 * </ul>
 * 所有视野家族均遵守「未声明保持原样」准则：若当前启用的 {@code Finding} 中未声明某视野家族（或未声明匹配该作物的视图），保持原有无限制表现。
 */
public final class KnowledgeViews {
    public static final String NAMESPACE = FHMain.MODID;

    public static final String WEATHER_FORECAST_PREFIX = "weather_forecast/";
    public static final String WEATHER_FORECAST_DAYS_PREFIX = WEATHER_FORECAST_PREFIX + "days_";
    /** 基础预报（替代旧 {@code has_forecast}）：一旦有启用的 Finding 声明它，未掌握时完全不显示预报。 */
    public static final ResourceLocation WEATHER_FORECAST_DAYS_1 = new ResourceLocation(NAMESPACE, "weather_forecast/days_1");
    public static final ResourceLocation WEATHER_FORECAST_DAYS_3 = new ResourceLocation(NAMESPACE, "weather_forecast/days_3");
    public static final ResourceLocation WEATHER_FORECAST_DAYS_5 = new ResourceLocation(NAMESPACE, "weather_forecast/days_5");
    public static final int DEFAULT_FORECAST_DAYS = 1;
    public static final int TIER_1_FORECAST_DAYS = 3;
    public static final int MAX_FORECAST_DAYS = 5;
    /** 每个预报日对应的前瞻小时数，与 HUD 每天 8 帧、每帧 3 小时一致。 / Lookahead hours per forecast day (8 HUD frames of 3 h). */
    public static final int HOURS_PER_FORECAST_DAY = 24;

    public static final ResourceLocation CROP_TEMPERATURE_ALL = new ResourceLocation(NAMESPACE, "crop_temperature");
    public static final String CROP_TEMPERATURE_TAG_PREFIX = "crop_temperature/tag/";
    public static final String CROP_TEMPERATURE_BLOCK_PREFIX = "crop_temperature/block/";

    public static final ResourceLocation FOOD_NUTRITION = new ResourceLocation(NAMESPACE, "food_nutrition");

    /** Understanding what refugees and villagers say; without it they do not trade. */
    public static final ResourceLocation REFUGEE_LANGUAGE = new ResourceLocation(NAMESPACE, "refugee_language");

    public static final String INFRARED_PREFIX = "infrared_view/";
    public static final ResourceLocation INFRARED_TIER_1 = new ResourceLocation(NAMESPACE, "infrared_view/tier_1");
    public static final ResourceLocation INFRARED_TIER_2 = new ResourceLocation(NAMESPACE, "infrared_view/tier_2");
    public static final ResourceLocation INFRARED_TIER_3 = new ResourceLocation(NAMESPACE, "infrared_view/tier_3");
    public static final int DEFAULT_INFRARED_TIER_0 = 8;
    public static final int DEFAULT_INFRARED_TIER_1 = 16;
    public static final int DEFAULT_INFRARED_TIER_2 = 32;
    public static final int DEFAULT_INFRARED_TIER_3 = 64;
    public static final int MAX_INFRARED_RADIUS = 64;

    private KnowledgeViews() {
    }

    /** Builds a block-tag crop temperature view ID: {@code frostedheart:crop_temperature/tag/<ns>/<path>}. */
    public static ResourceLocation cropTemperatureTagView(ResourceLocation tagId) {
        return new ResourceLocation(NAMESPACE, CROP_TEMPERATURE_TAG_PREFIX + tagId.getNamespace() + "/" + tagId.getPath());
    }

    /** Builds a single-block crop temperature view ID: {@code frostedheart:crop_temperature/block/<ns>/<path>}. */
    public static ResourceLocation cropTemperatureBlockView(ResourceLocation blockId) {
        return new ResourceLocation(NAMESPACE, CROP_TEMPERATURE_BLOCK_PREFIX + blockId.getNamespace() + "/" + blockId.getPath());
    }

    // ------------------------------------------------------------------ pure projection queries

    /**
     * 按队伍知识解析可见预报天数 {@code [0, 5]}：未声明任何 {@code weather_forecast/*} 视野或绕过信息锁时为 5 天；
     * 受管时取已掌握 {@code days_N} 的最大值，一个都没有时，若基础视野 {@code days_1} 受管则为 0（不显示预报），否则为 1 天。
     * <p>
     * Resolves visible weather forecast days in {@code [0, 5]}.
     * Returns {@value #MAX_FORECAST_DAYS} when bypassed or when no {@code frostedheart:weather_forecast/*} view is managed.
     * Otherwise returns the largest acquired {@code days_N}; with none acquired, 0 (no forecast at all) when an enabled
     * Finding declares the base {@code days_1} view, else {@value #DEFAULT_FORECAST_DAYS}.
     */
    public static int visibleForecastDays(KnowledgeProjection projection, boolean bypass) {
        if (bypass || projection == null || !projection.hasAnyManagedView(NAMESPACE, WEATHER_FORECAST_PREFIX)) {
            return MAX_FORECAST_DAYS;
        }
        int best = projection.isViewManaged(WEATHER_FORECAST_DAYS_1) ? 0 : DEFAULT_FORECAST_DAYS;
        for (ResourceLocation view : projection.acquiredViews()) {
            if (!NAMESPACE.equals(view.getNamespace())) continue;
            String path = view.getPath();
            if (!path.startsWith(WEATHER_FORECAST_DAYS_PREFIX)) continue;
            int parsed = parsePositiveInt(path.substring(WEATHER_FORECAST_DAYS_PREFIX.length()));
            if (parsed > 0) {
                best = Math.max(best, Mth.clamp(parsed, DEFAULT_FORECAST_DAYS, MAX_FORECAST_DAYS));
            }
        }
        return best;
    }

    /**
     * 叠加服务端预报开关：{@code forceEnableTemperatureForecast} 无视剧情进度至少给 1 天（研究档位照常生效），
     * {@code enablesTemperatureForecast=false} 时完全关闭。
     * <p>
     * Applies the server forecast switches to knowledge-resolved days: forcing keeps at least one day regardless of story
     * progress (research tiers still apply), and a disabled forecast shows nothing.
     */
    public static int applyForecastConfig(int knowledgeDays, boolean enabled, boolean forced) {
        if (forced) return Math.max(DEFAULT_FORECAST_DAYS, knowledgeDays);
        return enabled ? knowledgeDays : 0;
    }

    /** {@link #applyForecastConfig(int, boolean, boolean)} with the loaded server config (unchanged before it loads). */
    public static int applyForecastConfig(int knowledgeDays) {
        if (!FHConfig.SERVER_CONFIG.isLoaded()) return knowledgeDays;
        FHConfig.Server.WeatherForecast cfg = FHConfig.SERVER.WEATHER_FORECAST;
        return applyForecastConfig(knowledgeDays, cfg.enablesTemperatureForecast.get(), cfg.forceEnableTemperatureForecast.get());
    }

    /**
     * Resolves whether exact temperature bands for {@code block} are unlocked.
     * Unmanaged crops (no enabled Finding declaring wildcard or matching tag/block view) stay unlocked.
     */
    public static boolean isCropTemperatureUnlocked(@Nullable Block block, KnowledgeProjection projection, boolean bypass) {
        if (bypass || block == null || projection == null || projection.managedViews().isEmpty()) {
            return true;
        }
        if (projection.hasView(CROP_TEMPERATURE_ALL)) return true;
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(block);
        for (ResourceLocation view : projection.acquiredViews()) {
            if (matchesCropView(view, block, blockId)) return true;
        }
        if (projection.isViewManaged(CROP_TEMPERATURE_ALL)) return false;
        for (ResourceLocation view : projection.managedViews()) {
            if (matchesCropView(view, block, blockId)) return false;
        }
        return true;
    }

    /**
     * Resolves whether exact food nutrition percentages and house nutrition diagnosis/menu recommendations are unlocked.
     */
    public static boolean isFoodNutritionUnlocked(KnowledgeProjection projection, boolean bypass) {
        return bypass || projection == null || projection.isViewAllowed(FOOD_NUTRITION);
    }

    /**
     * Resolves effective infrared scan radius in blocks using configured tier radii (default {@code 8 / 16 / 32 / 64}).
     * Returns tier 3 radius when bypassed or when no {@code frostedheart:infrared_view/*} view is managed.
     */
    public static int infraredScanRadius(KnowledgeProjection projection, boolean bypass) {
        if (FHConfig.SERVER_CONFIG.isLoaded()) {
            FHConfig.Server.InfraredView cfg = FHConfig.SERVER.INFRARED_VIEW;
            return infraredScanRadius(projection, bypass,
                    cfg.tier0RadiusBlocks.get(),
                    cfg.tier1RadiusBlocks.get(),
                    cfg.tier2RadiusBlocks.get(),
                    cfg.tier3RadiusBlocks.get());
        }
        return infraredScanRadius(projection, bypass,
                DEFAULT_INFRARED_TIER_0, DEFAULT_INFRARED_TIER_1, DEFAULT_INFRARED_TIER_2, DEFAULT_INFRARED_TIER_3);
    }

    /** Pure tier-radius resolver with explicit tier values (monotonically clamped to {@code [1, 64]}). */
    public static int infraredScanRadius(KnowledgeProjection projection, boolean bypass,
                                         int tier0, int tier1, int tier2, int tier3) {
        int r0 = Mth.clamp(tier0, 1, MAX_INFRARED_RADIUS);
        int r1 = Math.max(r0, Mth.clamp(tier1, 1, MAX_INFRARED_RADIUS));
        int r2 = Math.max(r1, Mth.clamp(tier2, 1, MAX_INFRARED_RADIUS));
        int r3 = Math.max(r2, Mth.clamp(tier3, 1, MAX_INFRARED_RADIUS));
        if (bypass || projection == null || !projection.hasAnyManagedView(NAMESPACE, INFRARED_PREFIX)) {
            return r3;
        }
        if (projection.hasView(INFRARED_TIER_3)) return r3;
        if (projection.hasView(INFRARED_TIER_2)) return r2;
        if (projection.hasView(INFRARED_TIER_1)) return r1;
        return r0;
    }

    // ------------------------------------------------------------------ server & dist-safe player helpers

    public static int visibleForecastDays(ServerPlayer player) {
        return visibleForecastDays(serverProjection(player), KnowledgeInfoLocks.bypassesServer(player));
    }

    /** Forecast days the player actually gets: knowledge tiers plus the server switches; 0 means no forecast. */
    public static int forecastDays(ServerPlayer player) {
        return applyForecastConfig(visibleForecastDays(player));
    }

    public static boolean isCropTemperatureUnlocked(@Nullable Block block, ServerPlayer player) {
        return isCropTemperatureUnlocked(block, serverProjection(player), KnowledgeInfoLocks.bypassesServer(player));
    }

    public static boolean isFoodNutritionUnlocked(ServerPlayer player) {
        return isFoodNutritionUnlocked(serverProjection(player), KnowledgeInfoLocks.bypassesServer(player));
    }

    public static int infraredScanRadius(ServerPlayer player) {
        return infraredScanRadius(serverProjection(player), KnowledgeInfoLocks.bypassesServer(player));
    }

    /**
     * Whether the player's team understands refugees and villagers. Creative mode does not help here: this is about what
     * the others say, not about information hidden from the player.
     */
    public static boolean speaksRefugeeLanguage(ServerPlayer player) {
        return serverProjection(player).isViewAllowed(REFUGEE_LANGUAGE);
    }

    /** Dist-safe query usable from common tooltip/UI code on both logical server and client. */
    public static boolean isCropTemperatureUnlocked(@Nullable Block block, @Nullable Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            return isCropTemperatureUnlocked(block, serverPlayer);
        }
        Boolean client = DistExecutor.unsafeCallWhenOn(Dist.CLIENT,
                () -> () -> ClientKnowledgeViews.isCropTemperatureUnlocked(block, player));
        return client == null || client;
    }

    /** Dist-safe query usable from common tooltip/UI code on both logical server and client. */
    public static boolean isFoodNutritionUnlocked(@Nullable Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            return isFoodNutritionUnlocked(serverPlayer);
        }
        Boolean client = DistExecutor.unsafeCallWhenOn(Dist.CLIENT,
                () -> () -> ClientKnowledgeViews.isFoodNutritionUnlocked(player));
        return client == null || client;
    }

    private static KnowledgeProjection serverProjection(ServerPlayer player) {
        if (KnowledgeEditMode.active(player)) return KnowledgeProjection.EMPTY;
        AbstractTeam team = TeamsAPI.getAPI().getTeamByPlayer(player);
        if (team == null) return TechnologyAccessResolver.projectKnowledge((java.util.UUID) null);
        TeamDataHolder holder = CTeamDataManager.INSTANCE.get(team);
        return holder == null
                ? TechnologyAccessResolver.projectKnowledge((java.util.UUID) null)
                : TechnologyAccessResolver.projectKnowledge(holder);
    }

    // ------------------------------------------------------------------ internal matching helpers

    private static boolean matchesCropView(ResourceLocation view, Block block, @Nullable ResourceLocation blockId) {
        if (!NAMESPACE.equals(view.getNamespace())) return false;
        String path = view.getPath();
        if (path.startsWith(CROP_TEMPERATURE_BLOCK_PREFIX)) {
            ResourceLocation target = parseTargetId(path.substring(CROP_TEMPERATURE_BLOCK_PREFIX.length()));
            return target != null && target.equals(blockId);
        }
        if (path.startsWith(CROP_TEMPERATURE_TAG_PREFIX)) {
            ResourceLocation tagId = parseTargetId(path.substring(CROP_TEMPERATURE_TAG_PREFIX.length()));
            if (tagId == null) return false;
            return block.builtInRegistryHolder().is(TagKey.create(Registries.BLOCK, tagId));
        }
        return false;
    }

    @Nullable
    private static ResourceLocation parseTargetId(String encoded) {
        int slash = encoded.indexOf('/');
        if (slash <= 0 || slash >= encoded.length() - 1) return null;
        return ResourceLocation.tryBuild(encoded.substring(0, slash), encoded.substring(slash + 1));
    }

    private static int parsePositiveInt(String text) {
        if (text.isEmpty()) return -1;
        int value = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') return -1;
            value = value * 10 + (c - '0');
            if (value > 1000) return 1000;
        }
        return value;
    }
}
