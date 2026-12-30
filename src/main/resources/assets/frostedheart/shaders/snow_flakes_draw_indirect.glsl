// FHShaders prepends "#version 430 core", the stage define (VERTEX_SHADER or FRAGMENT_SHADER), one kind define
// (NEAR_DRAW_DOT, NEAR_DRAW_SHAPE or NEAR_DRAW_SPLAT), optional CLIP_TRANSLUCENT define, and snow_flakes.glsl.
// OpenGL 4.3+ indirect draw shader for near-field snow (zero geometry shader): reads tightly packed SSBO records via
// non-instanced glDrawArraysIndirect(GL_TRIANGLES, count = 6 * N, instanceCount = 1), expanding quads directly in the
// vertex stage into specialized splat, pure-dot and shaped-clump fragment shaders.

const float SNOW_PROFILE_INNER = 0.5;
const float SNOW_PROFILE_OUTER = 1.5;
const float SNOW_LEAST_ALPHA = 0.001953125;
const int NEAR_QUAD_VERTICES = 6;
const int NEAR_BEHIND_DOT_OFFSET = 0;
const int NEAR_BEHIND_SHAPE_OFFSET = 131072;
const int NEAR_BEHIND_SPLAT_OFFSET = 262144;
const int NEAR_SHAPE_WEIGHT_MAX = 1023;
const int NEAR_SHAPE_WEIGHT_SHIFT = 16;
const int NEAR_SHAPE_INDEX_SHIFT = 26;
const int NEAR_SHAPE_INDEX_MASK = 63;
const int NEAR_TURN_STEPS = 65536;
const int NEAR_TURN_MASK = 65535;
const int NEAR_TURN_SHIFT = 16;

#ifdef VERTEX_SHADER

#ifdef NEAR_DRAW_DOT
struct NearDot {
    uvec4 word0;
    uvec4 word1;
};

layout(std430, binding = 0) readonly buffer NearDotBuffer {
    NearDot nearDots[];
};
#endif

#ifdef NEAR_DRAW_SHAPE
struct NearShape {
    uvec4 word0;
    uvec4 word1;
    uvec4 word2;
};

layout(std430, binding = 0) readonly buffer NearShapeBuffer {
    NearShape nearShapes[];
};
#endif

#ifdef NEAR_DRAW_SPLAT
struct NearSplat {
    vec4 clipCenter;
    vec4 clipStepX;
    vec4 clipStepY;
    uvec4 meta;
};

layout(std430, binding = 0) readonly buffer NearSplatBuffer {
    NearSplat nearSplats[];
};
#endif

#ifdef CLIP_TRANSLUCENT
layout(std430, binding = 1) readonly buffer NearBehindIndexBuffer {
    uint nearBehindIndices[];
};
#endif

#if defined(NEAR_DRAW_DOT) || defined(NEAR_DRAW_SHAPE)
uniform vec2 screenSize;
#endif
#ifdef NEAR_DRAW_SPLAT
uniform float shapeTileScales[SNOW_SHAPE_COUNT];
#endif

const vec2 QUAD_CORNERS[6] = vec2[6](
        vec2(-1.0, -1.0),
        vec2(1.0, -1.0),
        vec2(-1.0, 1.0),
        vec2(-1.0, 1.0),
        vec2(1.0, -1.0),
        vec2(1.0, 1.0));

out vec2 spritePosition;
#ifdef NEAR_DRAW_DOT
flat out float spriteHalfLength;
flat out vec4 spriteColorAlpha;
#endif
#ifdef NEAR_DRAW_SHAPE
flat out float spriteHalfLength;
flat out float spriteRadius;
flat out vec4 spriteColor;
flat out vec2 spriteAlong;
flat out vec4 spriteShape;
flat out vec3 spriteTile;
flat out float spriteStreakShare;
#endif
#ifdef NEAR_DRAW_SPLAT
flat out vec4 spriteColor;
flat out vec4 spriteShape;
flat out vec3 spriteTile;
#endif

