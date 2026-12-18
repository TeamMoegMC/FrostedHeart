// Debug point view of the live near-box snowflake state, bypassing lee and shelter culling so active, stopped,
// cavity-braked, lee-hidden, shelter-hidden, and blowing particles are all visible in 3D space.
// FHShaders prepends "#version 150" (or "#version 430 core" with "#define SNOW_DEBUG_COMPUTE_STATE"),
// "#define VERTEX_SHADER" or "#define FRAGMENT_SHADER", snow_flakes.glsl, and snow_lee.glsl.

const float SNOW_DEBUG_DOT_BLOCKS = 0.09;
const float SNOW_DEBUG_MIN_DOT = 2.5;
const float SNOW_DEBUG_MAX_DOT = 10.0;
const float SNOW_DEBUG_NEAREST_W = 0.2;
const float SNOW_DEBUG_BRAKED_WIND_SCALE = 0.9;
const float SNOW_DEBUG_HIDDEN_WEIGHT = 0.05;

#ifdef VERTEX_SHADER
#ifdef SNOW_DEBUG_COMPUTE_STATE
layout(std430, binding = 1) readonly buffer NearStateSoaBuffer {
    vec4 nearStateSoa[];
};
#else
uniform sampler2D flakeState;
#endif

uniform mat4 viewProjection;
uniform float pixelsPerBlock;
uniform float boxSide;
uniform float flutterRadius;
uniform vec3 cameraInBox;
uniform ivec3 cameraBlock;
uniform vec3 cameraFraction;
uniform int activeCapacity;
uniform int blowingGrainStart;
uniform float drawnCount;
uniform float blowingDrawnCount;
uniform int hasNoLeavesHeights;
uniform int collides;
uniform int hasShareVolume;
uniform sampler2D shareVolume;
uniform ivec3 shareLayout;
uniform vec3 fogEye;
uniform vec3 fogEyeFraction;

out vec3 dotColor;

float snowDebugCellShare(ivec3 cell) {
    if (any(lessThan(cell, ivec3(-shareLayout.y))) || any(greaterThan(cell, ivec3(shareLayout.x - shareLayout.y - 1)))) {
        return 1.0;
    }
    int slice = cell.y + shareLayout.y;
    int atlasX = cell.x + shareLayout.y + (slice % shareLayout.z) * shareLayout.x;
    int atlasY = cell.z + shareLayout.y + (slice / shareLayout.z) * shareLayout.x;
    return texelFetch(shareVolume, ivec2(atlasX, atlasY), 0).r;
}

float snowDebugShareAt(vec3 point) {
    vec3 shifted = point - vec3(0.5);
    vec3 base = floor(shifted);
    vec3 weight = shifted - base;
    ivec3 cell = ivec3(base);
    float low = mix(mix(snowDebugCellShare(cell), snowDebugCellShare(cell + ivec3(1, 0, 0)), weight.x),
            mix(snowDebugCellShare(cell + ivec3(0, 0, 1)), snowDebugCellShare(cell + ivec3(1, 0, 1)), weight.x),
            weight.z);
    float high = mix(mix(snowDebugCellShare(cell + ivec3(0, 1, 0)), snowDebugCellShare(cell + ivec3(1, 1, 0)), weight.x),
            mix(snowDebugCellShare(cell + ivec3(0, 1, 1)), snowDebugCellShare(cell + ivec3(1, 1, 1)), weight.x),
            weight.z);
    return mix(low, high, weight.y);
}

void discardPoint() {
    gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
    gl_PointSize = 1.0;
    dotColor = vec3(0.0);
}

