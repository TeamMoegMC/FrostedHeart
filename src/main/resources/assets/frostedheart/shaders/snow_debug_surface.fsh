// Surface-projected snowfall diagnostic overlays reconstructed from sceneDepth, overriding blizzard fog over terrain
// while leaving sky pixels untouched.
// FHShaders prepends "#version 150", snow_flakes.glsl, and snow_lee.glsl.

const int SNOW_DEBUG_MODE_LEE = 1;
const int SNOW_DEBUG_MODE_CAVITY = 2;
const int SNOW_DEBUG_MODE_ENTRY = 3;
const int SNOW_DEBUG_MODE_SLOPE = 4;

const int SNOW_VOLUME_SIZE = 64;
const uint SNOW_SHAPE_MASK = 0x3FFFu;
const uint SNOW_LEAVES_FLAG = 0x4000u;
const uint SNOW_EMPTY_SHAPE = 0u;
const uint SNOW_FULL_SHAPE = 1u;
const uint SNOW_SHAPES_PER_ROW = 64u;
const int SNOW_ENTRY_OCCLUSION_ZONE1_MAX_STEPS = 96;
const int SNOW_ENTRY_OCCLUSION_ZONE2_MAX_STEPS = 80;
const float SNOW_ENTRY_OCCLUSION_ZONE2_STEP = 0.95;
const float SNOW_ENTRY_OCCLUSION_VERTICAL_RATIO = 0.05;
const int SNOW_FIELD_SHELTERED = 254;
const int SNOW_FIELD_UNREAD = 255;

uniform int debugMode;
uniform sampler2D sceneDepth;
uniform vec2 screenSize;
uniform mat4 inverseViewProjection;
uniform ivec3 cameraBlock;
uniform vec3 cameraFraction;
uniform vec2 windVelocity;
uniform float baseFallSpeed;
uniform int collides;
uniform usampler3D shapeVolume;
uniform usampler2D shapeRows;
uniform ivec3 volumeCorner;
uniform float leafPorosity;
uniform int hasNoLeavesHeights;
uniform sampler3D snowField;
uniform int hasSnowField;
uniform int fieldMask;
uniform ivec3 shownMin;
uniform ivec3 shownMax;
uniform float highestSurface;

out vec4 fragColor;

float snowDebugLeafPassUnit(ivec3 block) {
    uint blockKey = snowHash(uint(block.x) * 73856093u ^ uint(block.y) * 19349663u ^ uint(block.z) * 83492791u);
    return float(snowHash(SNOW_SALT_LEAVES ^ blockKey) >> 8) * (1.0 / 16777216.0);
}

uint snowDebugHitId(vec3 point) {
    vec3 local = cameraFraction + point;
    vec3 blockFloor = floor(local);
    ivec3 relativeBlock = ivec3(blockFloor);
    if (any(lessThan(relativeBlock, volumeCorner))
            || any(greaterThanEqual(relativeBlock, volumeCorner + ivec3(SNOW_VOLUME_SIZE)))) {
        return 0u;
    }
    ivec3 block = cameraBlock + relativeBlock;
    uint id = texelFetch(shapeVolume, block & ivec3(SNOW_VOLUME_SIZE - 1), 0).r;
    uint shape = id & SNOW_SHAPE_MASK;
    if (shape == SNOW_EMPTY_SHAPE) {
        return 0u;
    }
    if ((id & SNOW_LEAVES_FLAG) != 0u && snowDebugLeafPassUnit(block) < leafPorosity) {
        return 0u;
    }
    if (shape != SNOW_FULL_SHAPE) {
        ivec3 voxel = min(ivec3((local - blockFloor) * 16.0), ivec3(15));
        ivec2 texel = ivec2(int(shape % SNOW_SHAPES_PER_ROW) * 16 + voxel.z,
                int(shape / SNOW_SHAPES_PER_ROW) * 16 + voxel.y);
        uint row = texelFetch(shapeRows, texel, 0).r;
        if (((row >> uint(voxel.x)) & 1u) == 0u) {
            return 0u;
        }
    }
    return id;
}

