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

package com.teammoeg.frostedheart.content.climate.render.sky;

import net.minecraftforge.common.ForgeConfigSpec;

import javax.annotation.Nullable;

/**
 * The settings of the calculated sky in the client config group CalculatedSky, with their keys, comments, defaults,
 * and ranges, and what a build does again when one changes. FHConfig defines them all with define, in this order.
 * The command, the status, SkySettings, and the screenshot harness read this table, so a new setting is one constant.
 * Where settings are held as numbers, a switch is 1 when on and 0 when off.
 */
public enum SkySetting {
    EXPOSURE("exposure", "Display exposure of the calculated sky by day.", Rebuilds.NOTHING, 6.0, 0.5, 50.0),
    EXPOSURE_ADAPTS("exposureAdapts", "Lets the exposure adapt to the sky's brightness as the eye does, rising from "
            + "exposure at dusk to nightExposure at night. Off keeps exposure under the sun and nightExposure under "
            + "the moon.", true, null),
    NIGHT_EXPOSURE("nightExposure", "Display exposure of the calculated sky at night, the eye's limit of adaptation "
            + "in the dark. With the moon at its real brightness it sets how bright moonlit nights look.",
            Rebuilds.NOTHING, 30000.0, 1000.0, 1000000.0),
    ADAPTATION_DAY_LUMINANCE("adaptationDayLuminance", "Luminance of the sky in candela per square meter above which "
            + "the exposure stays at exposure. 800 is a clear sky with the sun at the horizon.",
            Rebuilds.NOTHING, 800.0, 1.0, 100000.0),
    ADAPTATION_NIGHT_LUMINANCE("adaptationNightLuminance", "Luminance of the sky in candela per square meter below "
            + "which the exposure is nightExposure. A full moon high in clear air gives a little more, so it lowers "
            + "the exposure a little.", Rebuilds.NOTHING, 0.058, 0.0001, 10.0),
    NANOBOT_OPTICAL_DEPTH("nanobotOpticalDepth", "Vertical optical depth of the nanobot layer at 550 nm. 0.25 is "
            + "about 30 megatons worldwide at the default size.", Rebuilds.TABLES, 0.25, 0.0, 4.0),
    NANOBOT_MEDIAN_NANOMETERS("nanobotMedianNanometers", "Median nanobot diameter in nanometers.", Rebuilds.TABLES,
            100.0, 50.0, 1000.0),
    NANOBOT_SPREAD("nanobotSpread", "Geometric standard deviation of nanobot diameter. Narrow sizes give colored "
            + "skies, wide sizes give white haze.", Rebuilds.TABLES, 1.75, 1.05, 3.0),
    /**
     * IceDepthGrid ends at its maximum.
     */
    ICE_OPTICAL_DEPTH("iceOpticalDepth", "Vertical optical depth of the ice crystal layer, which also draws the "
            + "halos, sun dogs, and arcs. Used while iceFollowsWeather is off.", Rebuilds.NOTHING, 0.1, 0.0, 3.0),
    ICE_FOLLOWS_WEATHER("iceFollowsWeather", "Lets the ice crystal layer follow the weather, thin on clear days and "
            + "thickening over the day before snow.", true, ICE_OPTICAL_DEPTH),
    DUST_EXTINCTION("dustExtinction", "Extinction per kilometer of the diamond dust near the ground, the ice crystals "
            + "in the clear air after snow. Used while dustFollowsWeather is off.", Rebuilds.NOTHING, 0.0, 0.0, 3.0),
    DUST_FOLLOWS_WEATHER("dustFollowsWeather", "Lets the diamond dust follow the weather, forming after each snow and "
            + "gone a climate day later.", true, DUST_EXTINCTION),
    MOONLIGHT_BRIGHTNESS("moonlightBrightness", "Irradiance of the full moon as a share of the sun's, with which the "
            + "moon lights the sky at night. Other phases are dimmer. The real full moon gives 0.0000025.",
            Rebuilds.NOTHING, 0.0000025, 0.0, 0.0001),
    MOONLIGHT_BLUE_SHIFT("moonlightBlueShift", "Color of moonlight, from the moon's own faintly red light at 0 to the "
            + "blue that eyes adapted to the dark see at 1.", Rebuilds.NOTHING, 0.5, 0.0, 1.0),
    MOONLIGHT_SWITCH_DEGREES("moonlightSwitchDegrees", "Sun elevation in degrees below which the moon lights the sky "
            + "instead of the sun. The sun's light fades out over the 3 degrees above it.", Rebuilds.NOTHING, -15.0,
            -18.0, -2.0),
    MOONLIGHT_FADE_DEGREES("moonlightFadeDegrees", "Degrees the sun sinks below moonlightSwitchDegrees while the "
            + "moon's light fades in, and rises before dawn while it fades out.", Rebuilds.NOTHING, 1.0, 0.0, 30.0),
    NIGHT_SKY_FLOOR("nightSkyFloor", "Displayed brightness of a sky with no light at all, such as a night without a "
            + "moon, in the sky and the fog, tinted like moonlight. It stands for the gray that eyes see in complete "
            + "darkness, since the night sky's own glow is too faint to show. Lighter skies take less of it. 0 leaves "
            + "the night black.", Rebuilds.NOTHING, 0.04, 0.0, 0.25),
    STAR_TWILIGHT_DISPLAY("starTwilightDisplay", "Displayed brightness of the sky overhead at which the stars are gone. "
            + "Stars fade as the sky overhead grows brighter toward it, at dusk and a little under a full moon.",
            Rebuilds.NOTHING, 0.25, 0.01, 1.0),
    PILLAR_BRIGHTNESS("pillarBrightness", "Brightness of light pillars, as a factor on their calibrated brightness.",
            Rebuilds.NOTHING, 0.3, 0.0, 10.0),
    PILLAR_NEAR_FADE("pillarNearFade", "Distance in blocks from the eye beyond which ice crystals fully show light "
            + "pillars. Nearer crystals fade out down to a quarter of it, since too few of them line up to show a "
            + "smooth pillar. 0 shows them all.", Rebuilds.NOTHING, 8.0, 0.0, 64.0),
    PILLAR_CRYSTAL_SIZE("pillarCrystalSize", "Diameter in micrometers of the plate crystals that show light pillars. "
            + "Each pixel of a pillar shows only the crystals that line up in it, so near pillars glitter and far ones "
            + "look smooth. Larger crystals are fewer and glitter more. 0 draws smooth pillars.", Rebuilds.NOTHING,
            65.0, 0.0, 1000.0),
    PILLAR_TWINKLE_SECONDS("pillarTwinkleSeconds", "Seconds over which the glittering crystals of light pillars change "
            + "while the eye stands still. Moving the eye changes them faster.", Rebuilds.NOTHING, 0.25, 0.02, 5.0),
    PILLAR_TEXEL_DEGREES("pillarTexelDegrees", "Size in degrees of the square cells that light pillars are drawn in. "
            + "Each pillar has its own grid standing on its light, so the cells stay on the pillar as the eye moves. "
            + "0 draws pillars per pixel.", Rebuilds.NOTHING, 0.25, 0.0, 2.0),
    PILLAR_FADE_IN_SIGMAS("pillarFadeInSigmas", "Height of the fade in at the bottom of light pillars, in standard "
            + "deviations of the tilt of their plate crystals, so pillars of wobbling plates fade in over a longer "
            + "way. 0 starts them on a line.", Rebuilds.NOTHING, 2.0, 0.0, 8.0),
    PILLAR_BASE_SHARE("pillarBaseShare", "Share of their light that light pillars show at the bottom of their fade "
            + "in, rising to all of it at its top, on top of the fade in itself.", Rebuilds.NOTHING, 0.5, 0.0, 1.0),
    PILLAR_DEPTH_BAND("pillarDepthBand", "Distance in blocks on each side of a light over which the scene in front "
            + "of it hides its light pillar. Nearer scene hides the pillar, farther scene shows it.", Rebuilds.NOTHING,
            0.5, 0.0, 4.0),
    DUST_GLITTER_BRIGHTNESS("dustGlitterBrightness", "Brightness of the glints of diamond dust near the eye, as a "
            + "factor on their calibrated brightness. 0 draws none.", Rebuilds.NOTHING, 2.0, 0.0, 10.0),
    DUST_GLITTER_PLAIN_SHARE("dustGlitterPlainShare", "Share of the glints of diamond dust that show in directions "
            + "away from the halos. On the 22 degree halo, the sun dogs, and the pillars all of them show.",
            Rebuilds.NOTHING, 0.2, 0.0, 1.0),
    DUST_GLITTER_FALL_SPEED("dustGlitterFallSpeed", "Speed in blocks per second at which the glints of diamond dust "
            + "fall, give or take 30%, each within 30 degrees of straight down.", Rebuilds.NOTHING, 2.0, 0.0, 3.0),
    DUST_GLITTER_COUNT("dustGlitterCount", "Points drawn for the glints of diamond dust in a cube of 32 blocks around "
            + "the eye. Each lights a falling crystal for a moment once a life, in a new place each time. Those "
            + "within 16 blocks show where the dust is dense. 0 draws none.", Rebuilds.NOTHING, 32768.0,
            0.0, 65536.0),
    DUST_GLITTER_SIZE("dustGlitterSize", "Width in pixels at half its peak of the core of a glint of diamond dust 6 "
            + "blocks away, in a window 1080 pixels high. Larger windows scale it. Bright glints saturate and show "
            + "wider.", Rebuilds.NOTHING, 3.5, 0.5, 8.0),
    DUST_GLITTER_SIZE_SPREAD("dustGlitterSizeSpread", "How much glints of diamond dust grow nearer the eye and shrink "
            + "farther away. Their width goes as 6 blocks over their distance to this power, from a quarter to 4 "
            + "times dustGlitterSize, with their light spread over it. 0 draws all at the same size.",
            Rebuilds.NOTHING, 1.5, 0.0, 2.0),
    DUST_GLITTER_LIT_SECONDS("dustGlitterLitSeconds", "Median time in seconds a glint of diamond dust stays lit. Lit "
            + "times spread from 0.6 to 3.5 times it, and each crystal's life lasts 5 to 10 times it.",
            Rebuilds.NOTHING, 1.0, 0.2, 4.0),
    DUST_GLITTER_OPEN_AIR("dustGlitterOpenAir", "Shows glints of diamond dust only where their crystals could have "
            + "fallen, so none show under roofs, glass, or trees, or in caves.", true, null),
    DUST_LAMP_GLITTER("dustLampGlitter", "Brightness of the glints of diamond dust that torches, lamps, and other "
            + "blocks giving light make, at full block light, in vanilla's block light color. They show day and night "
            + "within 16 blocks, as many as dustGlitterPlainShare. 0 draws none.", Rebuilds.NOTHING, 1.0, 0.0, 10.0),
    TEXEL_DEGREES("texelDegrees", "Size of the sky's square texels in degrees. They are fixed to the sky like the "
            + "sun's texture. 0 draws a smooth sky.", Rebuilds.HALOS, 0.5, 0.0, 5.0),
    CLOUDS_ENABLED("cloudsEnabled", "Draws volumetric clouds above the world with the calculated sky, in place of "
            + "vanilla clouds. Respects the Clouds video setting and turns off while a shader pack is active.",
            true, null),
    CLOUD_BASE_ALTITUDE("cloudBaseAltitude", "Base altitude of the volumetric cloud deck in blocks above sea level, "
            + "kept strictly above world build height.", Rebuilds.NOTHING, 800.0, 320.0, 2500.0),
    CLOUD_THICKNESS("cloudThickness", "Vertical thickness of the volumetric cloud deck in blocks.", Rebuilds.NOTHING,
            550.0, 120.0, 1500.0),
    CLOUD_CURVATURE_RADIUS("cloudCurvatureRadius", "Curvature radius in blocks of the cloud shell above the horizon.",
            Rebuilds.NOTHING, 40000.0, 10000.0, 100000.0),
    CLOUD_PARALLAX_SCALE("cloudParallaxScale", "Share of horizontal camera motion applied to the cloud deck. 1 gives "
            + "full world-anchored parallax and 0 locks the deck overhead like a sky dome.", Rebuilds.NOTHING, 1.0,
            0.0, 1.0),
    CLOUD_WIND_SPEED_SCALE("cloudWindSpeedScale", "Multiplier on the weather wind speed added to the cloud deck's base "
            + "drift speed.", Rebuilds.NOTHING, 2.5, 0.0, 10.0),
    CLOUD_FORWARD_SCATTER("cloudForwardScatter", "Forward Henyey-Greenstein asymmetry g0 for cloud silver linings.",
            Rebuilds.NOTHING, 0.80, 0.0, 0.95),
    CLOUD_BACK_SCATTER("cloudBackScatter", "Backward Henyey-Greenstein asymmetry g1 for anti-solar cloud shaping.",
            Rebuilds.NOTHING, -0.25, -0.8, 0.0),
    CLOUD_BACK_SCATTER_WEIGHT("cloudBackScatterWeight", "Blend weight of the backward lobe in the dual-lobe cloud "
            + "phase function.", Rebuilds.NOTHING, 0.35, 0.0, 1.0),
    CLOUD_POWDER_STRENGTH("cloudPowderStrength", "Strength of in-scattering crevice darkening on shadowed and "
            + "anti-solar cloud edges.", Rebuilds.NOTHING, 0.55, 0.0, 1.0),
    CLOUD_GROUND_BOUNCE_WEIGHT("cloudGroundBounceWeight", "Weight of upward snow-pack bounce radiance on cloud "
            + "undersides.", Rebuilds.NOTHING, 0.45, 0.0, 1.0),
    CLOUD_DAYLIGHT_DIMMING("cloudDaylightDimming", "Maximum share by which a full overcast cloud deck dims terrain "
            + "daylight. 0 disables cloud daylight dimming.", Rebuilds.NOTHING, 0.60, 0.0, 0.85),
    CLOUD_HORIZON_OVERCAST("cloudHorizonOvercast", "Strength of horizon fog desaturation and overcast blending under "
            + "heavy cloud cover. 0 disables cloud horizon modulation.", Rebuilds.NOTHING, 0.75, 0.0, 1.0),
    CLOUD_FACE_SIZE("cloudFaceSize", "Resolution per edge of each cloud cubemap face, snapped to 192, 256, 384, or "
            + "512.", Rebuilds.NOTHING, 384.0, 192.0, 512.0),
    CLOUD_SLICE_COUNT("cloudSliceCount", "Number of spatial slices used to amortize each cloud cubemap update across "
            + "frames, snapped to 1, 6, 12, or 16.", Rebuilds.NOTHING, 12.0, 1.0, 16.0),
    CLOUD_VIEW_STEPS("cloudViewSteps", "Fine ray-march step count through the cloud layer.", Rebuilds.NOTHING, 48.0,
            24.0, 64.0),
    CLOUD_LIGHT_STEPS("cloudLightSteps", "Light-march tap count toward the sun or moon per cloud sample (3 to 5).",
            Rebuilds.NOTHING, 4.0, 3.0, 5.0),
    SNOW_ENABLED("snowEnabled", "Draws the falling snow near the eye with the weather fog, in place of vanilla's snow. "
            + "It draws only while the weather fog draws.", true, null),
    SNOW_FLAKE_SHARE("snowFlakeShare", "Share of the fog's extinction at the eye that the snowflakes near the eye "
            + "cover, which sets how many draw. They follow the snowfall, the storm and the height as the fog does.",
            Rebuilds.NOTHING, 0.5, 0.0, 1.0),
    SNOW_FLAKE_SIZE("snowFlakeSize", "Mean width in blocks of a round snowflake that blocks as much light as one "
            + "flake, whose lacy shape draws wider. Larger flakes are fewer at the same share. This is the width at "
            + "-30 C in light wind, and colder snow and strong wind draw finer flakes, warmer snow coarser ones.",
            Rebuilds.NOTHING, 0.08, 0.01, 0.5),
    SNOW_FALL_SPEED("snowFallSpeed", "Median speed in blocks per second at which snowflakes fall in plain snowfall, "
            + "give or take a third. This is the speed at -30 C in light wind, and colder snow and strong wind fall "
            + "slower, warmer snow faster.", Rebuilds.NOTHING, 0.6, 0.05, 5.0),
    SNOW_BLIZZARD_FALL_SPEED("snowBlizzardFallSpeed", "Median speed in blocks per second at which snowflakes fall in "
            + "a full blizzard at -30 C in light wind. Plain snowfall uses snowFallSpeed and blends toward this as the "
            + "storm grows, and the temperature and the wind scale both alike.", Rebuilds.NOTHING, 1.8, 0.05, 5.0),
    SNOW_WIND_SHARE("snowWindShare", "Share of the wind speed that snowflakes and the lee map follow, while the fog "
            + "keeps the full wind.", Rebuilds.NOTHING, 0.5, 0.0, 1.0),
    SNOW_MAX_DRIFT("snowMaxDrift", "Most blocks that snowflakes drift sideways for each block of base fall in plain "
            + "snowfall. Drift rises smoothly with the wind toward this limit without turning ordinary snowfall "
            + "horizontal. 0 makes flakes fall straight.", Rebuilds.NOTHING, 4.0, 0.0, 10.0),
    SNOW_BLIZZARD_MAX_DRIFT("snowBlizzardMaxDrift", "Most blocks that snowflakes drift sideways for each block of base "
            + "fall in a full blizzard. Plain snowfall uses snowMaxDrift and blends toward this as the storm grows. 0 "
            + "makes blizzard flakes fall straight.", Rebuilds.NOTHING, 10.0, 0.0, 20.0),
    SNOW_FLUTTER("snowFlutter", "Mean radius in blocks of the circles that snowflakes trace while they fall. 0 makes "
            + "them fall straight.", Rebuilds.NOTHING, 0.15, 0.0, 1.0),
    SNOW_STREAK_SECONDS("snowStreakSeconds", "Seconds of motion that a snowflake is smeared over, like a camera's "
            + "shutter, at most its own radius once its shape shows. 0 does not smear.", Rebuilds.NOTHING, 0.02, 0.0,
            0.2),
    SNOW_FLAKE_BRIGHTNESS("snowFlakeBrightness", "Brightness of snowflakes as a factor on the fog's color. Above 1 "
            + "they show against the fog.", Rebuilds.NOTHING, 1.0, 0.0, 4.0),
    SNOW_NEAR_RADIUS("snowNearRadius", "Distance in blocks from the eye out to which snowflakes are drawn. Larger "
            + "draws more flakes at the same share.", Rebuilds.NOTHING, 18.0, 8.0, 32.0),
    SNOW_MAX_FLAKES("snowMaxFlakes", "Active cap on near falling and blowing snowflake slots inside the fixed 131072 "
            + "buffers, snapped to multiples of 512. Smaller costs less GPU time.", Rebuilds.NOTHING, 98304.0, 16384.0,
            131072.0),
    SNOW_ADAPTIVE_BOX("snowAdaptiveBox", "Shrinks the snowflake box around the eye in discrete steps when fine cold "
            + "snow or blizzards would exceed the flake limit, keeping near snow dense. Off keeps twice "
            + "snowNearRadius.", true, null),
    SNOW_FAR_FIELD("snowFarField", "Draws nested world-anchored snowfall shells beyond the near flake box so snow "
            + "continues seamlessly across open terrain and outside distant openings.", true, null),
    SNOW_FAR_SHELLS("snowFarShells", "Number of nested far-field snowfall shells drawn beyond the near flake box, "
            + "from 1 to 3. Fewer costs less GPU time and ends far snow closer to the eye.", Rebuilds.NOTHING, 3.0, 1.0,
            3.0),
    SNOW_FAR_BUDGET_SCALE("snowFarBudgetScale", "Multiplier on each far-field shell's flake budget before density "
            + "compensation. Smaller costs less GPU time.", Rebuilds.NOTHING, 0.65, 0.25, 1.5),
    SNOW_COLLISION("snowCollision", "Stops snowflakes at the blocks they hit. A stopped flake shows again only after "
            + "it leaves the space around the eye. Off lets flakes fall through blocks.", true, null),
    SNOW_SPLAT_SECONDS("snowSplatSeconds", "Seconds that a snowflake stopped by a block shows as a splat on it, "
            + "fading over the second half. 0 leaves no splats.", Rebuilds.NOTHING, 1.5, 0.0, 10.0),
    SNOW_LEE("snowLee", "Holds falling snow out of the lee behind walls, buildings and ridges along the wind, and "
            + "pulls flakes down into it. Ignores leaves and obstacles narrower than 3 blocks across the wind.",
            true, null),
    SNOW_LEE_FILL("snowLeeFill", "Extra downward slope added to the lee surface behind obstacles, in blocks dropped "
            + "per block downwind, setting how quickly snow curls back down into a lee. 0 keeps straight flake paths.",
            Rebuilds.NOTHING, 0.15, 0.0, 2.0),
    SNOW_LEE_BAND("snowLeeBand", "Height in blocks above the lee surface over which falling snow fades back in. 0 "
            + "gives a sharp edge.", Rebuilds.NOTHING, 3.0, 0.0, 16.0),
    SNOW_CAVITY_BRAKE_LENGTH("snowCavityBrakeLength", "Depth in blocks below a ravine or street's braking ceiling "
            + "over which horizontal snowflake wind eases down smoothly. 0 brakes right at the ceiling.",
            Rebuilds.NOTHING, 2.0, 0.0, 16.0),
    SNOW_CAVITY_SWIRL("snowCavitySwirl", "Blocks by which the circles that snowflakes trace grow below a ravine or "
            + "street's braking ceiling, so braked flakes swirl instead of falling straight. 0 keeps the usual "
            + "circles.",
            Rebuilds.NOTHING, 0.25, 0.0, 4.0),
    SNOW_CAVITY_DOWNDRAFT("snowCavityDowndraft", "Share of the wind that braking takes from snowflakes below a ravine "
            + "or street's braking ceiling that pulls them down instead, so they fall faster there and fewer show in "
            + "the air at once. 0 lets them fall at their own speed.", Rebuilds.NOTHING, 0.5, 0.0, 1.0),
    SNOW_INERTIA("snowInertia", "Scales how slowly snowflakes adjust to changing wind and gusts. 1 uses each crystal "
            + "type's physical response time, and 0 turns inertia off.", Rebuilds.NOTHING, 1.0, 0.0, 4.0),
    SNOW_TURBULENCE("snowTurbulence", "Strength of 3D swirling turbulence and gusts in falling snow, as a multiple of "
            + "the flakes' mean horizontal drift. 0 turns turbulence off.", Rebuilds.NOTHING, 0.5, 0.0, 3.0),
    SNOW_TURBULENCE_SCALE("snowTurbulenceScale", "Scale multiplier on the 64-block and 41-block 3D turbulence tiles, "
            + "at least 1 so both tiles stay larger than the snowflake box.", Rebuilds.NOTHING, 1.0, 1.0, 4.0),
    FOG_ENABLED("fogEnabled", "Draws the fog of snow and blizzards with the calculated sky, thicker in valleys "
            + "and thinner on hills, and as far at every render distance. Off keeps the older fog, which is a share "
            + "of the render distance.", true, null),
    FOG_SNOW_VISIBILITY("fogSnowVisibility", "Distance in blocks at sea level at which terrain fades into the "
            + "fog of snowfall, keeping 2% of its contrast. The fog thins above sea level and thickens below it, as "
            + "fogHeightScale sets.", Rebuilds.NOTHING, 300.0, 8.0, 2048.0),
    FOG_BLIZZARD_VISIBILITY("fogBlizzardVisibility", "Distance in blocks at sea level at which terrain fades into "
            + "the fog of a blizzard, keeping 2% of its contrast.", Rebuilds.NOTHING, 80.0, 4.0, 2048.0),
    FOG_HEIGHT_SCALE("fogHeightScale", "Height in blocks over which the fog of snow and blizzards thins by a factor "
            + "of about 2.7 going up from sea level, and thickens by the same factor going down.", Rebuilds.NOTHING,
            128.0, 16.0, 1024.0),
    FOG_LEAF_POROSITY("fogLeafPorosity", "Share of a face that leaves let falling snow and its fog through, so fog "
            + "thins under a canopy. 0 makes leaves as closed as stone, and 1 as open as air.", Rebuilds.NOTHING, 0.3,
            0.0, 1.0),
    FOG_FIELD_BUDGET_MICROS("fogFieldBudgetMicros", "Microseconds per frame spent reading blocks and finding where "
            + "snow reaches, for the fog's shelter. More makes the fog settle sooner after a teleport and keep up in "
            + "fast flight, at a cost in frame time.", Rebuilds.NOTHING, 500.0, 50.0, 5000.0),
    LAMP_FIELD_BUDGET_MICROS("lampFieldBudgetMicros", "Microseconds per frame spent reading the block light of lamps "
            + "for the light they give the fog, the snow, and diamond dust. More makes far lamps show sooner after a "
            + "teleport and keep up in fast flight, at a cost in frame time.", Rebuilds.NOTHING, 500.0, 50.0, 5000.0),
    FOG_SNOW_DECAY_LENGTH("fogSnowDecayLength", "Distance in blocks over which the fog of snowfall thins going under "
            + "cover, by a factor of about 2.7. Larger lets snow fog reach deeper under porches and canopies.",
            Rebuilds.NOTHING, 1.5, 0.25, 4.3),
    FOG_BLIZZARD_DECAY_LENGTH("fogBlizzardDecayLength", "The same for a blizzard, whose wind drives the snow deeper "
            + "under cover.", Rebuilds.NOTHING, 4.0, 0.25, 4.3),
    FOG_FIELD_RADIUS("fogFieldRadius", "Distance in blocks around the eye within which the fog follows every block of "
            + "shelter. Beyond it, the fog follows the height of the highest block of each column. More costs GPU "
            + "time.", Rebuilds.NOTHING, 28.0, 12.0, 40.0),
    FOG_FROXEL_DIVISOR("fogFroxelDivisor", "Pixels per side of the columns that the weather fog is walked in. Larger "
            + "costs less GPU time and blurs the fog of thin shelters; smaller costs more. The fog of open air stays "
            + "exact at every value.", Rebuilds.NOTHING, 10.0, 4.0, 16.0),
    FOG_FROXEL_SLICES("fogFroxelSlices", "Depth slices of the fog's grid from the eye out to fogFroxelRange, rounded "
            + "to a multiple of 8. More keeps the fog's depth profile sharper through structures and costs a little "
            + "GPU time.", Rebuilds.NOTHING, 32.0, 32.0, 64.0),
    FOG_FROXEL_RANGE("fogFroxelRange", "Distance in blocks out to which the fog's grid is walked. Beyond it the fog "
            + "counts as open air, and cover that far away is ignored.", Rebuilds.NOTHING, 160.0, 64.0, 512.0),
    FOG_SNOW_STRUCTURE_SHARE("fogSnowStructureShare", "Share of the fog of snowfall that gathers into moving "
            + "structures, with the rest spread thin as clear air between them. 0 draws fog of an even density, and "
            + "the mean visibility is the same at every share.", Rebuilds.NOTHING, 0.3, 0.0, 1.0),
    FOG_BLIZZARD_STRUCTURE_SHARE("fogBlizzardStructureShare", "The same for a blizzard.", Rebuilds.NOTHING, 0.2, 0.0,
            1.0),
    FOG_STRUCTURE_COVERAGE("fogStructureCoverage", "Share of space that the fog structures fill. Smaller gives fewer "
            + "and denser structures with more clear air between them.", Rebuilds.NOTHING, 0.25, 0.05, 1.0),
    FOG_STRUCTURE_SIZE("fogStructureSize", "Spacing in blocks of the fog structures across the wind. Their wisps are "
            + "about an eighth of this.", Rebuilds.NOTHING, 16.0, 16.0, 512.0),
    FOG_STRUCTURE_STRETCH("fogStructureStretch", "How many times longer the fog structures are along the wind than "
            + "across it.", Rebuilds.NOTHING, 1.5, 1.0, 6.0),
    FOG_STRUCTURE_EROSION("fogStructureErosion", "How much a fine pattern eats the edges of the fog structures into "
            + "wisps, near the eye only. 0 leaves smooth edges.", Rebuilds.NOTHING, 0.5, 0.0, 0.9),
    FOG_STRUCTURE_RANGE("fogStructureRange", "Distance in blocks out to which the fog shows structures. Beyond it the "
            + "fog has its mean density. More costs GPU time.", Rebuilds.NOTHING, 80.0, 32.0, 160.0),
    FOG_WIND_SCALE("fogWindScale", "Wind speed in blocks per second at the wind level 100, which sets how fast the "
            + "structures of the fog drift along with it.", Rebuilds.NOTHING, 12.0, 0.0, 40.0),
    FOG_CAVITY_SHARE("fogCavityShare", "Lowest fog density share deep inside a narrow open-sky ravine or walled "
            + "cavity in windy weather, while falling snow still enters it. 1 turns cavity thinning off.",
            Rebuilds.NOTHING, 0.0, 0.0, 1.0),
    FOG_LAMP_LIGHT("fogLampLight", "Strength of the glow that lamps give the weather fog around them. 1 lights the "
            + "fog as vanilla lights a white block at the same block light, and 0 turns the glow off.",
            Rebuilds.NOTHING, 1.0, 0.0, 4.0),
    FOG_LAMP_DIVISOR("fogLampDivisor", "Pixels per side of the pixels that the lamp glow of the weather fog is "
            + "marched in. Larger costs less GPU time and softens the glow's edges at walls and trees.",
            Rebuilds.NOTHING, 4.0, 1.0, 8.0),
    FOG_LAMP_STEP_CELLS("fogLampStepCells", "Cascade cell stride of the lamp fog 3D DDA march, snapped to 1, 2, or 4. "
            + "Larger costs less GPU time and softens close lamp glow transitions.",
            Rebuilds.NOTHING, 4.0, 1.0, 4.0),
    WEATHER_BLOWING_ENABLED("weatherBlowingEnabled", "Draws the low drifting and blowing snow fog layer above open "
            + "snow in strong wind. Off leaves only falling snow fog.", true, null),
    WEATHER_BLOWING_VISIBILITY("weatherBlowingVisibility", "Visibility in blocks right at the snow surface at full "
            + "blowing snow, keeping 2% of its contrast. The layer thins quickly with height above the ground.",
            Rebuilds.NOTHING, 32.0, 4.0, 512.0),
    WEATHER_BLOWING_GRAINS("weatherBlowingGrains", "Draws near-ground blowing snow grains while strong wind lifts "
            + "snow off the ground. Off leaves only the blowing snow fog layer.", true, null),
    FOG_DAY_ENABLED("fogDayEnabled", "Draws calm humid valley fog from after sunset until after sunrise. Off turns "
            + "fog days off.", true, null),
    FOG_DAY_VISIBILITY("fogDayVisibility", "Visibility in blocks inside a full fog day valley layer, keeping 2% of "
            + "its contrast. Higher makes valley fog thinner.", Rebuilds.NOTHING, 48.0, 8.0, 512.0),
    FOG_DAY_TOP_ABOVE_SEA("fogDayTopAboveSea", "Height in blocks above sea level where the valley fog layer ends. "
            + "Hills above this height stay clear.", Rebuilds.NOTHING, 16.0, -32.0, 128.0);

