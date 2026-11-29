// FHShaders prepends the version line and stage define; for the geometry stage it also prepends LAMP_LIGHT_FIELD,
// weather_fog.glsl, weather_fog_excess.glsl, snow_flakes.glsl, snow_lee.glsl and lamp_light.glsl.
// GPU Pass 2 for far-field snow: expands each surviving cell-batch key from Pass 1 into up to 32 deterministic
// world-anchored flakes, evaluates shell blending, 3D SnowField / 2D FarHeights shelter, lee, overhang, cavity
// braking, lamp light and froxel fog transmittance, and writes visible flakes into farVisibleTF.

const int FAR_SHELL_COUNT = 3;
const int FAR_BATCH_SIZE = 32;
const int FAR_CELL_COORD_BIAS = 128;

#ifdef VERTEX_SHADER
in uint farCellBatch;

flat out ivec3 vLocalCell;
flat out int vShell;
flat out int vBatch;
flat out int vStream;

void main() {
    int lx = int(farCellBatch & 0xFFu) - FAR_CELL_COORD_BIAS;
    int ly = int((farCellBatch >> 8u) & 0xFFu) - FAR_CELL_COORD_BIAS;
    int lz = int((farCellBatch >> 16u) & 0xFFu) - FAR_CELL_COORD_BIAS;
    vLocalCell = ivec3(lx, ly, lz);
    vShell = int((farCellBatch >> 24u) & 0x3u);
    vBatch = int((farCellBatch >> 26u) & 0x1Fu);
    vStream = int((farCellBatch >> 31u) & 0x1u);
}
#endif

#ifdef GEOMETRY_SHADER
layout(points) in;
layout(points, max_vertices = 32) out;

flat in ivec3 vLocalCell[];
flat in int vShell[];
flat in int vBatch[];
flat in int vStream[];

out vec4 outPosRadius;
out vec4 outStreakCluster;
out vec4 outColorWeight;

uniform float shellCellSizes[FAR_SHELL_COUNT];
uniform ivec3 shellBaseCellIds[FAR_SHELL_COUNT];
uniform vec3 shellGridOriginOffsets[FAR_SHELL_COUNT];
uniform ivec3 shellVerticalBaseCellIds[FAR_SHELL_COUNT];
uniform vec3 shellVerticalGridOriginOffsets[FAR_SHELL_COUNT];
uniform float shellFlakesPerCell[FAR_SHELL_COUNT];
uniform float shellRadiusScales[FAR_SHELL_COUNT];
uniform float shellClusterEnergies[FAR_SHELL_COUNT];

uniform float halfSide;
uniform float edgeFade;
uniform float maxRange;
uniform float flutterRadius;
uniform float flutterTime;
uniform vec2 windVelocity;
uniform float baseFallSpeed;
uniform float crystalWeights[SNOW_CATEGORY_COUNT];
uniform float typeSizeShares[SNOW_CATEGORY_COUNT];
uniform float typeFallShares[SNOW_CATEGORY_COUNT];
uniform float baseFlakeSize;
uniform float shutterSeconds;
uniform float flakeBrightness;
uniform vec3 snowColor;
uniform float eyeExtinction;
uniform float heightScale;
uniform vec3 fogEye;
uniform ivec3 cameraBlock;
uniform vec3 cameraFraction;
uniform mat4 viewProjection;
uniform vec2 screenSize;
uniform float pixelsPerBlock;
uniform vec4 frustumPlaneScales;

uniform sampler3D turbulenceField;
uniform float turbulenceStrength;
uniform float invTurbPrimaryTile;
uniform vec3 turbEyeUv1;

uniform sampler3D snowField;
uniform int hasSnowField;
uniform int fieldMask;
uniform ivec3 shownMin;
uniform ivec3 shownMax;
uniform float fieldFade;
uniform float invBytesPerBlock;

uniform isampler2D farHeights;
uniform int hasFarHeights;
uniform int hasNoLeavesHeights;
uniform sampler2D lampLightmap;