bool snowDebugBlockVoxelFilled(uint shape, vec3 localPoint, ivec3 relBlock) {
    ivec3 voxel = clamp(ivec3(floor((localPoint - vec3(relBlock)) * 16.0)), ivec3(0), ivec3(15));
    ivec2 texel = ivec2(int(shape % SNOW_SHAPES_PER_ROW) * 16 + voxel.z,
            int(shape / SNOW_SHAPES_PER_ROW) * 16 + voxel.y);
    uint row = texelFetch(shapeRows, texel, 0).r;
    return ((row >> uint(voxel.x)) & 1u) != 0u;
}

// Mirrors snowEntryOccluded in snow_flake_update.comp and returns a zone code:
// 0 = clear, 1 = inside shapeVolume, 2 = Zone 1 (shapeVolume DDA), 3 = Zone 2 (SnowField), 4 = Zone 3 (noLeavesHeights).
int snowDebugEntryCode(vec3 startOffset, float cameraWorldY) {
    if (snowDebugHitId(startOffset) != 0u) {
        return 1;
    }
    float startWorldY = cameraWorldY + startOffset.y;
    if (startWorldY >= highestSurface) {
        return 0;
    }
    float windSpeed = length(windVelocity);
    float windScale = 1.0;
    float sinkVelocity = 0.0;
    if (hasCavityMap != 0) {
        float columnHeight = snowLeeColumnHeight(startOffset, cameraBlock, cameraFraction);
        vec2 cavity = snowCavitySampleAt(startOffset, cameraBlock, cameraFraction);
        float brakeHeight = snowCavityBrakeHeight(cavity.x, cavity.y, columnHeight);
        windScale = snowBrakeWindScaleAt(startWorldY, brakeHeight);
        sinkVelocity = snowCavitySinkVelocity(startOffset, cameraBlock, cameraFraction, brakeHeight, windScale,
                windVelocity) + snowCavityDowndraftVelocity(windSpeed, windScale);
    }
    vec2 meanWind = windVelocity * windScale;
    float meanDownSpeed = max(baseFallSpeed, baseFallSpeed - min(0.0, sinkVelocity));
    float safeDown = max(meanDownSpeed, 1.0e-4);
    float horizWind = length(meanWind);
    vec3 rawBaseDir = vec3(-meanWind.x, safeDown, -meanWind.y);
    vec3 baseDir = rawBaseDir / length(rawBaseDir);
    float baseHoriz = length(baseDir.xz);
    bool nearVertical = baseHoriz <= SNOW_ENTRY_OCCLUSION_VERTICAL_RATIO * baseDir.y;

    float zone1Up = safeDown;
    if (hasLeeMap != 0 && !nearVertical && horizWind > 1.0e-4) {
        float localSlope = snowLeeSampleAt(startOffset).y;
        if (localSlope < 0.0) {
            float localSmooth = snowSmoothHeightAt(startOffset);
            if (localSmooth > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
                float heightFade = 1.0 - clamp((startWorldY - localSmooth) / SNOW_TERRAIN_FOLLOW_HEIGHT, 0.0, 1.0);
                zone1Up += (-localSlope) * horizWind * heightFade;
            }
        }
    }
    vec3 rawZ1Dir = vec3(-meanWind.x, zone1Up, -meanWind.y);
    vec3 z1Dir = rawZ1Dir / length(rawZ1Dir);

    vec3 localStart = cameraFraction + startOffset;
    ivec3 relBlock = ivec3(floor(localStart));
    ivec3 cellStep = ivec3(0);
    vec3 tMax = vec3(1.0e30);
    vec3 tDelta = vec3(1.0e30);
    if (z1Dir.x > 1.0e-6) {
        cellStep.x = 1;
        tMax.x = (float(relBlock.x + 1) - localStart.x) / z1Dir.x;
        tDelta.x = 1.0 / z1Dir.x;
    } else if (z1Dir.x < -1.0e-6) {
        cellStep.x = -1;
        tMax.x = (float(relBlock.x) - localStart.x) / z1Dir.x;
        tDelta.x = -1.0 / z1Dir.x;
    }
    if (z1Dir.y > 1.0e-6) {
        cellStep.y = 1;
        tMax.y = (float(relBlock.y + 1) - localStart.y) / z1Dir.y;
        tDelta.y = 1.0 / z1Dir.y;
    }
    if (z1Dir.z > 1.0e-6) {
        cellStep.z = 1;
        tMax.z = (float(relBlock.z + 1) - localStart.z) / z1Dir.z;
        tDelta.z = 1.0 / z1Dir.z;
    } else if (z1Dir.z < -1.0e-6) {
        cellStep.z = -1;
        tMax.z = (float(relBlock.z) - localStart.z) / z1Dir.z;
        tDelta.z = -1.0 / z1Dir.z;
    }

    float tEnter = 0.0;
    for (int stepIndex = 0; stepIndex < SNOW_ENTRY_OCCLUSION_ZONE1_MAX_STEPS; stepIndex++) {
        if (any(lessThan(relBlock, volumeCorner))
                || any(greaterThanEqual(relBlock, volumeCorner + ivec3(SNOW_VOLUME_SIZE)))) {
            break;
        }
        ivec3 worldBlock = cameraBlock + relBlock;
        if (float(worldBlock.y) >= highestSurface) {
            return 0;
        }
        float tExit = min(tMax.x, min(tMax.y, tMax.z));
        uint id = texelFetch(shapeVolume, worldBlock & ivec3(SNOW_VOLUME_SIZE - 1), 0).r;
        uint shape = id & SNOW_SHAPE_MASK;
        if (shape != SNOW_EMPTY_SHAPE) {
            bool leafPasses = (id & SNOW_LEAVES_FLAG) != 0u && snowDebugLeafPassUnit(worldBlock) < leafPorosity;
            if (!leafPasses) {
                if (shape == SNOW_FULL_SHAPE) {
                    return 2;
                }
                float seg = max(0.0, tExit - tEnter);
                if (snowDebugBlockVoxelFilled(shape, localStart + z1Dir * (tEnter + 0.25 * seg), relBlock)
                        || snowDebugBlockVoxelFilled(shape, localStart + z1Dir * (tEnter + 0.5 * seg), relBlock)
                        || snowDebugBlockVoxelFilled(shape, localStart + z1Dir * (tEnter + 0.75 * seg), relBlock)) {
                    return 2;
                }
            }
        }
        if (tMax.x <= tMax.y && tMax.x <= tMax.z) {
            tEnter = tMax.x;
            tMax.x += tDelta.x;
            relBlock.x += cellStep.x;
        } else if (tMax.y <= tMax.z) {
            tEnter = tMax.y;
            tMax.y += tDelta.y;
            relBlock.y += cellStep.y;
        } else {
            tEnter = tMax.z;
            tMax.z += tDelta.z;
            relBlock.z += cellStep.z;
        }
    }

    vec3 rayOffset = startOffset + z1Dir * tEnter;
    if (hasSnowField != 0) {
        for (int stepIndex = 0; stepIndex < SNOW_ENTRY_OCCLUSION_ZONE2_MAX_STEPS; stepIndex++) {
            vec3 local = cameraFraction + rayOffset;
            ivec3 worldBlock = cameraBlock + ivec3(floor(local));
            if (float(worldBlock.y) >= highestSurface) {
                return 0;
            }
            if (any(lessThan(worldBlock, shownMin)) || any(greaterThan(worldBlock, shownMax))) {
                break;
            }
            int fieldByte = int(texelFetch(snowField, worldBlock & ivec3(fieldMask), 0).r * 255.0 + 0.5);
            if (fieldByte == SNOW_FIELD_UNREAD) {
                break;
            }
            if (fieldByte >= SNOW_FIELD_SHELTERED) {
                return 3;
            }
            if (nearVertical && fieldByte == 0) {
                return 0;
            }
            float stepYRate = baseDir.y;
            if (hasLeeMap != 0 && !nearVertical) {
                float leeSlope = snowLeeSampleAt(rayOffset).y;
                if (leeSlope < 0.0) {
                    float smoothH = snowSmoothHeightAt(rayOffset);
                    if (smoothH > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
                        float worldY = cameraWorldY + rayOffset.y;
                        float heightFade = 1.0 - clamp((worldY - smoothH) / SNOW_TERRAIN_FOLLOW_HEIGHT, 0.0, 1.0);
                        stepYRate = baseDir.y + (-leeSlope) * baseHoriz * heightFade;
                    }
                }
            }
            float maxComponent = max(max(abs(baseDir.x), abs(baseDir.z)), abs(stepYRate));
            float stepSize = SNOW_ENTRY_OCCLUSION_ZONE2_STEP / max(maxComponent, 1.0e-4);
            rayOffset += vec3(baseDir.x, stepYRate, baseDir.z) * stepSize;
        }
    }

    float endWorldY = cameraWorldY + rayOffset.y;
    if (endWorldY >= highestSurface) {
        return 0;
    }
    if (hasNoLeavesHeights != 0) {
        float columnHeight = snowLeeColumnHeight(rayOffset, cameraBlock, cameraFraction);
        if (columnHeight > SNOW_LEE_NO_HEIGHT_THRESHOLD && endWorldY < columnHeight) {
            return 4;
        }
    }
    return 0;
}

