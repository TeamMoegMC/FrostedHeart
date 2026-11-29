// FHShaders prepends the version line and the stage's define.
// GPU Pass 1 for far-field snow: tests every cubic grid cell of one active shell against the shell annulus, world
// bottom, view frustum and (for the vertical braked-cavity stream) FogCavityMap, then emits surviving packed uint
// cell-batch keys into transform feedback.

const int FAR_MAX_BATCHES_PER_CELL = 32;
const int FAR_CELL_COORD_BIAS = 128;
const int FAR_CAVITY_CULL_SAMPLES = 6;
const int FAR_CAVITY_MAP_SIZE = 512;
const int FAR_HEIGHTS_SIZE = 1024;
const int FAR_HEIGHTS_MASK = 1023;
const int FAR_UNKNOWN_HEIGHT = -32768;
const float FAR_NO_HEIGHT_THRESHOLD = -30000.0;
const float FAR_NEAREST_W = 0.05;
const float FAR_LEAST_RADIUS_PIXELS = 0.75;
const float FAR_SPRITE_REACH = 1.5;
const float FAR_CORNER_DIAGONAL = 1.42;
const float FAR_UNIT_CUBE_HALF_DIAG = 0.8660254;
const float FAR_CELL_BASE_PAD = 1.0;
const int FAR_COARSE_DEPTH_TILE_SHIFT = 6;
const int FAR_CULL_DEPTH_TILE_MAX_COUNT = 128;
const float FAR_DEPTH_CULL_MARGIN = 1.0e-5;

#ifdef VERTEX_SHADER
uniform int shellIndex;
uniform int driftStream;
uniform float cellSize;
uniform int gridHalf;
uniform vec3 gridOriginOffset;
uniform float halfSide;
uniform float shellInnerBound;
uniform float shellOuterBound;
uniform float cellFlutterPad;
uniform float cellTurbMaxPad;
uniform float maxHalfStreak;
uniform float maxQuadReach;
uniform mat4 viewProjection;
uniform vec2 screenSize;
uniform vec4 frustumPlaneScales;
uniform float cameraWorldY;
uniform float minBuildHeight;
uniform ivec3 cameraBlock;
uniform vec3 cameraFraction;
uniform int hasCavityMap;
uniform sampler2D cavityMap;
uniform isampler2D noLeavesHeights;
uniform ivec2 cavityMin;
uniform ivec2 farHeightsMin;
uniform sampler2D depthTiles;
uniform ivec2 depthTileSize;
uniform int hasDepthTiles;

flat out int vSurvives;
flat out uint vCellBaseKey;

bool isOutsideFrustum(float clipX, float clipY, float clipW, float radiusBlocks, float minimumRadiusPixels) {
    float positiveW = max(clipW + radiusBlocks, 0.0);
    float padX = (2.0 * minimumRadiusPixels / max(screenSize.x, 1.0)) * positiveW;
    float padY = (2.0 * minimumRadiusPixels / max(screenSize.y, 1.0)) * positiveW;
    return clipX < -(clipW + radiusBlocks * frustumPlaneScales.x + padX)
            || clipX > clipW + radiusBlocks * frustumPlaneScales.y + padX
            || clipY < -(clipW + radiusBlocks * frustumPlaneScales.z + padY)
            || clipY > clipW + radiusBlocks * frustumPlaneScales.w + padY;
}

