// FHShaders prepends the version line and stage define; for the fragment stage it also prepends LAMP_LIGHT_FIELD,
// LAMP_FROXEL_INSCATTER, weather_fog.glsl, weather_fog_excess.glsl, snow_flakes.glsl, snow_lee.glsl and
// lamp_light.glsl.
// GPU Pass 2A for far-field snow: expands each surviving cell-batch key from Pass 1 into an 8x4 pixel tile in
// farGenerateFramebuffer via a minimal 4-vertex geometry shader (100% 2x2 quad utilization), then evaluates per-flake
// deterministic world position, shell blending, 3D SnowField / 2D FarHeights shelter, lee, overhang, cavity braking,
// conservative Hi-Z opaque/translucent depth tests, lamp light, froxel fog transmittance and screen-space quad
// projection in parallel fragment warps across three MRT attachments.

const int FAR_SHELL_COUNT = 3;
const int FAR_BATCH_SIZE = 32;
const int FAR_BATCH_TILE_WIDTH = 8;
const int FAR_BATCH_TILE_HEIGHT = 4;
const int FAR_CELL_COORD_BIAS = 128;
const int FAR_STRIP_ATLAS_WIDTH = 1024;
const int FAR_STRIP_ATLAS_HEIGHT = 2048;
const int FAR_TILES_PER_ROW = 128;
const int FAR_STRIP_ATLAS_STRIPS = 65536;

#ifdef VERTEX_SHADER
in uint farCellBatch;

flat out uint vCellBatch;
flat out int vTileX;
flat out int vTileY;

void main() {
    int stripIndex = gl_VertexID;
    if (stripIndex < 0 || stripIndex >= FAR_STRIP_ATLAS_STRIPS) {
        vCellBatch = 0u;
        vTileX = -1;
        vTileY = -1;
        return;
    }
    int tileRow = stripIndex / FAR_TILES_PER_ROW;
    int tileCol = stripIndex - tileRow * FAR_TILES_PER_ROW;
    vCellBatch = farCellBatch;
    vTileX = tileCol * FAR_BATCH_TILE_WIDTH;
    vTileY = tileRow * FAR_BATCH_TILE_HEIGHT;
}
#endif

#ifdef GEOMETRY_SHADER
layout(points) in;
layout(triangle_strip, max_vertices = 4) out;

flat in uint vCellBatch[];
flat in int vTileX[];
flat in int vTileY[];

flat out uint gCellBatch;
flat out int gTileX;
flat out int gTileY;

void main() {
    int tileX = vTileX[0];
    int tileY = vTileY[0];
    if (tileY < 0) {
        return;
    }
    float x0 = (float(tileX) / float(FAR_STRIP_ATLAS_WIDTH)) * 2.0 - 1.0;
    float x1 = (float(tileX + FAR_BATCH_TILE_WIDTH) / float(FAR_STRIP_ATLAS_WIDTH)) * 2.0 - 1.0;
    float y0 = (float(tileY) / float(FAR_STRIP_ATLAS_HEIGHT)) * 2.0 - 1.0;
    float y1 = (float(tileY + FAR_BATCH_TILE_HEIGHT) / float(FAR_STRIP_ATLAS_HEIGHT)) * 2.0 - 1.0;
    uint cellBatch = vCellBatch[0];

    gCellBatch = cellBatch;
    gTileX = tileX;
    gTileY = tileY;
    gl_Position = vec4(x0, y0, 0.0, 1.0);
    EmitVertex();

    gCellBatch = cellBatch;
    gTileX = tileX;
    gTileY = tileY;
    gl_Position = vec4(x1, y0, 0.0, 1.0);
    EmitVertex();

    gCellBatch = cellBatch;
    gTileX = tileX;
    gTileY = tileY;
    gl_Position = vec4(x0, y1, 0.0, 1.0);
    EmitVertex();

    gCellBatch = cellBatch;
    gTileX = tileX;
    gTileY = tileY;
    gl_Position = vec4(x1, y1, 0.0, 1.0);
    EmitVertex();
    EndPrimitive();
}
#endif

