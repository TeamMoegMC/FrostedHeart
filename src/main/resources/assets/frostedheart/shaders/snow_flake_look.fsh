// FHShaders prepends the version line, LAMP_LIGHT_FIELD, weather_fog.glsl, weather_fog_excess.glsl, snow_flakes.glsl,
// snow_lee.glsl and lamp_light.glsl.
// Look pass for near snowflakes: reads the current state, velocity and splat targets produced by snow_flake_update.fsh
// and precomputes shelter, lee weight, lamp lighting, froxel fog transmittance, streak and packed shape index for
// visible flakes and splats into four draw targets.
uniform sampler2D flakeState;
uniform sampler2D flakeVelocity;
uniform sampler2D splatState;
// The side of the periodic box, its face fade band, and the mean flutter circle radius in blocks:
uniform float boxSide;
uniform float boxFadeWidth;
uniform float flutterRadius;
// The camera's position modulo the box's side, its block, its fraction inside it, and its offset from the splat origin:
uniform vec3 cameraInBox;
uniform ivec3 cameraBlock;
uniform vec3 cameraFraction;
uniform vec3 cameraFromSplatOrigin;
uniform float splatSeconds;
// Camera projection and screen parameters for conservative frustum culling and froxel lookup:
uniform mat4 viewProjection;
uniform vec2 screenSize;
uniform float pixelsPerBlock;
uniform vec4 frustumPlaneScales;
uniform float maxShapeReach;
// Flake look parameters: baseFlakeSize is snowFlakeSize before per-category scaling, splatFlakeSize is the mix-scaled
// size for splats, and blowingGrainStart/blowingDrawnCount/blowingGrainSize configure near-ground blowing grains:
uniform float drawnCount;
uniform int blowingGrainStart;
uniform float blowingDrawnCount;
uniform float blowingGrainSize;
uniform float blowingHeightScale;
uniform int hasNoLeavesHeights;
uniform float baseFlakeSize;
uniform float splatFlakeSize;
uniform float shutterSeconds;
uniform float flakeBrightness;
uniform float typeSizeShares[SNOW_CATEGORY_COUNT];
// The snow fog color, as display values:
uniform vec3 snowColor;
// Vanilla's lightmap, filtered linearly as for terrain:
uniform sampler2D lampLightmap;
// The fog's extinction per block at its eye and its height scale in blocks:
uniform float eyeExtinction;
uniform float heightScale;
// The fog's eye as an offset from the camera, and its place inside its block:
uniform vec3 fogEye;
uniform vec3 fogEyeFraction;
// The share of every cell of the fog's region cube, whether it is bound, and its layout as FogShareVolume.SIDE, ORIGIN
// and TILES_ACROSS:
uniform sampler2D shareVolume;
uniform int hasShareVolume;
uniform ivec3 shareLayout;

out vec4 flakeDrawColor;
out vec4 flakeDrawPos;
out vec4 flakeDrawStreak;
out vec4 splatDrawColor;

// Visibility and lighting constants matching snow_flakes_draw.glsl and SnowFlakes:
const float SNOW_NEAREST_W = 0.05;
const float SNOW_LEAST_RADIUS_PIXELS = 0.75;
const float SNOW_SPRITE_REACH = 1.5;
const float SNOW_SHAPE_REACH = 1.1;
const float SNOW_CORNER_DIAGONAL = 1.42;
const float SNOW_NEAR_FADE_START = 0.2;
const float SNOW_NEAR_FADE_END = 0.6;
const float SNOW_COUNT_FADE = 1024.0;
const float SNOW_LEAST_ALPHA = 1.0 / 512.0;
const float SNOW_SPLAT_SPREAD = 1.3;
const float SNOW_SPLAT_LIFT = 0.01;
const float SNOW_SPLAT_SHARE_REACH = 0.5;
const vec3 SNOW_SPLAT_ALBEDO = vec3(0.977, 0.997, 0.997);
const float SNOW_LIGHTMAP_LOWEST = 0.5 / 16.0;
const float SNOW_LIGHTMAP_HIGHEST = 15.5 / 16.0;
const float SNOW_LIGHTMAP_FULL_SKY = 15.0 / 16.0;

// The share of a cell given as an offset from the fog's eye block, as snowWalkCellShare reads the share volume. A cell
// outside the volume counts as open:
float snowCellShare(ivec3 cell) {
    if (any(lessThan(cell, ivec3(-shareLayout.y))) || any(greaterThan(cell, ivec3(shareLayout.x - shareLayout.y - 1)))) {
        return 1.0;
    }
    int slice = cell.y + shareLayout.y;
    int atlasX = cell.x + shareLayout.y + (slice % shareLayout.z) * shareLayout.x;
    int atlasY = cell.z + shareLayout.y + (slice / shareLayout.z) * shareLayout.x;
    return texelFetch(shareVolume, ivec2(atlasX, atlasY), 0).r;
}