void main() {
    uint vertexId = uint(gl_VertexID);
    uint slot = vertexId / uint(NEAR_QUAD_VERTICES);
    uint cornerId = vertexId - slot * uint(NEAR_QUAD_VERTICES);
    vec2 corner = QUAD_CORNERS[cornerId];

#ifdef NEAR_DRAW_DOT
#ifdef CLIP_TRANSLUCENT
    uint recordIndex = nearBehindIndices[uint(NEAR_BEHIND_DOT_OFFSET) + slot];
#else
    uint recordIndex = slot;
#endif
    NearDot flake = nearDots[recordIndex];
    vec2 middlePixel = vec2(uintBitsToFloat(flake.word0.x), uintBitsToFloat(flake.word0.y));
    float ndcZ = uintBitsToFloat(flake.word0.z);
    vec2 along = unpackSnorm2x16(flake.word0.w);
    vec2 across = vec2(-along.y, along.x);
    vec2 sizePair = unpackHalf2x16(flake.word1.x);
    float halfStreakLength = sizePair.x;
    float drawnRadius = sizePair.y;
    vec2 colorRG = unpackHalf2x16(flake.word1.y);
    vec2 colorBAlpha = unpackHalf2x16(flake.word1.z);
    float reach = uintBitsToFloat(flake.word1.w);
    float halfX = halfStreakLength + reach;
    float halfY = reach;
    vec2 pixelToNdc = 2.0 / screenSize;
    vec2 centerNdc = middlePixel * pixelToNdc - 1.0;
    gl_Position = vec4(centerNdc + corner.x * (along * halfX * pixelToNdc)
            + corner.y * (across * halfY * pixelToNdc), ndcZ, 1.0);
    float invRadius = 1.0 / max(drawnRadius, 1.0e-4);
    spritePosition = vec2(corner.x * halfX, corner.y * halfY) * invRadius;
    spriteHalfLength = halfStreakLength * invRadius;
    spriteColorAlpha = vec4(colorRG, colorBAlpha.x, colorBAlpha.y);
#endif

#ifdef NEAR_DRAW_SHAPE
#ifdef CLIP_TRANSLUCENT
    uint recordIndex = nearBehindIndices[uint(NEAR_BEHIND_SHAPE_OFFSET) + slot];
#else
    uint recordIndex = slot;
#endif
    NearShape flake = nearShapes[recordIndex];
    vec2 middlePixel = vec2(uintBitsToFloat(flake.word0.x), uintBitsToFloat(flake.word0.y));
    float ndcZ = uintBitsToFloat(flake.word0.z);
    vec2 along = unpackSnorm2x16(flake.word0.w);
    vec2 across = vec2(-along.y, along.x);
    vec2 sizePair = unpackHalf2x16(flake.word1.x);
    float halfStreakLength = sizePair.x;
    float drawnRadius = sizePair.y;
    vec2 colorRG = unpackHalf2x16(flake.word1.y);
    vec2 colorBWeight = unpackHalf2x16(flake.word1.z);
    uint meta = flake.word1.w;
    float streakShare = unpackHalf2x16(meta & 0xFFFFu).x;
    float shapeWeight = float((meta >> uint(NEAR_SHAPE_WEIGHT_SHIFT)) & uint(NEAR_SHAPE_WEIGHT_MAX))
            * (1.0 / float(NEAR_SHAPE_WEIGHT_MAX));
    int shapeIndex = clamp(int((meta >> uint(NEAR_SHAPE_INDEX_SHIFT)) & uint(NEAR_SHAPE_INDEX_MASK)),
            0, SNOW_SHAPE_COUNT - 1);
    vec2 turnCosSin = unpackSnorm2x16(flake.word2.x);
    vec2 squashReach = unpackHalf2x16(flake.word2.y);
    float squash = max(squashReach.x, 0.01);
    float reach = squashReach.y;
    vec2 tileMip = unpackHalf2x16(flake.word2.z);
    float safeTileScale = max(tileMip.x, 1.0e-3);
    float mipLevel = tileMip.y;
    float halfX = halfStreakLength + reach;
    float halfY = reach;
    vec2 pixelToNdc = 2.0 / screenSize;
    vec2 centerNdc = middlePixel * pixelToNdc - 1.0;
    gl_Position = vec4(centerNdc + corner.x * (along * halfX * pixelToNdc)
            + corner.y * (across * halfY * pixelToNdc), ndcZ, 1.0);
    spritePosition = vec2(corner.x * halfX, corner.y * halfY);
    spriteHalfLength = halfStreakLength;
    spriteRadius = drawnRadius;
    spriteColor = vec4(colorRG, colorBWeight.x, colorBWeight.y);
    spriteAlong = along;
    spriteShape = vec4(turnCosSin.x, turnCosSin.y, squash, shapeWeight);
    spriteTile = vec3(float(shapeIndex), safeTileScale, mipLevel);
    spriteStreakShare = streakShare;
#endif

#ifdef NEAR_DRAW_SPLAT
#ifdef CLIP_TRANSLUCENT
    uint recordIndex = nearBehindIndices[uint(NEAR_BEHIND_SPLAT_OFFSET) + slot];
#else
    uint recordIndex = slot;
#endif
    NearSplat splat = nearSplats[recordIndex];
    vec2 colorRG = unpackHalf2x16(splat.meta.x);
    vec2 colorBWeight = unpackHalf2x16(splat.meta.y);
    uint metaZ = splat.meta.z;
    float reach = unpackHalf2x16(metaZ & 0xFFFFu).x;
    float shapeWeight = float((metaZ >> uint(NEAR_SHAPE_WEIGHT_SHIFT)) & uint(NEAR_SHAPE_WEIGHT_MAX))
            * (1.0 / float(NEAR_SHAPE_WEIGHT_MAX));
    int shapeIndex = clamp(int((metaZ >> uint(NEAR_SHAPE_INDEX_SHIFT)) & uint(NEAR_SHAPE_INDEX_MASK)),
            0, SNOW_SHAPE_COUNT - 1);
    gl_Position = splat.clipCenter + corner.x * splat.clipStepX + corner.y * splat.clipStepY;
    spritePosition = corner * reach;
    spriteColor = vec4(colorRG, colorBWeight.x, colorBWeight.y);
    if (shapeWeight > 0.0) {
        uint metaW = splat.meta.w;
        float mipLevel = unpackHalf2x16(metaW & 0xFFFFu).x;
        uint quantizedTurn = (metaW >> uint(NEAR_TURN_SHIFT)) & uint(NEAR_TURN_MASK);
        float turn = float(quantizedTurn) * (SNOW_TWO_PI / float(NEAR_TURN_STEPS));
        float safeTileScale = max(shapeTileScales[shapeIndex], 1.0e-3);
        spriteShape = vec4(cos(turn), sin(turn), 1.0, shapeWeight);
        spriteTile = vec3(float(shapeIndex), safeTileScale, mipLevel);
    } else {
        spriteShape = vec4(1.0, 0.0, 1.0, 0.0);
        spriteTile = vec3(0.0, 1.0, 0.0);
    }
#endif
}
#endif

