// FHShaders prepends the version line, the stage's define and snow_flakes.glsl.
// Projects the compacted visible snowflakes and splats produced by snow_flake_look.fsh and snow_flakes_compact.glsl,
// reading pre-projected screen-space attributes once per flake in the vertex stage and expanding surviving quads in a
// 4-vertex geometry shader.

#ifdef VERTEX_SHADER
in uint visibleEntry;

uniform sampler2D flakeDrawPos;
uniform sampler2D flakeDrawColor;
uniform sampler2D flakeDrawStreak;
uniform sampler2D splatState;
uniform sampler2D splatDrawColor;
// The view projection without the camera's translation, used for 3D face-aligned splats:
uniform mat4 viewProjection;
uniform vec2 screenSize;
// The pixels that a block spans at a clip w of 1:
uniform float pixelsPerBlock;
// The camera's position relative to the fixed splat origin block:
uniform vec3 cameraFromSplatOrigin;
// The mean width of a flake in blocks, the first index holding blowing grains, and the mean width of a blowing grain:
uniform float flakeSize;
uniform int blowingGrainStart;
uniform float blowingGrainSize;
// The half side in flake radii of each shape's tile, as SnowFlakes.shapeTileScale, all 0 while the shapes are not
// ready:
uniform float shapeTileScales[SNOW_SHAPE_COUNT];
uniform int clipAgainstTranslucent;

flat out int vVisible;
flat out vec4 vCenter;
flat out vec4 vStepX;
flat out vec4 vStepY;
flat out vec2 vHalfExtent;
flat out float vHalfLength;
flat out float vRadius;
flat out vec4 vColor;
flat out vec2 vAlong;
flat out vec4 vShape;
flat out vec3 vTile;
flat out float vStreakShare;

// The smallest clip w of a splat that is drawn, which is the near plane:
const float SNOW_NEAREST_W = 0.05;
// The smallest drawn radius in pixels:
const float SNOW_LEAST_RADIUS_PIXELS = 0.75;
// How far the quad reaches past the streak, in drawn radii, which holds the whole soft edge of the sprite:
const float SNOW_SPRITE_REACH = 1.5;
const float SNOW_PROFILE_INNER = 0.5;
const float SNOW_LEAST_ALPHA = 1.0 / 512.0;
const float SNOW_PI = 3.14159265359;
// The true radii in pixels over which a flake's shape replaces the round dot:
const float SNOW_SHAPE_START_PIXELS = 2.0;
const float SNOW_SHAPE_FULL_PIXELS = 5.0;
// The squash of a flake seen edge on:
const float SNOW_FLATTEST = 0.45;
// The side of a shape's tile in texels, as SnowFlakes.SHAPE_SIZE, and how far the quad of a flake that shows its shape
// reaches as a share of the tile's half side, as SnowFlakes.SHAPE_REACH:
const float SNOW_SHAPE_SIZE = 64.0;
const float SNOW_SHAPE_REACH = 1.1;
// How much wider a splat is than its flake and how far it sits off the face against depth fighting, in blocks:
const float SNOW_SPLAT_SPREAD = 1.3;
const float SNOW_SPLAT_LIFT = 0.01;
const uint SNOW_SPLAT_FLAG = 0x80000000u;
const uint SNOW_INDEX_MASK = 0x7FFFFFFFu;

void hideFlake() {
    vVisible = 0;
    vCenter = vec4(0.0);
    vStepX = vec4(0.0);
    vStepY = vec4(0.0);
    vHalfExtent = vec2(0.0);
    vHalfLength = 0.0;
    vRadius = 1.0;
    vColor = vec4(0.0);
    vAlong = vec2(1.0, 0.0);
    vShape = vec4(1.0, 0.0, 1.0, 0.0);
    vTile = vec3(0.0, 1.0, 0.0);
    vStreakShare = 1.0;
}

// The half side in flake radii of the tile of a shape layer, or 0 while it has none:
float snowTileScale(int shapeIndex) {
    return shapeTileScales[shapeIndex];
}