const float FAR_INTER_SHELL_FADE_SHARE = 0.15;
const float FAR_FIELD_RADIUS = 64.0;
const float FAR_FIELD_CROSSFADE_WIDTH = 8.0;
const int FAR_FIELD_CAP = 192;
const int FAR_FIELD_UNREAD = 255;
const float FAR_FLUTTER_CYCLE_SECONDS = 6.0;
const float FAR_TURBULENCE_DISP_SECONDS = 0.35;
const float FAR_TURBULENCE_MAX_DISP = 1.5;
const float FAR_NEAREST_W = 0.05;
const float FAR_LEAST_RADIUS_PIXELS = 0.75;
const float FAR_SPRITE_REACH = 1.5;
const float FAR_CORNER_DIAGONAL = 1.42;
const float FAR_LEAST_ALPHA = 1.0 / 512.0;
const float FAR_PI = 3.14159265359;
const float FAR_CLUSTER_SATURATION_THRESHOLD = 1.0001;
const float FAR_CLUSTER_ALPHA_CAP = 0.60;
const float FAR_DRAW_SHAPE_STRIDE = 8.0;
const float FAR_LIGHTMAP_LOWEST = 0.5 / 16.0;
const float FAR_LIGHTMAP_HIGHEST = 15.5 / 16.0;
const float FAR_LIGHTMAP_FULL_SKY = 15.0 / 16.0;

uint farFlakeHash(ivec3 cellId, int localIndex, int shell, int stream) {
    uint mixed = uint(cellId.x) * 0x9e3779b1u ^ uint(cellId.y) * 0x85ebca77u ^ uint(cellId.z) * 0xc2b2ae3du;
    return snowHash(mixed ^ (uint(shell) * 0x27d4eb2fu) ^ (uint(localIndex) * 0x165667b1u)
            ^ (uint(stream) * 0x517cc1b7u));
}

float farShellWeight(int shell, float boxDistance) {
    if (!(maxRange > halfSide)) {
        return 0.0;
    }
    float u0 = smoothstep(halfSide - edgeFade, halfSide, boxDistance);
    float r1 = 2.0 * halfSide;
    float u1 = smoothstep(r1 * (1.0 - FAR_INTER_SHELL_FADE_SHARE), r1, boxDistance);
    float r2 = 4.0 * halfSide;
    float u2 = smoothstep(r2 * (1.0 - FAR_INTER_SHELL_FADE_SHARE), r2, boxDistance);
    float fadeStart = max(halfSide, maxRange * (1.0 - FAR_INTER_SHELL_FADE_SHARE));
    float outer = 1.0 - smoothstep(fadeStart, maxRange, boxDistance);
    if (shell == 0) {
        return u0 * (1.0 - u1) * outer;
    }
    if (shell == 1) {
        return u1 * (1.0 - u2) * outer;
    }
    return u2 * outer;
}

bool isOutsideFrustum(float clipX, float clipY, float clipW, float radiusBlocks, float minimumRadiusPixels) {
    float positiveW = max(clipW + radiusBlocks, 0.0);
    float padX = (2.0 * minimumRadiusPixels / max(screenSize.x, 1.0)) * positiveW;
    float padY = (2.0 * minimumRadiusPixels / max(screenSize.y, 1.0)) * positiveW;
    return clipX < -(clipW + radiusBlocks * frustumPlaneScales.x + padX)
            || clipX > clipW + radiusBlocks * frustumPlaneScales.y + padX
            || clipY < -(clipW + radiusBlocks * frustumPlaneScales.z + padY)
            || clipY > clipW + radiusBlocks * frustumPlaneScales.w + padY;
}

float farHeightShareAt(ivec2 column, float worldY, float columnHeight) {
    if (hasFarHeights != 0) {
        if (!any(lessThan(column, farHeightsMin))
                && !any(greaterThanEqual(column, farHeightsMin + ivec2(SNOW_LEE_FAR_HEIGHTS_SIZE)))) {
            int motionH = texelFetch(farHeights, column & ivec2(SNOW_LEE_FAR_HEIGHTS_MASK), 0).r;
            if (motionH > SNOW_LEE_UNKNOWN_HEIGHT) {
                return worldY >= float(motionH) ? 1.0 : 0.0;
            }
        }
        return 1.0;
    }
    if (columnHeight > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
        return worldY >= columnHeight - SNOW_OVERHANG_MARGIN ? 1.0 : 0.0;
    }
    return 1.0;
}