// The share at a point given in blocks from the fog's eye block, blended between the eight cells whose middles surround
// it, so a flake's share changes smoothly as it moves:
float snowShareAt(vec3 point) {
    vec3 shifted = point - vec3(0.5);
    vec3 base = floor(shifted);
    vec3 weight = shifted - base;
    ivec3 cell = ivec3(base);
    float low = mix(mix(snowCellShare(cell), snowCellShare(cell + ivec3(1, 0, 0)), weight.x),
            mix(snowCellShare(cell + ivec3(0, 0, 1)), snowCellShare(cell + ivec3(1, 0, 1)), weight.x), weight.z);
    float high = mix(mix(snowCellShare(cell + ivec3(0, 1, 0)), snowCellShare(cell + ivec3(1, 1, 0)), weight.x),
            mix(snowCellShare(cell + ivec3(0, 1, 1)), snowCellShare(cell + ivec3(1, 1, 1)), weight.x), weight.z);
    return mix(low, high, weight.y);
}

// How much of a flake or splat shows at an offset from the camera, which fades out toward the box's faces:
float snowBoxWeight(vec3 offset) {
    float boxDistance = max(abs(offset.x), max(abs(offset.y), abs(offset.z)));
    return 1.0 - smoothstep(0.5 * boxSide - boxFadeWidth, 0.5 * boxSide, boxDistance);
}

// How much of a flake shows under the cover at a point given from the fog's eye:
float snowShelterWeight(uint flake, vec3 fromFogEye) {
    float share = hasShareVolume != 0 ? snowShareAt(fogEyeFraction + fromFogEye) : 1.0;
    return clamp((share - snowFlakeShelterThreshold(flake)) / SNOW_SHELTER_SOFTNESS, 0.0, 1.0);
}

// The color of a white top face at full sky light at an offset from the camera, lit by the lamps as light.glsl lights
// terrain from the lightmap. Without lamp light it is the fog color:
vec3 snowLampLitColor(vec3 offset) {
    float level = lampShownLevelAt(offset);
    if (!(level > 0.0)) {
        return snowColor;
    }
    vec3 lit = texture(lampLightmap, vec2(clamp(15.0 * level / 16.0, SNOW_LIGHTMAP_LOWEST, SNOW_LIGHTMAP_HIGHEST),
            SNOW_LIGHTMAP_FULL_SKY)).rgb;
    vec3 unlit = texture(lampLightmap, vec2(SNOW_LIGHTMAP_LOWEST, SNOW_LIGHTMAP_FULL_SKY)).rgb;
    return snowColor + max(lit - unlit, vec3(0.0));
}

// The color of a flake or splat of the given color relative to the color of a white top face where it is, which the
// fog between the eye and it brings toward the fog color:
vec3 snowLitColor(vec3 litColor, vec3 relativeColor, float distance, float heightFromFogEye, vec2 pixel) {
    vec2 uv = pixel / (float(divisor) * vec2(columnCount, rowCount));
    float tau = clamp(fogOpticalDepth(eyeExtinction, distance, heightFromFogEye, heightScale)
            + froxelExcessAtDistance(distance, uv), 0.0, FOG_MAXIMUM_OPTICAL_DEPTH);
    return mix(snowColor, litColor * relativeColor, exp(-tau));
}

// The shade vanilla gives a block face numbered as Direction.get3DDataValue in a world without constant ambient light:
float snowFaceShade(int face) {
    if (face == 0) {
        return 0.5;
    }
    if (face == 1) {
        return 1.0;
    }
    return face == 2 || face == 3 ? 0.8 : 0.6;
}

// The outward normal of a block face numbered as Direction.get3DDataValue:
vec3 snowFaceNormal(int face) {
    if (face == 0) {
        return vec3(0.0, -1.0, 0.0);
    }
    if (face == 1) {
        return vec3(0.0, 1.0, 0.0);
    }
    if (face == 2) {
        return vec3(0.0, 0.0, -1.0);
    }
    if (face == 3) {
        return vec3(0.0, 0.0, 1.0);
    }
    return face == 4 ? vec3(-1.0, 0.0, 0.0) : vec3(1.0, 0.0, 0.0);
}

