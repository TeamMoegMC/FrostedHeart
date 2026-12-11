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

package com.teammoeg.frostedheart.bootstrap.client;

import com.lowdragmc.lowdraglib.client.shader.Shaders;
import com.lowdragmc.lowdraglib.client.shader.management.Shader;
import com.lowdragmc.lowdraglib.client.shader.management.ShaderProgram;
import com.teammoeg.frostedheart.FHMain;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GL43;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.stream.Collectors;

@OnlyIn(Dist.CLIENT)
public class FHShaders extends Shaders {
    private static Shader INFRARED_VIEW;
    public static class RegionShaders{
	    private final Shader fs;
	    private final Shader vs;
	    private RegionShaders(Shader fs, Shader vs) {
			super();
			this.fs = fs;
			this.vs = vs;
		}
	    public void attachShader(ShaderProgram program) {
	    	fs.attachShader(program);
	    	vs.attachShader(program);
	    }

	    public void deleteShader() {
	        fs.deleteShader();
	        vs.deleteShader();
	    }

    }
    private static RegionShaders REGION;
    private static Shader CALCULATED_SKY;
    private static Shader CLOUD_MARCH;
    private static boolean cloudMarchUnloadOnReload;
    private static Shader CLOUD_MOON_VERTEX;
    private static Shader CLOUD_MOON_FRAGMENT;
    private static boolean cloudMoonUnloadOnReload;
    private static Shader CLOUD_STARS_VERTEX;
    private static Shader CLOUD_STARS_FRAGMENT;
    private static boolean cloudStarsUnloadOnReload;
    private static Shader CLOUD_VISIBILITY_VERTEX;
    private static Shader CLOUD_VISIBILITY_FRAGMENT;
    private static boolean cloudVisibilityUnloadOnReload;
    private static Shader LIGHT_PILLARS_VERTEX;
    private static Shader LIGHT_PILLARS_FRAGMENT;
    private static Shader LIGHT_PILLAR_CELLS_VERTEX;
    private static Shader LIGHT_PILLAR_CELLS_FRAGMENT;
    private static Shader LIGHT_PILLARS_COMPOSITE;
    /**
     * The defines that light_pillars.glsl is compiled with for each stage, in the order of loadLightPillars.
     */
    private static final String[] LIGHT_PILLAR_DEFINES = {"#define VERTEX_SHADER\n", "#define FRAGMENT_SHADER\n",
            "#define VERTEX_SHADER\n#define CELL_ATLAS\n", "#define FRAGMENT_SHADER\n#define CELL_ATLAS\n"};
    private static boolean lightPillarsUnloadOnReload;
    private static Shader DIAMOND_DUST_VERTEX;
    private static Shader DIAMOND_DUST_FRAGMENT;
    private static boolean diamondDustUnloadOnReload;
    private static Shader WEATHER_FOG_SHARE;
    private static boolean weatherFogShareUnloadOnReload;
    private static Shader WEATHER_FOG_INJECT;
    private static boolean weatherFogInjectUnloadOnReload;
    private static Shader WEATHER_FOG_INTEGRATE;
    private static boolean weatherFogIntegrateUnloadOnReload;
    private static Shader WEATHER_FOG_COMPOSITE;
    private static boolean weatherFogCompositeUnloadOnReload;
    private static Shader WEATHER_FOG_COMPOSITE_DEBUG;
    private static boolean weatherFogCompositeDebugUnloadOnReload;
    private static Shader WEATHER_FOG_TRANSLUCENT_COMPOSITE;
    private static boolean weatherFogTranslucentCompositeUnloadOnReload;
    private static Shader WEATHER_FOG_DEPTH_COPY;
    private static boolean weatherFogDepthCopyUnloadOnReload;
    private static Shader WEATHER_FOG_LAMP;
    private static boolean weatherFogLampUnloadOnReload;
    private static ComputeShader WEATHER_FOG_LAMP_FROXELS_COMPUTE;
    private static boolean weatherFogLampFroxelsComputeUnloadOnReload;
    private static Shader WEATHER_FOG_LAMP_FROXELS_FRAGMENT;
    private static boolean weatherFogLampFroxelsFragmentUnloadOnReload;
    private static Shader SNOW_FLAKE_UPDATE;
    private static boolean snowFlakeUpdateUnloadOnReload;
    private static Shader SNOW_FLAKE_LOOK;
    private static boolean snowFlakeLookUnloadOnReload;
    private static Shader SNOW_FLAKES_VERTEX;
    private static int SNOW_FLAKES_GEOMETRY;
    private static Shader SNOW_FLAKES_FRAGMENT;
    private static boolean snowFlakesUnloadOnReload;
    private static Shader SNOW_FLAKES_COMPACT_VERTEX;
    private static int SNOW_FLAKES_COMPACT_GEOMETRY;
    private static boolean snowFlakesCompactUnloadOnReload;
    private static Shader SNOW_FAR_CULL_VERTEX;
    private static int SNOW_FAR_CULL_GEOMETRY;
    private static boolean snowFarCullUnloadOnReload;
    private static Shader SNOW_FAR_GENERATE_VERTEX;
    private static int SNOW_FAR_GENERATE_GEOMETRY;
    private static Shader SNOW_FAR_GENERATE_FRAGMENT;
    private static boolean snowFarGenerateUnloadOnReload;
    private static Shader SNOW_FAR_COMPACT_VERTEX;
    private static int SNOW_FAR_COMPACT_GEOMETRY;
    private static boolean snowFarCompactUnloadOnReload;
    private static Shader SNOW_FAR_DRAW_VERTEX;
    private static int SNOW_FAR_DRAW_GEOMETRY;
    private static Shader SNOW_FAR_DRAW_FRAGMENT;
    private static boolean snowFarDrawUnloadOnReload;
    private static ComputeShader SNOW_FAR_COMPUTE_CULL;
    private static boolean snowFarComputeCullUnloadOnReload;
    private static ComputeShader SNOW_FAR_COMPUTE_GENERATE;
    private static boolean snowFarComputeGenerateUnloadOnReload;
    private static Shader SNOW_FAR_DRAW_DOT_VERTEX;
    private static Shader SNOW_FAR_DRAW_DOT_FRAGMENT;
    private static Shader SNOW_FAR_DRAW_DOT_BEHIND_VERTEX;
    private static Shader SNOW_FAR_DRAW_DOT_BEHIND_FRAGMENT;
    private static boolean snowFarDrawDotUnloadOnReload;
    private static Shader SNOW_FAR_DRAW_SHAPE_VERTEX;
    private static Shader SNOW_FAR_DRAW_SHAPE_FRAGMENT;
    private static Shader SNOW_FAR_DRAW_SHAPE_BEHIND_VERTEX;
    private static Shader SNOW_FAR_DRAW_SHAPE_BEHIND_FRAGMENT;
    private static boolean snowFarDrawShapeUnloadOnReload;
    private static final String[] SNOW_FAR_DRAW_DOT_DEFINES = {
            "#define VERTEX_SHADER\n",
            "#define FRAGMENT_SHADER\n",
            "#define VERTEX_SHADER\n#define CLIP_TRANSLUCENT\n",
            "#define FRAGMENT_SHADER\n#define CLIP_TRANSLUCENT\n"
    };
    private static final String[] SNOW_FAR_DRAW_SHAPE_DEFINES = {
            "#define VERTEX_SHADER\n#define SHAPED_FLAKE\n",
            "#define FRAGMENT_SHADER\n#define SHAPED_FLAKE\n",
            "#define VERTEX_SHADER\n#define SHAPED_FLAKE\n#define CLIP_TRANSLUCENT\n",
            "#define FRAGMENT_SHADER\n#define SHAPED_FLAKE\n#define CLIP_TRANSLUCENT\n"
    };
    private static ComputeShader SNOW_NEAR_COMPUTE_UPDATE;
    private static boolean snowNearComputeUpdateUnloadOnReload;
    private static ComputeShader SNOW_NEAR_COMPUTE_LOOK;
    private static boolean snowNearComputeLookUnloadOnReload;
    private static Shader SNOW_NEAR_DRAW_DOT_VERTEX;
    private static Shader SNOW_NEAR_DRAW_DOT_FRAGMENT;
    private static Shader SNOW_NEAR_DRAW_DOT_BEHIND_VERTEX;
    private static Shader SNOW_NEAR_DRAW_DOT_BEHIND_FRAGMENT;
    private static boolean snowNearDrawDotUnloadOnReload;
    private static Shader SNOW_NEAR_DRAW_SHAPE_VERTEX;
    private static Shader SNOW_NEAR_DRAW_SHAPE_FRAGMENT;
    private static Shader SNOW_NEAR_DRAW_SHAPE_BEHIND_VERTEX;
    private static Shader SNOW_NEAR_DRAW_SHAPE_BEHIND_FRAGMENT;
    private static boolean snowNearDrawShapeUnloadOnReload;
    private static Shader SNOW_NEAR_DRAW_SPLAT_VERTEX;
    private static Shader SNOW_NEAR_DRAW_SPLAT_FRAGMENT;
    private static Shader SNOW_NEAR_DRAW_SPLAT_BEHIND_VERTEX;
    private static Shader SNOW_NEAR_DRAW_SPLAT_BEHIND_FRAGMENT;
    private static boolean snowNearDrawSplatUnloadOnReload;
    private static final String[] SNOW_NEAR_DRAW_DOT_DEFINES = {
            "#define VERTEX_SHADER\n#define NEAR_DRAW_DOT\n",
            "#define FRAGMENT_SHADER\n#define NEAR_DRAW_DOT\n",
            "#define VERTEX_SHADER\n#define NEAR_DRAW_DOT\n#define CLIP_TRANSLUCENT\n",
            "#define FRAGMENT_SHADER\n#define NEAR_DRAW_DOT\n#define CLIP_TRANSLUCENT\n"
    };
    private static final String[] SNOW_NEAR_DRAW_SHAPE_DEFINES = {
            "#define VERTEX_SHADER\n#define NEAR_DRAW_SHAPE\n",
            "#define FRAGMENT_SHADER\n#define NEAR_DRAW_SHAPE\n",
            "#define VERTEX_SHADER\n#define NEAR_DRAW_SHAPE\n#define CLIP_TRANSLUCENT\n",
            "#define FRAGMENT_SHADER\n#define NEAR_DRAW_SHAPE\n#define CLIP_TRANSLUCENT\n"
    };
    private static final String[] SNOW_NEAR_DRAW_SPLAT_DEFINES = {
            "#define VERTEX_SHADER\n#define NEAR_DRAW_SPLAT\n",
            "#define FRAGMENT_SHADER\n#define NEAR_DRAW_SPLAT\n",
            "#define VERTEX_SHADER\n#define NEAR_DRAW_SPLAT\n#define CLIP_TRANSLUCENT\n",
            "#define FRAGMENT_SHADER\n#define NEAR_DRAW_SPLAT\n#define CLIP_TRANSLUCENT\n"
    };
    private static Shader SNOW_DEPTH_TILES;
    private static boolean snowDepthTilesUnloadOnReload;
    private static Shader SNOW_LEE_BUILD;
    private static boolean snowLeeBuildUnloadOnReload;
    private static Shader SNOW_SMOOTH_BUILD;
    private static boolean snowSmoothBuildUnloadOnReload;
    private static Shader FOG_CAVITY_BUILD;
    private static boolean fogCavityBuildUnloadOnReload;
    private static Shader LAMP_LIGHT_DEBUG_VERTEX;
    private static Shader LAMP_LIGHT_DEBUG_FRAGMENT;
    private static boolean lampLightDebugUnloadOnReload;
    private static Shader SNOW_DEBUG_FLAKES_VERTEX;
    private static Shader SNOW_DEBUG_FLAKES_FRAGMENT;
    private static boolean snowDebugFlakesUnloadOnReload;
    private static Shader SNOW_DEBUG_FLAKES_COMPUTE_VERTEX;
    private static Shader SNOW_DEBUG_FLAKES_COMPUTE_FRAGMENT;
    private static boolean snowDebugFlakesComputeUnloadOnReload;
    private static Shader SNOW_DEBUG_SURFACE;
    private static boolean snowDebugSurfaceUnloadOnReload;
    public static Shader getCalculatedSky() {
        if (CALCULATED_SKY == null) {
            runAndAddReloadListener(() -> CALCULATED_SKY = load(Shader.ShaderType.FRAGMENT, FHMain.rl("calculated_sky")));
        }
        return CALCULATED_SKY;
    }