#ifdef FRAGMENT_SHADER
in vec2 spritePosition;
#ifdef NEAR_DRAW_DOT
flat in float spriteHalfLength;
flat in vec4 spriteColorAlpha;
#endif
#ifdef NEAR_DRAW_SHAPE
flat in float spriteHalfLength;
flat in float spriteRadius;
flat in vec4 spriteColor;
flat in vec2 spriteAlong;
flat in vec4 spriteShape;
flat in vec3 spriteTile;
flat in float spriteStreakShare;
uniform sampler2DArray flakeShapes;
#endif
#ifdef NEAR_DRAW_SPLAT
flat in vec4 spriteColor;
flat in vec4 spriteShape;
flat in vec3 spriteTile;
uniform sampler2DArray flakeShapes;
#endif
#ifdef CLIP_TRANSLUCENT
uniform sampler2D translucentDepth;
#endif
out vec4 fragColor;

#ifdef NEAR_DRAW_SHAPE
const int SNOW_STREAK_TAPS = 4;
const float SNOW_SINGLE_TAP_HALF_LENGTH = 0.25;

float snowShapeAt(vec2 point) {
    vec2 screenPoint = spriteAlong * point.x + vec2(-spriteAlong.y, spriteAlong.x) * point.y;
    vec2 turned = vec2(spriteShape.x * screenPoint.x + spriteShape.y * screenPoint.y,
            spriteShape.x * screenPoint.y - spriteShape.y * screenPoint.x) / spriteRadius;
    turned.y /= spriteShape.z;
    vec2 uv = turned / (2.0 * spriteTile.y) + 0.5;
    return textureLod(flakeShapes, vec3(uv, spriteTile.x), spriteTile.z).r;
}
#endif