void main() {
    uint flake = uint(gl_VertexID);
    uint capacity = activeCapacity > 0 ? min(uint(activeCapacity), uint(SNOW_CAPACITY)) : uint(SNOW_CAPACITY);
    if (flake >= capacity) {
        discardPoint();
        return;
    }
    bool isBlowingGrain = int(flake) >= blowingGrainStart;
    float countWeight = isBlowingGrain
            ? clamp((blowingDrawnCount - float((capacity - 1u) - flake)) / 1024.0, 0.0, 1.0)
            : clamp((drawnCount - float(flake)) / 1024.0, 0.0, 1.0);
    if (!(countWeight > 0.0)) {
        discardPoint();
        return;
    }

#ifdef SNOW_DEBUG_COMPUTE_STATE
    vec4 state = nearStateSoa[flake];
#else
    ivec2 texel = ivec2(int(flake % uint(SNOW_STATE_WIDTH)), int(flake / uint(SNOW_STATE_WIDTH)));
    vec4 state = texelFetch(flakeState, texel, 0);
#endif

    bool stopped = state.w >= SNOW_STOPPED_PHASE;
    if (isBlowingGrain && stopped) {
        discardPoint();
        return;
    }
    float phase = stopped ? state.w - SNOW_STOPPED_PHASE : state.w;
    vec3 offset = snowNearestOffset(state.xyz - cameraInBox, boxSide);
    float worldY = float(cameraBlock.y) + cameraFraction.y + offset.y;
    float columnHeight = (hasLeeMap != 0 || hasCavityMap != 0 || (isBlowingGrain && hasNoLeavesHeights != 0))
            ? snowLeeColumnHeight(offset, cameraBlock, cameraFraction) : SNOW_LEE_NO_HEIGHT;
    float cavityOpen = 1.0;
    float windScale = 1.0;
    if (hasCavityMap != 0) {
        vec2 cavity = snowCavitySampleAt(offset, cameraBlock, cameraFraction);
        float brakeHeight = snowCavityBrakeHeight(cavity.x, cavity.y, columnHeight);
        cavityOpen = snowBrakeOpenFactorAt(worldY, brakeHeight);
        windScale = snowCavityWindScale(cavityOpen);
    }
    float circleRadius = snowCavityCircleRadius(flutterRadius, cavityOpen, snowFlakeFlutterRadiusShare(flake));
    vec3 center = offset + snowFlutterOffset(phase, circleRadius);

    vec4 clip = viewProjection * vec4(center, 1.0);
    if (!(clip.w > SNOW_DEBUG_NEAREST_W)) {
        discardPoint();
        return;
    }

    if (isBlowingGrain) {
        dotColor = vec3(1.0, 0.92, 0.15);
    } else if (stopped) {
        dotColor = vec3(1.0, 0.15, 0.15);
    } else if (windScale < SNOW_DEBUG_BRAKED_WIND_SCALE) {
        dotColor = vec3(0.2, 0.45, 1.0);
    } else {
        float shelterWeight = 1.0;
        if (hasShareVolume != 0) {
            vec3 fromFogEye = center - fogEye;
            float share = snowDebugShareAt(fogEyeFraction + fromFogEye);
            shelterWeight = clamp((share - snowFlakeShelterThreshold(flake)) / SNOW_SHELTER_SOFTNESS, 0.0, 1.0);
        }
        float leeWeight = 1.0;
        if (hasLeeMap != 0 && !snowCollisionOwnsOverhang(worldY, columnHeight, collides != 0)) {
            float leeHeight = snowLeeSampleAt(offset).x;
            float smoothHeight = collides == 0 && worldY < columnHeight - SNOW_OVERHANG_MARGIN
                    ? snowSmoothHeightAt(offset) : SNOW_LEE_NO_HEIGHT;
            leeWeight = snowLeeWeightAt(flake, worldY, leeHeight, columnHeight, smoothHeight, cavityOpen);
        }
        if (shelterWeight <= SNOW_DEBUG_HIDDEN_WEIGHT) {
            dotColor = vec3(1.0, 0.2, 0.9);
        } else if (leeWeight <= SNOW_DEBUG_HIDDEN_WEIGHT) {
            dotColor = vec3(0.1, 0.95, 0.95);
        } else {
            dotColor = vec3(0.2, 0.95, 0.25);
        }
    }

    gl_Position = clip;
    float distanceFromCamera = max(length(center), 0.5);
    gl_PointSize = clamp(SNOW_DEBUG_DOT_BLOCKS * pixelsPerBlock / distanceFromCamera, SNOW_DEBUG_MIN_DOT,
            SNOW_DEBUG_MAX_DOT);
}
#endif

#ifdef FRAGMENT_SHADER
in vec3 dotColor;

out vec4 fragColor;

void main() {
    if (length(gl_PointCoord - vec2(0.5)) > 0.5) {
        discard;
    }
    fragColor = vec4(dotColor, 1.0);
}
#endif
