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

package com.teammoeg.frostedheart.mixin.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.bootstrap.reference.FHParticleTypes;
import com.teammoeg.frostedheart.bootstrap.reference.FHSoundEvents;
import com.teammoeg.frostedheart.content.climate.render.InfraredViewRenderer;
import com.teammoeg.frostedheart.content.climate.render.cloud.CloudRenderer;
import com.teammoeg.frostedheart.content.climate.render.fog.ClimateWeather;
import com.teammoeg.frostedheart.content.climate.render.fog.SnowfallRenderer;
import com.teammoeg.frostedheart.content.climate.render.fog.WeatherFogRenderer;
import com.teammoeg.frostedheart.content.climate.render.fog.WeatherLaw;
import com.teammoeg.frostedheart.content.climate.render.sky.CalculatedSkyRenderer;
import com.teammoeg.frostedheart.content.climate.render.weather.ClientWeatherFrame;
import com.teammoeg.frostedheart.content.climate.render.weather.ClientWeatherState;
import com.teammoeg.frostedheart.content.climate.render.weather.SpatialWeatherRenderer;
import com.teammoeg.frostedheart.content.climate.render.weather.WeatherRenderingMode;
import com.teammoeg.frostedheart.content.climate.sound.ClientWeatherSound;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Random;

/**
 * Used to render blizzard
 * Set priority to 1 for injecting earlier than Primal Winter.
 *
 * @author alcatrazEscapee, yuesha-yc
 * <p>
 * License: MIT
 */
@OnlyIn(Dist.CLIENT)
@Mixin(value = LevelRenderer.class, priority = 1)
public abstract class LevelRendererMixin {
    @Shadow
    @Final
    private static ResourceLocation SNOW_LOCATION;
    @Shadow
    @Final
    private static ResourceLocation MOON_LOCATION;

    @Shadow
    @Final
    private Minecraft minecraft;
    @Shadow
    private ClientLevel level;
    @Shadow
    private int ticks;
    @Shadow
    private int rainSoundTime;
    private int windSoundTime;

    /** Custom and Vanilla precipitation have exactly one owner for the frame. */
    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void frostedheart$selectPrecipitationOwner(LightTexture manager, float partialTicks,
                                                       double x, double y, double z, CallbackInfo ci) {
        if (ClientWeatherFrame.INSTANCE.ownsPrecipitation() || SnowfallRenderer.ownsPrecipitation(level)) {
            ci.cancel();
            return;
        }
        if (level != null && WeatherFogRenderer.isActive(level)) {
            WeatherLaw law = ClimateWeather.law();
            if (!law.isColdEnoughToSnow() || !(law.snowfallIntensity() > 0.0)) {
                ci.cancel();
            }
        }
    }

    /**
     * Capture camera pose for infrared view rendering.
     *
     * @author KilaBash
     */
    @Inject(method = "renderLevel", at = @At(value = "HEAD"))
    private void beforeRenderLever(PoseStack pPoseStack, float pPartialTick, long pFinishNanoTime, boolean pRenderBlockOutline, Camera pCamera, GameRenderer pGameRenderer, LightTexture pLightTexture, Matrix4f pProjectionMatrix, CallbackInfo ci) {
        InfraredViewRenderer.setCameraPose(pPoseStack);
        WeatherFogRenderer.beginFrame(pCamera, pPartialTick);
        WeatherRenderingMode mode = FHConfig.CLIENT.weatherRenderChanges.get()
                ? FHConfig.CLIENT.weatherRenderingMode.get()
                : WeatherRenderingMode.COMPATIBILITY;
        if (SpatialWeatherRenderer.INSTANCE.isQuarantined(level.dimension()) || WeatherFogRenderer.isActive(level)) {
            mode = WeatherRenderingMode.COMPATIBILITY;
        }
        var cameraPosition = pCamera.getPosition();
        ClientWeatherFrame.INSTANCE.begin(ClientWeatherState.INSTANCE, mode,
                cameraPosition.x, cameraPosition.y, cameraPosition.z, pPartialTick);
    }