float farShelterShareAt(ivec3 worldBlock, vec3 fromFogEye, float worldY, float columnHeight) {
    float heightShare = farHeightShareAt(worldBlock.xz, worldY, columnHeight);
    if (hasSnowField == 0 || !(fieldFade > 0.0)) {
        return heightShare;
    }
    vec3 minEdge = vec3(worldBlock - shownMin);
    vec3 maxEdge = vec3(shownMax - worldBlock);
    float shownEdgeDist = min(min(minEdge.x, min(minEdge.y, minEdge.z)),
            min(maxEdge.x, min(maxEdge.y, maxEdge.z)));
    if (shownEdgeDist < 0.0) {
        return heightShare;
    }
    float eyeCheb = max(abs(fromFogEye.x), max(abs(fromFogEye.y), abs(fromFogEye.z)));
    float distFade = clamp((FAR_FIELD_RADIUS - eyeCheb) / FAR_FIELD_CROSSFADE_WIDTH, 0.0, 1.0);
    float boxEdgeFade = clamp((shownEdgeDist + 1.0) / FAR_FIELD_CROSSFADE_WIDTH, 0.0, 1.0);
    float fieldWeight = min(distFade, boxEdgeFade) * clamp(fieldFade, 0.0, 1.0);
    if (!(fieldWeight > 0.0)) {
        return heightShare;
    }
    int distanceByte = int(texelFetch(snowField, worldBlock & ivec3(fieldMask), 0).r * 255.0 + 0.5);
    if (distanceByte >= FAR_FIELD_UNREAD) {
        return heightShare;
    }
    float fieldShare = distanceByte > FAR_FIELD_CAP ? 0.0 : exp(-float(distanceByte) * invBytesPerBlock);
    return heightShare + (fieldShare - heightShare) * fieldWeight;
}

vec3 farLampLitColor(vec3 offset) {
    float level = lampShownLevelAt(offset);
    if (!(level > 0.0)) {
        return snowColor;
    }
    vec3 lit = textureLod(lampLightmap,
            vec2(clamp(15.0 * level / 16.0, FAR_LIGHTMAP_LOWEST, FAR_LIGHTMAP_HIGHEST), FAR_LIGHTMAP_FULL_SKY),
            0.0).rgb;
    vec3 unlit = textureLod(lampLightmap, vec2(FAR_LIGHTMAP_LOWEST, FAR_LIGHTMAP_FULL_SKY), 0.0).rgb;
    return snowColor + max(lit - unlit, vec3(0.0));
}

vec3 farLitColor(vec3 litColor, vec3 relativeColor, float distance, float heightFromFogEye, vec2 pixel) {
    vec2 uv = pixel / (float(divisor) * vec2(columnCount, rowCount));
    float tau = clamp(fogOpticalDepth(eyeExtinction, distance, heightFromFogEye, heightScale)
            + froxelExcessAtDistance(distance, uv), 0.0, FOG_MAXIMUM_OPTICAL_DEPTH);
    return mix(snowColor, litColor * relativeColor, exp(-tau));
}

