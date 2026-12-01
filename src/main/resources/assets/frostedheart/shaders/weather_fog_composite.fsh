// FHShaders prepends the version line, weather_fog.glsl, weather_fog_excess.glsl, and for debug builds also
// "#define WEATHER_FOG_COMPOSITE_DEBUG" and snow_walk.glsl.
// Draws the fog of snow and blizzards over the frame at full resolution: a pixel reads the depth of the main target,
// takes the analytic height fog along its own ray, adds the excess that weather_fog_integrate.fsh stored at the
// boundaries around its distance, which is the walk of the froxels of its column, and writes the fog color with the
// opacity of that optical depth, premultiplied, with the lamp glow of weather_fog_lamp.fsh added. Open air stays exact
// at full resolution, and a shelter's edge blends bilinearly across the columns of the froxel grid.
// A pixel of the sky has no scene point: it takes the excess of the last boundary and the tail of the height fog beyond
// the range.
// The debug views show the share of the field, the piece that holds the pixel's distance, the transmittance, or the
// ratio of the fog structures, instead of the fog, as a color and an opacity that blend without premultiplying.
// The depth of the main target and its size in texels:
uniform sampler2D sceneDepth;
uniform vec2 screenSize;
// The snow fog color, as display values:
uniform vec3 snowColor;
// The view projection translated by the eye offset and inverted, so a position it gives is the offset from the eye:
uniform mat4 inverseViewProjection;
#ifndef WEATHER_FOG_COMPOSITE_DEBUG
// The extinction at the eye and the fog's height scale, declared here when snow_walk.glsl is not prepended:
uniform float eyeExtinction;
uniform float heightScale;
#else
// What the debug view shows instead of the fog, 0 for the fog itself, 1 for the share of the field, 2 for the piece that
// holds the pixel's distance, 3 for the transmittance and 4 for the fog structures:
uniform int debugMode;
// Which stretches of a piece walk run, as snowWalkPiece reads them:
uniform int partMask;
// Whether to answer the self test instead of drawing, and the directions of its rays, one per texel of its 64 texel wide
// target:
uniform int selfTest;
uniform vec3 selfTestOffsets[64];
#endif
// The lamp glow that weather_fog_lamp.fsh marched at a share of the resolution, each texel holding its light and the
// distance its ray ended at, the frame pixels per side of a texel (0 while there is no glow), and the inclusive coarse
// texel bounds [minX, minY, maxX, maxY] of visible lit blocks:
uniform sampler2D lampFog;
uniform int lampFogDivisor;
uniform ivec4 lampFogBounds;
out vec4 fragColor;

// The opacity below which the fog leaves a pixel as it is:
const float LEAST_OPACITY = 1.0 / 512.0;
#ifdef WEATHER_FOG_COMPOSITE_DEBUG
// The opacity of the debug views, which draw over every pixel:
const float DEBUG_FIELD_OPACITY = 0.75;
const float DEBUG_FROXEL_OPACITY = 0.85;
// The debug views: the share of the field, the piece that holds the pixel's distance, the transmittance, and the fog
// structures:
const int DEBUG_MODE_FIELD = 1;
const int DEBUG_MODE_FROXEL = 2;
const int DEBUG_MODE_TRANSMITTANCE = 3;
const int DEBUG_MODE_STRUCTURE = 4;
// The side in blocks of the cells of the density walk of the structure view and its most steps, which belong to the
// view alone and share nothing with the walk of the fog. The cell must be a power of two, because the eye's place in
// the grid is its block masked with the mask:
const int DEBUG_STRUCTURE_CELL_BLOCKS = 4;
const int DEBUG_STRUCTURE_CELL_MASK = DEBUG_STRUCTURE_CELL_BLOCKS - 1;
const float DEBUG_STRUCTURE_CELL = float(DEBUG_STRUCTURE_CELL_BLOCKS);
const int DEBUG_STRUCTURE_MAXIMUM_STEPS = 64;
// The smallest analytic depth that the ratio of the structure view divides by:
const float DEBUG_STRUCTURE_MINIMUM_ANALYTIC_DEPTH = 1.0e-6;
#endif
// The distance a ray of the sky ends at in the lamp glow, as LampFogMarch.SKY_DISTANCE, the share of a pixel's
// distance by which a texel's distance may differ before its weight halves, and the least bilinear weight of a texel,
// so that the texel closest in distance wins where all four differ:
const float LAMP_SKY_DISTANCE = 60000.0;
const float LAMP_UPSAMPLE_DEPTH_SHARE = 0.1;
const float LAMP_UPSAMPLE_LEAST_WEIGHT = 1.0e-3;