bool cellOccludedByDepthTiles(vec3 boxMin, vec3 boxMax) {
    if (hasDepthTiles == 0) {
        return false;
    }
    float minDepth = 2.0;
    vec2 minPixel = vec2(1.0e30);
    vec2 maxPixel = vec2(-1.0e30);
    for (int corner = 0; corner < 8; corner++) {
        vec3 p = vec3(
                (corner & 1) != 0 ? boxMax.x : boxMin.x,
                (corner & 2) != 0 ? boxMax.y : boxMin.y,
                (corner & 4) != 0 ? boxMax.z : boxMin.z);
        vec4 clip = viewProjection * vec4(p, 1.0);
        if (!(clip.w > FAR_NEAREST_W)) {
            return false;
        }
        float invW = 1.0 / clip.w;
        float depth = 0.5 * (clip.z * invW) + 0.5;
        minDepth = min(minDepth, depth);
        vec2 pixel = (clip.xy * invW * 0.5 + 0.5) * screenSize;
        minPixel = min(minPixel, pixel);
        maxPixel = max(maxPixel, pixel);
    }
    if (minDepth > 1.0) {
        return true;
    }
    float pixelPad = FAR_CORNER_DIAGONAL * FAR_SPRITE_REACH * FAR_LEAST_RADIUS_PIXELS + 1.5;
    minPixel -= vec2(pixelPad);
    maxPixel += vec2(pixelPad);
    if (maxPixel.x < 0.0 || minPixel.x > screenSize.x
            || maxPixel.y < 0.0 || minPixel.y > screenSize.y) {
        return true;
    }
    ivec2 maxScreenPixel = max(ivec2(screenSize) - ivec2(1), ivec2(0));
    ivec2 minPx = clamp(ivec2(floor(minPixel)), ivec2(0), maxScreenPixel);
    ivec2 maxPx = clamp(ivec2(floor(maxPixel)), ivec2(0), maxScreenPixel);
    ivec2 maxTile = max(depthTileSize - ivec2(1), ivec2(0));
    ivec2 tMin = min(minPx >> FAR_COARSE_DEPTH_TILE_SHIFT, maxTile);
    ivec2 tMax = min(maxPx >> FAR_COARSE_DEPTH_TILE_SHIFT, maxTile);
    int tilesX = tMax.x - tMin.x + 1;
    int tilesY = tMax.y - tMin.y + 1;
    if (tilesX * tilesY > FAR_CULL_DEPTH_TILE_MAX_COUNT) {
        return false;
    }
    for (int ty = tMin.y; ty <= tMax.y; ty++) {
        for (int tx = tMin.x; tx <= tMax.x; tx++) {
            float tileMaxOpaque = texelFetch(depthTiles, ivec2(tx, ty), 0).r;
            if (!(minDepth > tileMaxOpaque + FAR_DEPTH_CULL_MARGIN)) {
                return false;
            }
        }
    }
    return true;
}

bool cellHasCavityBraking(vec3 paddedMin, vec3 paddedMax) {
    if (hasCavityMap == 0) {
        return false;
    }
    float minWorldY = cameraWorldY + paddedMin.y;
    ivec2 colMin = cameraBlock.xz + ivec2(floor(cameraFraction.xz + paddedMin.xz));
    ivec2 colMax = cameraBlock.xz + ivec2(floor(cameraFraction.xz + paddedMax.xz));
    ivec2 cavMax = cavityMin + ivec2(FAR_CAVITY_MAP_SIZE - 1);
    ivec2 hMax = farHeightsMin + ivec2(FAR_HEIGHTS_SIZE - 1);
    ivec2 startCol = max(colMin, max(cavityMin, farHeightsMin));
    ivec2 endCol = min(colMax, min(cavMax, hMax));
    if (startCol.x > endCol.x || startCol.y > endCol.y) {
        return false;
    }
    int spanX = endCol.x - startCol.x;
    int spanZ = endCol.y - startCol.y;
    int stepsX = min(FAR_CAVITY_CULL_SAMPLES - 1, spanX);
    int stepsZ = min(FAR_CAVITY_CULL_SAMPLES - 1, spanZ);
    for (int iz = 0; iz <= stepsZ; iz++) {
        int cz = stepsZ > 0 ? startCol.y + (spanZ * iz) / stepsZ : startCol.y;
        for (int ix = 0; ix <= stepsX; ix++) {
            int cx = stepsX > 0 ? startCol.x + (spanX * ix) / stepsX : startCol.x;
            vec2 cavity = texelFetch(cavityMap, ivec2(cx, cz) - cavityMin, 0).rg;
            if (!(cavity.x > FAR_NO_HEIGHT_THRESHOLD)) {
                continue;
            }
            int colH = texelFetch(noLeavesHeights, ivec2(cx, cz) & ivec2(FAR_HEIGHTS_MASK), 0).r;
            if (colH <= FAR_UNKNOWN_HEIGHT || !(cavity.x > float(colH))) {
                continue;
            }
            float brakeHeight = cavity.y > FAR_NO_HEIGHT_THRESHOLD ? max(cavity.x, cavity.y) : cavity.x;
            if (brakeHeight > minWorldY) {
                return true;
            }
        }
    }
    return false;
}

