// FHShaders prepends "#version 430 core", the stage define (VERTEX_SHADER or FRAGMENT_SHADER), optional
// SHAPED_FLAKE / CLIP_TRANSLUCENT defines, and snow_flakes.glsl.
// OpenGL 4.3+ indirect draw shader for far-field snow (zero geometry shader): reads tightly packed 32-byte FarFlake
// records from SSBOs via non-instanced glDrawArraysIndirect(GL_TRIANGLES, count = 6 * N, instanceCount = 1),
// expanding quads directly in the vertex stage into specialized pure-dot and shaped-clump fragment shaders.

const float FAR_SPRITE_REACH = 1.5;
const float FAR_PROFILE_INNER = 0.5;
const float FAR_PROFILE_OUTER = 1.5;
const float FAR_LEAST_ALPHA = 1.0 / 512.0;
const float FAR_SHAPE_SIZE = 64.0;
const float FAR_SHAPE_REACH = 1.1;
const float FAR_SHAPE_SQUASH = 0.85;
const int FAR_QUAD_VERTICES = 6;
const int FAR_SHAPE_WEIGHT_MAX = 1023;
const int FAR_SHAPE_WEIGHT_SHIFT = 16;
const int FAR_SHAPE_INDEX_SHIFT = 26;

#ifdef VERTEX_SHADER
struct FarFlake {
    uvec4 word0;
    uvec4 word1;
};

layout(std430, binding = 0) readonly buffer FarFlakeBuffer {
    FarFlake farFlakes[];
};

#ifdef CLIP_TRANSLUCENT
layout(std430, binding = 1) readonly buffer FarBehindIndexBuffer {
    uint farBehindIndices[];
};
#endif

uniform vec2 screenSize;
#ifdef SHAPED_FLAKE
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
flat out float spriteHalfLength;
#ifdef SHAPED_FLAKE
flat out float spriteRadius;
flat out vec4 spriteColor;
flat out vec2 spriteAlong;
flat out vec4 spriteShape;
flat out vec3 spriteTile;
flat out float spriteDotAlpha;
#else
flat out vec4 spriteColorAlpha;
#endif

void main() {
    uint vertexId = uint(gl_VertexID);
    uint flakeSlot = vertexId / uint(FAR_QUAD_VERTICES);
    uint cornerId = vertexId - flakeSlot * uint(FAR_QUAD_VERTICES);
#ifdef CLIP_TRANSLUCENT
    uint flakeIndex = farBehindIndices[flakeSlot];
#else
    uint flakeIndex = flakeSlot;
#endif
    FarFlake flake = farFlakes[flakeIndex];

    vec2 middlePixel = vec2(uintBitsToFloat(flake.word0.x), uintBitsToFloat(flake.word0.y));
    float ndcZ = uintBitsToFloat(flake.word0.z);
    vec2 along = unpackSnorm2x16(flake.word0.w);
    vec2 across = vec2(-along.y, along.x);
    vec2 sizePair = unpackHalf2x16(flake.word1.x);
    float halfStreakLength = sizePair.x;
    float drawnRadius = sizePair.y;
    vec2 colorRG = unpackHalf2x16(flake.word1.y);
    vec2 colorBAlpha = unpackHalf2x16(flake.word1.z);
    vec2 corner = QUAD_CORNERS[cornerId];
    vec2 pixelToNdc = 2.0 / screenSize;

#ifdef SHAPED_FLAKE
    float weight = colorBAlpha.y;
    uint meta = flake.word1.w;
    float dotAlpha = unpackHalf2x16(meta & 0xFFFFu).x;
    float shapeWeight = float((meta >> uint(FAR_SHAPE_WEIGHT_SHIFT)) & uint(FAR_SHAPE_WEIGHT_MAX))
            * (1.0 / float(FAR_SHAPE_WEIGHT_MAX));
    int shapeIndex = clamp(int((meta >> uint(FAR_SHAPE_INDEX_SHIFT)) & 0x3Fu), 0, SNOW_SHAPE_COUNT - 1);
    float tileScale = shapeTileScales[shapeIndex];
    float peakDotAlpha = weight * dotAlpha;
    float dotReach = peakDotAlpha > FAR_LEAST_ALPHA
            ? max(FAR_PROFILE_INNER, FAR_SPRITE_REACH - 0.98 * sqrt((FAR_LEAST_ALPHA / peakDotAlpha) / 3.0))
            : FAR_PROFILE_INNER;
    float reach = max(dotReach, FAR_SHAPE_REACH * tileScale) * drawnRadius;
    float halfX = halfStreakLength + reach;
    float halfY = reach;
    vec2 centerNdc = middlePixel * pixelToNdc - 1.0;
    gl_Position = vec4(centerNdc + corner.x * (along * halfX * pixelToNdc)
            + corner.y * (across * halfY * pixelToNdc), ndcZ, 1.0);
    spritePosition = vec2(corner.x * halfX, corner.y * halfY);
    spriteHalfLength = halfStreakLength;
    spriteRadius = drawnRadius;
    spriteColor = vec4(colorRG, colorBAlpha.x, weight);
    spriteAlong = along;
    float turn = float(shapeIndex) * 1.137;
    spriteShape = vec4(cos(turn), sin(turn), FAR_SHAPE_SQUASH, shapeWeight);
    float safeTileScale = max(tileScale, 1.0e-3);
    float texelsPerPixel = FAR_SHAPE_SIZE / max(2.0 * safeTileScale * drawnRadius * FAR_SHAPE_SQUASH, 1.0e-3);
    spriteTile = vec3(float(shapeIndex), safeTileScale, log2(max(texelsPerPixel, 1.0)));
    spriteDotAlpha = dotAlpha;
#else
    float reach = uintBitsToFloat(flake.word1.w);
    float halfX = halfStreakLength + reach;
    float halfY = reach;
    vec2 centerNdc = middlePixel * pixelToNdc - 1.0;
    gl_Position = vec4(centerNdc + corner.x * (along * halfX * pixelToNdc)
            + corner.y * (across * halfY * pixelToNdc), ndcZ, 1.0);
    float invRadius = 1.0 / max(drawnRadius, 1.0e-4);
    spritePosition = vec2(corner.x * halfX, corner.y * halfY) * invRadius;
    spriteHalfLength = halfStreakLength * invRadius;
    spriteColorAlpha = vec4(colorRG, colorBAlpha.x, colorBAlpha.y);
#endif
}
#endif