// The lamp glow at a frame pixel whose ray ends at a distance, from the four texels of the glow around it, each
// weighted by its bilinear share and by how close its distance is to the pixel's, so that a glow does not bleed across
// the edge of a nearer surface:
vec3 lampGlowAt(vec2 pixel, float distance) {
    if (lampFogDivisor <= 0) {
        return vec3(0.0);
    }
    vec2 position = (pixel - (float(lampFogDivisor / 2) + 0.5)) / float(lampFogDivisor);
    vec2 low = floor(position);
    ivec2 lowTexel = ivec2(low);
    if (lowTexel.x + 1 < lampFogBounds.x || lowTexel.x > lampFogBounds.z
            || lowTexel.y + 1 < lampFogBounds.y || lowTexel.y > lampFogBounds.w) {
        return vec3(0.0);
    }
    ivec2 size = textureSize(lampFog, 0);
    vec2 fraction = position - low;
    vec3 light = vec3(0.0);
    float total = 0.0;
    for (int corner = 0; corner < 4; corner++) {
        ivec2 cornerStep = ivec2(corner & 1, corner >> 1);
        vec4 texelValue = texelFetch(lampFog, clamp(lowTexel + cornerStep, ivec2(0), size - 1), 0);
        float bilinear = (cornerStep.x == 1 ? fraction.x : 1.0 - fraction.x)
                * (cornerStep.y == 1 ? fraction.y : 1.0 - fraction.y);
        float difference = abs(texelValue.a - distance) / (LAMP_UPSAMPLE_DEPTH_SHARE * max(distance, 1.0));
        float weight = max(bilinear, LAMP_UPSAMPLE_LEAST_WEIGHT) / (1.0 + difference * difference);
        light += weight * texelValue.rgb;
        total += weight;
    }
    return light / total;
}

// The optical depth of the sky along a unit direction whose last boundary holds the given excess: the analytic height
// fog at the range, the excess there and the tail past the range, clamped to the maximum optical depth:
float fogSkyTau(vec3 direction, float lastExcess) {
    return clamp(fogOpticalDepth(eyeExtinction, rangeDistance, rangeDistance * direction.y, heightScale) + lastExcess
            + fogSkyTailOpticalDepth(eyeExtinction, rangeDistance, direction.y, heightScale), 0.0,
            FOG_MAXIMUM_OPTICAL_DEPTH);
}