#ifdef FRAGMENT_SHADER
flat in uint gCellBatch;
flat in int gTileX;
flat in int gTileY;

out vec4 farDrawGeom0;
out vec4 farDrawGeom1;
out vec4 farDrawColorWeight;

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
uniform int activeShellCount;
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
uniform float maxShapeTileScale;
uniform float shapeTileScales[SNOW_SHAPE_COUNT];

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
uniform sampler2D depthTiles;
uniform ivec2 depthTileSize;
uniform int hasDepthTiles;
uniform int hasTranslucentDepth;

const float FAR_INTER_SHELL_FADE_SHARE = 0.15;
const float FAR_FIELD_RADIUS = 64.0;
const float FAR_FIELD_CROSSFADE_WIDTH = 8.0;
const int FAR_FIELD_CAP = 192;
const int FAR_FIELD_UNREAD = 255;
const float FAR_FLUTTER_CYCLE_SECONDS = 6.0;
const float FAR_TURBULENCE_DISP_SECONDS = 0.35;
const float FAR_TURBULENCE_MAX_DISP = 1.5;
const float FAR_TURBULENCE_PEAK_FACTOR = 4.5;
const float FAR_NEAREST_W = 0.05;
const float FAR_LEAST_RADIUS_PIXELS = 0.75;
const float FAR_SPRITE_REACH = 1.5;
const float FAR_PROFILE_INNER = 0.5;
const float FAR_SHAPE_START_PIXELS = 2.0;
const float FAR_SHAPE_FULL_PIXELS = 5.0;
const float FAR_SHAPE_REACH = 1.1;
const float FAR_LONGEST_SHAPE_STREAK = 1.0;
const float FAR_CORNER_DIAGONAL = 1.42;
const float FAR_LEAST_ALPHA = 1.0 / 512.0;
const float FAR_VISIBLE_CONTRAST_THRESHOLD = 0.00048828125;
const float FAR_PI = 3.14159265359;
const float FAR_CLUSTER_SATURATION_THRESHOLD = 1.0001;
const float FAR_CLUSTER_ALPHA_CAP = 0.60;
const float FAR_DRAW_SHAPE_STRIDE = 2.0;
const float FAR_LIGHTMAP_LOWEST = 0.5 / 16.0;
const float FAR_LIGHTMAP_HIGHEST = 15.5 / 16.0;
const float FAR_LIGHTMAP_FULL_SKY = 15.0 / 16.0;
const int FAR_DEPTH_TILE_SHIFT = 4;
const int FAR_DEPTH_TILE_MAX_COUNT = 8;
const float FAR_DEPTH_CULL_MARGIN = 1.0e-5;

void cullFarFlake() {
    farDrawGeom0 = vec4(0.0);
    farDrawGeom1 = vec4(0.0);
    farDrawColorWeight = vec4(0.0);
}

uint farFlakeHash(ivec3 cellId, int localIndex, int shell, int stream) {
    uint mixed = uint(cellId.x) * 0x9e3779b1u ^ uint(cellId.y) * 0x85ebca77u ^ uint(cellId.z) * 0xc2b2ae3du;
    return snowHash(mixed ^ (uint(shell) * 0x27d4eb2fu) ^ (uint(localIndex) * 0x165667b1u)
            ^ (uint(stream) * 0x517cc1b7u));
}