    /** Limit the weather used for sky lighting to world rendering. */
    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void frostedheart$finishWeatherFrame(CallbackInfo ci) {
        ClientWeatherFrame.INSTANCE.finishWorldDraw();
    }

    /**
     * Draws the calculated sky and its sun over the vanilla sky dome, so vanilla still draws the moon and stars on top.
     */
    @Inject(method = "renderSky", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/VertexBuffer;unbind()V", ordinal = 0, shift = At.Shift.AFTER), require = 0)
    private void frostedheart$drawCalculatedSky(PoseStack poseStack, Matrix4f projectionMatrix, float partialTick,
                                                Camera camera, boolean isFoggy, Runnable skyFogSetup, CallbackInfo ci) {
        CalculatedSkyRenderer.render(level, poseStack, projectionMatrix, partialTick, camera);
    }

    /**
     * Gives the vanilla sun quad no size when the calculated sky drew its own sun.
     */
    @ModifyConstant(method = "renderSky", constant = @Constant(floatValue = 30.0F, ordinal = 0), require = 0)
    private float frostedheart$hideVanillaSun(float sunHalfSize) {
        return CalculatedSkyRenderer.isSunDrawn() ? 0.0F : sunHalfSize;
    }

    /**
     * Gives vanilla's moon quad no size when volumetric clouds draw the cloud-occluded moon quad in its place.
     */
    @ModifyConstant(method = "renderSky", constant = @Constant(floatValue = 20.0F, ordinal = 0), require = 0)
    private float frostedheart$hideVanillaMoon(float moonHalfSize) {
        return CloudRenderer.isDrawnThisFrame() ? 0.0F : moonHalfSize;
    }

    /**
     * Draws vanilla's moon texture occluded by the volumetric cloud cubemap when volumetric clouds drew this frame.
     */
    @Inject(method = "renderSky", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/BufferUploader;drawWithShader(Lcom/mojang/blaze3d/vertex/BufferBuilder$RenderedBuffer;)V", ordinal = 2, shift = At.Shift.AFTER), require = 0)
    private void frostedheart$drawCloudOccludedMoon(PoseStack poseStack, Matrix4f projectionMatrix, float partialTick,
                                                    Camera camera, boolean isFoggy, Runnable skyFogSetup, CallbackInfo ci) {
        if (CloudRenderer.isDrawnThisFrame()) {
            CloudRenderer.drawMoon(level, poseStack, projectionMatrix, partialTick, MOON_LOCATION);
        }
    }

    /**
     * Routes vanilla's starBuffer draw through the cloud-occluded star shader when volumetric clouds drew this frame.
     */
    @Redirect(method = "renderSky", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/VertexBuffer;drawWithShader(Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;Lnet/minecraft/client/renderer/ShaderInstance;)V", ordinal = 1), require = 0)
    private void frostedheart$drawCloudOccludedStars(VertexBuffer starBuffer, Matrix4f modelViewMatrix,
                                                     Matrix4f projectionMatrix, ShaderInstance shader,
                                                     PoseStack poseStack, Matrix4f skyProjection, float partialTick,
                                                     Camera camera, boolean isFoggy, Runnable skyFogSetup) {
        if (CloudRenderer.isDrawnThisFrame()) {
            CloudRenderer.drawStars(starBuffer, level, modelViewMatrix, projectionMatrix, partialTick);
        } else {
            starBuffer.drawWithShader(modelViewMatrix, projectionMatrix, shader);
        }
    }

    /**
     * Tints vanilla's moon by the calculated sky's moon color. The call sets the color of the sun and the moon, and
     * vanilla's sun has no size while the calculated sky is drawn.
     */
    @ModifyArg(method = "renderSky", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderColor(FFFF)V", ordinal = 2), index = 0, require = 0)
    private float frostedheart$tintMoonRed(float red) {
        return CalculatedSkyRenderer.isDrawnThisFrame() ? red * CalculatedSkyRenderer.moonColor(0) : red;
    }

    @ModifyArg(method = "renderSky", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderColor(FFFF)V", ordinal = 2), index = 1, require = 0)
    private float frostedheart$tintMoonGreen(float green) {
        return CalculatedSkyRenderer.isDrawnThisFrame() ? green * CalculatedSkyRenderer.moonColor(1) : green;
    }

    @ModifyArg(method = "renderSky", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderColor(FFFF)V", ordinal = 2), index = 2, require = 0)
    private float frostedheart$tintMoonBlue(float blue) {
        return CalculatedSkyRenderer.isDrawnThisFrame() ? blue * CalculatedSkyRenderer.moonColor(2) : blue;
    }

    /**
     * Dims vanilla's stars by the calculated sky's star scale. Vanilla uses the star brightness as the color and the
     * alpha of the stars, so each is scaled.
     */
    @ModifyArg(method = "renderSky", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderColor(FFFF)V", ordinal = 3), index = 0, require = 0)
    private float frostedheart$dimStarsRed(float red) {
        return CalculatedSkyRenderer.isDrawnThisFrame() ? red * CalculatedSkyRenderer.starScale() : red;
    }

    @ModifyArg(method = "renderSky", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderColor(FFFF)V", ordinal = 3), index = 1, require = 0)
    private float frostedheart$dimStarsGreen(float green) {
        return CalculatedSkyRenderer.isDrawnThisFrame() ? green * CalculatedSkyRenderer.starScale() : green;
    }

    @ModifyArg(method = "renderSky", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderColor(FFFF)V", ordinal = 3), index = 2, require = 0)
    private float frostedheart$dimStarsBlue(float blue) {
        return CalculatedSkyRenderer.isDrawnThisFrame() ? blue * CalculatedSkyRenderer.starScale() : blue;
    }

    @ModifyArg(method = "renderSky", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderColor(FFFF)V", ordinal = 3), index = 3, require = 0)
    private float frostedheart$dimStarsAlpha(float alpha) {
        return CalculatedSkyRenderer.isDrawnThisFrame() ? alpha * CalculatedSkyRenderer.starScale() : alpha;
    }

    /**
     * Always use rain rendering.
     *
     * @author alcatrazEscapee
     */
    @Redirect(method = "renderSnowAndRain", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
    private Biome.Precipitation alwaysUseRainRendering(Biome biome, BlockPos pos) {
        if (FHConfig.CLIENT.weatherRenderChanges.get()) {
            return Biome.Precipitation.RAIN;
        }
        return biome.getPrecipitationAt(pos);
    }

    /**
     * Adjusts the light color for snow.
     *
     * @author alcatrazEscapee
     */
    @Redirect(method = "renderSnowAndRain", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I"))
    private int getAdjustedLightColorForSnow(BlockAndTintGetter level, BlockPos pos) {
        final int packedLight = LevelRenderer.getLightColor(level, pos);
        if (FHConfig.CLIENT.weatherRenderChanges.get()) {
            // Adjusts the light color via a heuristic that mojang uses to make snow appear more white
            // This targets both paths, but since we always use the rain rendering, it's fine.
            final int lightU = packedLight & 0xffff;
            final int lightV = (packedLight >> 16) & 0xffff;
            final int brightLightU = (lightU * 3 + 240) / 4;
            final int brightLightV = (lightV * 3 + 240) / 4;
            return brightLightU | (brightLightV << 16);
        }
        return packedLight;
    }

    /**
     * Override with snow textures.
     *
     * @author alcatrazEscapee
     */
    @Inject(method = "renderSnowAndRain", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/BufferBuilder;begin(Lcom/mojang/blaze3d/vertex/VertexFormat$Mode;Lcom/mojang/blaze3d/vertex/VertexFormat;)V"))
    private void overrideWithSnowTextures(LightTexture lightTexture, float partialTick, double x, double y, double z, CallbackInfo ci) {
        if (FHConfig.CLIENT.weatherRenderChanges.get()) {
            RenderSystem.setShaderTexture(0, SNOW_LOCATION);
        }
    }

    /**
     * Modify snow amount.
     *
     * @author alcatrazEscapee
     */
    @ModifyConstant(method = "renderSnowAndRain", constant = {@Constant(intValue = 5), @Constant(intValue = 10)})
    private int modifySnowAmount(int constant) {
        // This constant is used to control how much snow is rendered - 5 with default, 10 with fancy graphics. By default, we bump this all the way to 15.
        int density = FHConfig.CLIENT.snowDensity.get();
        int blizzardDensity = FHConfig.CLIENT.blizzardDensity.get();
        return level.isThundering() ? blizzardDensity : density;
    }

    /**
     * Add extra snow particles and sounds.
     * <p>
     * TODO: Adjust wind sound frequency and level based on blizzard intensity.
     *
     * @author alcatrazEscapee
     */
    @Inject(method = "tickRain", at = @At("HEAD"), cancellable = true)
    private void addExtraSnowParticlesAndSounds(Camera camera, CallbackInfo ci) {
        if (SnowfallRenderer.ownsPrecipitation(level)) {
            if (FHConfig.CLIENT.windSounds.get() && !ClientWeatherSound.ownsWindSound(level) && windSoundTime-- < 0) {
                final BlockPos playerPos = camera.getBlockPosition();
                final Entity entity = camera.getEntity();
                int light = entity != null ? entity.level().getBrightness(LightLayer.SKY, playerPos) : 0;
                WeatherLaw law = ClimateWeather.law();
                double snowfall = law.snowfallIntensity();
                double blowing = law.blowingAmount();
                double windIntensity = Math.max(snowfall, blowing);
                if (light > 3 && windIntensity > 0.0 && law.isColdEnoughToSnow()) {
                    double storm = law.stormIntensity();
                    float volumeModifier = (float) ((0.2 + (light - 3) * 0.01) * windIntensity * (1.0 + storm));
                    float pitchModifier = camera.getFluidInCamera() != FogType.NONE ? 0.3f : 0.7f;
                    windSoundTime = (storm > 0.5 || blowing > 0.7)
                            ? 20 * 3 + level.random.nextInt(20) : 20 * 6 + level.random.nextInt(30);
                    level.playLocalSound(playerPos, FHSoundEvents.WIND.get(), SoundSource.WEATHER, volumeModifier, pitchModifier, false);
                } else {
                    windSoundTime += 5;
                }
            }
            ci.cancel();
            return;
        }
        if (level != null && WeatherFogRenderer.isActive(level)) {
            WeatherLaw law = ClimateWeather.law();
            if (!law.isColdEnoughToSnow() || !(law.snowfallIntensity() > 0.0)) {
                ci.cancel();
                return;
            }
        }
        if (ClientWeatherState.INSTANCE.tickOwnsPrecipitation()) {
            if (!SnowfallRenderer.ownsPrecipitation(level)) {
                SpatialWeatherRenderer.INSTANCE.tickGroundEffects(minecraft, level, camera);
            }
            ci.cancel();
            return;
        }
        if (!FHConfig.CLIENT.snowSounds.get()) {
            // Prevent default rain/snow sounds by setting rainSoundTime to -1, which means the if() checking it will never pass
            rainSoundTime = -1;
        }

        final float rain = level.getRainLevel(1f) / (Minecraft.useFancyGraphics() ? 1f : 2f);
        if (rain > 0f) {
            final Random random = new Random((long) ticks * 312987231L);
            final BlockPos cameraPos = BlockPos.containing(camera.getPosition());
            BlockPos pos = null;

            // Normal snow
            int particleCount = (int) (100.0F * rain * rain) / (minecraft.options.particles().get() == ParticleStatus.DECREASED ? 2 : 1);
            // Snow storm
            particleCount *= 2;
            for (int i = 0; i < particleCount; ++i) {
                final BlockPos randomPos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, cameraPos.offset(random.nextInt(21) - 10, 0, random.nextInt(21) - 10));
                final Biome biome = level.getBiome(randomPos).value();
                if (randomPos.getY() > level.getMinBuildHeight() && randomPos.getY() <= cameraPos.getY() + 10 && randomPos.getY() >= cameraPos.getY() - 10 && biome.coldEnoughToSnow(randomPos)) // Change: use SNOW and coldEnoughToSnow() instead
                {
                    pos = randomPos.below();
                    if (minecraft.options.particles().get() == ParticleStatus.MINIMAL) {
                        break;
                    }

                    final double dx = random.nextDouble(), dz = random.nextDouble();
                    final BlockState state = level.getBlockState(pos);
                    final FluidState fluid = level.getFluidState(pos);
                    final double blockY = state.getCollisionShape(level, pos).max(Direction.Axis.Y, dx, dz);
                    final double fluidY = fluid.getHeight(level, pos);
                    final ParticleOptions particle = !fluid.is(FluidTags.LAVA) && !state.is(Blocks.MAGMA_BLOCK) && !CampfireBlock.isLitCampfire(state) ? FHParticleTypes.SNOW.get() : ParticleTypes.SMOKE;

                    if (!SnowfallRenderer.ownsPrecipitation(level)) {
                        level.addParticle(particle, pos.getX() + dx, pos.getY() + Math.max(blockY, fluidY), pos.getZ() + dz, 0d, 0d, 0d);
                    }
                }
            }

            if (pos != null && random.nextInt(3) < rainSoundTime++) {
                rainSoundTime = 0;
                if (pos.getY() > cameraPos.getY() + 1 && level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, cameraPos).getY() > Mth.floor((float) cameraPos.getY())) {
                    level.playLocalSound(pos, SoundEvents.WEATHER_RAIN_ABOVE, SoundSource.WEATHER, 0.05f, 0.2f, false);
                } else {
                    level.playLocalSound(pos, SoundEvents.WEATHER_RAIN, SoundSource.WEATHER, 0.1f, 0.5f, false);
                }
            }

            // Added
            if (windSoundTime-- < 0 && FHConfig.CLIENT.windSounds.get() && !ClientWeatherSound.ownsWindSound(level)) {
                final BlockPos playerPos = camera.getBlockPosition();
                final Entity entity = camera.getEntity();
                int light = camera.getEntity().level().getBrightness(LightLayer.SKY, playerPos);
                if (light > 3 && entity.level().isRaining() && entity.level().getBiome(playerPos).value().coldEnoughToSnow(playerPos)) {
                    // In a windy location, play wind sounds
                    float volumeModifier = 0.2f + (light - 3) * 0.01f;
                    // In snow storm, increase volume, added by yuesha-yc
                    if (level.isThundering()) {
                        volumeModifier *= 2;
                    }
                    float pitchModifier = 0.7f;
                    if (camera.getFluidInCamera() != FogType.NONE) {
                        pitchModifier = 0.3f;
                    }
                    // In normal snow
                    windSoundTime = 20 * 6 + random.nextInt(30);
                    // In snow storm, added by yuesha-yc
                    if (level.isThundering()) {
                        windSoundTime = 20 * 3 + random.nextInt(20);
                    }
                    level.playLocalSound(playerPos, FHSoundEvents.WIND.get(), SoundSource.WEATHER, volumeModifier, pitchModifier, false);
                } else {
                    windSoundTime += 5; // check a short time later
                }
            }
        }
    }

}