#ifdef WEATHER_FOG_COMPOSITE_DEBUG
// The distance in blocks of a slice boundary from the eye, as FogFroxelGrid.boundaryDistance: the boundaries are
// geometric, so that the slices are thin near the eye and thick far from it.
float fogFroxelBoundaryDistance(int boundaryIndex, int sliceCount, float rangeDistance) {
    return FOG_FROXEL_NEAR * pow(rangeDistance / FOG_FROXEL_NEAR, float(boundaryIndex) / float(sliceCount));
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

// The share of the fog at the point a quarter block in front of the surface of the pixel, for the debug view of the
// field. Inside the region it is the share of the cell that holds the point. Beyond it, the point's far cell of
// SNOW_WALK_FAR_CELL blocks takes the height share of the column under its middle, which is the rule the far part of a
// piece walks by, and the share is 1 while the far part is off or past the range of the slices:
vec4 debugField(vec3 offset) {
    float offsetLength = length(offset);
    vec3 point = offsetLength < 0.5 ? offset : offset * (1.0 - 0.25 / offsetLength);
    if (abs(point.x) > regionHalfWidth || abs(point.y) > regionHalfWidth || abs(point.z) > regionHalfWidth) {
        vec3 localPosition = vec3(eyeBlock & ivec3(SNOW_WALK_FAR_CELL_MASK)) + eyeFraction + point;
        ivec3 farCell = ivec3(floor(localPosition / SNOW_WALK_FAR_CELL));
        float share = (partMask & 2) != 0 && offsetLength < rangeDistance ? snowWalkFarShare(farCell) : 1.0;
        return vec4(mix(vec3(0.6, 0.0, 0.6), vec3(0.9), share), DEBUG_FIELD_OPACITY);
    }
    ivec3 cell = ivec3(floor(eyeFraction + point));
    float share = snowWalkCellShare(cell);
    return vec4(mix(vec3(0.05, 0.1, 0.6), vec3(1.0, 0.85, 0.2), share), DEBUG_FIELD_OPACITY);
}

// The piece of the center ray of a column that holds the pixel's own distance, for the debug view of the froxel grid,
// with the near and the far steps of its walk as shares of their cap in the red and the green, and the blue set when
// either stretch ran out of steps. A sky pixel takes the last piece. A broken column direction shows no steps:
vec4 debugFroxel(int column, int row, bool isSky, float distance) {
    vec3 direction = fogFroxelColumnDirection(column, row);
    if (!(length(direction) > 0.0)) {
        return vec4(0.0, 0.0, 0.0, DEBUG_FROXEL_OPACITY);
    }
    float position = isSky ? float(sliceCount) : fogFroxelSlicePosition(distance, sliceCount, rangeDistance);
    int piece = int(ceil(position));
    piece = min(sliceCount, max(1, piece));
    float startDistance = piece == 1 ? 0.0 : fogFroxelBoundaryDistance(piece - 1, sliceCount, rangeDistance);
    float endDistance = fogFroxelBoundaryDistance(piece, sliceCount, rangeDistance);
    int nearSteps;
    bool nearCapped;
    int farSteps;
    bool farCapped;
    snowWalkPiece(direction, startDistance, endDistance, partMask, nearSteps, nearCapped, farSteps, farCapped);
    return vec4(float(nearSteps) / float(SNOW_WALK_PIECE_MAXIMUM_STEPS),
            float(farSteps) / float(SNOW_WALK_PIECE_FAR_MAXIMUM_STEPS), (nearCapped || farCapped) ? 1.0 : 0.0,
            DEBUG_FROXEL_OPACITY);
}

// The optical depth of the fog structures along the part of the segment from the start to the end parameter, which the
// debug view of the structures walks through the world-aligned grid of DEBUG_STRUCTURE_CELL blocks, so that its parts
// stay fixed in the world while the eye moves. Each part adds the density at its middle times the closed form of the
// optical depth between its ends, and a walk that runs out of steps adds the rest at the mean density. The eye's place in
// the grid is its fraction plus its block taken modulo the side of a cell, which holds for negative blocks too:
float debugStructureDepth(vec3 offset, float segmentLength, float startParameter, float endParameter) {
    if (!(endParameter > startParameter) || !(structureShare > 0.0)) {
        return 0.0;
    }
    vec3 local = vec3(eyeBlock & ivec3(DEBUG_STRUCTURE_CELL_MASK)) + eyeFraction;
    vec3 position = local + startParameter * offset;
    ivec3 cell = ivec3(floor(position / DEBUG_STRUCTURE_CELL));
    ivec3 cellStep = ivec3(0);
    vec3 nextBoundary = vec3(SNOW_WALK_NO_BOUNDARY);
    vec3 boundaryStep = vec3(SNOW_WALK_NO_BOUNDARY);
    if (offset.x > 0.0) {
        cellStep.x = 1;
        nextBoundary.x = startParameter + (float(cell.x + 1) * DEBUG_STRUCTURE_CELL - position.x) / offset.x;
        boundaryStep.x = DEBUG_STRUCTURE_CELL / offset.x;
    } else if (offset.x < 0.0) {
        cellStep.x = -1;
        nextBoundary.x = startParameter + (float(cell.x) * DEBUG_STRUCTURE_CELL - position.x) / offset.x;
        boundaryStep.x = DEBUG_STRUCTURE_CELL / -offset.x;
    }
    if (offset.y > 0.0) {
        cellStep.y = 1;
        nextBoundary.y = startParameter + (float(cell.y + 1) * DEBUG_STRUCTURE_CELL - position.y) / offset.y;
        boundaryStep.y = DEBUG_STRUCTURE_CELL / offset.y;
    } else if (offset.y < 0.0) {
        cellStep.y = -1;
        nextBoundary.y = startParameter + (float(cell.y) * DEBUG_STRUCTURE_CELL - position.y) / offset.y;
        boundaryStep.y = DEBUG_STRUCTURE_CELL / -offset.y;
    }
    if (offset.z > 0.0) {
        cellStep.z = 1;
        nextBoundary.z = startParameter + (float(cell.z + 1) * DEBUG_STRUCTURE_CELL - position.z) / offset.z;
        boundaryStep.z = DEBUG_STRUCTURE_CELL / offset.z;
    } else if (offset.z < 0.0) {
        cellStep.z = -1;
        nextBoundary.z = startParameter + (float(cell.z) * DEBUG_STRUCTURE_CELL - position.z) / offset.z;
        boundaryStep.z = DEBUG_STRUCTURE_CELL / -offset.z;
    }
    float depth = 0.0;
    float enter = startParameter;
    float enterDepth = snowWalkTauAt(startParameter, segmentLength, offset.y);
    bool reachedEnd = false;
    for (int step = 0; step < DEBUG_STRUCTURE_MAXIMUM_STEPS && !reachedEnd; step++) {
        float exit = min(min(nextBoundary.x, nextBoundary.y), min(nextBoundary.z, endParameter));
        float exitDepth = snowWalkTauAt(exit, segmentLength, offset.y);
        float middle = (enter + exit) * 0.5;
        depth += snowWalkStructureDensity(middle * offset) * max(0.0, exitDepth - enterDepth);
        enter = exit;
        enterDepth = exitDepth;
        if (!(exit < endParameter)) {
            reachedEnd = true;
        } else {
            float smallestBoundary = min(nextBoundary.x, min(nextBoundary.y, nextBoundary.z));
            // Ties step every tied axis, as the cell walk does.
            if (nextBoundary.x <= smallestBoundary) {
                cell.x += cellStep.x;
                nextBoundary.x += boundaryStep.x;
            }
            if (nextBoundary.y <= smallestBoundary) {
                cell.y += cellStep.y;
                nextBoundary.y += boundaryStep.y;
            }
            if (nextBoundary.z <= smallestBoundary) {
                cell.z += cellStep.z;
                nextBoundary.z += boundaryStep.z;
            }
        }
    }
    if (!reachedEnd) {
        depth += max(0.0, snowWalkTauAt(endParameter, segmentLength, offset.y) - enterDepth);
    }
    return depth;
}

// The ratio of the structured fog to the mean fog along the ray of the pixel at the given offset, which is 1 while the
// structures are off and where the mean fog is too thin to divide by, as the structure debug view shows it:
vec4 debugStructure(vec3 offset) {
    float offsetLength = length(offset);
    if (!(offsetLength > 0.0)) {
        return vec4(vec3(0.85), 1.0);
    }
    float end = min(1.0, structureRange / offsetLength);
    float analyticDepth = fogOpticalDepth(eyeExtinction, end * offsetLength, end * offset.y, heightScale);
    float ratio = 1.0;
    if (structureShare > 0.0 && analyticDepth >= DEBUG_STRUCTURE_MINIMUM_ANALYTIC_DEPTH) {
        ratio = debugStructureDepth(offset, offsetLength, 0.0, end) / analyticDepth;
    }
    if (ratio <= 1.0) {
        return vec4(mix(vec3(0.1, 0.25, 0.9), vec3(0.85), ratio), 1.0);
    }
    return vec4(mix(vec3(0.85), vec3(0.95, 0.1, 0.05), clamp((ratio - 1.0) / 2.0, 0.0, 1.0)), 1.0);
}
#endif

void main() {
#ifdef WEATHER_FOG_COMPOSITE_DEBUG
    if (selfTest != 0) {
        int ray = int(gl_FragCoord.x);
        vec3 direction = normalize(selfTestOffsets[ray]);
        vec4 lastTexel = texelFetch(excesses, ivec3(ray, 0, (sliceCount - 1) / 4), 0);
        float lastExcess = froxelChannel(lastTexel, (sliceCount - 1) % 4);
        fragColor = vec4(fogSkyTau(direction, lastExcess), 0.0, 0.0, 0.0);
        return;
    }
#endif
    float depth = texelFetch(sceneDepth, ivec2(gl_FragCoord.xy), 0).r;
#ifdef WEATHER_FOG_COMPOSITE_DEBUG
    int column = int(gl_FragCoord.x / float(divisor));
    int row = int(gl_FragCoord.y / float(divisor));
    // The structure view draws every pixel, the sky included: a sky pixel shows the far plane of its pixel, which is
    // the fog at the range of the structures along its ray:
    if (debugMode == DEBUG_MODE_STRUCTURE) {
        vec3 structureNdc = vec3(gl_FragCoord.xy / screenSize * 2.0 - 1.0, depth * 2.0 - 1.0);
        vec4 structurePosition = inverseViewProjection * vec4(structureNdc, 1.0);
        vec3 structureOffset = structurePosition.xyz / structurePosition.w;
        if (depth >= 1.0) {
            structureOffset = structureOffset * (structureRange / length(structureOffset));
        }
        if (any(isnan(structureOffset)) || any(isinf(structureOffset))) {
            discard;
        }
        fragColor = debugStructure(structureOffset);
        return;
    }
#endif
    vec2 uv = gl_FragCoord.xy / (float(divisor) * vec2(columnCount, rowCount));
    float tau;
    float rayEnd = LAMP_SKY_DISTANCE;
    if (depth >= 1.0) {
#ifdef WEATHER_FOG_COMPOSITE_DEBUG
        if (debugMode == DEBUG_MODE_FIELD) {
            discard;
        }
#endif
        vec3 skyNdc = vec3(gl_FragCoord.xy / screenSize * 2.0 - 1.0, 1.0);
        vec4 skyPosition = inverseViewProjection * vec4(skyNdc, 1.0);
        vec3 skyOffset = skyPosition.xyz / skyPosition.w;
        float skyLength = length(skyOffset);
        if (!(skyLength > 0.0) || isnan(skyLength) || isinf(skyLength)) {
            discard;
        }
        vec3 skyDirection = skyOffset / skyLength;
#ifdef WEATHER_FOG_COMPOSITE_DEBUG
        if (debugMode == DEBUG_MODE_FROXEL) {
            fragColor = debugFroxel(column, row, true, 0.0);
            return;
        }
#endif
        tau = fogSkyTau(skyDirection, froxelBoundaryExcess(uv, sliceCount));
    } else {
        vec3 ndc = vec3(gl_FragCoord.xy / screenSize * 2.0 - 1.0, depth * 2.0 - 1.0);
        vec4 position = inverseViewProjection * vec4(ndc, 1.0);
        vec3 offset = position.xyz / position.w;
        // A depth at the near plane can give no scene point, which then takes no fog:
        if (any(isnan(offset)) || any(isinf(offset))) {
            discard;
        }
#ifdef WEATHER_FOG_COMPOSITE_DEBUG
        if (debugMode == DEBUG_MODE_FIELD) {
            fragColor = debugField(offset);
            return;
        }
#endif
        float distance = length(offset);
#ifdef WEATHER_FOG_COMPOSITE_DEBUG
        if (debugMode == DEBUG_MODE_FROXEL) {
            fragColor = debugFroxel(column, row, false, distance);
            return;
        }
#endif
        tau = clamp(fogOpticalDepth(eyeExtinction, distance, offset.y, heightScale)
                + froxelExcessAtDistance(distance, uv), 0.0, FOG_MAXIMUM_OPTICAL_DEPTH);
        rayEnd = min(distance, LAMP_SKY_DISTANCE);
    }
#ifdef WEATHER_FOG_COMPOSITE_DEBUG
    if (debugMode == DEBUG_MODE_TRANSMITTANCE) {
        fragColor = vec4(vec3(exp(-tau)), 1.0);
        return;
    }
#endif
    float opacity = 1.0 - exp(-tau);
    if (opacity < LEAST_OPACITY) {
        discard;
    }
    // The fog blends premultiplied, so the lamp glow adds to the fog color over what the fog lets through:
    fragColor = vec4(snowColor * opacity + lampGlowAt(gl_FragCoord.xy, rayEnd), opacity);
}
