// FHShaders prepends the version line, the stage's define and snow_flakes.glsl.
// GPU Pass 3 for far-field snow: projects compacted 1-uint visible far-flake texels from farVisibleTF by fetching
// their precomputed attributes from farGenerateFramebuffer's three MRT textures, early-culls quads in the vertex stage
// against the 16x16 Hi-Z depth tiles when clipping behind translucent terrain, and shades soft streak quads matching
// snow_flakes_draw.glsl's FlakeShapeTexture crystal shapes above 2 px radius near the seam.

const float FAR_NEAREST_W = 0.05;
const float FAR_LEAST_RADIUS_PIXELS = 0.75;
const float FAR_SPRITE_REACH = 1.5;
const float FAR_PROFILE_INNER = 0.5;
const float FAR_PROFILE_OUTER = 1.5;
const float FAR_LEAST_ALPHA = 1.0 / 512.0;
const float FAR_PI = 3.14159265359;
const float FAR_CLUSTER_SATURATION_THRESHOLD = 1.0001;
const float FAR_CLUSTER_ALPHA_CAP = 0.60;
const float FAR_DRAW_SHAPE_STRIDE = 8.0;
const float FAR_SHAPE_START_PIXELS = 2.0;
const float FAR_SHAPE_FULL_PIXELS = 5.0;
const float FAR_SHAPE_SIZE = 64.0;
const float FAR_SHAPE_REACH = 1.1;
const float FAR_LONGEST_SHAPE_STREAK = 1.0;
const float FAR_SHAPE_SQUASH = 0.85;
const int FAR_TEXEL_Y_SHIFT = 10;
const int FAR_TEXEL_X_MASK = 1023;
const int FAR_DEPTH_TILE_SHIFT = 4;
const int FAR_DEPTH_TILE_MAX_COUNT = 8;
const float FAR_DEPTH_CULL_MARGIN = 1.0e-5;

#ifdef VERTEX_SHADER
in uint farVisibleTexel;

uniform sampler2D farDrawPosRadius;
uniform sampler2D farDrawStreakCluster;
uniform sampler2D farDrawColorWeight;
uniform sampler2D depthTiles;
uniform ivec2 depthTileSize;
uniform int hasDepthTiles;
uniform int clipAgainstTranslucent;
uniform mat4 viewProjection;
uniform vec2 screenSize;
uniform float pixelsPerBlock;
uniform float shapeTileScales[SNOW_SHAPE_COUNT];

out vec4 vClipOrigin;
out vec4 vClipStepX;
out vec4 vClipStepY;
out vec2 vSpriteHalfExtent;
out vec4 vSpriteGeom;
out vec4 vSpriteColor;
out vec4 vSpriteShape;
out vec4 vSpriteTileAlpha;
out float vSpriteDotAlpha;

void hideFarFlake() {
    vClipOrigin = vec4(2.0, 2.0, 2.0, 1.0);
    vClipStepX = vec4(0.0);
    vClipStepY = vec4(0.0);
    vSpriteHalfExtent = vec2(0.0);
    vSpriteGeom = vec4(1.0, 0.0, 0.0, 1.0);
    vSpriteColor = vec4(0.0);
    vSpriteShape = vec4(1.0, 0.0, 1.0, 0.0);
    vSpriteTileAlpha = vec4(0.0, 1.0, 0.0, 0.0);
    vSpriteDotAlpha = 0.0;
}