#ifdef NEAR_DRAW_SPLAT
float snowSplatShapeAt(vec2 point) {
    vec2 turned = vec2(spriteShape.x * point.x + spriteShape.y * point.y,
            spriteShape.x * point.y - spriteShape.y * point.x);
    vec2 uv = turned / (2.0 * spriteTile.y) + 0.5;
    return textureLod(flakeShapes, vec3(uv, spriteTile.x), spriteTile.z).r;
}
#endif

void main() {
#ifdef NEAR_DRAW_DOT
    vec2 offset = vec2(spritePosition.x - clamp(spritePosition.x, -spriteHalfLength, spriteHalfLength),
            spritePosition.y);
    float distSq = dot(offset, offset);
    if (!(distSq < SNOW_PROFILE_OUTER * SNOW_PROFILE_OUTER)) {
        discard;
    }
#ifdef CLIP_TRANSLUCENT
    float tDepth = texelFetch(translucentDepth, ivec2(gl_FragCoord.xy), 0).r;
    if (!(gl_FragCoord.z > tDepth)) {
        discard;
    }
#endif
    float t = clamp((sqrt(distSq) - SNOW_PROFILE_INNER) / (SNOW_PROFILE_OUTER - SNOW_PROFILE_INNER), 0.0, 1.0);
    float profile = 1.0 - t * t * (3.0 - 2.0 * t);
    float alpha = spriteColorAlpha.a * profile;
    if (!(alpha > SNOW_LEAST_ALPHA)) {
        discard;
    }
    fragColor = vec4(spriteColorAlpha.rgb, alpha);
#endif

#ifdef NEAR_DRAW_SHAPE
#ifdef CLIP_TRANSLUCENT
    float tDepth = texelFetch(translucentDepth, ivec2(gl_FragCoord.xy), 0).r;
    if (!(gl_FragCoord.z > tDepth)) {
        discard;
    }
#endif
    vec2 offset = vec2(spritePosition.x - clamp(spritePosition.x, -spriteHalfLength, spriteHalfLength),
            spritePosition.y);
    float distSq = dot(offset, offset);
    float outerRadius = SNOW_PROFILE_OUTER * spriteRadius;
    float dotProfile = 0.0;
    if (distSq < outerRadius * outerRadius) {
        dotProfile = spriteStreakShare * (1.0 - smoothstep(SNOW_PROFILE_INNER * spriteRadius, outerRadius, sqrt(distSq)));
    }
    float shape = 0.0;
    if (spriteHalfLength > SNOW_SINGLE_TAP_HALF_LENGTH) {
        for (int tap = 0; tap < SNOW_STREAK_TAPS; tap++) {
            float along = spriteHalfLength * ((2.0 * float(tap) + 1.0) / float(SNOW_STREAK_TAPS) - 1.0);
            shape += snowShapeAt(spritePosition - vec2(along, 0.0));
        }
        shape /= float(SNOW_STREAK_TAPS);
    } else {
        shape = snowShapeAt(spritePosition);
    }
    float profile = mix(dotProfile, shape, spriteShape.w);
    float alpha = spriteColor.a * profile;
    if (!(alpha > SNOW_LEAST_ALPHA)) {
        discard;
    }
    fragColor = vec4(spriteColor.rgb, alpha);
#endif

#ifdef NEAR_DRAW_SPLAT
    float distSq = dot(spritePosition, spritePosition);
    float profile = 0.0;
    if (distSq < SNOW_PROFILE_OUTER * SNOW_PROFILE_OUTER) {
        float t = clamp((sqrt(distSq) - SNOW_PROFILE_INNER) / (SNOW_PROFILE_OUTER - SNOW_PROFILE_INNER), 0.0, 1.0);
        profile = 1.0 - t * t * (3.0 - 2.0 * t);
    } else if (!(spriteShape.w > 0.0)) {
        discard;
    }
#ifdef CLIP_TRANSLUCENT
    float tDepth = texelFetch(translucentDepth, ivec2(gl_FragCoord.xy), 0).r;
    if (!(gl_FragCoord.z > tDepth)) {
        discard;
    }
#endif
    if (spriteShape.w > 0.0) {
        profile = mix(profile, snowSplatShapeAt(spritePosition), spriteShape.w);
    }
    float alpha = spriteColor.a * profile;
    if (!(alpha > SNOW_LEAST_ALPHA)) {
        discard;
    }
    fragColor = vec4(spriteColor.rgb, alpha);
#endif
}
#endif