    /**
     * What a build does again when a setting changes. The views are built again with either part.
     */
    public enum Rebuilds {
        /**
         * Nothing, because the setting is read every frame.
         */
        NOTHING,
        /**
         * The tables of every ice depth.
         */
        TABLES,
        /**
         * The halo profile and the halo maps, which are blurred by the texel size.
         */
        HALOS
    }

    private final String key;
    private final String comment;
    private final Rebuilds rebuilds;
    private final boolean isSwitch;
    private final double defaultValue;
    private final double minimum;
    private final double maximum;
    @Nullable
    private final SkySetting manualValue;
    @Nullable
    private ForgeConfigSpec.DoubleValue numberValue;
    @Nullable
    private ForgeConfigSpec.BooleanValue switchValue;

    SkySetting(String key, String comment, Rebuilds rebuilds, double defaultValue, double minimum, double maximum) {
        this.key = key;
        this.comment = comment;
        this.rebuilds = rebuilds;
        this.isSwitch = false;
        this.defaultValue = defaultValue;
        this.minimum = minimum;
        this.maximum = maximum;
        this.manualValue = null;
    }

    /**
     * A switch, which is read every frame. While it is off, the manual value takes its place.
     */
    SkySetting(String key, String comment, boolean defaultOn, @Nullable SkySetting manualValue) {
        this.key = key;
        this.comment = comment;
        this.rebuilds = Rebuilds.NOTHING;
        this.isSwitch = true;
        this.defaultValue = defaultOn ? 1.0 : 0.0;
        this.minimum = 0.0;
        this.maximum = 1.0;
        this.manualValue = manualValue;
    }