vec4 debugLeeColor(vec3 sampleOffset, float worldY) {
    if (hasLeeMap == 0) {
        return vec4(0.3, 0.3, 0.35, 0.35);
    }
    float leeHeight = snowLeeSampleAt(sampleOffset).x;
    if (!(leeHeight > SNOW_LEE_NO_HEIGHT_THRESHOLD)) {
        return vec4(0.28, 0.3, 0.33, 0.38);
    }
    float leeDepth = leeHeight - worldY;
    if (abs(leeDepth) < 0.15) {
        return vec4(1.0, 1.0, 1.0, 0.95);
    }
    if (leeDepth <= 0.0) {
        return vec4(0.32, 0.36, 0.34, 0.38);
    }
    float t = clamp(leeDepth / 16.0, 0.0, 1.0);
    vec3 color = t < 0.5
            ? mix(vec3(1.0, 0.92, 0.15), vec3(1.0, 0.45, 0.05), t * 2.0)
            : mix(vec3(1.0, 0.45, 0.05), vec3(0.9, 0.08, 0.08), (t - 0.5) * 2.0);
    float contour = fract(leeDepth);
    if (contour < 0.08 || contour > 0.92) {
        color *= 0.65;
    }
    if (hasCavityMap != 0) {
        float columnHeight = snowLeeColumnHeight(sampleOffset, cameraBlock, cameraFraction);
        vec2 cavity = snowCavitySampleAt(sampleOffset, cameraBlock, cameraFraction);
        float brakeHeight = snowCavityBrakeHeight(cavity.x, cavity.y, columnHeight);
        float cavityOpen = snowBrakeOpenFactorAt(worldY, brakeHeight);
        if (cavityOpen < 0.99) {
            float stripe = step(0.5, fract((gl_FragCoord.x + gl_FragCoord.y) * 0.08));
            color = mix(color, vec3(0.0, 0.95, 1.0), (1.0 - cavityOpen) * (0.35 + 0.55 * stripe));
        }
    }
    return vec4(color, 0.80);
}