void main() {
    int shell = vShell[0];
    if (shell < 0 || shell >= FAR_SHELL_COUNT) {
        return;
    }
    ivec3 localCell = vLocalCell[0];
    int batch = vBatch[0];
    int stream = vStream[0];
    if (stream != 0 && hasCavityMap == 0) {
        return;
    }
    float flakesInCell = shellFlakesPerCell[shell];
    int firstLocal = batch * FAR_BATCH_SIZE;
    if (!(float(firstLocal) < flakesInCell)) {
        return;
    }
    float cellSize = shellCellSizes[shell];
    ivec3 baseCellId = stream == 0 ? shellBaseCellIds[shell] : shellVerticalBaseCellIds[shell];
    vec3 gridOrigin = stream == 0 ? shellGridOriginOffsets[shell] : shellVerticalGridOriginOffsets[shell];
    ivec3 cellId = baseCellId + localCell;
    vec3 cellOrigin = vec3(localCell) * cellSize + gridOrigin;
    float radiusScale = shellRadiusScales[shell];
    float clusterEnergy = shellClusterEnergies[shell];
    float baseWindSpeed = length(windVelocity);
    float minRadiusPixels = FAR_CORNER_DIAGONAL * FAR_SPRITE_REACH * FAR_LEAST_RADIUS_PIXELS;
    float maxFlutterRadius = (flutterRadius + max(0.0, cavitySwirl)) * SNOW_LARGEST_FLUTTER_RADIUS_SHARE;
    float maxTurbDisp = stream == 0 && shell == 0 && turbulenceStrength > 0.0
            ? min(FAR_TURBULENCE_MAX_DISP, FAR_TURBULENCE_DISP_SECONDS * turbulenceStrength) : 0.0;
    float maxFlakeRadiusBlocks = 0.5 * baseFlakeSize * 2.5 * SNOW_LARGEST_SIZE_SHARE * radiusScale;
    float maxApproxPadding = maxFlutterRadius + maxTurbDisp
            + 0.5 * max(0.0, shutterSeconds) * (baseWindSpeed + 2.0 * baseFallSpeed + turbulenceStrength)
            + 2.0 * FAR_CORNER_DIAGONAL * FAR_SPRITE_REACH * maxFlakeRadiusBlocks;
    float shellInner = shell == 0 ? max(0.0, halfSide - edgeFade)
            : (shell == 1 ? 2.0 * halfSide * (1.0 - FAR_INTER_SHELL_FADE_SHARE)
                    : 4.0 * halfSide * (1.0 - FAR_INTER_SHELL_FADE_SHARE));
    float shellOuter = min(shell == 0 ? 2.0 * halfSide : (shell == 1 ? 4.0 * halfSide : 8.0 * halfSide), maxRange);

    for (int slot = 0; slot < FAR_BATCH_SIZE; slot++) {
        int localIndex = firstLocal + slot;
        float countWeight = clamp(flakesInCell - float(localIndex), 0.0, 1.0);
        if (!(countWeight > FAR_LEAST_ALPHA)) {
            break;
        }
        uint flake = farFlakeHash(cellId, localIndex, shell, stream);
        vec3 posUnit = vec3(snowFlakeUnit(flake, SNOW_SALT_POSITION_X),
                snowFlakeUnit(flake, SNOW_SALT_POSITION_Y),
                snowFlakeUnit(flake, SNOW_SALT_POSITION_Z));
        vec3 baseOffset = cellOrigin + posUnit * cellSize;

        float baseBoxDist = max(abs(baseOffset.x), max(abs(baseOffset.y), abs(baseOffset.z)));
        if (baseBoxDist + maxFlutterRadius + maxTurbDisp <= shellInner
                || baseBoxDist - (maxFlutterRadius + maxTurbDisp) >= shellOuter) {
            continue;
        }
        vec4 clipBase = viewProjection * vec4(baseOffset, 1.0);
        if (!(clipBase.w + maxApproxPadding > FAR_NEAREST_W)
                || isOutsideFrustum(clipBase.x, clipBase.y, clipBase.w, maxApproxPadding, minRadiusPixels)) {
            continue;
        }

        vec3 turbOffset = vec3(0.0);
        vec3 turbVel = vec3(0.0);
        if (stream == 0 && shell == 0 && turbulenceStrength > 0.0) {
            float turbFade = 1.0 - smoothstep(halfSide, 2.0 * halfSide, baseBoxDist);
            if (turbFade > 0.0) {
                vec3 turbSample = textureLod(turbulenceField, turbEyeUv1 + baseOffset * invTurbPrimaryTile, 0.0).xyz;
                turbOffset = turbSample * (maxTurbDisp * turbFade);
                turbVel = turbSample * (turbulenceStrength * turbFade);
            }
        }

        // Harmonic flutter (periods 3.0, 2.0, 1.5 s dividing FAR_FLUTTER_CYCLE_SECONDS = 6.0 s evenly):
        float harmUnit = snowFlakeUnit(flake, SNOW_SALT_FLUTTER_PERIOD);
        float harmonic = harmUnit < (1.0 / 3.0) ? 2.0 : (harmUnit < (2.0 / 3.0) ? 3.0 : 4.0);
        float turn = snowFlakeUnit(flake, SNOW_SALT_FLUTTER_TURN) < 0.5 ? -1.0 : 1.0;
        float angularRate = turn * harmonic * (SNOW_TWO_PI / FAR_FLUTTER_CYCLE_SECONDS);
        float phase = SNOW_TWO_PI * snowFlakeUnit(flake, SNOW_SALT_FLUTTER_PHASE) + angularRate * flutterTime;
        float radiusShare = snowFlakeFlutterRadiusShare(flake);

        vec3 approxOffset = baseOffset + turbOffset;
        float approxWorldY = float(cameraBlock.y) + cameraFraction.y + approxOffset.y;
        float columnHeight = (hasLeeMap != 0 || hasCavityMap != 0 || hasNoLeavesHeights != 0)
                ? snowLeeColumnHeight(approxOffset, cameraBlock, cameraFraction) : SNOW_LEE_NO_HEIGHT;
        float brakeHeight = SNOW_LEE_NO_HEIGHT;
        float cavityOpen = 1.0;
        if (hasCavityMap != 0) {
            vec2 cavity = snowCavitySampleAt(approxOffset, cameraBlock, cameraFraction);
            brakeHeight = snowCavityBrakeHeight(cavity.x, cavity.y, columnHeight);
            cavityOpen = snowBrakeOpenFactorAt(approxWorldY, brakeHeight);
        }
        float streamWeight = stream == 0
                ? (hasCavityMap != 0 ? cavityOpen : 1.0)
                : 1.0 - cavityOpen;
        if (!(streamWeight > FAR_LEAST_ALPHA)) {
            continue;
        }
        float circleRadius = snowCavityCircleRadius(flutterRadius, cavityOpen, radiusShare);
        vec3 offset = approxOffset + snowFlutterOffset(phase, circleRadius);

        float boxDistance = max(abs(offset.x), max(abs(offset.y), abs(offset.z)));
        float shellWeight = farShellWeight(shell, boxDistance);
        float baseWeight = countWeight * shellWeight * streamWeight;
        if (!(baseWeight > FAR_LEAST_ALPHA)) {
            continue;
        }

        vec4 clipCenter = viewProjection * vec4(offset, 1.0);
        if (!(clipCenter.w > FAR_NEAREST_W) || abs(clipCenter.z) > clipCenter.w) {
            continue;
        }

        int category = snowChooseCategory(snowFlakeUnit(flake, SNOW_SALT_SHAPE), crystalWeights);
        float trueRadiusBlocks = 0.5 * baseFlakeSize * typeSizeShares[category] * snowFlakeSizeShare(flake)
                * radiusScale;
        float ownFallSpeed = baseFallSpeed * typeFallShares[category] * snowFlakeFallShare(flake);
        vec2 localWind = stream == 0 ? windVelocity : vec2(0.0);
        float localWindSpeed = stream == 0 ? baseWindSpeed : 0.0;
        float approxHalfStreak = 0.5 * max(0.0, shutterSeconds)
                * (localWindSpeed + ownFallSpeed + length(turbVel) + circleRadius * abs(angularRate)
                        + (stream != 0 ? baseWindSpeed : 0.0));
        float maxQuadReachBlocks = 2.0 * FAR_CORNER_DIAGONAL * FAR_SPRITE_REACH * trueRadiusBlocks;
        if (isOutsideFrustum(clipCenter.x, clipCenter.y, clipCenter.w,
                approxHalfStreak + maxQuadReachBlocks, minRadiusPixels)) {
            continue;
        }

        vec3 fromFogEye = offset - fogEye;
        float worldY = float(cameraBlock.y) + cameraFraction.y + offset.y;
        ivec3 worldBlock = cameraBlock + ivec3(floor(cameraFraction + offset));
        float shelterShare = farShelterShareAt(worldBlock, fromFogEye, worldY, columnHeight);
        float shelterWeight = clamp((shelterShare - snowFlakeShelterThreshold(flake)) / SNOW_SHELTER_SOFTNESS,
                0.0, 1.0);
        float weight = baseWeight * shelterWeight;
        if (!(weight > FAR_LEAST_ALPHA)) {
            continue;
        }

        float leeHeight = SNOW_LEE_NO_HEIGHT;
        float terrainSlope = 0.0;
        float smoothHeight = SNOW_LEE_NO_HEIGHT;
        if (hasLeeMap != 0) {
            vec2 leeSample = snowLeeSampleAt(offset);
            leeHeight = leeSample.x;
            terrainSlope = leeSample.y;
            smoothHeight = snowSmoothHeightAt(offset);
            float leeWeight = snowLeeWeightAt(flake, worldY, leeHeight, columnHeight, smoothHeight, cavityOpen);
            weight *= leeWeight;
            if (!(weight > FAR_LEAST_ALPHA)) {
                continue;
            }
        }

        float velY;
        if (stream == 0) {
            velY = hasLeeMap != 0
                    ? snowLeeVerticalVelocityAt(worldY, leeHeight, columnHeight, smoothHeight, terrainSlope,
                            ownFallSpeed, localWindSpeed, leeFallSpeed)
                    : -ownFallSpeed;
        } else {
            velY = -ownFallSpeed
                    + snowCavityDowndraftVelocity(baseWindSpeed, SNOW_CAVITY_WIND_FLOOR)
                    + snowCavitySinkVelocity(offset, cameraBlock, cameraFraction, brakeHeight,
                            SNOW_CAVITY_WIND_FLOOR, windVelocity);
        }
        vec3 velocity = vec3(localWind.x, velY, localWind.y) + turbVel
                + vec3(-sin(phase), 0.0, cos(phase)) * (circleRadius * angularRate);
        vec3 halfStreak = 0.5 * shutterSeconds * velocity;

        vec4 clipStart = viewProjection * vec4(offset - halfStreak, 1.0);
        vec4 clipEnd = viewProjection * vec4(offset + halfStreak, 1.0);
        if (!(clipStart.w > FAR_NEAREST_W) || !(clipEnd.w > FAR_NEAREST_W)) {
            clipStart = clipCenter;
            clipEnd = clipCenter;
        }
        vec2 startPixel = (clipStart.xy / clipStart.w * 0.5 + 0.5) * screenSize;
        vec2 endPixel = (clipEnd.xy / clipEnd.w * 0.5 + 0.5) * screenSize;
        vec2 middlePixel = 0.5 * (startPixel + endPixel);
        vec2 axis = endPixel - startPixel;
        float streakLength = length(axis);
        vec2 along = streakLength > 1.0e-4 ? axis / streakLength : vec2(1.0, 0.0);
        float trueRadiusPixels = trueRadiusBlocks * pixelsPerBlock / clipCenter.w;
        float drawnRadius = max(trueRadiusPixels, FAR_LEAST_RADIUS_PIXELS);
        float energy = (trueRadiusPixels / drawnRadius) * (trueRadiusPixels / drawnRadius);
        float streakShare = FAR_PI * drawnRadius / (2.0 * streakLength + FAR_PI * drawnRadius);
        float baseAlpha = clamp(energy * streakShare, 0.0, 1.0);
        float clusterAlpha = baseAlpha >= 1.0 ? 1.0
                : (clusterEnergy > FAR_CLUSTER_SATURATION_THRESHOLD
                        ? max(baseAlpha, min(FAR_CLUSTER_ALPHA_CAP, 1.0 - pow(1.0 - baseAlpha, clusterEnergy)))
                        : min(1.0, baseAlpha * clusterEnergy));
        if (!(weight * clusterAlpha > FAR_LEAST_ALPHA)) {
            continue;
        }

        float maxReachPixels = FAR_SPRITE_REACH * drawnRadius;
        float halfExtentX = abs(along.x) * (0.5 * streakLength + maxReachPixels) + abs(along.y) * maxReachPixels;
        float halfExtentY = abs(along.y) * (0.5 * streakLength + maxReachPixels) + abs(along.x) * maxReachPixels;
        if (middlePixel.x + halfExtentX < 0.0 || middlePixel.x - halfExtentX > screenSize.x
                || middlePixel.y + halfExtentY < 0.0 || middlePixel.y - halfExtentY > screenSize.y) {
            continue;
        }

        float distance = length(fromFogEye);
        int shapeIndex = snowFlakeShapeForCategory(flake, category);
        vec3 color = farLitColor(farLampLitColor(offset), vec3(flakeBrightness * snowFlakeBrightnessShare(flake)),
                distance, fromFogEye.y, middlePixel);
        outPosRadius = vec4(offset, trueRadiusBlocks);
        outStreakCluster = vec4(halfStreak, float(shapeIndex) * FAR_DRAW_SHAPE_STRIDE + clusterEnergy);
        outColorWeight = vec4(color, weight);
        EmitVertex();
        EndPrimitive();
    }
}
#endif