// Conservative clip-space sphere test matching SnowFlakes.isOutsideFrustum:
bool isOutsideFrustum(float clipX, float clipY, float clipW, float radiusBlocks, float minimumRadiusPixels) {
    float positiveW = max(clipW + radiusBlocks, 0.0);
    float padX = (2.0 * minimumRadiusPixels / max(screenSize.x, 1.0)) * positiveW;
    float padY = (2.0 * minimumRadiusPixels / max(screenSize.y, 1.0)) * positiveW;
    return clipX < -(clipW + radiusBlocks * frustumPlaneScales.x + padX)
            || clipX > clipW + radiusBlocks * frustumPlaneScales.y + padX
            || clipY < -(clipW + radiusBlocks * frustumPlaneScales.z + padY)
            || clipY > clipW + radiusBlocks * frustumPlaneScales.w + padY;
}

void prepareFlakeDraw(uint flake, vec4 state, vec4 velCat) {
    flakeDrawColor = vec4(0.0);
    flakeDrawPos = vec4(0.0);
    flakeDrawStreak = vec4(0.0);
    bool isBlowingGrain = int(flake) >= blowingGrainStart;
    float countWeight = isBlowingGrain
            ? clamp((blowingDrawnCount - float((uint(SNOW_CAPACITY) - 1u) - flake)) / SNOW_COUNT_FADE, 0.0, 1.0)
            : clamp((drawnCount - float(flake)) / SNOW_COUNT_FADE, 0.0, 1.0);
    vec3 offset = snowNearestOffset(state.xyz - cameraInBox, boxSide);
    float boxWeight = snowBoxWeight(offset);
    if (!(countWeight * boxWeight > 0.0) || state.w >= SNOW_STOPPED_PHASE) {
        return;
    }
    float phase = state.w;
    float flutterRate = snowFlakeFlutterRate(flake);
    int category = isBlowingGrain
            ? SNOW_CATEGORY_FRAGMENT
            : clamp(int(floor(velCat.w + 0.5)), 0, SNOW_CATEGORY_COUNT - 1);
    vec3 centerVelocity = velCat.xyz;
    // A flake whose widest flutter circle lies behind the near plane is hidden before its lookups:
    float widestRadius = (flutterRadius + max(0.0, cavitySwirl)) * SNOW_LARGEST_FLUTTER_RADIUS_SHARE;
    vec4 clipOffset = viewProjection * vec4(offset, 1.0);
    if (!(clipOffset.w + widestRadius > SNOW_NEAREST_W)) {
        return;
    }
    float trueRadiusBlocks = isBlowingGrain
            ? 0.5 * max(blowingGrainSize * snowFlakeSizeShare(flake), SNOW_BLOWING_GRAIN_MINIMUM_DIAMETER)
            : 0.5 * baseFlakeSize * typeSizeShares[category] * snowFlakeSizeShare(flake);
    float maxHalfStreak = 0.5 * max(0.0, shutterSeconds)
            * (length(centerVelocity) + widestRadius * abs(flutterRate));
    float maxReachFactor = max(SNOW_SPRITE_REACH, SNOW_SHAPE_REACH * maxShapeReach);
    // A factor of 2 covers the perspective ratio between clipCenter.w and either streak end when both are in front:
    float maxQuadReachBlocks = 2.0 * SNOW_CORNER_DIAGONAL * maxReachFactor * trueRadiusBlocks;
    float minRadiusPixels = SNOW_CORNER_DIAGONAL * SNOW_SPRITE_REACH * SNOW_LEAST_RADIUS_PIXELS;
    if (isOutsideFrustum(clipOffset.x, clipOffset.y, clipOffset.w,
            widestRadius + maxHalfStreak + maxQuadReachBlocks, minRadiusPixels)) {
        return;
    }
    float worldY = float(cameraBlock.y) + cameraFraction.y + offset.y;
    float columnHeight = (hasLeeMap != 0 || hasCavityMap != 0 || (isBlowingGrain && hasNoLeavesHeights != 0))
            ? snowLeeColumnHeight(offset, cameraBlock, cameraFraction) : SNOW_LEE_NO_HEIGHT;
    float cavityOpen = 1.0;
    if (hasCavityMap != 0) {
        vec2 cavity = snowCavitySampleAt(offset, cameraBlock, cameraFraction);
        float brakeHeight = snowCavityBrakeHeight(cavity.x, cavity.y, columnHeight);
        cavityOpen = snowBrakeOpenFactorAt(worldY, brakeHeight);
    }
    float blowingLayerWeight = 1.0;
    if (isBlowingGrain) {
        if (!(columnHeight > SNOW_LEE_NO_HEIGHT_THRESHOLD)) {
            return;
        }
        float heightAboveGround = worldY - columnHeight;
        float safeScale = max(0.5, blowingHeightScale);
        float groundFade = smoothstep(0.0, min(SNOW_BLOWING_GROUND_FADE_HEIGHT, 0.25 * safeScale), heightAboveGround);
        float topFade = 1.0 - smoothstep(2.5 * safeScale, SNOW_BLOWING_LAYER_TOP_MULTIPLES * safeScale,
                heightAboveGround);
        float cavityFade = smoothstep(0.15, 0.75, cavityOpen);
        blowingLayerWeight = groundFade * topFade * cavityFade;
        if (!(blowingLayerWeight > SNOW_LEAST_ALPHA)) {
            return;
        }
    }
    float circleRadius = snowCavityCircleRadius(flutterRadius, cavityOpen, snowFlakeFlutterRadiusShare(flake));
    vec3 center = offset + snowFlutterOffset(phase, circleRadius);
    vec4 clipCenter = viewProjection * vec4(center, 1.0);
    if (!(clipCenter.w > SNOW_NEAREST_W) || abs(clipCenter.z) > clipCenter.w) {
        return;
    }
    if (isOutsideFrustum(clipCenter.x, clipCenter.y, clipCenter.w,
            maxHalfStreak + maxQuadReachBlocks, minRadiusPixels)) {
        return;
    }
    vec3 fromFogEye = center - fogEye;
    float distance = length(fromFogEye);
    float nearWeight = smoothstep(SNOW_NEAR_FADE_START, SNOW_NEAR_FADE_END, distance);
    float baseWeight = countWeight * boxWeight * nearWeight * blowingLayerWeight;
    if (!(baseWeight > SNOW_LEAST_ALPHA)) {
        return;
    }
    float shelterWeight = snowShelterWeight(flake, fromFogEye);
    if (!(baseWeight * shelterWeight > SNOW_LEAST_ALPHA)) {
        return;
    }
    float leeWeight = 1.0;
    if (hasLeeMap != 0) {
        float leeHeight = snowLeeSampleAt(offset).x;
        float smoothHeight = snowSmoothHeightAt(offset);
        leeWeight = snowLeeWeightAt(flake, worldY, leeHeight, columnHeight, smoothHeight, cavityOpen);
    }
    float weight = baseWeight * shelterWeight * leeWeight;
    if (!(weight > SNOW_LEAST_ALPHA)) {
        return;
    }
    float trueRadiusPixels = trueRadiusBlocks * pixelsPerBlock / clipCenter.w;
    float drawnRadius = max(trueRadiusPixels, SNOW_LEAST_RADIUS_PIXELS);
    float energy = (trueRadiusPixels / drawnRadius) * (trueRadiusPixels / drawnRadius);
    if (!(weight * energy > SNOW_LEAST_ALPHA)) {
        return;
    }

    vec3 velocity = centerVelocity + vec3(-sin(phase), 0.0, cos(phase)) * (circleRadius * flutterRate);
    vec3 halfStreak = 0.5 * shutterSeconds * velocity;
    vec4 clipStart = viewProjection * vec4(center - halfStreak, 1.0);
    vec4 clipEnd = viewProjection * vec4(center + halfStreak, 1.0);
    if (!(clipStart.w > SNOW_NEAREST_W) || !(clipEnd.w > SNOW_NEAREST_W)) {
        clipStart = clipCenter;
        clipEnd = clipCenter;
    }
    vec2 startPixel = (clipStart.xy / clipStart.w * 0.5 + 0.5) * screenSize;
    vec2 endPixel = (clipEnd.xy / clipEnd.w * 0.5 + 0.5) * screenSize;
    vec2 middlePixel = 0.5 * (startPixel + endPixel);
    vec2 axis = endPixel - startPixel;
    float streakLength = length(axis);
    vec2 along = streakLength > 1.0e-4 ? axis / streakLength : vec2(1.0, 0.0);
    float maxReachPixels = maxReachFactor * drawnRadius;
    float halfExtentX = abs(along.x) * (0.5 * streakLength + maxReachPixels) + abs(along.y) * maxReachPixels;
    float halfExtentY = abs(along.y) * (0.5 * streakLength + maxReachPixels) + abs(along.x) * maxReachPixels;
    if (middlePixel.x + halfExtentX < 0.0 || middlePixel.x - halfExtentX > screenSize.x
            || middlePixel.y + halfExtentY < 0.0 || middlePixel.y - halfExtentY > screenSize.y) {
        return;
    }
    int shapeIndex = snowFlakeShapeForCategory(flake, category);
    vec3 color = snowLitColor(snowLampLitColor(center), vec3(flakeBrightness * snowFlakeBrightnessShare(flake)),
            distance, fromFogEye.y, middlePixel);
    flakeDrawColor = vec4(color, weight);
    flakeDrawPos = vec4(center, phase + float(shapeIndex) * SNOW_DRAW_SHAPE_STRIDE);
    flakeDrawStreak = vec4(halfStreak, trueRadiusBlocks);
}