vec4 debugCavityColor(vec3 sampleOffset, float worldY) {
    if (hasCavityMap == 0) {
        return vec4(0.3, 0.3, 0.35, 0.35);
    }
    float columnHeight = snowLeeColumnHeight(sampleOffset, cameraBlock, cameraFraction);
    vec2 cavity = snowCavitySampleAt(sampleOffset, cameraBlock, cameraFraction);
    float brakeHeight = snowCavityBrakeHeight(cavity.x, cavity.y, columnHeight);
    if (!(brakeHeight > SNOW_LEE_NO_HEIGHT_THRESHOLD)) {
        return vec4(0.30, 0.33, 0.36, 0.38);
    }
    float depthBelow = brakeHeight - worldY;
    if (abs(depthBelow) < 0.18) {
        return vec4(0.95, 1.0, 1.0, 0.95);
    }
    if (depthBelow <= 0.0) {
        return vec4(0.30, 0.33, 0.36, 0.38);
    }
    float cavityOpen = snowBrakeOpenFactorAt(worldY, brakeHeight);
    float braking = clamp(1.0 - cavityOpen, 0.0, 1.0);
    vec3 color = braking < 0.5
            ? mix(vec3(0.1, 0.9, 0.95), vec3(0.15, 0.35, 1.0), braking * 2.0)
            : mix(vec3(0.15, 0.35, 1.0), vec3(0.65, 0.1, 0.95), (braking - 0.5) * 2.0);
    float contour = fract(depthBelow * 0.5);
    if (contour < 0.07 || contour > 0.93) {
        color *= 0.65;
    }
    return vec4(color, 0.80);
}

