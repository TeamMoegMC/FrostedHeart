// FHShaders prepends the version line, the stage's define and snow_flakes.glsl.
// GPU Pass 3 for far-field snow: unpacks compacted 1-uint visible texel coordinates from farVisibleTransformFeedback,
// reads pre-projected screen-space attributes from farGenerateFramebuffer's three MRT textures once per flake in the
// vertex stage, expands surviving quads in a 4-vertex geometry shader, and shades soft streak quads matching
// FlakeShapeTexture crystal shapes above 2 px radius near the seam.

const float FAR_LEAST_RADIUS_PIXELS = 0.75;
const float FAR_SPRITE_REACH = 1.5;
const float FAR_PROFILE_INNER = 0.5;
const float FAR_PROFILE_OUTER = 1.5;
const float FAR_LEAST_ALPHA = 1.0 / 512.0;
const float FAR_DRAW_SHAPE_STRIDE = 2.0;
const float FAR_SHAPE_START_PIXELS = 2.0;
const float FAR_SHAPE_FULL_PIXELS = 5.0;
const float FAR_SHAPE_SIZE = 64.0;
const float FAR_SHAPE_REACH = 1.1;
const float FAR_SHAPE_SQUASH = 0.85;
const int FAR_TEXEL_Y_SHIFT = 10;
const int FAR_TEXEL_X_MASK = 1023;

#ifdef VERTEX_SHADER
in uint farVisibleTexel;

uniform sampler2D farDrawGeom0;
uniform sampler2D farDrawGeom1;
uniform sampler2D farDrawColorWeight;
uniform vec2 screenSize;
uniform float shapeTileScales[SNOW_SHAPE_COUNT];
uniform int clipAgainstTranslucent;

flat out int vVisible;
flat out vec3 vCenterNdc;
flat out vec2 vStepAlong;
flat out vec2 vStepAcross;
flat out vec2 vHalfExtent;
flat out float vHalfLength;
flat out float vRadius;
flat out vec4 vColor;
flat out vec2 vAlong;
flat out vec4 vShape;
flat out vec3 vTile;
flat out float vDotAlpha;

void hideFarFlake() {
    vVisible = 0;
    vCenterNdc = vec3(0.0);
    vStepAlong = vec2(0.0);
    vStepAcross = vec2(0.0);
    vHalfExtent = vec2(0.0);
    vHalfLength = 0.0;
    vRadius = 1.0;
    vColor = vec4(0.0);
    vAlong = vec2(1.0, 0.0);
    vShape = vec4(1.0, 0.0, FAR_SHAPE_SQUASH, 0.0);
    vTile = vec3(0.0, 1.0, 0.0);
    vDotAlpha = 0.0;
}

void main() {
    ivec2 texel = ivec2(int(farVisibleTexel & uint(FAR_TEXEL_X_MASK)),
            int(farVisibleTexel >> uint(FAR_TEXEL_Y_SHIFT)));
    vec4 inColorWeight = texelFetch(farDrawColorWeight, texel, 0);
    if (clipAgainstTranslucent != 0 && inColorWeight.a >= 0.0) {
        hideFarFlake();
        return;
    }
    float weight = abs(inColorWeight.a);
    if (!(weight > FAR_LEAST_ALPHA)) {
        hideFarFlake();
        return;
    }
    vec4 geom0 = texelFetch(farDrawGeom0, texel, 0);
    vec4 geom1 = texelFetch(farDrawGeom1, texel, 0);
    vec2 middlePixel = geom0.xy;
    float ndcZ = geom0.z;
    int shapeIndex = clamp(int(floor(geom0.w / FAR_DRAW_SHAPE_STRIDE)), 0, SNOW_SHAPE_COUNT - 1);
    float dotAlpha = geom0.w - float(shapeIndex) * FAR_DRAW_SHAPE_STRIDE;
    vec2 along = geom1.xy;
    vec2 across = vec2(-along.y, along.x);
    float halfStreakLength = geom1.z;
    float drawnRadius = geom1.w;

    float tileScale = shapeTileScales[shapeIndex];
    float shapeWeight = (tileScale > 0.0 && drawnRadius > FAR_SHAPE_START_PIXELS)
            ? smoothstep(FAR_SHAPE_START_PIXELS, FAR_SHAPE_FULL_PIXELS, drawnRadius) : 0.0;
    float peakDotAlpha = weight * dotAlpha;
    float dotReach = peakDotAlpha > FAR_LEAST_ALPHA
            ? max(FAR_PROFILE_INNER, FAR_SPRITE_REACH - 0.98 * sqrt((FAR_LEAST_ALPHA / peakDotAlpha) / 3.0))
            : FAR_PROFILE_INNER;
    float reach = (shapeWeight > 0.0 ? max(dotReach, FAR_SHAPE_REACH * tileScale) : dotReach) * drawnRadius;
    float halfX = halfStreakLength + reach;
    float halfY = reach;

    vec2 pixelToNdc = 2.0 / screenSize;
    vVisible = 1;
    vCenterNdc = vec3(middlePixel * pixelToNdc - 1.0, ndcZ);
    vStepAlong = along * halfX * pixelToNdc;
    vStepAcross = across * halfY * pixelToNdc;
    vHalfExtent = vec2(halfX, halfY);
    vHalfLength = halfStreakLength;
    vRadius = drawnRadius;
    vColor = vec4(inColorWeight.rgb, weight);
    vAlong = along;
    if (shapeWeight > 0.0) {
        float turn = float(shapeIndex) * 1.137;
        vShape = vec4(cos(turn), sin(turn), FAR_SHAPE_SQUASH, shapeWeight);
        float safeTileScale = max(tileScale, 1.0e-3);
        float texelsPerPixel = FAR_SHAPE_SIZE / max(2.0 * safeTileScale * drawnRadius * FAR_SHAPE_SQUASH, 1.0e-3);
        vTile = vec3(float(shapeIndex), safeTileScale, log2(max(texelsPerPixel, 1.0)));
    } else {
        vShape = vec4(1.0, 0.0, FAR_SHAPE_SQUASH, 0.0);
        vTile = vec3(0.0, 1.0, 0.0);
    }
    vDotAlpha = dotAlpha;
}
#endif

