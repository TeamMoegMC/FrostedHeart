// FHShaders prepends the version line, weather_fog.glsl and snow_walk.glsl.
// Walks the fog of snow and blizzards one slice at a time: each fragment stands for the piece of its column's ray between
// two slice boundaries, walks it with the cells and the snow shares of the fog, and writes the optical depth of that
// piece into the atlas of the froxels. A column covers divisor by divisor pixels of the screen and its ray runs from the
// eye through the center of that block, so the sum of a column's pieces is the optical depth of its whole ray.
// The atlas is columnCount * 8 texels across by rowCount * 8 texels down, and the draw covers its first
// rowCount * sliceCount / 8 rows. The tile of the slice k is at ((k - 1) % 8, (k - 1) / 8), so a fragment reads its
// column, row and slice back from its own texel. In self test mode the columns are the rays of the self test and the
// grid is 64 by 1.
// The size of the main target in texels, and the view projection translated by the eye offset and inverted, so a
// position it gives is the offset from the eye:
uniform vec2 screenSize;
uniform mat4 inverseViewProjection;
// The columns and rows of the froxel grid, the depth slices of a ray, the range in blocks of its last boundary, and the
// pixels per side of a column:
uniform int columnCount;
uniform int rowCount;
uniform int sliceCount;
uniform float rangeDistance;
uniform int divisor;
// Which stretches of a piece walk run, as snowWalkPiece reads them:
uniform int partMask;
// Whether to answer the self test instead of drawing, and the directions of its rays, one per texel of its 64 texel wide
// target:
uniform int selfTest;
uniform vec3 selfTestOffsets[64];
// 16x16 Hi-Z opaque max-depth tiles (on unit 0) used to skip slices strictly behind all opaque pixels that can sample
// this froxel column in bilinear filtering:
uniform sampler2D opaqueDepthTiles;
uniform ivec2 opaqueDepthTileSize;
uniform int hasOpaqueDepthTiles;
out vec4 fragColor;

// The distance in blocks of the first slice boundary from the eye, as FogFroxelGrid.NEAR:
const float FOG_FROXEL_NEAR = 1.0;
const int FOG_DEPTH_TILE_SHIFT = 4;

// The distance in blocks of a slice boundary from the eye, as FogFroxelGrid.boundaryDistance: the boundaries are
// geometric, so that the slices are thin near the eye and thick far from it.
float fogFroxelBoundaryDistance(int boundaryIndex, int sliceCount, float rangeDistance) {
    return FOG_FROXEL_NEAR * pow(rangeDistance / FOG_FROXEL_NEAR, float(boundaryIndex) / float(sliceCount));
}

// Conservative maximum world distance from the eye over all pixels whose bilinear froxel lookup can read (column, row),
// or a negative value when any touched tile holds sky or unprojection is degenerate:
float fogFroxelMaxOpaqueDistance(int column, int row) {
    ivec2 maxScreenPixel = max(ivec2(screenSize) - ivec2(1), ivec2(0));
    ivec2 minPx = clamp(ivec2(floor((vec2(column, row) - vec2(0.5)) * float(divisor))), ivec2(0), maxScreenPixel);
    ivec2 maxPx = clamp(ivec2(floor((vec2(column, row) + vec2(1.5)) * float(divisor))), ivec2(0), maxScreenPixel);
    ivec2 maxTile = max(opaqueDepthTileSize - ivec2(1), ivec2(0));
    ivec2 tMin = min(minPx >> FOG_DEPTH_TILE_SHIFT, maxTile);
    ivec2 tMax = min(maxPx >> FOG_DEPTH_TILE_SHIFT, maxTile);
    float maxDepth = 0.0;
    for (int ty = tMin.y; ty <= tMax.y; ty++) {
        for (int tx = tMin.x; tx <= tMax.x; tx++) {
            float tileDepth = texelFetch(opaqueDepthTiles, ivec2(tx, ty), 0).r;
            if (tileDepth >= 1.0) {
                return -1.0;
            }
            maxDepth = max(maxDepth, tileDepth);
        }
    }
    vec2 ndcMin = (vec2(minPx) / screenSize) * 2.0 - 1.0;
    vec2 ndcMax = ((vec2(maxPx) + vec2(1.0)) / screenSize) * 2.0 - 1.0;
    float ndcZ = maxDepth * 2.0 - 1.0;
    vec4 zBase = inverseViewProjection * vec4(0.0, 0.0, ndcZ, 1.0);
    vec4 col0 = inverseViewProjection[0];
    vec4 col1 = inverseViewProjection[1];
    float maxDistSq = 0.0;
    for (int corner = 0; corner < 4; corner++) {
        float cx = (corner & 1) != 0 ? ndcMax.x : ndcMin.x;
        float cy = (corner & 2) != 0 ? ndcMax.y : ndcMin.y;
        vec4 p = zBase + cx * col0 + cy * col1;
        if (!(p.w > 0.0)) {
            return -1.0;
        }
        vec3 offset = p.xyz / p.w;
        float dSq = dot(offset, offset);
        if (isnan(dSq) || isinf(dSq)) {
            return -1.0;
        }
        maxDistSq = max(maxDistSq, dSq);
    }
    return sqrt(maxDistSq) * 1.001 + 0.05;
}

// The unit direction of the center ray of a column, from the eye through the screen point at the center of the column's
// block of pixels. A ray that gives no direction is the zero vector:
vec3 fogFroxelColumnDirection(int column, int row) {
    vec2 screenPoint = (vec2(column, row) + vec2(0.5)) * float(divisor);
    vec3 ndc = vec3(screenPoint / screenSize * 2.0 - 1.0, 1.0);
    vec4 position = inverseViewProjection * vec4(ndc, 1.0);
    vec3 offset = position.xyz / position.w;
    float offsetLength = length(offset);
    if (!(offsetLength > 0.0) || isnan(offsetLength) || isinf(offsetLength)) {
        return vec3(0.0);
    }
    return offset / offsetLength;
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    int column = texel.x % columnCount;
    int row = texel.y % rowCount;
    int slice = (texel.y / rowCount) * 8 + texel.x / columnCount + 1;
    float startDistance = slice == 1 ? 0.0 : fogFroxelBoundaryDistance(slice - 1, sliceCount, rangeDistance);
    float endDistance = fogFroxelBoundaryDistance(slice, sliceCount, rangeDistance);
    vec3 direction;
    if (selfTest != 0) {
        direction = normalize(selfTestOffsets[column]);
    } else {
        direction = fogFroxelColumnDirection(column, row);
        if (hasOpaqueDepthTiles != 0 && slice > 1) {
            float maxOpaqueDist = fogFroxelMaxOpaqueDistance(column, row);
            if (maxOpaqueDist >= 0.0 && startDistance > maxOpaqueDist) {
                float analyticDepth = max(0.0,
                        snowWalkTauAt(endDistance, 1.0, direction.y) - snowWalkTauAt(startDistance, 1.0, direction.y));
                fragColor = vec4(analyticDepth, 0.0, 0.0, 0.0);
                return;
            }
        }
    }
    int nearSteps;
    bool nearCapped;
    int farSteps;
    bool farCapped;
    float depth = snowWalkPiece(direction, startDistance, endDistance, partMask, nearSteps, nearCapped, farSteps,
            farCapped);
    fragColor = vec4(depth, 0.0, 0.0, 0.0);
}