vec4 debugEntryColor(vec3 sampleOffset, float cameraWorldY) {
    if (collides == 0) {
        return vec4(0.32, 0.32, 0.36, 0.40);
    }
    int code = snowDebugEntryCode(sampleOffset + vec3(0.0, 0.5, 0.0), cameraWorldY);
    if (code == 1) {
        return vec4(1.0, 0.92, 0.15, 0.82);
    }
    if (code == 2) {
        return vec4(0.95, 0.12, 0.12, 0.82);
    }
    if (code == 3) {
        return vec4(1.0, 0.5, 0.05, 0.82);
    }
    if (code == 4) {
        return vec4(0.95, 0.15, 0.9, 0.82);
    }
    return vec4(0.15, 0.82, 0.25, 0.55);
}

vec4 debugSlopeColor(vec3 sampleOffset) {
    if (hasLeeMap == 0) {
        return vec4(0.3, 0.3, 0.35, 0.35);
    }
    float terrainSlope = clamp(snowLeeSampleAt(sampleOffset).y, -1.0, 1.0);
    vec3 color = terrainSlope < 0.0
            ? mix(vec3(0.5, 0.5, 0.5), vec3(0.1, 0.35, 1.0), -terrainSlope)
            : mix(vec3(0.5, 0.5, 0.5), vec3(0.95, 0.15, 0.1), terrainSlope);
    float columnHeight = snowLeeColumnHeight(sampleOffset, cameraBlock, cameraFraction);
    float smoothHeight = snowSmoothHeightAt(sampleOffset);
    if (columnHeight > SNOW_LEE_NO_HEIGHT_THRESHOLD && smoothHeight > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
        float relief = columnHeight - smoothHeight;
        if (abs(relief) < 0.18) {
            return vec4(1.0, 1.0, 1.0, 0.92);
        }
        float contour = fract(relief * 0.5);
        if (contour < 0.07 || contour > 0.93) {
            color *= 0.6;
        }
    }
    return vec4(color, 0.80);
}

void main() {
    float depth = texelFetch(sceneDepth, ivec2(gl_FragCoord.xy), 0).r;
    if (depth >= 1.0) {
        discard;
    }
    vec3 ndc = vec3(gl_FragCoord.xy / screenSize * 2.0 - 1.0, depth * 2.0 - 1.0);
    vec4 position = inverseViewProjection * vec4(ndc, 1.0);
    vec3 fromCamera = position.xyz / position.w;
    if (any(isnan(fromCamera)) || any(isinf(fromCamera))) {
        discard;
    }
    float distanceFromCamera = length(fromCamera);
    vec3 sampleOffset = distanceFromCamera > 0.05 ? fromCamera - (fromCamera / distanceFromCamera) * 0.02 : fromCamera;
    float cameraWorldY = float(cameraBlock.y) + cameraFraction.y;
    float worldY = cameraWorldY + sampleOffset.y;

    if (debugMode == SNOW_DEBUG_MODE_LEE) {
        fragColor = debugLeeColor(sampleOffset, worldY);
    } else if (debugMode == SNOW_DEBUG_MODE_CAVITY) {
        fragColor = debugCavityColor(sampleOffset, worldY);
    } else if (debugMode == SNOW_DEBUG_MODE_ENTRY) {
        fragColor = debugEntryColor(sampleOffset, cameraWorldY);
    } else if (debugMode == SNOW_DEBUG_MODE_SLOPE) {
        fragColor = debugSlopeColor(sampleOffset);
    } else {
        discard;
    }
}