void main() {
    ivec2 texel = ivec2(int(farVisibleTexel & uint(FAR_TEXEL_X_MASK)),
            int(farVisibleTexel >> uint(FAR_TEXEL_Y_SHIFT)));
    vec4 inColorWeight = texelFetch(farDrawColorWeight, texel, 0);
    float weight = inColorWeight.a;
    if (!(weight > FAR_LEAST_ALPHA)) {
        hideFarFlake();
        return;
    }
    vec4 inPosRadius = texelFetch(farDrawPosRadius, texel, 0);
    vec4 inStreakCluster = texelFetch(farDrawStreakCluster, texel, 0);
    vec3 center = inPosRadius.xyz;
    float trueRadiusBlocks = inPosRadius.w;
    vec3 halfStreak = inStreakCluster.xyz;
    int shapeIndex = clamp(int(floor(inStreakCluster.w / FAR_DRAW_SHAPE_STRIDE)), 0, SNOW_SHAPE_COUNT - 1);
    float clusterEnergy = inStreakCluster.w - float(shapeIndex) * FAR_DRAW_SHAPE_STRIDE;
    vec3 color = inColorWeight.rgb;

    vec4 clipCenter = viewProjection * vec4(center, 1.0);
    if (!(clipCenter.w > FAR_NEAREST_W) || abs(clipCenter.z) > clipCenter.w) {
        hideFarFlake();
        return;
    }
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
    vec2 across = vec2(-along.y, along.x);

    float trueRadius = trueRadiusBlocks * pixelsPerBlock / clipCenter.w;
    float drawnRadius = max(trueRadius, FAR_LEAST_RADIUS_PIXELS);
    float energy = (trueRadius / drawnRadius) * (trueRadius / drawnRadius);
    float tileScale = shapeTileScales[shapeIndex];
    float shapeWeight = tileScale > 0.0 ? smoothstep(FAR_SHAPE_START_PIXELS, FAR_SHAPE_FULL_PIXELS, trueRadius) : 0.0;
    streakLength = min(streakLength, mix(streakLength, FAR_LONGEST_SHAPE_STREAK * trueRadius, shapeWeight));
    float streakShare = FAR_PI * drawnRadius / (2.0 * streakLength + FAR_PI * drawnRadius);
    float baseDot = clamp(energy * streakShare, 0.0, 1.0);
    float dotAlpha = baseDot >= 1.0 ? 1.0
            : (clusterEnergy > FAR_CLUSTER_SATURATION_THRESHOLD
                    ? max(baseDot, min(FAR_CLUSTER_ALPHA_CAP, 1.0 - pow(1.0 - baseDot, clusterEnergy)))
                    : min(1.0, baseDot * clusterEnergy));
    float shapeAlpha = 0.0;
    if (shapeWeight > 0.0) {
        float baseShape = clamp(energy, 0.0, 1.0);
        shapeAlpha = baseShape >= 1.0 ? 1.0
                : (clusterEnergy > FAR_CLUSTER_SATURATION_THRESHOLD
                        ? max(baseShape, min(FAR_CLUSTER_ALPHA_CAP, 1.0 - pow(1.0 - baseShape, clusterEnergy)))
                        : min(1.0, baseShape * clusterEnergy));
    }
    if (!(weight * max(dotAlpha, shapeWeight * shapeAlpha) > FAR_LEAST_ALPHA)) {
        hideFarFlake();
        return;
    }

    float reach = (shapeWeight > 0.0 ? max(FAR_SPRITE_REACH, FAR_SHAPE_REACH * tileScale) : FAR_SPRITE_REACH)
            * drawnRadius;
    float halfX = 0.5 * streakLength + reach;
    float halfY = reach;
    if (hasDepthTiles != 0 && clipAgainstTranslucent != 0) {
        float halfExtentX = abs(along.x) * halfX + abs(along.y) * halfY + 0.5;
        float halfExtentY = abs(along.y) * halfX + abs(along.x) * halfY + 0.5;
        if (middlePixel.x + halfExtentX < 0.0 || middlePixel.x - halfExtentX > screenSize.x
                || middlePixel.y + halfExtentY < 0.0 || middlePixel.y - halfExtentY > screenSize.y) {
            hideFarFlake();
            return;
        }
        ivec2 maxScreenPixel = max(ivec2(screenSize) - ivec2(1), ivec2(0));
        ivec2 minPx = clamp(ivec2(floor(middlePixel - vec2(halfExtentX, halfExtentY))), ivec2(0), maxScreenPixel);
        ivec2 maxPx = clamp(ivec2(floor(middlePixel + vec2(halfExtentX, halfExtentY))), ivec2(0), maxScreenPixel);
        ivec2 maxTile = max(depthTileSize - ivec2(1), ivec2(0));
        ivec2 tMin = min(minPx >> FAR_DEPTH_TILE_SHIFT, maxTile);
        ivec2 tMax = min(maxPx >> FAR_DEPTH_TILE_SHIFT, maxTile);
        int tilesX = tMax.x - tMin.x + 1;
        int tilesY = tMax.y - tMin.y + 1;
        if (tilesX * tilesY <= FAR_DEPTH_TILE_MAX_COUNT) {
            float flakeDepth = 0.5 * (clipCenter.z / clipCenter.w) + 0.5;
            bool behindAnyTranslucent = false;
            for (int ty = tMin.y; ty <= tMax.y && !behindAnyTranslucent; ty++) {
                for (int tx = tMin.x; tx <= tMax.x; tx++) {
                    float tileMinTranslucent = texelFetch(depthTiles, ivec2(tx, ty), 0).g;
                    if (tileMinTranslucent < 1.0 && flakeDepth > tileMinTranslucent - FAR_DEPTH_CULL_MARGIN) {
                        behindAnyTranslucent = true;
                        break;
                    }
                }
            }
            if (!behindAnyTranslucent) {
                hideFarFlake();
                return;
            }
        }
    }
    vec2 pixelToClip = (2.0 * clipCenter.w) / screenSize;
    vClipOrigin = vec4((middlePixel / screenSize * 2.0 - 1.0) * clipCenter.w, clipCenter.z, clipCenter.w);
    vClipStepX = vec4(along * halfX * pixelToClip, 0.0, 0.0);
    vClipStepY = vec4(across * halfY * pixelToClip, 0.0, 0.0);
    vSpriteHalfExtent = vec2(halfX, halfY);
    vSpriteGeom = vec4(along, 0.5 * streakLength, drawnRadius);
    vSpriteColor = vec4(color, weight);
    if (shapeWeight > 0.0) {
        float turn = float(shapeIndex) * 1.137;
        vSpriteShape = vec4(cos(turn), sin(turn), FAR_SHAPE_SQUASH, shapeWeight);
        float safeTileScale = max(tileScale, 1.0e-3);
        float texelsPerPixel = FAR_SHAPE_SIZE / max(2.0 * safeTileScale * drawnRadius * FAR_SHAPE_SQUASH, 1.0e-3);
        vSpriteTileAlpha = vec4(float(shapeIndex), safeTileScale, log2(max(texelsPerPixel, 1.0)), shapeAlpha);
    } else {
        vSpriteShape = vec4(1.0, 0.0, FAR_SHAPE_SQUASH, 0.0);
        vSpriteTileAlpha = vec4(0.0, 1.0, 0.0, 0.0);
    }
    vSpriteDotAlpha = dotAlpha;
}
#endif