#ifdef FRAGMENT_SHADER
in vec2 spritePosition;
flat in float spriteHalfLength;
#ifdef SHAPED_FLAKE
flat in float spriteRadius;
flat in vec4 spriteColor;
flat in vec2 spriteAlong;
flat in vec4 spriteShape;
flat in vec3 spriteTile;
flat in float spriteDotAlpha;
uniform sampler2DArray flakeShapes;
#else
flat in vec4 spriteColorAlpha;
#endif
#ifdef CLIP_TRANSLUCENT
uniform sampler2D translucentDepth;
#endif
out vec4 fragColor;

#ifdef SHAPED_FLAKE
const int FAR_STREAK_TAPS = 4;
const float FAR_SINGLE_TAP_HALF_LENGTH = 0.25;

float farShapeAt(vec2 point) {
    vec2 screenPoint = spriteAlong * point.x + vec2(-spriteAlong.y, spriteAlong.x) * point.y;
    vec2 turned = vec2(spriteShape.x * screenPoint.x + spriteShape.y * screenPoint.y,
            spriteShape.x * screenPoint.y - spriteShape.y * screenPoint.x) / spriteRadius;
    turned.y /= spriteShape.z;
    vec2 uv = turned / (2.0 * spriteTile.y) + 0.5;
    return textureLod(flakeShapes, vec3(uv, spriteTile.x), spriteTile.z).r;
}
#endif

void main() {
#ifdef SHAPED_FLAKE
#ifdef CLIP_TRANSLUCENT
    float tDepth = texelFetch(translucentDepth, ivec2(gl_FragCoord.xy), 0).r;
    if (!(gl_FragCoord.z > tDepth)) {
        discard;
    }
#endif
    vec2 offset = vec2(spritePosition.x - clamp(spritePosition.x, -spriteHalfLength, spriteHalfLength),
            spritePosition.y);
    float distSq = dot(offset, offset);
    float outerRadius = FAR_PROFILE_OUTER * spriteRadius;
    float dotProfile = 0.0;
    if (distSq < outerRadius * outerRadius) {
        dotProfile = spriteDotAlpha * (1.0 - smoothstep(FAR_PROFILE_INNER * spriteRadius, outerRadius, sqrt(distSq)));
    }
    float shape = 0.0;
    if (spriteHalfLength > FAR_SINGLE_TAP_HALF_LENGTH) {
        for (int tap = 0; tap < FAR_STREAK_TAPS; tap++) {
            float along = spriteHalfLength * ((2.0 * float(tap) + 1.0) / float(FAR_STREAK_TAPS) - 1.0);
            shape += farShapeAt(spritePosition - vec2(along, 0.0));
        }
        shape /= float(FAR_STREAK_TAPS);
    } else {
        shape = farShapeAt(spritePosition);
    }
    float profile = mix(dotProfile, shape, spriteShape.w);
    float alpha = spriteColor.a * profile;
    if (!(alpha > FAR_LEAST_ALPHA)) {
        discard;
    }
    fragColor = vec4(spriteColor.rgb, alpha);
#else
    vec2 offset = vec2(spritePosition.x - clamp(spritePosition.x, -spriteHalfLength, spriteHalfLength),
            spritePosition.y);
    float distSq = dot(offset, offset);
    if (!(distSq < FAR_PROFILE_OUTER * FAR_PROFILE_OUTER)) {
        discard;
    }
#ifdef CLIP_TRANSLUCENT
    float tDepth = texelFetch(translucentDepth, ivec2(gl_FragCoord.xy), 0).r;
    if (!(gl_FragCoord.z > tDepth)) {
        discard;
    }
#endif
    float t = clamp((sqrt(distSq) - FAR_PROFILE_INNER) / (FAR_PROFILE_OUTER - FAR_PROFILE_INNER), 0.0, 1.0);
    float profile = 1.0 - t * t * (3.0 - 2.0 * t);
    float alpha = spriteColorAlpha.a * profile;
    if (!(alpha > FAR_LEAST_ALPHA)) {
        discard;
    }
    fragColor = vec4(spriteColorAlpha.rgb, alpha);
#endif
}
#endif