void main() {
    vSurvives = 0;
    vCellBaseKey = 0u;
    int span = 2 * gridHalf + 1;
    int sliceArea = span * span;
    int lz = gl_VertexID / sliceArea - gridHalf;
    int rem = gl_VertexID - (lz + gridHalf) * sliceArea;
    int ly = rem / span - gridHalf;
    int lx = rem - (ly + gridHalf) * span - gridHalf;

    vec3 cellMin = vec3(float(lx), float(ly), float(lz)) * cellSize + gridOriginOffset;
    vec3 cellMax = cellMin + vec3(cellSize);
    float turbPad = 0.0;
    if (cellTurbMaxPad > 0.0) {
        vec3 nearestUnpadded = abs(clamp(vec3(0.0), cellMin, cellMax));
        float minUnpaddedBoxDist = max(nearestUnpadded.x, max(nearestUnpadded.y, nearestUnpadded.z));
        turbPad = cellTurbMaxPad * (1.0 - smoothstep(halfSide, 2.0 * halfSide, minUnpaddedBoxDist));
    }
    float pad = max(FAR_CELL_BASE_PAD, max(0.0, cellFlutterPad) + turbPad);

    if (cameraWorldY + cellMax.y + pad < minBuildHeight) {
        return;
    }

    vec3 paddedMin = cellMin - vec3(pad);
    vec3 paddedMax = cellMax + vec3(pad);
    vec3 farthestAbs = max(abs(paddedMin), abs(paddedMax));
    float maxBoxDist = max(farthestAbs.x, max(farthestAbs.y, farthestAbs.z));
    if (maxBoxDist <= shellInnerBound) {
        return;
    }
    vec3 nearestAbs = abs(clamp(vec3(0.0), paddedMin, paddedMax));
    float minBoxDist = max(nearestAbs.x, max(nearestAbs.y, nearestAbs.z));
    if (minBoxDist >= shellOuterBound) {
        return;
    }

    vec3 cellCenter = 0.5 * (cellMin + cellMax);
    float worldPad = max(0.0, maxHalfStreak) + max(0.0, maxQuadReach);
    float boundingRadius = FAR_UNIT_CUBE_HALF_DIAG * (cellSize + 2.0 * pad) + worldPad;
    vec4 clipCenter = viewProjection * vec4(cellCenter, 1.0);
    if (!(clipCenter.w + boundingRadius > FAR_NEAREST_W)) {
        return;
    }
    float minRadiusPixels = FAR_CORNER_DIAGONAL * FAR_SPRITE_REACH * FAR_LEAST_RADIUS_PIXELS;
    if (isOutsideFrustum(clipCenter.x, clipCenter.y, clipCenter.w, boundingRadius, minRadiusPixels)) {
        return;
    }
    if (cellOccludedByDepthTiles(paddedMin - vec3(worldPad), paddedMax + vec3(worldPad))) {
        return;
    }

    if (driftStream != 0 && !cellHasCavityBraking(paddedMin, paddedMax)) {
        return;
    }

    uint px = uint(lx + FAR_CELL_COORD_BIAS) & 0xFFu;
    uint py = uint(ly + FAR_CELL_COORD_BIAS) & 0xFFu;
    uint pz = uint(lz + FAR_CELL_COORD_BIAS) & 0xFFu;
    uint ps = uint(shellIndex) & 0x3u;
    uint pd = (uint(driftStream) & 0x1u) << 31u;
    vCellBaseKey = px | (py << 8u) | (pz << 16u) | (ps << 24u) | pd;
    vSurvives = 1;
}
#endif

#ifdef GEOMETRY_SHADER
layout(points) in;
layout(points, max_vertices = 32) out;

uniform int batchCount;

flat in int vSurvives[];
flat in uint vCellBaseKey[];
flat out uint farCellBatch;

void main() {
    if (vSurvives[0] == 0) {
        return;
    }
    uint baseKey = vCellBaseKey[0];
    int count = min(batchCount, FAR_MAX_BATCHES_PER_CELL);
    for (int batch = 0; batch < count; batch++) {
        farCellBatch = baseKey | ((uint(batch) & 0x1Fu) << 26u);
        EmitVertex();
        EndPrimitive();
    }
}
#endif