// How much of the flake's shape shows instead of the round dot, by its true radius in pixels:
float snowShapeWeight(float tileScale, float trueRadiusPixels) {
    return (tileScale > 0.0 && trueRadiusPixels > SNOW_SHAPE_START_PIXELS)
            ? smoothstep(SNOW_SHAPE_START_PIXELS, SNOW_SHAPE_FULL_PIXELS, trueRadiusPixels) : 0.0;
}

// The tile of a shape layer for spriteTile, with the mip level at which a texel spans about a pixel along the squashed
// axis:
vec3 snowSpriteTile(int shapeIndex, float tileScale, float drawnRadiusPixels, float squash) {
    float texelsPerPixel = SNOW_SHAPE_SIZE / max(2.0 * tileScale * drawnRadiusPixels * squash, 1.0e-3);
    return vec3(float(shapeIndex), max(tileScale, 1.0e-3), log2(max(texelsPerPixel, 1.0)));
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

// Projects the precomputed splat of the flake with the given index onto the face it hit:
void projectSplat(int index) {
    ivec2 texel = ivec2(index % SNOW_STATE_WIDTH, index / SNOW_STATE_WIDTH);
    vec4 look = texelFetch(splatDrawColor, texel, 0);
    if (clipAgainstTranslucent != 0 && look.a >= 0.0) {
        hideFlake();
        return;
    }
    float weight = abs(look.a);
    if (!(weight > SNOW_LEAST_ALPHA)) {
        hideFlake();
        return;
    }
    uint flake = uint(index);
    vec4 splat = texelFetch(splatState, texel, 0);
    int face = int(floor(splat.w / SNOW_SPLAT_FACE_STRIDE));
    vec3 normal = snowFaceNormal(face);
    vec3 offset = splat.xyz - cameraFromSplatOrigin;
    vec3 center = offset + normal * SNOW_SPLAT_LIFT;
    vec4 clipCenter = viewProjection * vec4(center, 1.0);
    if (!(clipCenter.w > SNOW_NEAREST_W)) {
        hideFlake();
        return;
    }
    bool isBlowingGrain = index >= blowingGrainStart;
    float trueRadius = isBlowingGrain
            ? 0.5 * max(blowingGrainSize * snowFlakeSizeShare(flake), SNOW_BLOWING_GRAIN_MINIMUM_DIAMETER)
                    * SNOW_SPLAT_SPREAD
            : 0.5 * flakeSize * snowFlakeSizeShare(flake) * SNOW_SPLAT_SPREAD;
    float drawnRadius = max(trueRadius, SNOW_LEAST_RADIUS_PIXELS * clipCenter.w / pixelsPerBlock);
    float energy = (trueRadius / drawnRadius) * (trueRadius / drawnRadius);
    float effectiveWeight = weight * energy;
    if (!(effectiveWeight > SNOW_LEAST_ALPHA)) {
        hideFlake();
        return;
    }
    float trueRadiusPixels = trueRadius * pixelsPerBlock / clipCenter.w;
    int shapeIndex = snowSplatShapeIndex(flake);
    float tileScale = snowTileScale(shapeIndex);
    float shapeWeight = snowShapeWeight(tileScale, trueRadiusPixels);
    float dotReach = max(SNOW_PROFILE_INNER, SNOW_SPRITE_REACH - 0.98 * sqrt((SNOW_LEAST_ALPHA / effectiveWeight) / 3.0));
    float reach = shapeWeight > 0.0 ? max(dotReach, SNOW_SHAPE_REACH * tileScale) : dotReach;
    vec3 tangent = abs(normal.x) > 0.5 ? vec3(0.0, 0.0, 1.0) : vec3(1.0, 0.0, 0.0);
    vec3 bitangent = cross(normal, tangent);
    float worldExtent = reach * drawnRadius;
    vVisible = 1;
    vCenter = clipCenter;
    vStepX = viewProjection * vec4(tangent * worldExtent, 0.0);
    vStepY = viewProjection * vec4(bitangent * worldExtent, 0.0);
    vHalfExtent = vec2(reach, reach);
    vHalfLength = 0.0;
    vRadius = 1.0;
    vColor = vec4(look.rgb, effectiveWeight);
    vAlong = vec2(1.0, 0.0);
    if (shapeWeight > 0.0) {
        float turn = SNOW_TWO_PI * snowFlakeUnit(flake, SNOW_SALT_TURN);
        vShape = vec4(cos(turn), sin(turn), 1.0, shapeWeight);
        vTile = snowSpriteTile(shapeIndex, tileScale, max(trueRadiusPixels, SNOW_LEAST_RADIUS_PIXELS), 1.0);
    } else {
        vShape = vec4(1.0, 0.0, 1.0, 0.0);
        vTile = vec3(0.0, 1.0, 0.0);
    }
    vStreakShare = 1.0;
}

void main() {
    int index = int(visibleEntry & SNOW_INDEX_MASK);
    if ((visibleEntry & SNOW_SPLAT_FLAG) != 0u) {
        projectSplat(index);
        return;
    }
    ivec2 texel = ivec2(index % SNOW_STATE_WIDTH, index / SNOW_STATE_WIDTH);
    vec4 look = texelFetch(flakeDrawColor, texel, 0);
    if (clipAgainstTranslucent != 0 && look.a >= 0.0) {
        hideFlake();
        return;
    }
    float effectiveWeight = abs(look.a);
    if (!(effectiveWeight > SNOW_LEAST_ALPHA)) {
        hideFlake();
        return;
    }
    uint flake = uint(index);
    vec4 posPhase = texelFetch(flakeDrawPos, texel, 0);
    vec4 streakRadius = texelFetch(flakeDrawStreak, texel, 0);
    vec2 middlePixel = posPhase.xy;
    float ndcZ = posPhase.z;
    int shapeIndex = clamp(int(floor(posPhase.w / SNOW_DRAW_SHAPE_STRIDE)), 0, SNOW_SHAPE_COUNT - 1);
    float phase = posPhase.w - float(shapeIndex) * SNOW_DRAW_SHAPE_STRIDE;
    vec2 along = streakRadius.xy;
    vec2 across = vec2(-along.y, along.x);
    float halfStreakLength = streakRadius.z;
    float drawnRadius = streakRadius.w;

    float tileScale = snowTileScale(shapeIndex);
    float shapeWeight = snowShapeWeight(tileScale, drawnRadius);
    float streakShare = SNOW_PI * drawnRadius / (4.0 * halfStreakLength + SNOW_PI * drawnRadius);
    float peakDotAlpha = effectiveWeight * streakShare;
    float dotReach = peakDotAlpha > SNOW_LEAST_ALPHA
            ? max(SNOW_PROFILE_INNER, SNOW_SPRITE_REACH - 0.98 * sqrt((SNOW_LEAST_ALPHA / peakDotAlpha) / 3.0))
            : SNOW_PROFILE_INNER;
    float reach = (shapeWeight > 0.0 ? max(dotReach, SNOW_SHAPE_REACH * tileScale) : dotReach) * drawnRadius;
    float halfX = halfStreakLength + reach;
    float halfY = reach;
    vec2 pixelToNdc = 2.0 / screenSize;
    vVisible = 1;
    vCenter = vec4(middlePixel * pixelToNdc - 1.0, ndcZ, 1.0);
    vStepX = vec4(along * halfX * pixelToNdc, 0.0, 0.0);
    vStepY = vec4(across * halfY * pixelToNdc, 0.0, 0.0);
    vHalfExtent = vec2(halfX, halfY);
    vHalfLength = halfStreakLength;
    vRadius = drawnRadius;
    vColor = vec4(look.rgb, effectiveWeight);
    vAlong = along;
    if (shapeWeight > 0.0) {
        // The flake turns and tips once per flutter circle, so both stay smooth where the circle's angle wraps:
        float turn = phase + SNOW_TWO_PI * snowFlakeUnit(flake, SNOW_SALT_TURN);
        float tilt = 2.0 * phase + SNOW_TWO_PI * snowFlakeUnit(flake, SNOW_SALT_TILT);
        float squash = mix(SNOW_FLATTEST, 1.0, 0.5 + 0.5 * cos(tilt));
        vShape = vec4(cos(turn), sin(turn), squash, shapeWeight);
        vTile = snowSpriteTile(shapeIndex, tileScale, drawnRadius, squash);
    } else {
        vShape = vec4(1.0, 0.0, 1.0, 0.0);
        vTile = vec3(0.0, 1.0, 0.0);
    }
    vStreakShare = streakShare;
}
#endif

#ifdef GEOMETRY_SHADER
layout(points) in;
layout(triangle_strip, max_vertices = 4) out;

flat in int vVisible[];
flat in vec4 vCenter[];
flat in vec4 vStepX[];
flat in vec4 vStepY[];
flat in vec2 vHalfExtent[];
flat in float vHalfLength[];
flat in float vRadius[];
flat in vec4 vColor[];
flat in vec2 vAlong[];
flat in vec4 vShape[];
flat in vec3 vTile[];
flat in float vStreakShare[];

out vec2 spritePosition;
flat out float spriteHalfLength;
flat out float spriteRadius;
flat out vec4 spriteColor;
flat out vec2 spriteAlong;
flat out vec4 spriteShape;
flat out vec3 spriteTile;
flat out float spriteStreakShare;

void emitCorner(vec2 corner) {
    gl_Position = vCenter[0] + corner.x * vStepX[0] + corner.y * vStepY[0];
    spritePosition = corner * vHalfExtent[0];
    spriteHalfLength = vHalfLength[0];
    spriteRadius = vRadius[0];
    spriteColor = vColor[0];
    spriteAlong = vAlong[0];
    spriteShape = vShape[0];
    spriteTile = vTile[0];
    spriteStreakShare = vStreakShare[0];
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
flat in float spriteStreakShare;
uniform sampler2DArray flakeShapes;
uniform sampler2D translucentDepth;
uniform int clipAgainstTranslucent;
out vec4 fragColor;

// The soft edge of the sprite in drawn radii, which spreads about the area of a disc of the drawn radius:
const float SNOW_PROFILE_INNER = 0.5;
const float SNOW_PROFILE_OUTER = 1.5;
const float SNOW_LEAST_ALPHA = 1.0 / 512.0;
// The reads of the shape spread along a streak, and the half streak in pixels below which one read does:
const int SNOW_STREAK_TAPS = 4;
const float SNOW_SINGLE_TAP_HALF_LENGTH = 0.25;

// The opacity of the flake's shape at a point given in pixels from its middle, along and across the streak. The shape
// turns with the screen, not with the streak, so it does not spin when the view turns:
float snowShapeAt(vec2 point) {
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
    // The offset from the nearest point of the streak, so a moving dot is smeared along its path:
    vec2 offset = vec2(spritePosition.x - clamp(spritePosition.x, -spriteHalfLength, spriteHalfLength),
            spritePosition.y);
    float distSq = dot(offset, offset);
    float outerRadius = SNOW_PROFILE_OUTER * spriteRadius;
    float profile = 0.0;
    if (distSq < outerRadius * outerRadius) {
        profile = spriteStreakShare * (1.0 - smoothstep(SNOW_PROFILE_INNER * spriteRadius, outerRadius, sqrt(distSq)));
    } else if (!(spriteShape.w > 0.0)) {
        discard;
    }
    if (spriteShape.w > 0.0) {
        // A moving shape is the mean of its copies spread evenly along the streak:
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
        profile = mix(profile, shape, spriteShape.w);
    }
    float alpha = spriteColor.a * profile;
    if (!(alpha > SNOW_LEAST_ALPHA)) {
        discard;
    }
    fragColor = vec4(spriteColor.rgb, alpha);
}
#endif