    /**
     * Defines every setting in the config the builder builds, in the order of the constants.
     */
    public static void define(ForgeConfigSpec.Builder builder) {
        for (SkySetting setting : values()) {
            builder.comment(setting.comment);
            if (setting.isSwitch) {
                setting.switchValue = builder.define(setting.key, setting.defaultValue != 0.0);
            } else {
                setting.numberValue = builder.defineInRange(setting.key, setting.defaultValue, setting.minimum,
                        setting.maximum);
            }
        }
    }

    /**
     * The value in the client config.
     */
    public double get() {
        if (isSwitch) {
            return switchValue.get() ? 1.0 : 0.0;
        }
        return numberValue.get();
    }

    /**
     * Whether the switch is on in the client config.
     */
    public boolean isOn() {
        return get() != 0.0;
    }

    /**
     * Sets the value in the client config without saving the config file.
     */
    public void set(double value) {
        if (isSwitch) {
            switchValue.set(value != 0.0);
        } else {
            numberValue.set(value);
        }
    }

    /**
     * Saves the client config file, which writes every value in it.
     */
    public void save() {
        if (isSwitch) {
            switchValue.save();
        } else {
            numberValue.save();
        }
    }

    public String key() {
        return key;
    }

    public Rebuilds rebuilds() {
        return rebuilds;
    }

    public boolean isSwitch() {
        return isSwitch;
    }

    public double defaultValue() {
        return defaultValue;
    }

    public double minimum() {
        return minimum;
    }

    public double maximum() {
        return maximum;
    }

    /**
     * The setting used in place of this switch while it is off, or null.
     */
    @Nullable
    public SkySetting manualValue() {
        return manualValue;
    }
}