float farShellWeight(int shell, float boxDistance) {
    int shells = activeShellCount > 0 ? min(activeShellCount, FAR_SHELL_COUNT) : FAR_SHELL_COUNT;
    if (shell < 0 || shell >= shells || !(maxRange > halfSide)) {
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
        return shells == 1 ? u0 * outer : u0 * (1.0 - u1) * outer;
    }
    if (shell == 1) {
        return shells == 2 ? u1 * outer : u1 * (1.0 - u2) * outer;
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
    if (hasSnowField == 0 || !(fieldFade > 0.0)) {
        return farHeightShareAt(worldBlock.xz, worldY, columnHeight);
    }
    vec3 minEdge = vec3(worldBlock - shownMin);
    vec3 maxEdge = vec3(shownMax - worldBlock);
    float shownEdgeDist = min(min(minEdge.x, min(minEdge.y, minEdge.z)),
            min(maxEdge.x, min(maxEdge.y, maxEdge.z)));
    if (shownEdgeDist < 0.0) {
        return farHeightShareAt(worldBlock.xz, worldY, columnHeight);
    }
    float eyeCheb = max(abs(fromFogEye.x), max(abs(fromFogEye.y), abs(fromFogEye.z)));
    float distFade = clamp((FAR_FIELD_RADIUS - eyeCheb) / FAR_FIELD_CROSSFADE_WIDTH, 0.0, 1.0);
    float boxEdgeFade = clamp((shownEdgeDist + 1.0) / FAR_FIELD_CROSSFADE_WIDTH, 0.0, 1.0);
    float fieldWeight = min(distFade, boxEdgeFade) * clamp(fieldFade, 0.0, 1.0);
    if (!(fieldWeight > 0.0)) {
        return farHeightShareAt(worldBlock.xz, worldY, columnHeight);
    }
    int distanceByte = int(texelFetch(snowField, worldBlock & ivec3(fieldMask), 0).r * 255.0 + 0.5);
    if (distanceByte >= FAR_FIELD_UNREAD) {
        return farHeightShareAt(worldBlock.xz, worldY, columnHeight);
    }
    float fieldShare = distanceByte > FAR_FIELD_CAP ? 0.0 : exp(-float(distanceByte) * invBytesPerBlock);
    if (fieldWeight >= 1.0) {
        return fieldShare;
    }
    float heightShare = farHeightShareAt(worldBlock.xz, worldY, columnHeight);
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

void main() {
    int localX = int(gl_FragCoord.x) - gTileX;
    int localY = int(gl_FragCoord.y) - gTileY;
    if (localX < 0 || localX >= FAR_BATCH_TILE_WIDTH || localY < 0 || localY >= FAR_BATCH_TILE_HEIGHT) {
        cullFarFlake();
        return;
    }
    int slot = localY * FAR_BATCH_TILE_WIDTH + localX;
    int shells = activeShellCount > 0 ? min(activeShellCount, FAR_SHELL_COUNT) : FAR_SHELL_COUNT;
    int shell = int((gCellBatch >> 24u) & 0x3u);
    if (shell < 0 || shell >= shells) {
        cullFarFlake();
        return;
    }
    int stream = int((gCellBatch >> 31u) & 0x1u);
    if (stream != 0 && hasCavityMap == 0) {
        cullFarFlake();
        return;
    }
    int batch = int((gCellBatch >> 26u) & 0x1Fu);
    int localIndex = batch * FAR_BATCH_SIZE + slot;
    float flakesInCell = shellFlakesPerCell[shell];
    float countWeight = clamp(flakesInCell - float(localIndex), 0.0, 1.0);
    if (!(countWeight > FAR_LEAST_ALPHA)) {
        cullFarFlake();
        return;
    }
    int lx = int(gCellBatch & 0xFFu) - FAR_CELL_COORD_BIAS;
    int ly = int((gCellBatch >> 8u) & 0xFFu) - FAR_CELL_COORD_BIAS;
    int lz = int((gCellBatch >> 16u) & 0xFFu) - FAR_CELL_COORD_BIAS;
    ivec3 localCell = ivec3(lx, ly, lz);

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
    float maxTurbPad = FAR_TURBULENCE_PEAK_FACTOR * maxTurbDisp;
    float maxFlakeRadiusBlocks = 0.5 * baseFlakeSize * 2.5 * SNOW_LARGEST_SIZE_SHARE * radiusScale;
    float maxReachFactor = max(FAR_SPRITE_REACH, FAR_SHAPE_REACH * maxShapeTileScale);
    float maxApproxPadding = maxFlutterRadius + maxTurbPad
            + 0.5 * max(0.0, shutterSeconds) * (2.0 * baseWindSpeed + max(4.0 * baseFallSpeed, leeFallSpeed)
                    + FAR_TURBULENCE_PEAK_FACTOR * turbulenceStrength)
            + 2.0 * FAR_CORNER_DIAGONAL * maxReachFactor * maxFlakeRadiusBlocks;
    float shellInner = shell == 0 ? max(0.0, halfSide - edgeFade)
            : (shell == 1 ? 2.0 * halfSide * (1.0 - FAR_INTER_SHELL_FADE_SHARE)
                    : 4.0 * halfSide * (1.0 - FAR_INTER_SHELL_FADE_SHARE));
    float shellOuter = min(shell == 0 ? 2.0 * halfSide : (shell == 1 ? 4.0 * halfSide : 8.0 * halfSide), maxRange);

    uint flake = farFlakeHash(cellId, localIndex, shell, stream);
    vec3 posUnit = vec3(snowFlakeUnit(flake, SNOW_SALT_POSITION_X),
            snowFlakeUnit(flake, SNOW_SALT_POSITION_Y),
            snowFlakeUnit(flake, SNOW_SALT_POSITION_Z));
    vec3 baseOffset = cellOrigin + posUnit * cellSize;

    float baseBoxDist = max(abs(baseOffset.x), max(abs(baseOffset.y), abs(baseOffset.z)));
    float baseTurbFade = stream == 0 && shell == 0 && turbulenceStrength > 0.0
            ? (1.0 - smoothstep(halfSide, 2.0 * halfSide, baseBoxDist)) : 0.0;
    float flakeTurbPad = maxTurbPad * baseTurbFade;
    if (baseBoxDist + maxFlutterRadius + flakeTurbPad <= shellInner
            || baseBoxDist - (maxFlutterRadius + flakeTurbPad) >= shellOuter) {
        cullFarFlake();
        return;
    }
    vec4 clipBase = viewProjection * vec4(baseOffset, 1.0);
    if (!(clipBase.w + maxApproxPadding > FAR_NEAREST_W)
            || isOutsideFrustum(clipBase.x, clipBase.y, clipBase.w, maxApproxPadding, minRadiusPixels)) {
        cullFarFlake();
        return;
    }

    vec3 turbOffset = vec3(0.0);
    vec3 turbVel = vec3(0.0);
    if (baseTurbFade > 0.0) {
        vec3 turbSample = textureLod(turbulenceField, turbEyeUv1 + baseOffset * invTurbPrimaryTile, 0.0).xyz;
        turbOffset = turbSample * (maxTurbDisp * baseTurbFade);
        turbVel = turbSample * (turbulenceStrength * baseTurbFade);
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
        cullFarFlake();
        return;
    }
    float circleRadius = snowCavityCircleRadius(flutterRadius, cavityOpen, radiusShare);
    vec3 offset = approxOffset + snowFlutterOffset(phase, circleRadius);

    float boxDistance = max(abs(offset.x), max(abs(offset.y), abs(offset.z)));
    float shellWeight = farShellWeight(shell, boxDistance);
    float baseWeight = countWeight * shellWeight * streamWeight;
    if (!(baseWeight > FAR_LEAST_ALPHA)) {
        cullFarFlake();
        return;
    }

    vec4 clipCenter = viewProjection * vec4(offset, 1.0);
    if (!(clipCenter.w > FAR_NEAREST_W) || abs(clipCenter.z) > clipCenter.w) {
        cullFarFlake();
        return;
    }

    int category = snowChooseCategory(snowFlakeUnit(flake, SNOW_SALT_SHAPE), crystalWeights);
    float trueRadiusBlocks = 0.5 * baseFlakeSize * typeSizeShares[category] * snowFlakeSizeShare(flake)
            * radiusScale;
    float ownFallSpeed = baseFallSpeed * typeFallShares[category] * snowFlakeFallShare(flake);
    vec2 localWind = stream == 0 ? windVelocity : vec2(0.0);
    float localWindSpeed = stream == 0 ? baseWindSpeed : 0.0;
    float approxMaxVelY = stream == 0
            ? (max(ownFallSpeed, leeFallSpeed) + localWindSpeed)
            : (ownFallSpeed + 2.0 * baseWindSpeed);
    float approxHalfStreak = 0.5 * max(0.0, shutterSeconds)
            * (localWindSpeed + approxMaxVelY + length(turbVel) + circleRadius * abs(angularRate));
    float maxQuadReachBlocks = 2.0 * FAR_CORNER_DIAGONAL * maxReachFactor * trueRadiusBlocks;
    float approxWorldReach = approxHalfStreak + maxQuadReachBlocks;
    if (isOutsideFrustum(clipCenter.x, clipCenter.y, clipCenter.w, approxWorldReach, minRadiusPixels)) {
        cullFarFlake();
        return;
    }
    float ndcZ = clipCenter.z / clipCenter.w;
    float flakeDepth = 0.5 * ndcZ + 0.5;
    bool earlyOpaqueChecked = false;
    bool earlyTranslucentChecked = false;
    bool earlyAnyTranslucent = false;
    if (hasDepthTiles != 0 && clipCenter.w > approxWorldReach + FAR_NEAREST_W) {
        vec2 centerPixel = (clipCenter.xy / clipCenter.w * 0.5 + 0.5) * screenSize;
        float invSafeW = 1.0 / (clipCenter.w - approxWorldReach);
        vec2 pad = (vec2(approxWorldReach * pixelsPerBlock)
                + abs(centerPixel - 0.5 * screenSize) * approxWorldReach) * invSafeW
                + vec2(minRadiusPixels + 1.5);
        if (centerPixel.x + pad.x < 0.0 || centerPixel.x - pad.x > screenSize.x
                || centerPixel.y + pad.y < 0.0 || centerPixel.y - pad.y > screenSize.y) {
            cullFarFlake();
            return;
        }
        ivec2 maxScreenPixel = max(ivec2(screenSize) - ivec2(1), ivec2(0));
        ivec2 minPx = clamp(ivec2(floor(centerPixel - pad)), ivec2(0), maxScreenPixel);
        ivec2 maxPx = clamp(ivec2(floor(centerPixel + pad)), ivec2(0), maxScreenPixel);
        ivec2 maxTile = max(depthTileSize - ivec2(1), ivec2(0));
        ivec2 tMin = min(minPx >> FAR_DEPTH_TILE_SHIFT, maxTile);
        ivec2 tMax = min(maxPx >> FAR_DEPTH_TILE_SHIFT, maxTile);
        int tilesX = tMax.x - tMin.x + 1;
        int tilesY = tMax.y - tMin.y + 1;
        if (tilesX == 1 && tilesY == 1) {
            earlyOpaqueChecked = true;
            earlyTranslucentChecked = true;
            vec2 tile = texelFetch(depthTiles, tMin, 0).rg;
            if (flakeDepth > tile.r + FAR_DEPTH_CULL_MARGIN) {
                cullFarFlake();
                return;
            }
            if (hasTranslucentDepth != 0 && tile.g < 1.0 && flakeDepth > tile.g - FAR_DEPTH_CULL_MARGIN) {
                earlyAnyTranslucent = true;
            }
        } else if (tilesX * tilesY <= FAR_DEPTH_TILE_MAX_COUNT) {
            earlyOpaqueChecked = true;
            bool occluded = true;
            for (int ty = tMin.y; ty <= tMax.y; ty++) {
                for (int tx = tMin.x; tx <= tMax.x; tx++) {
                    if (!(flakeDepth > texelFetch(depthTiles, ivec2(tx, ty), 0).r + FAR_DEPTH_CULL_MARGIN)) {
                        occluded = false;
                        break;
                    }
                }
                if (!occluded) {
                    break;
                }
            }
            if (occluded) {
                cullFarFlake();
                return;
            }
        }
    }

    vec3 fromFogEye = offset - fogEye;
    float worldY = float(cameraBlock.y) + cameraFraction.y + offset.y;
    ivec3 worldBlock = cameraBlock + ivec3(floor(cameraFraction + offset));
    float shelterShare = farShelterShareAt(worldBlock, fromFogEye, worldY, columnHeight);
    float shelterWeight = clamp((shelterShare - snowFlakeShelterThreshold(flake)) / SNOW_SHELTER_SOFTNESS,
            0.0, 1.0);
    float weight = baseWeight * shelterWeight;
    if (!(weight > FAR_LEAST_ALPHA)) {
        cullFarFlake();
        return;
    }

    float leeHeight = SNOW_LEE_NO_HEIGHT;
    float terrainSlope = 0.0;
    float smoothHeight = SNOW_LEE_NO_HEIGHT;
    if (hasLeeMap != 0) {
        vec2 leeSample = snowLeeSampleAt(offset);
        leeHeight = leeSample.x;
        terrainSlope = leeSample.y;
        bool needSmooth = worldY < columnHeight - SNOW_OVERHANG_MARGIN
                || (stream == 0 && abs(terrainSlope) > 1.0e-6 && localWindSpeed > SNOW_LEE_MINIMUM_WIND_SPEED);
        if (needSmooth) {
            smoothHeight = snowSmoothHeightAt(offset);
        }
        float leeWeight = snowLeeWeightAt(flake, worldY, leeHeight, columnHeight, smoothHeight, cavityOpen);
        weight *= leeWeight;
        if (!(weight > FAR_LEAST_ALPHA)) {
            cullFarFlake();
            return;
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

    vec4 clipHalfStreak = viewProjection * vec4(halfStreak, 0.0);
    vec4 clipStart = clipCenter - clipHalfStreak;
    vec4 clipEnd = clipCenter + clipHalfStreak;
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
    int shapeIndex = snowFlakeShapeForCategory(flake, category);
    float tileScale = shapeTileScales[shapeIndex];
    float trueRadiusPixels = trueRadiusBlocks * pixelsPerBlock / clipCenter.w;
    float drawnRadius = max(trueRadiusPixels, FAR_LEAST_RADIUS_PIXELS);
    float energy = (trueRadiusPixels / drawnRadius) * (trueRadiusPixels / drawnRadius);
    float shapeWeight = (tileScale > 0.0 && trueRadiusPixels > FAR_SHAPE_START_PIXELS)
            ? smoothstep(FAR_SHAPE_START_PIXELS, FAR_SHAPE_FULL_PIXELS, trueRadiusPixels) : 0.0;
    streakLength = min(streakLength, mix(streakLength, FAR_LONGEST_SHAPE_STREAK * trueRadiusPixels, shapeWeight));
    float streakShare = FAR_PI * drawnRadius / (2.0 * streakLength + FAR_PI * drawnRadius);
    float baseDot = clamp(energy * streakShare, 0.0, 1.0);
    float dotAlpha = baseDot >= 1.0 ? 1.0
            : (clusterEnergy > FAR_CLUSTER_SATURATION_THRESHOLD
                    ? max(baseDot, min(FAR_CLUSTER_ALPHA_CAP, 1.0 - pow(1.0 - baseDot, clusterEnergy)))
                    : min(1.0, baseDot * clusterEnergy));
    float peakDotAlpha = weight * dotAlpha;
    float peakAlpha = max(peakDotAlpha, weight * shapeWeight);
    if (!(peakAlpha > FAR_LEAST_ALPHA)) {
        cullFarFlake();
        return;
    }

    float dotReach = peakDotAlpha > FAR_LEAST_ALPHA
            ? max(FAR_PROFILE_INNER, FAR_SPRITE_REACH - 0.98 * sqrt((FAR_LEAST_ALPHA / peakDotAlpha) / 3.0))
            : FAR_PROFILE_INNER;
    float maxReachPixels = (shapeWeight > 0.0 ? max(dotReach, FAR_SHAPE_REACH * tileScale) : dotReach)
            * drawnRadius;
    float halfExtentX = abs(along.x) * (0.5 * streakLength + maxReachPixels) + abs(along.y) * maxReachPixels + 0.5;
    float halfExtentY = abs(along.y) * (0.5 * streakLength + maxReachPixels) + abs(along.x) * maxReachPixels + 0.5;
    if (middlePixel.x + halfExtentX < 0.0 || middlePixel.x - halfExtentX > screenSize.x
            || middlePixel.y + halfExtentY < 0.0 || middlePixel.y - halfExtentY > screenSize.y) {
        cullFarFlake();
        return;
    }

    bool behindTranslucent = earlyTranslucentChecked ? earlyAnyTranslucent : (hasTranslucentDepth != 0);
    if (hasDepthTiles != 0 && (!earlyOpaqueChecked || (hasTranslucentDepth != 0 && !earlyTranslucentChecked))) {
        ivec2 maxScreenPixel = max(ivec2(screenSize) - ivec2(1), ivec2(0));
        ivec2 minPx = clamp(ivec2(floor(middlePixel - vec2(halfExtentX, halfExtentY))), ivec2(0), maxScreenPixel);
        ivec2 maxPx = clamp(ivec2(floor(middlePixel + vec2(halfExtentX, halfExtentY))), ivec2(0), maxScreenPixel);
        ivec2 maxTile = max(depthTileSize - ivec2(1), ivec2(0));
        ivec2 tMin = min(minPx >> FAR_DEPTH_TILE_SHIFT, maxTile);
        ivec2 tMax = min(maxPx >> FAR_DEPTH_TILE_SHIFT, maxTile);
        int tilesX = tMax.x - tMin.x + 1;
        int tilesY = tMax.y - tMin.y + 1;
        if (tilesX * tilesY <= FAR_DEPTH_TILE_MAX_COUNT) {
            bool occluded = true;
            bool anyTranslucent = false;
            bool needTranslucent = hasTranslucentDepth != 0;
            for (int ty = tMin.y; ty <= tMax.y; ty++) {
                for (int tx = tMin.x; tx <= tMax.x; tx++) {
                    vec2 tile = texelFetch(depthTiles, ivec2(tx, ty), 0).rg;
                    if (!(flakeDepth > tile.r + FAR_DEPTH_CULL_MARGIN)) {
                        occluded = false;
                    }
                    if (needTranslucent && tile.g < 1.0 && flakeDepth > tile.g - FAR_DEPTH_CULL_MARGIN) {
                        anyTranslucent = true;
                    }
                    if (!occluded && (!needTranslucent || anyTranslucent)) {
                        break;
                    }
                }
                if (!occluded && (!needTranslucent || anyTranslucent)) {
                    break;
                }
            }
            if (occluded) {
                cullFarFlake();
                return;
            }
            behindTranslucent = anyTranslucent;
        }
    }

    float distance = length(fromFogEye);
    vec2 uv = middlePixel / (float(divisor) * vec2(columnCount, rowCount));
    float excess;
    vec3 lampFog;
    froxelExcessAndLampAtDistance(distance, uv, excess, lampFog);
    float tau = clamp(fogOpticalDepth(eyeExtinction, distance, fromFogEye.y, heightScale) + excess, 0.0,
            FOG_MAXIMUM_OPTICAL_DEPTH);
    float transmittance = exp(-tau);
    float relativeBrightness = flakeBrightness * snowFlakeBrightnessShare(flake);
    float snowMax = max(snowColor.r, max(snowColor.g, snowColor.b));
    float maxLampLift = hasLampFroxels != 0 ? max(lampLiftMax.r, max(lampLiftMax.g, lampLiftMax.b)) : 0.0;
    float contrastBound = max((snowMax + 1.0) * relativeBrightness, max(snowMax, 1.0) + maxLampLift);
    if (!(transmittance > FAR_LEAST_ALPHA)
            || !(peakAlpha * transmittance * contrastBound > FAR_VISIBLE_CONTRAST_THRESHOLD)) {
        cullFarFlake();
        return;
    }
    if (hasLampFroxels != 0) {
        lampFog = min(lampFog, lampLiftMax * (1.0 - transmittance));
    }
    vec3 color = mix(snowColor, farLampLitColor(offset) * relativeBrightness, transmittance) + lampFog;
    farDrawGeom0 = vec4(middlePixel, ndcZ, float(shapeIndex) * FAR_DRAW_SHAPE_STRIDE + dotAlpha);
    farDrawGeom1 = vec4(along, 0.5 * streakLength, drawnRadius);
    farDrawColorWeight = vec4(color, behindTranslucent ? -weight : weight);
}
#endif
