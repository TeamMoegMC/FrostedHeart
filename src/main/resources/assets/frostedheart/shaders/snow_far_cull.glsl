// FHShaders prepends the version line and the stage's define.
// GPU Pass 1 for far-field snow: tests every cubic grid cell of one active shell against the shell annulus, world
// bottom and camera frustum, then emits surviving packed uint cell-batch keys into transform feedback.

const int FAR_MAX_BATCHES_PER_CELL = 16;
const int FAR_CELL_COORD_BIAS = 128;
const float FAR_NEAREST_W = 0.05;
const float FAR_LEAST_RADIUS_PIXELS = 0.75;
const float FAR_SPRITE_REACH = 1.5;
const float FAR_CORNER_DIAGONAL = 1.42;
const float FAR_UNIT_CUBE_HALF_DIAG = 0.8660254;

#ifdef VERTEX_SHADER
uniform int shellIndex;
uniform float cellSize;
uniform int gridHalf;
uniform vec3 gridOriginOffset;
uniform float shellInnerBound;
uniform float shellOuterBound;
uniform float cellPad;
uniform float maxHalfStreak;
uniform mat4 viewProjection;
uniform vec2 screenSize;
uniform vec4 frustumPlaneScales;
uniform float cameraWorldY;
uniform float minBuildHeight;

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
    float pad = max(0.0, cellPad);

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
    float boundingRadius = FAR_UNIT_CUBE_HALF_DIAG * cellSize + pad + max(0.0, maxHalfStreak);
    vec4 clipCenter = viewProjection * vec4(cellCenter, 1.0);
    if (!(clipCenter.w + boundingRadius > FAR_NEAREST_W)) {
        return;
    }
    float minRadiusPixels = FAR_CORNER_DIAGONAL * FAR_SPRITE_REACH * FAR_LEAST_RADIUS_PIXELS;
    if (isOutsideFrustum(clipCenter.x, clipCenter.y, clipCenter.w, boundingRadius, minRadiusPixels)) {
        return;
    }

    uint px = uint(lx + FAR_CELL_COORD_BIAS) & 0xFFu;
    uint py = uint(ly + FAR_CELL_COORD_BIAS) & 0xFFu;
    uint pz = uint(lz + FAR_CELL_COORD_BIAS) & 0xFFu;
    uint ps = uint(shellIndex) & 0x3u;
    vCellBaseKey = px | (py << 8u) | (pz << 16u) | (ps << 24u);
    vSurvives = 1;
}
#endif

#ifdef GEOMETRY_SHADER
layout(points) in;
layout(points, max_vertices = 16) out;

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
        farCellBatch = baseKey | (uint(batch) << 26u);
        EmitVertex();
        EndPrimitive();
    }
}
#endif