#ifdef GEOMETRY_SHADER
layout(points) in;
layout(triangle_strip, max_vertices = 4) out;

flat in int vVisible[];
flat in vec3 vCenterNdc[];
flat in vec2 vStepAlong[];
flat in vec2 vStepAcross[];
flat in vec2 vHalfExtent[];
flat in float vHalfLength[];
flat in float vRadius[];
flat in vec4 vColor[];
flat in vec2 vAlong[];
flat in vec4 vShape[];
flat in vec3 vTile[];
flat in float vDotAlpha[];

out vec2 spritePosition;
flat out float spriteHalfLength;
flat out float spriteRadius;
flat out vec4 spriteColor;
flat out vec2 spriteAlong;
flat out vec4 spriteShape;
flat out vec3 spriteTile;
flat out float spriteDotAlpha;

void emitCorner(vec2 corner) {
    vec3 center = vCenterNdc[0];
    gl_Position = vec4(center.xy + corner.x * vStepAlong[0] + corner.y * vStepAcross[0], center.z, 1.0);
    spritePosition = corner * vHalfExtent[0];
    spriteHalfLength = vHalfLength[0];
    spriteRadius = vRadius[0];
    spriteColor = vColor[0];
    spriteAlong = vAlong[0];
    spriteShape = vShape[0];
    spriteTile = vTile[0];
    spriteDotAlpha = vDotAlpha[0];
    EmitVertex();
}

void main() {
    if (vVisible[0] == 0) {
        return;
    }
    emitCorner(vec2(-1.0, -1.0));
    emitCorner(vec2(1.0, -1.0));
    emitCorner(vec2(-1.0, 1.0));
    emitCorner(vec2(1.0, 1.0));
    EndPrimitive();
}
#endif

#ifdef FRAGMENT_SHADER
in vec2 spritePosition;
flat in float spriteHalfLength;
flat in float spriteRadius;
flat in vec4 spriteColor;
flat in vec2 spriteAlong;
flat in vec4 spriteShape;
flat in vec3 spriteTile;
flat in float spriteDotAlpha;

uniform sampler2DArray flakeShapes;
uniform sampler2D translucentDepth;
uniform int clipAgainstTranslucent;
out vec4 fragColor;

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

void main() {
    if (clipAgainstTranslucent != 0) {
        float tDepth = texelFetch(translucentDepth, ivec2(gl_FragCoord.xy), 0).r;
        if (!(gl_FragCoord.z > tDepth)) {
            discard;
        }
    }
    vec2 offset = vec2(spritePosition.x - clamp(spritePosition.x, -spriteHalfLength, spriteHalfLength),
            spritePosition.y);
    float distSq = dot(offset, offset);
    float outerRadius = FAR_PROFILE_OUTER * spriteRadius;
    float dotProfile = 0.0;
    if (distSq < outerRadius * outerRadius) {
        dotProfile = spriteDotAlpha * (1.0 - smoothstep(FAR_PROFILE_INNER * spriteRadius, outerRadius, sqrt(distSq)));
    } else if (!(spriteShape.w > 0.0)) {
        discard;
    }
    float profile = dotProfile;
    if (spriteShape.w > 0.0) {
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
        profile = mix(dotProfile, shape, spriteShape.w);
    }
    float alpha = spriteColor.a * profile;
    if (!(alpha > FAR_LEAST_ALPHA)) {
        discard;
    }
    fragColor = vec4(spriteColor.rgb, alpha);
}
#endif