#ifdef GEOMETRY_SHADER
layout(points) in;
layout(triangle_strip, max_vertices = 4) out;

in vec4 vClipOrigin[];
in vec4 vClipStepX[];
in vec4 vClipStepY[];
in vec2 vSpriteHalfExtent[];
in vec4 vSpriteGeom[];
in vec4 vSpriteColor[];
in vec4 vSpriteShape[];
in vec4 vSpriteTileAlpha[];
in float vSpriteDotAlpha[];

out vec2 spritePosition;
flat out float spriteHalfLength;
flat out float spriteRadius;
flat out vec4 spriteColor;
flat out vec2 spriteAlong;
flat out vec4 spriteShape;
flat out vec4 spriteTileAlpha;
flat out float spriteDotAlpha;

const vec2 FAR_CORNERS[4] = vec2[4](vec2(-1.0, -1.0), vec2(1.0, -1.0), vec2(-1.0, 1.0), vec2(1.0, 1.0));

void main() {
    vec4 color = vSpriteColor[0];
    if (!(color.a > FAR_LEAST_ALPHA)) {
        return;
    }
    vec4 origin = vClipOrigin[0];
    vec4 stepX = vClipStepX[0];
    vec4 stepY = vClipStepY[0];
    vec2 halfExtent = vSpriteHalfExtent[0];
    vec4 geom = vSpriteGeom[0];
    vec4 shape = vSpriteShape[0];
    vec4 tileAlpha = vSpriteTileAlpha[0];
    float dotAlpha = vSpriteDotAlpha[0];
    for (int cornerIndex = 0; cornerIndex < 4; cornerIndex++) {
        vec2 corner = FAR_CORNERS[cornerIndex];
        gl_Position = origin + corner.x * stepX + corner.y * stepY;
        spritePosition = corner * halfExtent;
        spriteHalfLength = geom.z;
        spriteRadius = geom.w;
        spriteColor = color;
        spriteAlong = geom.xy;
        spriteShape = shape;
        spriteTileAlpha = tileAlpha;
        spriteDotAlpha = dotAlpha;
        EmitVertex();
    }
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
flat in vec4 spriteTileAlpha;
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
    vec2 uv = turned / (2.0 * spriteTileAlpha.y) + 0.5;
    return textureLod(flakeShapes, vec3(uv, spriteTileAlpha.x), spriteTileAlpha.z).r;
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
    float dotProfile = spriteDotAlpha * (1.0 - smoothstep(FAR_PROFILE_INNER * spriteRadius,
            FAR_PROFILE_OUTER * spriteRadius, length(offset)));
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
        profile = mix(dotProfile, spriteTileAlpha.w * shape, spriteShape.w);
    }
    float alpha = spriteColor.a * profile;
    if (!(alpha > FAR_LEAST_ALPHA)) {
        discard;
    }
    fragColor = vec4(spriteColor.rgb, alpha);
}
#endif