    /**
     * The fragment stage that marches volumetric clouds into one face of the cloud cubemap, compiled on first use.
     */
    public static Shader getCloudMarch() {
        if (!cloudMarchUnloadOnReload) {
            addReloadListener(FHShaders::unloadCloudMarch);
            cloudMarchUnloadOnReload = true;
        }
        if (CLOUD_MARCH == null) {
            String source = readShaderSource(FHMain.rl("shaders/cloud_march.fsh"));
            CLOUD_MARCH = Shader.loadShader(Shader.ShaderType.FRAGMENT, source);
        }
        return CLOUD_MARCH;
    }

    private static void unloadCloudMarch() {
        if (CLOUD_MARCH != null) {
            CLOUD_MARCH.deleteShader();
            CLOUD_MARCH = null;
        }
    }

    /**
     * The vertex stage of cloud_moon.glsl, which draws vanilla's moon texture occluded by the cloud cubemap.
     */
    public static Shader getCloudMoonVertex() {
        loadCloudMoon();
        return CLOUD_MOON_VERTEX;
    }

    public static Shader getCloudMoonFragment() {
        loadCloudMoon();
        return CLOUD_MOON_FRAGMENT;
    }

    private static void loadCloudMoon() {
        if (!cloudMoonUnloadOnReload) {
            addReloadListener(FHShaders::unloadCloudMoon);
            cloudMoonUnloadOnReload = true;
        }
        if (CLOUD_MOON_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/cloud_moon.glsl"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX, "#version 150\n#define VERTEX_SHADER\n" + source);
            Shader fragment;
            try {
                fragment = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                        "#version 150\n#define FRAGMENT_SHADER\n" + source);
            } catch (RuntimeException exception) {
                vertex.deleteShader();
                throw exception;
            }
            CLOUD_MOON_VERTEX = vertex;
            CLOUD_MOON_FRAGMENT = fragment;
        }
    }

    private static void unloadCloudMoon() {
        if (CLOUD_MOON_VERTEX != null) {
            CLOUD_MOON_VERTEX.deleteShader();
            CLOUD_MOON_FRAGMENT.deleteShader();
            CLOUD_MOON_VERTEX = null;
            CLOUD_MOON_FRAGMENT = null;
        }
    }

    /**
     * The vertex stage of cloud_stars.glsl, which draws vanilla's starBuffer occluded by the cloud cubemap.
     */
    public static Shader getCloudStarsVertex() {
        loadCloudStars();
        return CLOUD_STARS_VERTEX;
    }

    public static Shader getCloudStarsFragment() {
        loadCloudStars();
        return CLOUD_STARS_FRAGMENT;
    }

    private static void loadCloudStars() {
        if (!cloudStarsUnloadOnReload) {
            addReloadListener(FHShaders::unloadCloudStars);
            cloudStarsUnloadOnReload = true;
        }
        if (CLOUD_STARS_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/cloud_stars.glsl"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX, "#version 150\n#define VERTEX_SHADER\n" + source);
            Shader fragment;
            try {
                fragment = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                        "#version 150\n#define FRAGMENT_SHADER\n" + source);
            } catch (RuntimeException exception) {
                vertex.deleteShader();
                throw exception;
            }
            CLOUD_STARS_VERTEX = vertex;
            CLOUD_STARS_FRAGMENT = fragment;
        }
    }

    private static void unloadCloudStars() {
        if (CLOUD_STARS_VERTEX != null) {
            CLOUD_STARS_VERTEX.deleteShader();
            CLOUD_STARS_FRAGMENT.deleteShader();
            CLOUD_STARS_VERTEX = null;
            CLOUD_STARS_FRAGMENT = null;
        }
    }

    /**
     * Vertex stage of cloud_visibility.vsh for the AFTER_CUTOUT_BLOCKS sky visibility occlusion probe.
     */
    public static Shader getCloudVisibilityVertex() {
        loadCloudVisibility();
        return CLOUD_VISIBILITY_VERTEX;
    }

    public static Shader getCloudVisibilityFragment() {
        loadCloudVisibility();
        return CLOUD_VISIBILITY_FRAGMENT;
    }

    private static void loadCloudVisibility() {
        if (!cloudVisibilityUnloadOnReload) {
            addReloadListener(FHShaders::unloadCloudVisibility);
            cloudVisibilityUnloadOnReload = true;
        }
        if (CLOUD_VISIBILITY_VERTEX == null) {
            String vertexSource = readShaderSource(FHMain.rl("shaders/cloud_visibility.vsh"));
            String fragmentSource = readShaderSource(FHMain.rl("shaders/cloud_visibility.fsh"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX, vertexSource);
            Shader fragment;
            try {
                fragment = Shader.loadShader(Shader.ShaderType.FRAGMENT, fragmentSource);
            } catch (RuntimeException exception) {
                vertex.deleteShader();
                throw exception;
            }
            CLOUD_VISIBILITY_VERTEX = vertex;
            CLOUD_VISIBILITY_FRAGMENT = fragment;
        }
    }

    private static void unloadCloudVisibility() {
        if (CLOUD_VISIBILITY_VERTEX != null) {
            CLOUD_VISIBILITY_VERTEX.deleteShader();
            CLOUD_VISIBILITY_FRAGMENT.deleteShader();
            CLOUD_VISIBILITY_VERTEX = null;
            CLOUD_VISIBILITY_FRAGMENT = null;
        }
    }
    /**
     * The vertex stage of light_pillars.glsl. Both stages come from that one file, compiled with a define for each.
     */
    public static Shader getLightPillarsVertex() {
        loadLightPillars();
        return LIGHT_PILLARS_VERTEX;
    }

    public static Shader getLightPillarsFragment() {
        loadLightPillars();
        return LIGHT_PILLARS_FRAGMENT;
    }

    /**
     * The vertex stage of the pass that fills the light pillar cell atlas, light_pillars.glsl with CELL_ATLAS defined.
     */
    public static Shader getLightPillarCellsVertex() {
        loadLightPillars();
        return LIGHT_PILLAR_CELLS_VERTEX;
    }

    public static Shader getLightPillarCellsFragment() {
        loadLightPillars();
        return LIGHT_PILLAR_CELLS_FRAGMENT;
    }

    /**
     * The full screen stage that tone maps the light pillars summed in linear light, for IMAGE_V.
     */
    public static Shader getLightPillarsComposite() {
        if (LIGHT_PILLARS_COMPOSITE == null) {
            runAndAddReloadListener(() -> LIGHT_PILLARS_COMPOSITE = load(Shader.ShaderType.FRAGMENT,
                    FHMain.rl("light_pillars_composite")));
        }
        return LIGHT_PILLARS_COMPOSITE;
    }

    private static void loadLightPillars() {
        if (!lightPillarsUnloadOnReload) {
            addReloadListener(FHShaders::unloadLightPillars);
            lightPillarsUnloadOnReload = true;
        }
        if (LIGHT_PILLARS_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/light_pillars.glsl"));
            Shader[] stages = new Shader[LIGHT_PILLAR_DEFINES.length];
            try {
                for (int stage = 0; stage < stages.length; stage++) {
                    Shader.ShaderType type = stage % 2 == 0 ? Shader.ShaderType.VERTEX : Shader.ShaderType.FRAGMENT;
                    stages[stage] = Shader.loadShader(type, "#version 150\n" + LIGHT_PILLAR_DEFINES[stage] + source);
                }
            } catch (RuntimeException exception) {
                for (Shader loaded : stages) {
                    if (loaded != null) {
                        loaded.deleteShader();
                    }
                }
                throw exception;
            }
            LIGHT_PILLARS_VERTEX = stages[0];
            LIGHT_PILLARS_FRAGMENT = stages[1];
            LIGHT_PILLAR_CELLS_VERTEX = stages[2];
            LIGHT_PILLAR_CELLS_FRAGMENT = stages[3];
        }
    }

    /**
     * Deletes the light pillar stages after a resource reload, so the next use compiles them from the new resources.
     */
    private static void unloadLightPillars() {
        if (LIGHT_PILLARS_VERTEX != null) {
            LIGHT_PILLARS_VERTEX.deleteShader();
            LIGHT_PILLARS_FRAGMENT.deleteShader();
            LIGHT_PILLAR_CELLS_VERTEX.deleteShader();
            LIGHT_PILLAR_CELLS_FRAGMENT.deleteShader();
            LIGHT_PILLARS_VERTEX = null;
            LIGHT_PILLARS_FRAGMENT = null;
            LIGHT_PILLAR_CELLS_VERTEX = null;
            LIGHT_PILLAR_CELLS_FRAGMENT = null;
        }
    }

    /**
     * The vertex stage of diamond_dust.glsl. Both stages are lamp_light.glsl followed by diamond_dust.glsl, compiled
     * with a define for each, and the vertex stage also with LAMP_LIGHT_FIELD.
     */
    public static Shader getDiamondDustVertex() {
        loadDiamondDust();
        return DIAMOND_DUST_VERTEX;
    }

    public static Shader getDiamondDustFragment() {
        loadDiamondDust();
        return DIAMOND_DUST_FRAGMENT;
    }

    private static void loadDiamondDust() {
        if (!diamondDustUnloadOnReload) {
            addReloadListener(FHShaders::unloadDiamondDust);
            diamondDustUnloadOnReload = true;
        }
        if (DIAMOND_DUST_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_excess.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/lamp_light.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/diamond_dust.glsl"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX,
                    "#version 150\n#define VERTEX_SHADER\n#define LAMP_LIGHT_FIELD\n" + source);
            Shader fragment;
            try {
                fragment = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                        "#version 150\n#define FRAGMENT_SHADER\n" + source);
            } catch (RuntimeException exception) {
                vertex.deleteShader();
                throw exception;
            }
            DIAMOND_DUST_VERTEX = vertex;
            DIAMOND_DUST_FRAGMENT = fragment;
        }
    }

    /**
     * Deletes the diamond dust stages after a resource reload, so the next use compiles them from the new resources.
     */
    private static void unloadDiamondDust() {
        if (DIAMOND_DUST_VERTEX != null) {
            DIAMOND_DUST_VERTEX.deleteShader();
            DIAMOND_DUST_FRAGMENT.deleteShader();
            DIAMOND_DUST_VERTEX = null;
            DIAMOND_DUST_FRAGMENT = null;
        }
    }

    /**
     * The fragment stage of the pass that fills the share volume of the weather fog, weather_fog.glsl followed by
     * snow_walk.glsl and weather_fog_share.fsh in one source, which is compiled on first use.
     */
    public static Shader getWeatherFogShare() {
        if (!weatherFogShareUnloadOnReload) {
            addReloadListener(FHShaders::unloadWeatherFogShare);
            weatherFogShareUnloadOnReload = true;
        }
        if (WEATHER_FOG_SHARE == null) {
            String source = readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_walk.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_share.fsh"));
            WEATHER_FOG_SHARE = Shader.loadShader(Shader.ShaderType.FRAGMENT, "#version 150\n" + source);
        }
        return WEATHER_FOG_SHARE;
    }

    /**
     * Deletes the share volume stage of the weather fog after a resource reload, so the next use compiles it from the new
     * resources.
     */
    private static void unloadWeatherFogShare() {
        if (WEATHER_FOG_SHARE != null) {
            WEATHER_FOG_SHARE.deleteShader();
            WEATHER_FOG_SHARE = null;
        }
    }

    /**
     * The fragment stage of the injection of the froxel fog, weather_fog.glsl followed by snow_walk.glsl and
     * weather_fog_inject.fsh in one source, which is compiled on first use.
     */
    public static Shader getWeatherFogInject() {
        if (!weatherFogInjectUnloadOnReload) {
            addReloadListener(FHShaders::unloadWeatherFogInject);
            weatherFogInjectUnloadOnReload = true;
        }
        if (WEATHER_FOG_INJECT == null) {
            String source = readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_walk.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_inject.fsh"));
            WEATHER_FOG_INJECT = Shader.loadShader(Shader.ShaderType.FRAGMENT, "#version 150\n" + source);
        }
        return WEATHER_FOG_INJECT;
    }

    /**
     * Deletes the injection stage of the froxel fog after a resource reload, so the next use compiles it from the new
     * resources.
     */
    private static void unloadWeatherFogInject() {
        if (WEATHER_FOG_INJECT != null) {
            WEATHER_FOG_INJECT.deleteShader();
            WEATHER_FOG_INJECT = null;
        }
    }

    /**
     * The fragment stage of the integration of the froxel fog, weather_fog.glsl followed by weather_fog_integrate.fsh
     * in one source, which is compiled on first use.
     */
    public static Shader getWeatherFogIntegrate() {
        if (!weatherFogIntegrateUnloadOnReload) {
            addReloadListener(FHShaders::unloadWeatherFogIntegrate);
            weatherFogIntegrateUnloadOnReload = true;
        }
        if (WEATHER_FOG_INTEGRATE == null) {
            String source = readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_integrate.fsh"));
            WEATHER_FOG_INTEGRATE = Shader.loadShader(Shader.ShaderType.FRAGMENT, "#version 150\n" + source);
        }
        return WEATHER_FOG_INTEGRATE;
    }

    /**
     * Deletes the integration stage of the froxel fog after a resource reload, so the next use compiles it from the new
     * resources.
     */
    private static void unloadWeatherFogIntegrate() {
        if (WEATHER_FOG_INTEGRATE != null) {
            WEATHER_FOG_INTEGRATE.deleteShader();
            WEATHER_FOG_INTEGRATE = null;
        }
    }

    /**
     * The fragment stage of the production composite of the froxel fog, weather_fog.glsl followed by
     * weather_fog_excess.glsl and weather_fog_composite.fsh in one source, which is compiled on first use.
     */
    public static Shader getWeatherFogComposite() {
        if (!weatherFogCompositeUnloadOnReload) {
            addReloadListener(FHShaders::unloadWeatherFogComposite);
            weatherFogCompositeUnloadOnReload = true;
        }
        if (WEATHER_FOG_COMPOSITE == null) {
            String source = readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_excess.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_composite.fsh"));
            WEATHER_FOG_COMPOSITE = Shader.loadShader(Shader.ShaderType.FRAGMENT, "#version 150\n" + source);
        }
        return WEATHER_FOG_COMPOSITE;
    }

    /**
     * Deletes the composite stage of the froxel fog after a resource reload, so the next use compiles it from the new
     * resources.
     */
    private static void unloadWeatherFogComposite() {
        if (WEATHER_FOG_COMPOSITE != null) {
            WEATHER_FOG_COMPOSITE.deleteShader();
            WEATHER_FOG_COMPOSITE = null;
        }
    }

    /**
     * The fragment stage of the debug and self-test composite of the froxel fog, weather_fog.glsl followed by
     * snow_walk.glsl, weather_fog_excess.glsl and weather_fog_composite.fsh with WEATHER_FOG_COMPOSITE_DEBUG defined,
     * compiled on first use.
     */
    public static Shader getWeatherFogCompositeDebug() {
        if (!weatherFogCompositeDebugUnloadOnReload) {
            addReloadListener(FHShaders::unloadWeatherFogCompositeDebug);
            weatherFogCompositeDebugUnloadOnReload = true;
        }
        if (WEATHER_FOG_COMPOSITE_DEBUG == null) {
            String source = readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_walk.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_excess.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_composite.fsh"));
            WEATHER_FOG_COMPOSITE_DEBUG = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                    "#version 150\n#define WEATHER_FOG_COMPOSITE_DEBUG\n" + source);
        }
        return WEATHER_FOG_COMPOSITE_DEBUG;
    }

    /**
     * Deletes the debug composite stage of the froxel fog after a resource reload, so the next use compiles it from the
     * new resources.
     */
    private static void unloadWeatherFogCompositeDebug() {
        if (WEATHER_FOG_COMPOSITE_DEBUG != null) {
            WEATHER_FOG_COMPOSITE_DEBUG.deleteShader();
            WEATHER_FOG_COMPOSITE_DEBUG = null;
        }
    }

    /**
     * The fragment stage of the translucent composite of the weather fog, weather_fog.glsl followed by
     * weather_fog_excess.glsl and weather_fog_translucent_composite.fsh in one source, compiled on first use.
     */
    public static Shader getWeatherFogTranslucentComposite() {
        if (!weatherFogTranslucentCompositeUnloadOnReload) {
            addReloadListener(FHShaders::unloadWeatherFogTranslucentComposite);
            weatherFogTranslucentCompositeUnloadOnReload = true;
        }
        if (WEATHER_FOG_TRANSLUCENT_COMPOSITE == null) {
            String source = readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_excess.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_translucent_composite.fsh"));
            WEATHER_FOG_TRANSLUCENT_COMPOSITE = Shader.loadShader(Shader.ShaderType.FRAGMENT, "#version 150\n" + source);
        }
        return WEATHER_FOG_TRANSLUCENT_COMPOSITE;
    }

    /**
     * Deletes the translucent composite stage of the weather fog after a resource reload, so the next use compiles it
     * from the new resources.
     */
    private static void unloadWeatherFogTranslucentComposite() {
        if (WEATHER_FOG_TRANSLUCENT_COMPOSITE != null) {
            WEATHER_FOG_TRANSLUCENT_COMPOSITE.deleteShader();
            WEATHER_FOG_TRANSLUCENT_COMPOSITE = null;
        }
    }

    /**
     * The fragment stage that copies opaque scene depth into the translucent fog target's depth attachment, compiled on
     * first use.
     */
    public static Shader getWeatherFogDepthCopy() {
        if (!weatherFogDepthCopyUnloadOnReload) {
            addReloadListener(FHShaders::unloadWeatherFogDepthCopy);
            weatherFogDepthCopyUnloadOnReload = true;
        }
        if (WEATHER_FOG_DEPTH_COPY == null) {
            String source = readShaderSource(FHMain.rl("shaders/weather_fog_depth_copy.fsh"));
            WEATHER_FOG_DEPTH_COPY = Shader.loadShader(Shader.ShaderType.FRAGMENT, "#version 150\n" + source);
        }
        return WEATHER_FOG_DEPTH_COPY;
    }

    /**
     * Deletes the translucent depth copy stage after a resource reload, so the next use compiles it from the new
     * resources.
     */
    private static void unloadWeatherFogDepthCopy() {
        if (WEATHER_FOG_DEPTH_COPY != null) {
            WEATHER_FOG_DEPTH_COPY.deleteShader();
            WEATHER_FOG_DEPTH_COPY = null;
        }
    }

    /**
     * Reads weather_fog.glsl from the active resource manager for composition into chunk shaders.
     */
    public static String readWeatherFogInclude() {
        return readShaderSource(FHMain.rl("shaders/weather_fog.glsl"));
    }

    /**
     * Reads weather_fog_excess.glsl from the active resource manager for composition into chunk shaders.
     */
    public static String readWeatherFogExcessInclude() {
        return readShaderSource(FHMain.rl("shaders/weather_fog_excess.glsl"));
    }

    /**
     * The fragment stage of the lamp march of the froxel fog, weather_fog.glsl followed by weather_fog_excess.glsl,
     * lamp_light.glsl and weather_fog_lamp.fsh in one source, compiled with LAMP_LIGHT_FIELD on first use.
     */
    public static Shader getWeatherFogLamp() {
        if (!weatherFogLampUnloadOnReload) {
            addReloadListener(FHShaders::unloadWeatherFogLamp);
            weatherFogLampUnloadOnReload = true;
        }
        if (WEATHER_FOG_LAMP == null) {
            String source = readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_excess.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/lamp_light.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_lamp.fsh"));
            WEATHER_FOG_LAMP = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                    "#version 150\n#define LAMP_LIGHT_FIELD\n" + source);
        }
        return WEATHER_FOG_LAMP;
    }

    /**
     * Deletes the lamp march of the froxel fog after a resource reload, so the next use compiles it from the new
     * resources.
     */
    private static void unloadWeatherFogLamp() {
        if (WEATHER_FOG_LAMP != null) {
            WEATHER_FOG_LAMP.deleteShader();
            WEATHER_FOG_LAMP = null;
        }
    }

    /**
     * The sources that both builds of the lamp froxels share, weather_fog.glsl followed by weather_fog_excess.glsl,
     * lamp_light.glsl and weather_fog_lamp_froxels.glsl.
     */
    private static String readWeatherFogLampFroxelsIncludes() {
        return readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                + readShaderSource(FHMain.rl("shaders/weather_fog_excess.glsl")) + "\n"
                + readShaderSource(FHMain.rl("shaders/lamp_light.glsl")) + "\n"
                + readShaderSource(FHMain.rl("shaders/weather_fog_lamp_froxels.glsl")) + "\n";
    }

    /**
     * OpenGL 4.3+ compute shader that marches the lamp light of the froxel fog along every froxel column, the shared
     * lamp froxel sources followed by weather_fog_lamp_froxels.comp, compiled with LAMP_LIGHT_FIELD on first use.
     */
    public static ComputeShader getWeatherFogLampFroxelsCompute() {
        if (!weatherFogLampFroxelsComputeUnloadOnReload) {
            addReloadListener(FHShaders::unloadWeatherFogLampFroxelsCompute);
            weatherFogLampFroxelsComputeUnloadOnReload = true;
        }
        if (WEATHER_FOG_LAMP_FROXELS_COMPUTE == null) {
            String source = readWeatherFogLampFroxelsIncludes()
                    + readShaderSource(FHMain.rl("shaders/weather_fog_lamp_froxels.comp"));
            WEATHER_FOG_LAMP_FROXELS_COMPUTE = new ComputeShader(
                    compileComputeShader("#version 430 core\n#define LAMP_LIGHT_FIELD\n" + source));
        }
        return WEATHER_FOG_LAMP_FROXELS_COMPUTE;
    }

    private static void unloadWeatherFogLampFroxelsCompute() {
        if (WEATHER_FOG_LAMP_FROXELS_COMPUTE != null) {
            GL20.glDeleteShader(WEATHER_FOG_LAMP_FROXELS_COMPUTE.shaderId());
            WEATHER_FOG_LAMP_FROXELS_COMPUTE = null;
        }
    }

    /**
     * The fragment stage of the OpenGL 4.1 build of the lamp froxels, which marches a stretch of slices along every
     * froxel column per draw, the shared lamp froxel sources followed by weather_fog_lamp_froxels.fsh, compiled with
     * LAMP_LIGHT_FIELD on first use.
     */
    public static Shader getWeatherFogLampFroxelsFragment() {
        if (!weatherFogLampFroxelsFragmentUnloadOnReload) {
            addReloadListener(FHShaders::unloadWeatherFogLampFroxelsFragment);
            weatherFogLampFroxelsFragmentUnloadOnReload = true;
        }
        if (WEATHER_FOG_LAMP_FROXELS_FRAGMENT == null) {
            String source = readWeatherFogLampFroxelsIncludes()
                    + readShaderSource(FHMain.rl("shaders/weather_fog_lamp_froxels.fsh"));
            WEATHER_FOG_LAMP_FROXELS_FRAGMENT = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                    "#version 150\n#define LAMP_LIGHT_FIELD\n" + source);
        }
        return WEATHER_FOG_LAMP_FROXELS_FRAGMENT;
    }

    private static void unloadWeatherFogLampFroxelsFragment() {
        if (WEATHER_FOG_LAMP_FROXELS_FRAGMENT != null) {
            WEATHER_FOG_LAMP_FROXELS_FRAGMENT.deleteShader();
            WEATHER_FOG_LAMP_FROXELS_FRAGMENT = null;
        }
    }

    /**
     * The fragment stage of the motion pass that advances snowflake positions, velocities, categories, collisions and
     * splats, snow_flakes.glsl followed by snow_lee.glsl and snow_flake_update.fsh, compiled on first use.
     */
    public static Shader getSnowFlakeUpdate() {
        if (!snowFlakeUpdateUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowFlakeUpdate);
            snowFlakeUpdateUnloadOnReload = true;
        }
        if (SNOW_FLAKE_UPDATE == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_lee.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flake_update.fsh"));
            SNOW_FLAKE_UPDATE = Shader.loadShader(Shader.ShaderType.FRAGMENT, "#version 150\n" + source);
        }
        return SNOW_FLAKE_UPDATE;
    }

    /**
     * Deletes the motion update stage of the snowflakes after a resource reload, so the next use compiles it from the
     * new resources.
     */
    private static void unloadSnowFlakeUpdate() {
        if (SNOW_FLAKE_UPDATE != null) {
            SNOW_FLAKE_UPDATE.deleteShader();
            SNOW_FLAKE_UPDATE = null;
        }
    }

    /**
     * The fragment stage of the look pass that precomputes each visible flake and splat's shelter, lee, lamp light,
     * froxel fog and streak from the stored state and velocity textures, compiled on first use with LAMP_LIGHT_FIELD,
     * LAMP_NEAR_CASCADES_ONLY and LAMP_FROXEL_INSCATTER.
     */
    public static Shader getSnowFlakeLook() {
        if (!snowFlakeLookUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowFlakeLook);
            snowFlakeLookUnloadOnReload = true;
        }
        if (SNOW_FLAKE_LOOK == null) {
            String source = readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_excess.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_lee.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/lamp_light.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flake_look.fsh"));
            SNOW_FLAKE_LOOK = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                    "#version 150\n#define LAMP_LIGHT_FIELD\n#define LAMP_NEAR_CASCADES_ONLY\n"
                            + "#define LAMP_FROXEL_INSCATTER\n" + source);
        }
        return SNOW_FLAKE_LOOK;
    }

    /**
     * Deletes the look pass stage of the snowflakes after a resource reload, so the next use compiles it from the new
     * resources.
     */
    private static void unloadSnowFlakeLook() {
        if (SNOW_FLAKE_LOOK != null) {
            SNOW_FLAKE_LOOK.deleteShader();
            SNOW_FLAKE_LOOK = null;
        }
    }

    /**
     * The fragment stage of the pass that builds the snowfall lee map, snow_lee_build.fsh, compiled on first use.
     */
    public static Shader getSnowLeeBuild() {
        if (!snowLeeBuildUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowLeeBuild);
            snowLeeBuildUnloadOnReload = true;
        }
        if (SNOW_LEE_BUILD == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_lee_build.fsh"));
            SNOW_LEE_BUILD = Shader.loadShader(Shader.ShaderType.FRAGMENT, "#version 150\n" + source);
        }
        return SNOW_LEE_BUILD;
    }

    /**
     * Deletes the lee map build stage after a resource reload, so the next use compiles it from the new resources.
     */
    private static void unloadSnowLeeBuild() {
        if (SNOW_LEE_BUILD != null) {
            SNOW_LEE_BUILD.deleteShader();
            SNOW_LEE_BUILD = null;
        }
    }

    /**
     * The fragment stage of the pass that builds the smoothed macro terrain surface S, snow_smooth_build.fsh, compiled
     * on first use.
     */
    public static Shader getSnowSmoothBuild() {
        if (!snowSmoothBuildUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowSmoothBuild);
            snowSmoothBuildUnloadOnReload = true;
        }
        if (SNOW_SMOOTH_BUILD == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_smooth_build.fsh"));
            SNOW_SMOOTH_BUILD = Shader.loadShader(Shader.ShaderType.FRAGMENT, "#version 150\n" + source);
        }
        return SNOW_SMOOTH_BUILD;
    }

    /**
     * Deletes the smoothed terrain build stage after a resource reload, so the next use compiles it from the new
     * resources.
     */
    private static void unloadSnowSmoothBuild() {
        if (SNOW_SMOOTH_BUILD != null) {
            SNOW_SMOOTH_BUILD.deleteShader();
            SNOW_SMOOTH_BUILD = null;
        }
    }

    /**
     * The fragment stage of the pass that builds the fog cavity enclosure map, fog_cavity_build.fsh, compiled on first
     * use.
     */
    public static Shader getFogCavityBuild() {
        if (!fogCavityBuildUnloadOnReload) {
            addReloadListener(FHShaders::unloadFogCavityBuild);
            fogCavityBuildUnloadOnReload = true;
        }
        if (FOG_CAVITY_BUILD == null) {
            String source = readShaderSource(FHMain.rl("shaders/fog_cavity_build.fsh"));
            FOG_CAVITY_BUILD = Shader.loadShader(Shader.ShaderType.FRAGMENT, "#version 150\n" + source);
        }
        return FOG_CAVITY_BUILD;
    }

    /**
     * Deletes the fog cavity build stage after a resource reload, so the next use compiles it from the new resources.
     */
    private static void unloadFogCavityBuild() {
        if (FOG_CAVITY_BUILD != null) {
            FOG_CAVITY_BUILD.deleteShader();
            FOG_CAVITY_BUILD = null;
        }
    }

    /**
     * The vertex stage of the snowflake draw. All three stages are snow_flakes.glsl followed by snow_flakes_draw.glsl,
     * compiled with a define for each.
     */
    public static Shader getSnowFlakesVertex() {
        loadSnowFlakes();
        return SNOW_FLAKES_VERTEX;
    }

    /**
     * The geometry stage of the snowflake draw, expanding each surviving flake or splat point into a 4-vertex quad.
     */
    public static int getSnowFlakesGeometry() {
        loadSnowFlakes();
        return SNOW_FLAKES_GEOMETRY;
    }

    public static Shader getSnowFlakesFragment() {
        loadSnowFlakes();
        return SNOW_FLAKES_FRAGMENT;
    }

    private static void loadSnowFlakes() {
        if (!snowFlakesUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowFlakes);
            snowFlakesUnloadOnReload = true;
        }
        if (SNOW_FLAKES_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flakes_draw.glsl"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX,
                    "#version 150\n#define VERTEX_SHADER\n" + source);
            int geometry = 0;
            Shader fragment;
            try {
                geometry = compileGeometryShader("#version 150\n#define GEOMETRY_SHADER\n" + source);
                fragment = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                        "#version 150\n#define FRAGMENT_SHADER\n" + source);
            } catch (RuntimeException exception) {
                vertex.deleteShader();
                if (geometry != 0) {
                    GL20.glDeleteShader(geometry);
                }
                throw exception;
            }
            SNOW_FLAKES_VERTEX = vertex;
            SNOW_FLAKES_GEOMETRY = geometry;
            SNOW_FLAKES_FRAGMENT = fragment;
        }
    }

    /**
     * Deletes the snowflake draw stages after a resource reload, so the next use compiles them from the new resources.
     */
    private static void unloadSnowFlakes() {
        if (SNOW_FLAKES_VERTEX != null) {
            SNOW_FLAKES_VERTEX.deleteShader();
            GL20.glDeleteShader(SNOW_FLAKES_GEOMETRY);
            SNOW_FLAKES_FRAGMENT.deleteShader();
            SNOW_FLAKES_VERTEX = null;
            SNOW_FLAKES_GEOMETRY = 0;
            SNOW_FLAKES_FRAGMENT = null;
        }
    }

    /**
     * The vertex stage of the visible-flake compaction pass, snow_flakes.glsl followed by snow_flakes_compact.glsl.
     */
    public static Shader getSnowFlakesCompactVertex() {
        loadSnowFlakesCompact();
        return SNOW_FLAKES_COMPACT_VERTEX;
    }

    /**
     * The geometry stage of the visible-flake compaction pass, snow_flakes.glsl followed by snow_flakes_compact.glsl.
     */
    public static int getSnowFlakesCompactGeometry() {
        loadSnowFlakesCompact();
        return SNOW_FLAKES_COMPACT_GEOMETRY;
    }

    private static void loadSnowFlakesCompact() {
        if (!snowFlakesCompactUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowFlakesCompact);
            snowFlakesCompactUnloadOnReload = true;
        }
        if (SNOW_FLAKES_COMPACT_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flakes_compact.glsl"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX,
                    "#version 150\n#define VERTEX_SHADER\n" + source);
            int geometry;
            try {
                geometry = compileGeometryShader("#version 150\n#define GEOMETRY_SHADER\n" + source);
            } catch (RuntimeException exception) {
                vertex.deleteShader();
                throw exception;
            }
            SNOW_FLAKES_COMPACT_VERTEX = vertex;
            SNOW_FLAKES_COMPACT_GEOMETRY = geometry;
        }
    }

    private static void unloadSnowFlakesCompact() {
        if (SNOW_FLAKES_COMPACT_VERTEX != null) {
            SNOW_FLAKES_COMPACT_VERTEX.deleteShader();
            GL20.glDeleteShader(SNOW_FLAKES_COMPACT_GEOMETRY);
            SNOW_FLAKES_COMPACT_VERTEX = null;
            SNOW_FLAKES_COMPACT_GEOMETRY = 0;
        }
    }

    /**
     * The vertex stage of far-field cell frustum culling, snow_far_cull.glsl.
     */
    public static Shader getSnowFarCullVertex() {
        loadSnowFarCull();
        return SNOW_FAR_CULL_VERTEX;
    }

    /**
     * The geometry stage of far-field cell frustum culling, snow_far_cull.glsl.
     */
    public static int getSnowFarCullGeometry() {
        loadSnowFarCull();
        return SNOW_FAR_CULL_GEOMETRY;
    }

    private static void loadSnowFarCull() {
        if (!snowFarCullUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowFarCull);
            snowFarCullUnloadOnReload = true;
        }
        if (SNOW_FAR_CULL_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_far_cull.glsl"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX,
                    "#version 150\n#define VERTEX_SHADER\n" + source);
            int geometry;
            try {
                geometry = compileGeometryShader("#version 150\n#define GEOMETRY_SHADER\n" + source);
            } catch (RuntimeException exception) {
                vertex.deleteShader();
                throw exception;
            }
            SNOW_FAR_CULL_VERTEX = vertex;
            SNOW_FAR_CULL_GEOMETRY = geometry;
        }
    }

    private static void unloadSnowFarCull() {
        if (SNOW_FAR_CULL_VERTEX != null) {
            SNOW_FAR_CULL_VERTEX.deleteShader();
            GL20.glDeleteShader(SNOW_FAR_CULL_GEOMETRY);
            SNOW_FAR_CULL_VERTEX = null;
            SNOW_FAR_CULL_GEOMETRY = 0;
        }
    }

    /**
     * The vertex stage of far-field flake generation, snow_far_generate.glsl.
     */
    public static Shader getSnowFarGenerateVertex() {
        loadSnowFarGenerate();
        return SNOW_FAR_GENERATE_VERTEX;
    }

    /**
     * The geometry stage of far-field flake generation, expanding each surviving cell-batch point into a 32x1 strip.
     */
    public static int getSnowFarGenerateGeometry() {
        loadSnowFarGenerate();
        return SNOW_FAR_GENERATE_GEOMETRY;
    }

    /**
     * The fragment stage of far-field flake generation, prepending weather_fog.glsl, weather_fog_excess.glsl,
     * snow_flakes.glsl, snow_lee.glsl and lamp_light.glsl with LAMP_LIGHT_FIELD and LAMP_FROXEL_INSCATTER defined.
     */
    public static Shader getSnowFarGenerateFragment() {
        loadSnowFarGenerate();
        return SNOW_FAR_GENERATE_FRAGMENT;
    }

    private static void loadSnowFarGenerate() {
        if (!snowFarGenerateUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowFarGenerate);
            snowFarGenerateUnloadOnReload = true;
        }
        if (SNOW_FAR_GENERATE_VERTEX == null) {
            String rawSource = readShaderSource(FHMain.rl("shaders/snow_far_generate.glsl"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX,
                    "#version 150\n#define VERTEX_SHADER\n" + rawSource);
            int geometry = 0;
            Shader fragment;
            try {
                geometry = compileGeometryShader("#version 150\n#define GEOMETRY_SHADER\n" + rawSource);
                String fragmentSource = readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                        + readShaderSource(FHMain.rl("shaders/weather_fog_excess.glsl")) + "\n"
                        + readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                        + readShaderSource(FHMain.rl("shaders/snow_lee.glsl")) + "\n"
                        + readShaderSource(FHMain.rl("shaders/lamp_light.glsl")) + "\n"
                        + rawSource;
                fragment = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                        "#version 150\n#define FRAGMENT_SHADER\n#define LAMP_LIGHT_FIELD\n"
                                + "#define LAMP_FROXEL_INSCATTER\n" + fragmentSource);
            } catch (RuntimeException exception) {
                if (geometry != 0) {
                    GL20.glDeleteShader(geometry);
                }
                vertex.deleteShader();
                throw exception;
            }
            SNOW_FAR_GENERATE_VERTEX = vertex;
            SNOW_FAR_GENERATE_GEOMETRY = geometry;
            SNOW_FAR_GENERATE_FRAGMENT = fragment;
        }
    }

    private static void unloadSnowFarGenerate() {
        if (SNOW_FAR_GENERATE_VERTEX != null) {
            SNOW_FAR_GENERATE_VERTEX.deleteShader();
            GL20.glDeleteShader(SNOW_FAR_GENERATE_GEOMETRY);
            SNOW_FAR_GENERATE_FRAGMENT.deleteShader();
            SNOW_FAR_GENERATE_VERTEX = null;
            SNOW_FAR_GENERATE_GEOMETRY = 0;
            SNOW_FAR_GENERATE_FRAGMENT = null;
        }
    }

    /**
     * The vertex stage of far-field visible-flake compaction, snow_far_compact.glsl.
     */
    public static Shader getSnowFarCompactVertex() {
        loadSnowFarCompact();
        return SNOW_FAR_COMPACT_VERTEX;
    }

    /**
     * The geometry stage of far-field visible-flake compaction, snow_far_compact.glsl.
     */
    public static int getSnowFarCompactGeometry() {
        loadSnowFarCompact();
        return SNOW_FAR_COMPACT_GEOMETRY;
    }

    private static void loadSnowFarCompact() {
        if (!snowFarCompactUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowFarCompact);
            snowFarCompactUnloadOnReload = true;
        }
        if (SNOW_FAR_COMPACT_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_far_compact.glsl"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX,
                    "#version 150\n#define VERTEX_SHADER\n" + source);
            int geometry;
            try {
                geometry = compileGeometryShader("#version 150\n#define GEOMETRY_SHADER\n" + source);
            } catch (RuntimeException exception) {
                vertex.deleteShader();
                throw exception;
            }
            SNOW_FAR_COMPACT_VERTEX = vertex;
            SNOW_FAR_COMPACT_GEOMETRY = geometry;
        }
    }

    private static void unloadSnowFarCompact() {
        if (SNOW_FAR_COMPACT_VERTEX != null) {
            SNOW_FAR_COMPACT_VERTEX.deleteShader();
            GL20.glDeleteShader(SNOW_FAR_COMPACT_GEOMETRY);
            SNOW_FAR_COMPACT_VERTEX = null;
            SNOW_FAR_COMPACT_GEOMETRY = 0;
        }
    }

    /**
     * The fragment stage of the snowfall Hi-Z depth tile pyramid, snow_depth_tiles.fsh.
     */
    public static Shader getSnowDepthTiles() {
        if (!snowDepthTilesUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowDepthTiles);
            snowDepthTilesUnloadOnReload = true;
        }
        if (SNOW_DEPTH_TILES == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_depth_tiles.fsh"));
            String header = GL.getCapabilities().OpenGL40
                    ? "#version 400\n#define USE_TEXTURE_GATHER\n" : "#version 150\n";
            SNOW_DEPTH_TILES = Shader.loadShader(Shader.ShaderType.FRAGMENT, header + source);
        }
        return SNOW_DEPTH_TILES;
    }

    private static void unloadSnowDepthTiles() {
        if (SNOW_DEPTH_TILES != null) {
            SNOW_DEPTH_TILES.deleteShader();
            SNOW_DEPTH_TILES = null;
        }
    }

    /**
     * The vertex stage of far-field flake projection, snow_far_draw.glsl.
     */
    public static Shader getSnowFarDrawVertex() {
        loadSnowFarDraw();
        return SNOW_FAR_DRAW_VERTEX;
    }

    /**
     * The geometry stage of far-field flake projection, expanding surviving flakes into 4-vertex quads.
     */
    public static int getSnowFarDrawGeometry() {
        loadSnowFarDraw();
        return SNOW_FAR_DRAW_GEOMETRY;
    }

    /**
     * The fragment stage of far-field flake projection, snow_far_draw.glsl.
     */
    public static Shader getSnowFarDrawFragment() {
        loadSnowFarDraw();
        return SNOW_FAR_DRAW_FRAGMENT;
    }

    private static void loadSnowFarDraw() {
        if (!snowFarDrawUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowFarDraw);
            snowFarDrawUnloadOnReload = true;
        }
        if (SNOW_FAR_DRAW_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_far_draw.glsl"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX,
                    "#version 150\n#define VERTEX_SHADER\n" + source);
            int geometry = 0;
            Shader fragment;
            try {
                geometry = compileGeometryShader("#version 150\n#define GEOMETRY_SHADER\n" + source);
                fragment = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                        "#version 150\n#define FRAGMENT_SHADER\n" + source);
            } catch (RuntimeException exception) {
                vertex.deleteShader();
                if (geometry != 0) {
                    GL20.glDeleteShader(geometry);
                }
                throw exception;
            }
            SNOW_FAR_DRAW_VERTEX = vertex;
            SNOW_FAR_DRAW_GEOMETRY = geometry;
            SNOW_FAR_DRAW_FRAGMENT = fragment;
        }
    }

    private static void unloadSnowFarDraw() {
        if (SNOW_FAR_DRAW_VERTEX != null) {
            SNOW_FAR_DRAW_VERTEX.deleteShader();
            GL20.glDeleteShader(SNOW_FAR_DRAW_GEOMETRY);
            SNOW_FAR_DRAW_FRAGMENT.deleteShader();
            SNOW_FAR_DRAW_VERTEX = null;
            SNOW_FAR_DRAW_GEOMETRY = 0;
            SNOW_FAR_DRAW_FRAGMENT = null;
        }
    }

    /**
     * Compiled OpenGL 4.3+ compute shader handle wrapped in a unique object per reload so linked programs always
     * detect resource reloads even when the GL driver reuses shader IDs.
     */
    public static final class ComputeShader {
        private final int shaderId;

        private ComputeShader(int shaderId) {
            this.shaderId = shaderId;
        }

        public int shaderId() {
            return shaderId;
        }
    }

    /**
     * OpenGL 4.3+ compute Pass 1 shader for far-field snow cell culling, snow_far_cull.comp.
     */
    public static ComputeShader getSnowFarComputeCull() {
        if (!snowFarComputeCullUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowFarComputeCull);
            snowFarComputeCullUnloadOnReload = true;
        }
        if (SNOW_FAR_COMPUTE_CULL == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_far_cull.comp"));
            SNOW_FAR_COMPUTE_CULL = new ComputeShader(compileComputeShader("#version 430 core\n" + source));
        }
        return SNOW_FAR_COMPUTE_CULL;
    }

    private static void unloadSnowFarComputeCull() {
        if (SNOW_FAR_COMPUTE_CULL != null) {
            GL20.glDeleteShader(SNOW_FAR_COMPUTE_CULL.shaderId());
            SNOW_FAR_COMPUTE_CULL = null;
        }
    }

    /**
     * OpenGL 4.3+ compute Pass 2 shader for far-field snow generation and compaction, prepending weather_fog.glsl,
     * weather_fog_excess.glsl, snow_flakes.glsl, snow_lee.glsl and lamp_light.glsl with LAMP_LIGHT_FIELD and
     * LAMP_FROXEL_INSCATTER defined.
     */
    public static ComputeShader getSnowFarComputeGenerate() {
        if (!snowFarComputeGenerateUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowFarComputeGenerate);
            snowFarComputeGenerateUnloadOnReload = true;
        }
        if (SNOW_FAR_COMPUTE_GENERATE == null) {
            String source = readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_excess.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_lee.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/lamp_light.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_far_generate.comp"));
            SNOW_FAR_COMPUTE_GENERATE = new ComputeShader(compileComputeShader(
                    "#version 430 core\n#define LAMP_LIGHT_FIELD\n#define LAMP_FROXEL_INSCATTER\n" + source));
        }
        return SNOW_FAR_COMPUTE_GENERATE;
    }

    private static void unloadSnowFarComputeGenerate() {
        if (SNOW_FAR_COMPUTE_GENERATE != null) {
            GL20.glDeleteShader(SNOW_FAR_COMPUTE_GENERATE.shaderId());
            SNOW_FAR_COMPUTE_GENERATE = null;
        }
    }

    /**
     * Indirect pure-dot vertex and fragment stages of snow_far_draw_indirect.glsl for foreground and behind-translucent
     * draws on the OpenGL 4.3+ compute fast path.
     */
    public static Shader getSnowFarDrawDotVertex() {
        loadSnowFarDrawDotIndirect();
        return SNOW_FAR_DRAW_DOT_VERTEX;
    }

    public static Shader getSnowFarDrawDotFragment() {
        loadSnowFarDrawDotIndirect();
        return SNOW_FAR_DRAW_DOT_FRAGMENT;
    }

    public static Shader getSnowFarDrawDotBehindVertex() {
        loadSnowFarDrawDotIndirect();
        return SNOW_FAR_DRAW_DOT_BEHIND_VERTEX;
    }

    public static Shader getSnowFarDrawDotBehindFragment() {
        loadSnowFarDrawDotIndirect();
        return SNOW_FAR_DRAW_DOT_BEHIND_FRAGMENT;
    }

    private static void loadSnowFarDrawDotIndirect() {
        if (!snowFarDrawDotUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowFarDrawDotIndirect);
            snowFarDrawDotUnloadOnReload = true;
        }
        if (SNOW_FAR_DRAW_DOT_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_far_draw_indirect.glsl"));
            Shader[] stages = loadIndirectDrawStages(source, SNOW_FAR_DRAW_DOT_DEFINES);
            SNOW_FAR_DRAW_DOT_VERTEX = stages[0];
            SNOW_FAR_DRAW_DOT_FRAGMENT = stages[1];
            SNOW_FAR_DRAW_DOT_BEHIND_VERTEX = stages[2];
            SNOW_FAR_DRAW_DOT_BEHIND_FRAGMENT = stages[3];
        }
    }

    private static void unloadSnowFarDrawDotIndirect() {
        if (SNOW_FAR_DRAW_DOT_VERTEX != null) {
            SNOW_FAR_DRAW_DOT_VERTEX.deleteShader();
            SNOW_FAR_DRAW_DOT_FRAGMENT.deleteShader();
            SNOW_FAR_DRAW_DOT_BEHIND_VERTEX.deleteShader();
            SNOW_FAR_DRAW_DOT_BEHIND_FRAGMENT.deleteShader();
            SNOW_FAR_DRAW_DOT_VERTEX = null;
            SNOW_FAR_DRAW_DOT_FRAGMENT = null;
            SNOW_FAR_DRAW_DOT_BEHIND_VERTEX = null;
            SNOW_FAR_DRAW_DOT_BEHIND_FRAGMENT = null;
        }
    }

    /**
     * Indirect shaped-clump vertex and fragment stages of snow_far_draw_indirect.glsl for foreground and
     * behind-translucent draws on the OpenGL 4.3+ compute fast path.
     */
    public static Shader getSnowFarDrawShapeVertex() {
        loadSnowFarDrawShapeIndirect();
        return SNOW_FAR_DRAW_SHAPE_VERTEX;
    }

    public static Shader getSnowFarDrawShapeFragment() {
        loadSnowFarDrawShapeIndirect();
        return SNOW_FAR_DRAW_SHAPE_FRAGMENT;
    }

    public static Shader getSnowFarDrawShapeBehindVertex() {
        loadSnowFarDrawShapeIndirect();
        return SNOW_FAR_DRAW_SHAPE_BEHIND_VERTEX;
    }

    public static Shader getSnowFarDrawShapeBehindFragment() {
        loadSnowFarDrawShapeIndirect();
        return SNOW_FAR_DRAW_SHAPE_BEHIND_FRAGMENT;
    }

    private static void loadSnowFarDrawShapeIndirect() {
        if (!snowFarDrawShapeUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowFarDrawShapeIndirect);
            snowFarDrawShapeUnloadOnReload = true;
        }
        if (SNOW_FAR_DRAW_SHAPE_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_far_draw_indirect.glsl"));
            Shader[] stages = loadIndirectDrawStages(source, SNOW_FAR_DRAW_SHAPE_DEFINES);
            SNOW_FAR_DRAW_SHAPE_VERTEX = stages[0];
            SNOW_FAR_DRAW_SHAPE_FRAGMENT = stages[1];
            SNOW_FAR_DRAW_SHAPE_BEHIND_VERTEX = stages[2];
            SNOW_FAR_DRAW_SHAPE_BEHIND_FRAGMENT = stages[3];
        }
    }

    private static void unloadSnowFarDrawShapeIndirect() {
        if (SNOW_FAR_DRAW_SHAPE_VERTEX != null) {
            SNOW_FAR_DRAW_SHAPE_VERTEX.deleteShader();
            SNOW_FAR_DRAW_SHAPE_FRAGMENT.deleteShader();
            SNOW_FAR_DRAW_SHAPE_BEHIND_VERTEX.deleteShader();
            SNOW_FAR_DRAW_SHAPE_BEHIND_FRAGMENT.deleteShader();
            SNOW_FAR_DRAW_SHAPE_VERTEX = null;
            SNOW_FAR_DRAW_SHAPE_FRAGMENT = null;
            SNOW_FAR_DRAW_SHAPE_BEHIND_VERTEX = null;
            SNOW_FAR_DRAW_SHAPE_BEHIND_FRAGMENT = null;
        }
    }

    /**
     * OpenGL 4.3+ single-pass motion compute shader for near-field snow, prepending snow_flakes.glsl and snow_lee.glsl
     * before snow_flake_update.comp.
     */
    public static ComputeShader getSnowNearComputeUpdate() {
        if (!snowNearComputeUpdateUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowNearComputeUpdate);
            snowNearComputeUpdateUnloadOnReload = true;
        }
        if (SNOW_NEAR_COMPUTE_UPDATE == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_lee.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flake_update.comp"));
            SNOW_NEAR_COMPUTE_UPDATE = new ComputeShader(compileComputeShader("#version 430 core\n" + source));
        }
        return SNOW_NEAR_COMPUTE_UPDATE;
    }

    private static void unloadSnowNearComputeUpdate() {
        if (SNOW_NEAR_COMPUTE_UPDATE != null) {
            GL20.glDeleteShader(SNOW_NEAR_COMPUTE_UPDATE.shaderId());
            SNOW_NEAR_COMPUTE_UPDATE = null;
        }
    }

    /**
     * OpenGL 4.3+ fused look and compaction compute shader for near-field snow, prepending weather_fog.glsl,
     * weather_fog_excess.glsl, snow_flakes.glsl, snow_lee.glsl and lamp_light.glsl with LAMP_LIGHT_FIELD,
     * LAMP_NEAR_CASCADES_ONLY and LAMP_FROXEL_INSCATTER defined.
     */
    public static ComputeShader getSnowNearComputeLook() {
        if (!snowNearComputeLookUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowNearComputeLook);
            snowNearComputeLookUnloadOnReload = true;
        }
        if (SNOW_NEAR_COMPUTE_LOOK == null) {
            String source = readShaderSource(FHMain.rl("shaders/weather_fog.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/weather_fog_excess.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_lee.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/lamp_light.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flake_look.comp"));
            SNOW_NEAR_COMPUTE_LOOK = new ComputeShader(compileComputeShader(
                    "#version 430 core\n#define LAMP_LIGHT_FIELD\n#define LAMP_NEAR_CASCADES_ONLY\n"
                            + "#define LAMP_FROXEL_INSCATTER\n" + source));
        }
        return SNOW_NEAR_COMPUTE_LOOK;
    }

    private static void unloadSnowNearComputeLook() {
        if (SNOW_NEAR_COMPUTE_LOOK != null) {
            GL20.glDeleteShader(SNOW_NEAR_COMPUTE_LOOK.shaderId());
            SNOW_NEAR_COMPUTE_LOOK = null;
        }
    }

    /**
     * Indirect pure-dot vertex and fragment stages of snow_flakes_draw_indirect.glsl for foreground and
     * behind-translucent draws on the OpenGL 4.3+ near-snow compute fast path.
     */
    public static Shader getSnowNearDrawDotVertex() {
        loadSnowNearDrawDotIndirect();
        return SNOW_NEAR_DRAW_DOT_VERTEX;
    }

    public static Shader getSnowNearDrawDotFragment() {
        loadSnowNearDrawDotIndirect();
        return SNOW_NEAR_DRAW_DOT_FRAGMENT;
    }

    public static Shader getSnowNearDrawDotBehindVertex() {
        loadSnowNearDrawDotIndirect();
        return SNOW_NEAR_DRAW_DOT_BEHIND_VERTEX;
    }

    public static Shader getSnowNearDrawDotBehindFragment() {
        loadSnowNearDrawDotIndirect();
        return SNOW_NEAR_DRAW_DOT_BEHIND_FRAGMENT;
    }

    private static void loadSnowNearDrawDotIndirect() {
        if (!snowNearDrawDotUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowNearDrawDotIndirect);
            snowNearDrawDotUnloadOnReload = true;
        }
        if (SNOW_NEAR_DRAW_DOT_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flakes_draw_indirect.glsl"));
            Shader[] stages = loadIndirectDrawStages(source, SNOW_NEAR_DRAW_DOT_DEFINES);
            SNOW_NEAR_DRAW_DOT_VERTEX = stages[0];
            SNOW_NEAR_DRAW_DOT_FRAGMENT = stages[1];
            SNOW_NEAR_DRAW_DOT_BEHIND_VERTEX = stages[2];
            SNOW_NEAR_DRAW_DOT_BEHIND_FRAGMENT = stages[3];
        }
    }

    private static void unloadSnowNearDrawDotIndirect() {
        if (SNOW_NEAR_DRAW_DOT_VERTEX != null) {
            SNOW_NEAR_DRAW_DOT_VERTEX.deleteShader();
            SNOW_NEAR_DRAW_DOT_FRAGMENT.deleteShader();
            SNOW_NEAR_DRAW_DOT_BEHIND_VERTEX.deleteShader();
            SNOW_NEAR_DRAW_DOT_BEHIND_FRAGMENT.deleteShader();
            SNOW_NEAR_DRAW_DOT_VERTEX = null;
            SNOW_NEAR_DRAW_DOT_FRAGMENT = null;
            SNOW_NEAR_DRAW_DOT_BEHIND_VERTEX = null;
            SNOW_NEAR_DRAW_DOT_BEHIND_FRAGMENT = null;
        }
    }

    /**
     * Indirect shaped-flake vertex and fragment stages of snow_flakes_draw_indirect.glsl for foreground and
     * behind-translucent draws on the OpenGL 4.3+ near-snow compute fast path.
     */
    public static Shader getSnowNearDrawShapeVertex() {
        loadSnowNearDrawShapeIndirect();
        return SNOW_NEAR_DRAW_SHAPE_VERTEX;
    }

    public static Shader getSnowNearDrawShapeFragment() {
        loadSnowNearDrawShapeIndirect();
        return SNOW_NEAR_DRAW_SHAPE_FRAGMENT;
    }

    public static Shader getSnowNearDrawShapeBehindVertex() {
        loadSnowNearDrawShapeIndirect();
        return SNOW_NEAR_DRAW_SHAPE_BEHIND_VERTEX;
    }

    public static Shader getSnowNearDrawShapeBehindFragment() {
        loadSnowNearDrawShapeIndirect();
        return SNOW_NEAR_DRAW_SHAPE_BEHIND_FRAGMENT;
    }

    private static void loadSnowNearDrawShapeIndirect() {
        if (!snowNearDrawShapeUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowNearDrawShapeIndirect);
            snowNearDrawShapeUnloadOnReload = true;
        }
        if (SNOW_NEAR_DRAW_SHAPE_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flakes_draw_indirect.glsl"));
            Shader[] stages = loadIndirectDrawStages(source, SNOW_NEAR_DRAW_SHAPE_DEFINES);
            SNOW_NEAR_DRAW_SHAPE_VERTEX = stages[0];
            SNOW_NEAR_DRAW_SHAPE_FRAGMENT = stages[1];
            SNOW_NEAR_DRAW_SHAPE_BEHIND_VERTEX = stages[2];
            SNOW_NEAR_DRAW_SHAPE_BEHIND_FRAGMENT = stages[3];
        }
    }

    private static void unloadSnowNearDrawShapeIndirect() {
        if (SNOW_NEAR_DRAW_SHAPE_VERTEX != null) {
            SNOW_NEAR_DRAW_SHAPE_VERTEX.deleteShader();
            SNOW_NEAR_DRAW_SHAPE_FRAGMENT.deleteShader();
            SNOW_NEAR_DRAW_SHAPE_BEHIND_VERTEX.deleteShader();
            SNOW_NEAR_DRAW_SHAPE_BEHIND_FRAGMENT.deleteShader();
            SNOW_NEAR_DRAW_SHAPE_VERTEX = null;
            SNOW_NEAR_DRAW_SHAPE_FRAGMENT = null;
            SNOW_NEAR_DRAW_SHAPE_BEHIND_VERTEX = null;
            SNOW_NEAR_DRAW_SHAPE_BEHIND_FRAGMENT = null;
        }
    }

    /**
     * Indirect splat vertex and fragment stages of snow_flakes_draw_indirect.glsl for foreground and
     * behind-translucent draws on the OpenGL 4.3+ near-snow compute fast path.
     */
    public static Shader getSnowNearDrawSplatVertex() {
        loadSnowNearDrawSplatIndirect();
        return SNOW_NEAR_DRAW_SPLAT_VERTEX;
    }

    public static Shader getSnowNearDrawSplatFragment() {
        loadSnowNearDrawSplatIndirect();
        return SNOW_NEAR_DRAW_SPLAT_FRAGMENT;
    }

    public static Shader getSnowNearDrawSplatBehindVertex() {
        loadSnowNearDrawSplatIndirect();
        return SNOW_NEAR_DRAW_SPLAT_BEHIND_VERTEX;
    }

    public static Shader getSnowNearDrawSplatBehindFragment() {
        loadSnowNearDrawSplatIndirect();
        return SNOW_NEAR_DRAW_SPLAT_BEHIND_FRAGMENT;
    }

    private static void loadSnowNearDrawSplatIndirect() {
        if (!snowNearDrawSplatUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowNearDrawSplatIndirect);
            snowNearDrawSplatUnloadOnReload = true;
        }
        if (SNOW_NEAR_DRAW_SPLAT_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flakes_draw_indirect.glsl"));
            Shader[] stages = loadIndirectDrawStages(source, SNOW_NEAR_DRAW_SPLAT_DEFINES);
            SNOW_NEAR_DRAW_SPLAT_VERTEX = stages[0];
            SNOW_NEAR_DRAW_SPLAT_FRAGMENT = stages[1];
            SNOW_NEAR_DRAW_SPLAT_BEHIND_VERTEX = stages[2];
            SNOW_NEAR_DRAW_SPLAT_BEHIND_FRAGMENT = stages[3];
        }
    }

    private static void unloadSnowNearDrawSplatIndirect() {
        if (SNOW_NEAR_DRAW_SPLAT_VERTEX != null) {
            SNOW_NEAR_DRAW_SPLAT_VERTEX.deleteShader();
            SNOW_NEAR_DRAW_SPLAT_FRAGMENT.deleteShader();
            SNOW_NEAR_DRAW_SPLAT_BEHIND_VERTEX.deleteShader();
            SNOW_NEAR_DRAW_SPLAT_BEHIND_FRAGMENT.deleteShader();
            SNOW_NEAR_DRAW_SPLAT_VERTEX = null;
            SNOW_NEAR_DRAW_SPLAT_FRAGMENT = null;
            SNOW_NEAR_DRAW_SPLAT_BEHIND_VERTEX = null;
            SNOW_NEAR_DRAW_SPLAT_BEHIND_FRAGMENT = null;
        }
    }

    private static Shader[] loadIndirectDrawStages(String source, String[] defines) {
        Shader[] stages = new Shader[defines.length];
        try {
            for (int stage = 0; stage < stages.length; stage++) {
                Shader.ShaderType type = stage % 2 == 0 ? Shader.ShaderType.VERTEX : Shader.ShaderType.FRAGMENT;
                stages[stage] = Shader.loadShader(type, "#version 430 core\n" + defines[stage] + source);
            }
        } catch (RuntimeException exception) {
            for (Shader loaded : stages) {
                if (loaded != null) {
                    loaded.deleteShader();
                }
            }
            throw exception;
        }
        return stages;
    }

    private static int compileComputeShader(String source) {
        int shaderId = GL20.glCreateShader(GL43.GL_COMPUTE_SHADER);
        if (shaderId == 0) {
            throw new IllegalStateException("Unable to create compute shader object");
        }
        GL20.glShaderSource(shaderId, source);
        GL20.glCompileShader(shaderId);
        if (GL20.glGetShaderi(shaderId, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(shaderId, GL20.glGetShaderi(shaderId, GL20.GL_INFO_LOG_LENGTH));
            GL20.glDeleteShader(shaderId);
            throw new IllegalStateException("Unable to compile compute shader:\n" + log);
        }
        return shaderId;
    }

    private static int compileGeometryShader(String source) {
        int shaderId = GL20.glCreateShader(GL32.GL_GEOMETRY_SHADER);
        if (shaderId == 0) {
            throw new IllegalStateException("Unable to create geometry shader object");
        }
        GL20.glShaderSource(shaderId, source);
        GL20.glCompileShader(shaderId);
        if (GL20.glGetShaderi(shaderId, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(shaderId, GL20.glGetShaderi(shaderId, GL20.GL_INFO_LOG_LENGTH));
            GL20.glDeleteShader(shaderId);
            throw new IllegalStateException("Unable to compile geometry shader:\n" + log);
        }
        return shaderId;
    }

    /**
     * The vertex stage of the debug view of the lamp light field. Both stages are lamp_light.glsl followed by
     * lamp_light_debug.glsl, compiled with a define for each.
     */
    public static Shader getLampLightDebugVertex() {
        loadLampLightDebug();
        return LAMP_LIGHT_DEBUG_VERTEX;
    }

    public static Shader getLampLightDebugFragment() {
        loadLampLightDebug();
        return LAMP_LIGHT_DEBUG_FRAGMENT;
    }

    private static void loadLampLightDebug() {
        if (!lampLightDebugUnloadOnReload) {
            addReloadListener(FHShaders::unloadLampLightDebug);
            lampLightDebugUnloadOnReload = true;
        }
        if (LAMP_LIGHT_DEBUG_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/lamp_light.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/lamp_light_debug.glsl"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX, "#version 150\n#define VERTEX_SHADER\n" + source);
            Shader fragment;
            try {
                fragment = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                        "#version 150\n#define FRAGMENT_SHADER\n" + source);
            } catch (RuntimeException exception) {
                vertex.deleteShader();
                throw exception;
            }
            LAMP_LIGHT_DEBUG_VERTEX = vertex;
            LAMP_LIGHT_DEBUG_FRAGMENT = fragment;
        }
    }

    /**
     * Deletes the stages of the lamp light debug view after a resource reload, so the next use compiles them from the
     * new resources.
     */
    private static void unloadLampLightDebug() {
        if (LAMP_LIGHT_DEBUG_VERTEX != null) {
            LAMP_LIGHT_DEBUG_VERTEX.deleteShader();
            LAMP_LIGHT_DEBUG_FRAGMENT.deleteShader();
            LAMP_LIGHT_DEBUG_VERTEX = null;
            LAMP_LIGHT_DEBUG_FRAGMENT = null;
        }
    }

    /**
     * The vertex stage of the snowfall flake debug view, reading nearStateSoaBuffer when computeState is true or the
     * ping-pong state texture otherwise, compiled on first use.
     */
    public static Shader getSnowDebugFlakesVertex(boolean computeState) {
        if (computeState) {
            loadSnowDebugFlakesCompute();
            return SNOW_DEBUG_FLAKES_COMPUTE_VERTEX;
        }
        loadSnowDebugFlakes();
        return SNOW_DEBUG_FLAKES_VERTEX;
    }

    /**
     * The fragment stage of the snowfall flake debug view, compiled on first use.
     */
    public static Shader getSnowDebugFlakesFragment(boolean computeState) {
        if (computeState) {
            loadSnowDebugFlakesCompute();
            return SNOW_DEBUG_FLAKES_COMPUTE_FRAGMENT;
        }
        loadSnowDebugFlakes();
        return SNOW_DEBUG_FLAKES_FRAGMENT;
    }

    private static void loadSnowDebugFlakes() {
        if (!snowDebugFlakesUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowDebugFlakes);
            snowDebugFlakesUnloadOnReload = true;
        }
        if (SNOW_DEBUG_FLAKES_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_lee.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_debug_flakes.glsl"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX, "#version 150\n#define VERTEX_SHADER\n" + source);
            Shader fragment;
            try {
                fragment = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                        "#version 150\n#define FRAGMENT_SHADER\n" + source);
            } catch (RuntimeException exception) {
                vertex.deleteShader();
                throw exception;
            }
            SNOW_DEBUG_FLAKES_VERTEX = vertex;
            SNOW_DEBUG_FLAKES_FRAGMENT = fragment;
        }
    }

    private static void unloadSnowDebugFlakes() {
        if (SNOW_DEBUG_FLAKES_VERTEX != null) {
            SNOW_DEBUG_FLAKES_VERTEX.deleteShader();
            SNOW_DEBUG_FLAKES_FRAGMENT.deleteShader();
            SNOW_DEBUG_FLAKES_VERTEX = null;
            SNOW_DEBUG_FLAKES_FRAGMENT = null;
        }
    }

    private static void loadSnowDebugFlakesCompute() {
        if (!snowDebugFlakesComputeUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowDebugFlakesCompute);
            snowDebugFlakesComputeUnloadOnReload = true;
        }
        if (SNOW_DEBUG_FLAKES_COMPUTE_VERTEX == null) {
            String source = readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_lee.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_debug_flakes.glsl"));
            Shader vertex = Shader.loadShader(Shader.ShaderType.VERTEX,
                    "#version 430 core\n#define SNOW_DEBUG_COMPUTE_STATE\n#define VERTEX_SHADER\n" + source);
            Shader fragment;
            try {
                fragment = Shader.loadShader(Shader.ShaderType.FRAGMENT,
                        "#version 430 core\n#define SNOW_DEBUG_COMPUTE_STATE\n#define FRAGMENT_SHADER\n" + source);
            } catch (RuntimeException exception) {
                vertex.deleteShader();
                throw exception;
            }
            SNOW_DEBUG_FLAKES_COMPUTE_VERTEX = vertex;
            SNOW_DEBUG_FLAKES_COMPUTE_FRAGMENT = fragment;
        }
    }

    private static void unloadSnowDebugFlakesCompute() {
        if (SNOW_DEBUG_FLAKES_COMPUTE_VERTEX != null) {
            SNOW_DEBUG_FLAKES_COMPUTE_VERTEX.deleteShader();
            SNOW_DEBUG_FLAKES_COMPUTE_FRAGMENT.deleteShader();
            SNOW_DEBUG_FLAKES_COMPUTE_VERTEX = null;
            SNOW_DEBUG_FLAKES_COMPUTE_FRAGMENT = null;
        }
    }

    /**
     * The fragment stage of the surface-projected snowfall debug overlays (lee, cavity, entry, slope), compiled on
     * first use.
     */
    public static Shader getSnowDebugSurface() {
        if (!snowDebugSurfaceUnloadOnReload) {
            addReloadListener(FHShaders::unloadSnowDebugSurface);
            snowDebugSurfaceUnloadOnReload = true;
        }
        if (SNOW_DEBUG_SURFACE == null) {
            String source = "#version 150\n"
                    + readShaderSource(FHMain.rl("shaders/snow_flakes.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_lee.glsl")) + "\n"
                    + readShaderSource(FHMain.rl("shaders/snow_debug_surface.fsh"));
            SNOW_DEBUG_SURFACE = Shader.loadShader(Shader.ShaderType.FRAGMENT, source);
        }
        return SNOW_DEBUG_SURFACE;
    }

    private static void unloadSnowDebugSurface() {
        if (SNOW_DEBUG_SURFACE != null) {
            SNOW_DEBUG_SURFACE.deleteShader();
            SNOW_DEBUG_SURFACE = null;
        }
    }

    private static String readShaderSource(ResourceLocation location) {
        try (BufferedReader reader = Minecraft.getInstance().getResourceManager().openAsReader(location)) {
            return reader.lines().collect(Collectors.joining("\n", "", "\n"));
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read the shader " + location, exception);
        }
    }

    public static Shader getInfraredView() {
        if (INFRARED_VIEW == null) {
        	runAndAddReloadListener(()->INFRARED_VIEW = load(Shader.ShaderType.FRAGMENT, FHMain.rl("infrared_view")));
        }
        return INFRARED_VIEW;
    }
    public static RegionShaders getRegion() {
        if (REGION == null) {
        	runAndAddReloadListener(()->REGION=new RegionShaders(load(Shader.ShaderType.FRAGMENT, FHMain.rl("region_marker")),
        		load(Shader.ShaderType.VERTEX, FHMain.rl("region_marker"))));
        }
        return REGION;
    }
	public static void runAndAddReloadListener(Runnable runnable) {
		runnable.run();
		addReloadListener(runnable);
	}
}