void prepareSplatDraw(uint flake, vec4 splat) {
    splatDrawColor = vec4(0.0);
    bool isBlowingGrain = int(flake) >= blowingGrainStart;
    float countWeight = isBlowingGrain
            ? clamp((blowingDrawnCount - float((uint(SNOW_CAPACITY) - 1u) - flake)) / SNOW_COUNT_FADE, 0.0, 1.0)
            : clamp((drawnCount - float(flake)) / SNOW_COUNT_FADE, 0.0, 1.0);
    if (!(splatSeconds > 0.0) || !(splat.w >= 0.0) || !(countWeight > 0.0)) {
        return;
    }
    float faceNumber = floor(splat.w / SNOW_SPLAT_FACE_STRIDE);
    float age = splat.w - faceNumber * SNOW_SPLAT_FACE_STRIDE;
    int face = int(faceNumber);
    vec3 normal = snowFaceNormal(face);
    vec3 offset = splat.xyz - cameraFromSplatOrigin;
    if (any(greaterThan(abs(offset), vec3(0.5 * boxSide)))) {
        return;
    }
    vec3 center = offset + normal * SNOW_SPLAT_LIFT;
    vec4 clipCenter = viewProjection * vec4(center, 1.0);
    // A face that turns away from the camera hides its splat:
    if (!(clipCenter.w > SNOW_NEAREST_W) || dot(normal, center) > 0.0) {
        return;
    }
    float trueRadius = isBlowingGrain
            ? 0.5 * max(blowingGrainSize * snowFlakeSizeShare(flake), SNOW_BLOWING_GRAIN_MINIMUM_DIAMETER)
                    * SNOW_SPLAT_SPREAD
            : 0.5 * splatFlakeSize * snowFlakeSizeShare(flake) * SNOW_SPLAT_SPREAD;
    float drawnRadius = max(trueRadius, SNOW_LEAST_RADIUS_PIXELS * clipCenter.w / pixelsPerBlock);
    float maxReachFactor = max(SNOW_SPRITE_REACH, SNOW_SHAPE_REACH * maxShapeReach);
    if (isOutsideFrustum(clipCenter.x, clipCenter.y, clipCenter.w,
            SNOW_CORNER_DIAGONAL * maxReachFactor * drawnRadius, 0.0)) {
        return;
    }
    vec3 fromFogEye = center - fogEye;
    float distance = length(fromFogEye);
    float lifeWeight = 1.0 - smoothstep(0.5 * splatSeconds, splatSeconds, age);
    float nearWeight = smoothstep(SNOW_NEAR_FADE_START, SNOW_NEAR_FADE_END, distance);
    float baseWeight = countWeight * snowBoxWeight(center) * lifeWeight * nearWeight;
    float energy = (trueRadius / drawnRadius) * (trueRadius / drawnRadius);
    if (!(baseWeight * energy > SNOW_LEAST_ALPHA)) {
        return;
    }
    // The shelter of the air in front of the face, where the flake was before it hit, and the lee weight at the hit:
    float weight = baseWeight * snowShelterWeight(flake, fromFogEye + normal * SNOW_SPLAT_SHARE_REACH);
    if (!(weight * energy > SNOW_LEAST_ALPHA)) {
        return;
    }
    weight *= snowLeeWeight(flake, center, cameraBlock, cameraFraction);
    if (!(weight * energy > SNOW_LEAST_ALPHA)) {
        return;
    }
    vec2 middlePixel = (clipCenter.xy / clipCenter.w * 0.5 + 0.5) * screenSize;
    // A splat is lit as snow lying on the face, by the light of the air in front of it:
    vec3 litColor = snowLampLitColor(offset + normal * SNOW_SPLAT_SHARE_REACH);
    vec3 color = snowLitColor(litColor, SNOW_SPLAT_ALBEDO * snowFaceShade(face), distance, fromFogEye.y, middlePixel);
    splatDrawColor = vec4(color, weight);
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    uint flake = snowFlakeIndex(texel);
    vec4 state = texelFetch(flakeState, texel, 0);
    vec4 velCat = texelFetch(flakeVelocity, texel, 0);
    vec4 splat = texelFetch(splatState, texel, 0);
    prepareFlakeDraw(flake, state, velCat);
    prepareSplatDraw(flake, splat);
}
