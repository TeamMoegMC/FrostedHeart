// FHShaders prepends this to weather_fog_lamp_froxels.comp and weather_fog_lamp_froxels.fsh, after the version line,
// the LAMP_LIGHT_FIELD define, weather_fog.glsl, weather_fog_excess.glsl and lamp_light.glsl.
// Marches the lamp light that the weather fog scatters toward the eye along the center ray of a froxel column, as
// weather_fog_lamp.fsh marches it for a pixel, and hands the light marched up to each slice boundary to lampFroxelEmit,
// which each of the two shaders defines. A piece of the walk also ends at every slice boundary it crosses. The light at
// a boundary is scaled down to the fog's opacity there where the optical depth at the boundary lies below the largest
// the march found. The optical depth takes the column's own excesses without filtering, and the march ends at the
// farthest opaque point that the pixels reading the column can show. LampFogMarch.marchFroxels is the Java twin.
uniform vec2 screenSize;
uniform mat4 inverseViewProjection;
uniform float eyeExtinction;
uniform float heightScale;
// World-aligned 3D DDA cell stride in cascade cells (1, 2, or 4):
uniform float lampStepCells;
// The lamp color that each level from 0 to 15 adds to the fog, as display values:
uniform vec3 lampLift[16];
// Per cascade, the box of its lit cells in cells from its lowest cell, grown by half a cell:
uniform vec3 lampLitLow[LAMP_CASCADE_COUNT];
uniform vec3 lampLitHigh[LAMP_CASCADE_COUNT];
// Per cascade, the 8x8x8 coarse slot occupancy mask packed as six uvec4s (two uints per coarse Y layer):
const int LAMP_COARSE_SHIFT = 3;
const int LAMP_COARSE_SIZE = 8;
const int LAMP_COARSE_VECS_PER_CASCADE = 6;
uniform uvec4 lampCoarseBits[LAMP_CASCADE_COUNT * LAMP_COARSE_VECS_PER_CASCADE];
// The 16x16 Hi-Z tiles of the opaque scene depth, whether they are bound, and their count across and down:
uniform sampler2D opaqueDepthTiles;
uniform int hasOpaqueDepthTiles;
uniform ivec2 opaqueDepthTileSize;
// Whether to answer the self test with the analytic fog alone, and its rays as the offsets from the eye to their ends,
// one per column of its 64 by 1 grid:
uniform int selfTest;
uniform vec3 selfTestOffsets[64];
uniform float froxelStepRatio;
uniform float snowChebyshevReach;
uniform ivec4 litFroxelBounds;

// These must match LampFogMarch:
const float LAMP_LEAST_TRANSMITTANCE = 0.001953125;
const int LAMP_MAXIMUM_STEPS = 512;
const float LAMP_NO_CROSSING = 1.0e30;
const int LAMP_LIFT_LEVELS = 16;
const float LAMP_LEAST_SCALED_DEPTH = 1.0e-6;
const float LAMP_DEFAULT_STEP_CELLS = 2.0;
const float LAMP_COARSE_SAFE_MARGIN = 0.501;
const int FOG_DEPTH_TILE_SHIFT = 4;
const float LAMP_FROXEL_SNOW_DIRECTION_MARGIN = 1.12;
const float LAMP_FROXEL_SQRT_THREE = 1.7320508075688772;

// Stores the light marched up to the far boundary of a slice:
void lampFroxelEmit(int slice, vec3 light);

// The column being marched, its ray's unit direction, the inverse of the log of the froxel range in slices, the excess
// texel read last and its layer, the light and the largest optical depth marched so far, and the next boundary to hand
// the light to:
ivec2 lampFroxelColumn;
vec3 lampFroxelDirection;
float lampFroxelInvLogRange;
int lampFroxelCachedLayer;
vec4 lampFroxelCachedTexel;
vec3 lampFroxelLight;
float lampFroxelRunningDepth;
float lampFroxelRunningTransmittance;
float lampFroxelDepthDistance;
float lampFroxelDepthAtDistance;
int lampFroxelNextSlice;
int lampFroxelLastSlice;
float lampFroxelNextBoundary;

bool lampFroxelColumnIsLit(int column, int row) {
    return column >= litFroxelBounds.x && column <= litFroxelBounds.z
            && row >= litFroxelBounds.y && row <= litFroxelBounds.w;
}

// The lamp color of a level over 15, blended between the entries of the levels around it:
vec3 lampLiftOfLevel(float level) {
    float position = clamp(level, 0.0, 1.0) * float(LAMP_LIFT_LEVELS - 1);
    int low = min(int(floor(position)), LAMP_LIFT_LEVELS - 2);
    return mix(lampLift[low], lampLift[low + 1], position - float(low));
}

// The 64-bit XZ coarse occupancy pair for one coarse Y layer of a cascade:
uvec2 lampCoarseLayer(int cascade, int coarseY) {
    uvec4 pack = lampCoarseBits[cascade * LAMP_COARSE_VECS_PER_CASCADE + (coarseY >> 1)];
    return (coarseY & 1) == 0 ? pack.xy : pack.zw;
}

// Whether any coarse slot block in the 1 to 8 combinations of lowCoarse and highCoarse holds a lit cell:
bool lampAnyCoarseLit(int cascade, ivec3 lowCoarse, ivec3 highCoarse) {
    uint xMask = (1u << uint(lowCoarse.x)) | (1u << uint(highCoarse.x));
    uint mask0 = 0u;
    uint mask1 = 0u;
    if (lowCoarse.z < 4) {
        mask0 |= xMask << uint(lowCoarse.z << 3);
    } else {
        mask1 |= xMask << uint((lowCoarse.z - 4) << 3);
    }
    if (highCoarse.z < 4) {
        mask0 |= xMask << uint(highCoarse.z << 3);
    } else {
        mask1 |= xMask << uint((highCoarse.z - 4) << 3);
    }
    uvec2 lowLayer = lampCoarseLayer(cascade, lowCoarse.y);
    if (((lowLayer.x & mask0) | (lowLayer.y & mask1)) != 0u) {
        return true;
    }
    if (highCoarse.y != lowCoarse.y) {
        uvec2 highLayer = lampCoarseLayer(cascade, highCoarse.y);
        if (((highLayer.x & mask0) | (highLayer.y & mask1)) != 0u) {
            return true;
        }
    }
    return false;
}

// Whether the trilinear filter footprint at positionInCascade touches any lit coarse slot block:
bool lampSampleMayBeLit(int cascade, vec3 size, ivec3 intSize, ivec3 intSlotOrigin, vec3 positionInCascade,
        out vec3 inWindow, out ivec3 lowCoarse, out ivec3 highCoarse, out bool insideWindow) {
    insideWindow = positionInCascade.x >= 0.5 && positionInCascade.x <= size.x - 0.5
            && positionInCascade.y >= 0.5 && positionInCascade.y <= size.y - 0.5
            && positionInCascade.z >= 0.5 && positionInCascade.z <= size.z - 0.5;
    inWindow = clamp(positionInCascade, vec3(0.5), size - 0.5);
    ivec3 lowCell = clamp(ivec3(floor(inWindow - 0.5)), ivec3(0), intSize - 1);
    ivec3 highCell = min(lowCell + 1, intSize - 1);
    ivec3 lowSlot = intSlotOrigin + lowCell;
    lowSlot -= ivec3(greaterThanEqual(lowSlot, intSize)) * intSize;
    ivec3 highSlot = intSlotOrigin + highCell;
    highSlot -= ivec3(greaterThanEqual(highSlot, intSize)) * intSize;
    lowCoarse = lowSlot >> LAMP_COARSE_SHIFT;
    highCoarse = highSlot >> LAMP_COARSE_SHIFT;
    return lampAnyCoarseLit(cascade, lowCoarse, highCoarse);
}

// Narrows the span of a ray to the slab of one axis of a box, the ray starting at origin and moving rate cells per
// block:
void lampSlab(float origin, float rate, float low, float high, inout vec2 span) {
    if (rate != 0.0) {
        float first = (low - origin) / rate;
        float second = (high - origin) / rate;
        span.x = max(span.x, min(first, second));
        span.y = min(span.y, max(first, second));
    } else if (origin < low || origin > high) {
        span = vec2(1.0, 0.0);
    }
}

// The distances along a ray from the eye between which it lies in a box of a cascade's cells, the start above the
// end where it misses the box:
vec2 lampBoxSpan(int cascade, vec3 direction, vec3 low, vec3 high) {
    if (low.x > high.x || low.y > high.y || low.z > high.z) {
        return vec2(1.0, 0.0);
    }
    vec3 origin = lampEyeInCascade[cascade];
    vec3 rate = direction * lampCellsPerBlock[cascade];
    vec2 span = vec2(0.0, LAMP_NO_CROSSING);
    lampSlab(origin.x, rate.x, low.x, high.x, span);
    lampSlab(origin.y, rate.y, low.y, high.y, span);
    lampSlab(origin.z, rate.z, low.z, high.z, span);
    return span;
}

// The distance in blocks of a slice boundary from the eye, as FogFroxelGrid.boundaryDistance:
float fogFroxelBoundaryDistance(int boundaryIndex, int sliceCount, float rangeDistance) {
    return FOG_FROXEL_NEAR * pow(rangeDistance / FOG_FROXEL_NEAR, float(boundaryIndex) / float(sliceCount));
}

// The conservative largest distance from the eye over all pixels whose bilinear froxel lookup can read the column,
// or -1 where a tile it touches holds sky or the unprojection fails, as weather_fog_inject.fsh finds it:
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

// The distance of a boundary, exactly the range at the last one:
float lampFroxelBoundary(int boundaryIndex) {
    return boundaryIndex >= sliceCount ? rangeDistance
            : fogFroxelBoundaryDistance(boundaryIndex, sliceCount, rangeDistance);
}

// The excess of the column at a boundary, read without filtering, reusing the last fetched 4-boundary layer texel:
float lampFroxelBoundaryExcess(int boundaryIndex) {
    int layer = (boundaryIndex - 1) >> 2;
    int channel = (boundaryIndex - 1) & 3;
    if (layer != lampFroxelCachedLayer) {
        lampFroxelCachedTexel = texelFetch(excesses, ivec3(lampFroxelColumn, layer), 0);
        lampFroxelCachedLayer = layer;
    }
    return froxelChannel(lampFroxelCachedTexel, channel);
}

// The excess of the column at a distance along its ray, blended between the boundaries around it:
float lampFroxelExcess(float distance) {
    if (!(distance > 0.0) || !(lampFroxelInvLogRange > 0.0)) {
        return 0.0;
    }
    if (distance >= rangeDistance) {
        return lampFroxelBoundaryExcess(sliceCount);
    }
    float firstBoundary = min(rangeDistance, FOG_FROXEL_NEAR * froxelStepRatio);
    if (distance <= firstBoundary) {
        return (distance / firstBoundary) * lampFroxelBoundaryExcess(1);
    }
    float position = clamp(log(distance / FOG_FROXEL_NEAR) * lampFroxelInvLogRange, 1.0, float(sliceCount));
    int lowBoundary = int(floor(position));
    float frac = position - float(lowBoundary);
    if (!(frac > 0.0)) {
        return lampFroxelBoundaryExcess(lowBoundary);
    }
    float belowExcess = lampFroxelBoundaryExcess(lowBoundary);
    float aboveExcess = lampFroxelBoundaryExcess(lowBoundary + 1);
    return belowExcess + frac * (aboveExcess - belowExcess);
}

// The fog's optical depth from the eye to a distance along the column's ray, with the column's excess unless the self
// test runs:
float lampFroxelOpticalDepth(float distance) {
    float depth = fogOpticalDepth(eyeExtinction, distance, distance * lampFroxelDirection.y, heightScale);
    if (selfTest == 0) {
        depth += lampFroxelExcess(distance);
    }
    return clamp(depth, 0.0, FOG_MAXIMUM_OPTICAL_DEPTH);
}

float lampFroxelBoundaryOpticalDepth(int slice, float boundary) {
    float depth = fogOpticalDepth(eyeExtinction, boundary, boundary * lampFroxelDirection.y, heightScale);
    if (selfTest == 0) {
        depth += lampFroxelBoundaryExcess(slice);
    }
    return clamp(depth, 0.0, FOG_MAXIMUM_OPTICAL_DEPTH);
}

float lampFroxelAdvanceBoundary(int nextSlice, float previousBoundary) {
    if (nextSlice >= sliceCount) {
        return rangeDistance;
    }
    return min(rangeDistance, previousBoundary * froxelStepRatio);
}

// The light marched so far as it shows at a boundary, scaled down to the fog's opacity there where the optical depth at
// the boundary lies below the largest the march found:
vec3 lampFroxelShownLight(int slice, float boundary) {
    vec3 shown = lampFroxelLight;
    if (lampFroxelRunningDepth > LAMP_LEAST_SCALED_DEPTH && (shown.r > 0.0 || shown.g > 0.0 || shown.b > 0.0)) {
        float boundaryDepth = lampFroxelDepthDistance == boundary
                ? lampFroxelDepthAtDistance
                : lampFroxelBoundaryOpticalDepth(slice, boundary);
        if (boundaryDepth < lampFroxelRunningDepth) {
            float runningOpacity = 1.0 - lampFroxelRunningTransmittance;
            if (runningOpacity > 0.0) {
                shown *= (1.0 - exp(-boundaryDepth)) / runningOpacity;
            }
        }
    }
    return shown;
}

// Hands the light to every boundary of the march that the walk has reached:
void lampFroxelFlush(float reached) {
    if (lampFroxelNextSlice > lampFroxelLastSlice || reached < lampFroxelNextBoundary) {
        return;
    }
    bool hasLight = lampFroxelRunningDepth > LAMP_LEAST_SCALED_DEPTH
            && (lampFroxelLight.r > 0.0 || lampFroxelLight.g > 0.0 || lampFroxelLight.b > 0.0);
    if (!hasLight) {
        if (reached >= LAMP_NO_CROSSING) {
            for (int slice = lampFroxelNextSlice; slice <= lampFroxelLastSlice; slice++) {
                lampFroxelEmit(slice, lampFroxelLight);
            }
            lampFroxelNextSlice = lampFroxelLastSlice + 1;
            lampFroxelNextBoundary = rangeDistance;
            return;
        }
        while (lampFroxelNextSlice <= lampFroxelLastSlice && !(reached < lampFroxelNextBoundary)) {
            lampFroxelEmit(lampFroxelNextSlice, lampFroxelLight);
            lampFroxelNextSlice++;
            lampFroxelNextBoundary = lampFroxelAdvanceBoundary(lampFroxelNextSlice, lampFroxelNextBoundary);
        }
        return;
    }
    while (lampFroxelNextSlice <= lampFroxelLastSlice && !(reached < lampFroxelNextBoundary)) {
        lampFroxelEmit(lampFroxelNextSlice, lampFroxelShownLight(lampFroxelNextSlice, lampFroxelNextBoundary));
        lampFroxelNextSlice++;
        lampFroxelNextBoundary = lampFroxelAdvanceBoundary(lampFroxelNextSlice, lampFroxelNextBoundary);
    }
}

// Sets up the march of a column, or of a ray of the self test, from the eye with no light, and gives the distance it
// ends at: the range, or less where the opaque scene ends every ray that reads the column, and 0 for a ray without a
// direction:
float lampFroxelPrepare(int column, int row) {
    lampFroxelColumn = ivec2(column, row);
    lampFroxelCachedLayer = -1;
    lampFroxelCachedTexel = vec4(0.0);
    lampFroxelLight = vec3(0.0);
    lampFroxelRunningDepth = 0.0;
    lampFroxelRunningTransmittance = 1.0;
    lampFroxelDepthDistance = 0.0;
    lampFroxelDepthAtDistance = 0.0;
    lampFroxelInvLogRange = (selfTest == 0 && sliceCount > 0 && rangeDistance > FOG_FROXEL_NEAR)
            ? float(sliceCount) / log(rangeDistance / FOG_FROXEL_NEAR) : 0.0;
    float endDistance = rangeDistance;
    if (selfTest != 0) {
        vec3 testOffset = selfTestOffsets[column];
        float testLength = length(testOffset);
        lampFroxelDirection = testLength > 0.0 ? testOffset / testLength : vec3(0.0);
        endDistance = min(endDistance, testLength);
    } else {
        lampFroxelDirection = fogFroxelColumnDirection(column, row);
        if (snowChebyshevReach > 0.0 && length(lampFroxelDirection) > 0.0) {
            vec3 absDir = abs(lampFroxelDirection);
            float maxComp = max(absDir.x, max(absDir.y, absDir.z));
            float euclideanBound = snowChebyshevReach * LAMP_FROXEL_SQRT_THREE;
            float directionalBound = maxComp > 0.0
                    ? (snowChebyshevReach / maxComp) * LAMP_FROXEL_SNOW_DIRECTION_MARGIN : euclideanBound;
            float snowLimit = min(euclideanBound, directionalBound) * max(froxelStepRatio, 1.0);
            endDistance = min(endDistance, snowLimit);
        }
        if (hasOpaqueDepthTiles != 0) {
            float maxOpaqueDistance = fogFroxelMaxOpaqueDistance(column, row);
            if (maxOpaqueDistance >= 0.0) {
                endDistance = min(endDistance, maxOpaqueDistance);
            }
        }
    }
    return length(lampFroxelDirection) > 0.0 ? endDistance : 0.0;
}

// Marches the column's ray from marchStart to marchEnd, carrying on from the light and the largest optical depth of
// the march up to marchStart, and hands the light to the boundaries from firstSlice to lastSlice. A march from a
// boundary walks the pieces that the march from the eye walks past it, so the two give the same light:
void lampFroxelMarch(float marchStart, float marchEnd, int firstSlice, int lastSlice) {
    lampFroxelNextSlice = firstSlice;
    lampFroxelLastSlice = lastSlice;
    lampFroxelNextBoundary = firstSlice == 1
            ? (firstSlice >= sliceCount ? rangeDistance : min(rangeDistance, FOG_FROXEL_NEAR * froxelStepRatio))
            : lampFroxelBoundary(firstSlice);
    lampFroxelRunningTransmittance = exp(-lampFroxelRunningDepth);
    // The march from the eye holds the depth at the eye, and one from a boundary reads the depth where it is needed:
    lampFroxelDepthDistance = marchStart > 0.0 ? -1.0 : 0.0;
    lampFroxelDepthAtDistance = 0.0;
    if (!(marchStart < marchEnd) || lampFroxelRunningTransmittance < LAMP_LEAST_TRANSMITTANCE) {
        lampFroxelFlush(LAMP_NO_CROSSING);
        return;
    }
    vec3 direction = lampFroxelDirection;
    int steps = 0;
    float regionStart = marchStart;
    vec2 ownSpan = lampCascadeCount > 0 ? lampBoxSpan(0, direction, lampLitLow[0], lampLitHigh[0]) : vec2(1.0, 0.0);
    for (int cascade = 0; cascade < LAMP_CASCADE_COUNT; cascade++) {
        if (cascade >= lampCascadeCount || !(regionStart < marchEnd)) {
            break;
        }
        vec3 scaled = abs(direction) * lampInverseReach[cascade];
        float bandRate = max(max(scaled.x, scaled.y), scaled.z);
        float bandStart = bandRate > 0.0 ? LAMP_BAND_START / bandRate : LAMP_NO_CROSSING;
        float bandEnd = bandRate > 0.0 ? LAMP_BAND_END / bandRate : LAMP_NO_CROSSING;
        bool hasNext = cascade + 1 < lampCascadeCount;
        vec2 nextSpan = hasNext ? lampBoxSpan(cascade + 1, direction, lampLitLow[cascade + 1],
                lampLitHigh[cascade + 1]) : vec2(1.0, 0.0);
        if (ownSpan.x > ownSpan.y && nextSpan.x > nextSpan.y) {
            regionStart = max(regionStart, bandEnd);
            ownSpan = nextSpan;
            continue;
        }
        vec3 ownSize = lampCascadeSize[cascade];
        ivec3 ownIntSize = ivec3(ownSize + 0.5);
        vec3 slotOrigin = lampSlotOrigin[cascade];
        ivec3 ownIntSlotOrigin = ivec3(slotOrigin + 0.5);
        vec3 nextSize = hasNext ? lampCascadeSize[cascade + 1] : vec3(0.0);
        ivec3 nextIntSize = hasNext ? ivec3(nextSize + 0.5) : ivec3(0);
        ivec3 nextIntSlotOrigin = hasNext ? ivec3(lampSlotOrigin[cascade + 1] + 0.5) : ivec3(0);
        vec3 slotEye = slotOrigin + lampEyeInCascade[cascade];
        vec3 rate = direction * lampCellsPerBlock[cascade];
        float stepCells = lampStepCells > 0.0 ? lampStepCells : LAMP_DEFAULT_STEP_CELLS;
        vec3 ddaStep = vec3(
                rate.x != 0.0 ? stepCells / abs(rate.x) : LAMP_NO_CROSSING,
                rate.y != 0.0 ? stepCells / abs(rate.y) : LAMP_NO_CROSSING,
                rate.z != 0.0 ? stepCells / abs(rate.z) : LAMP_NO_CROSSING);
        // Part 0 is where this cascade alone holds the ray and part 1 its band, where the next one blends in:
        for (int part = 0; part < 2; part++) {
            float partStart = part == 0 ? regionStart : max(regionStart, bandStart);
            float partEnd = min(marchEnd, part == 0 ? bandStart : bandEnd);
            vec2 span = ownSpan;
            if (part == 1 && nextSpan.x <= nextSpan.y) {
                span = ownSpan.x <= ownSpan.y ? vec2(min(ownSpan.x, nextSpan.x), max(ownSpan.y, nextSpan.y))
                        : nextSpan;
            }
            float spanStart = max(partStart, span.x);
            float spanEnd = min(partEnd, span.y);
            if (!(spanStart < spanEnd)) {
                continue;
            }
            // The walk steps across world-aligned 3D cells of stepCells on all axes:
            vec3 prevCross = vec3(partStart);
            vec3 nextCross = vec3(LAMP_NO_CROSSING);
            if (rate.x > 0.0) {
                float spanPlane = floor((slotEye.x + spanStart * rate.x) / stepCells) * stepCells;
                prevCross.x = (spanPlane - slotEye.x) / rate.x;
                nextCross.x = (spanPlane + stepCells - slotEye.x) / rate.x;
            } else if (rate.x < 0.0) {
                float spanPlane = ceil((slotEye.x + spanStart * rate.x) / stepCells) * stepCells;
                prevCross.x = (spanPlane - slotEye.x) / rate.x;
                nextCross.x = (spanPlane - stepCells - slotEye.x) / rate.x;
            }
            if (rate.y > 0.0) {
                float spanPlane = floor((slotEye.y + spanStart * rate.y) / stepCells) * stepCells;
                prevCross.y = (spanPlane - slotEye.y) / rate.y;
                nextCross.y = (spanPlane + stepCells - slotEye.y) / rate.y;
            } else if (rate.y < 0.0) {
                float spanPlane = ceil((slotEye.y + spanStart * rate.y) / stepCells) * stepCells;
                prevCross.y = (spanPlane - slotEye.y) / rate.y;
                nextCross.y = (spanPlane - stepCells - slotEye.y) / rate.y;
            }
            if (rate.z > 0.0) {
                float spanPlane = floor((slotEye.z + spanStart * rate.z) / stepCells) * stepCells;
                prevCross.z = (spanPlane - slotEye.z) / rate.z;
                nextCross.z = (spanPlane + stepCells - slotEye.z) / rate.z;
            } else if (rate.z < 0.0) {
                float spanPlane = ceil((slotEye.z + spanStart * rate.z) / stepCells) * stepCells;
                prevCross.z = (spanPlane - slotEye.z) / rate.z;
                nextCross.z = (spanPlane - stepCells - slotEye.z) / rate.z;
            }
            float start = min(spanStart, max(partStart, max(prevCross.x, max(prevCross.y, prevCross.z))));
            if (rate.x != 0.0 && !(nextCross.x > start)) {
                nextCross.x += ddaStep.x;
            }
            if (rate.y != 0.0 && !(nextCross.y > start)) {
                nextCross.y += ddaStep.y;
            }
            if (rate.z != 0.0 && !(nextCross.z > start)) {
                nextCross.z += ddaStep.z;
            }
            lampFroxelFlush(start);
            // A march from a boundary that starts its walk there reads no depth, as the march from the eye does not:
            if (start != marchStart && lampFroxelDepthDistance != start) {
                float startDepth = lampFroxelOpticalDepth(start);
                if (startDepth > lampFroxelRunningDepth) {
                    lampFroxelRunningDepth = startDepth;
                    lampFroxelRunningTransmittance = exp(-lampFroxelRunningDepth);
                }
                lampFroxelDepthDistance = start;
                lampFroxelDepthAtDistance = startDepth;
            }
            if (lampFroxelRunningTransmittance < LAMP_LEAST_TRANSMITTANCE) {
                lampFroxelFlush(LAMP_NO_CROSSING);
                return;
            }
            float distance = start;
            bool walking = true;
            while (walking && steps < LAMP_MAXIMUM_STEPS) {
                steps++;
                float nextAxis = min(nextCross.x, min(nextCross.y, nextCross.z));
                float exit = min(nextAxis, partEnd);
                bool splitsSlice = lampFroxelNextSlice <= lampFroxelLastSlice && distance < lampFroxelNextBoundary
                        && lampFroxelNextBoundary < exit;
                if (splitsSlice) {
                    exit = lampFroxelNextBoundary;
                }
                float middle = 0.5 * (distance + exit);
                vec3 midPos = lampEyeInCascade[cascade] + middle * rate;
                vec3 ownInWindow;
                ivec3 lowCoarse;
                ivec3 highCoarse;
                bool insideWindow;
                bool ownLit = lampSampleMayBeLit(cascade, ownSize, ownIntSize, ownIntSlotOrigin, midPos, ownInWindow,
                        lowCoarse, highCoarse, insideWindow);
                bool mayBeLit = ownLit;
                if (part == 1 && !ownLit && hasNext) {
                    vec3 nextInWindow;
                    ivec3 nextLowCoarse;
                    ivec3 nextHighCoarse;
                    bool nextInside;
                    vec3 nextMidPos = lampEyeInCascade[cascade + 1]
                            + (middle * direction) * lampCellsPerBlock[cascade + 1];
                    mayBeLit = lampSampleMayBeLit(cascade + 1, nextSize, nextIntSize, nextIntSlotOrigin, nextMidPos,
                            nextInWindow, nextLowCoarse, nextHighCoarse, nextInside);
                }
                if (!mayBeLit) {
                    if (part == 0 && insideWindow && lowCoarse == highCoarse && (splitsSlice || exit == nextAxis)) {
                        float coarseSize = float(LAMP_COARSE_SIZE);
                        vec3 blockBase = floor((slotOrigin + midPos) / coarseSize) * coarseSize - slotOrigin;
                        vec3 target = mix(max(blockBase + LAMP_COARSE_SAFE_MARGIN, vec3(0.5)),
                                min(blockBase + (coarseSize - LAMP_COARSE_SAFE_MARGIN), ownSize - 0.5),
                                greaterThan(rate, vec3(0.0)));
                        vec3 dt = vec3(
                                rate.x != 0.0 ? (target.x - midPos.x) / rate.x : LAMP_NO_CROSSING,
                                rate.y != 0.0 ? (target.y - midPos.y) / rate.y : LAMP_NO_CROSSING,
                                rate.z != 0.0 ? (target.z - midPos.z) / rate.z : LAMP_NO_CROSSING);
                        float jumpLimit = min(middle + min(dt.x, min(dt.y, dt.z)), min(partEnd, spanEnd));
                        if (jumpLimit >= nextAxis) {
                            float skipExit = exit;
                            float lastX = nextCross.x;
                            float lastY = nextCross.y;
                            float lastZ = nextCross.z;
                            bool hitX = rate.x != 0.0 && jumpLimit >= nextCross.x;
                            bool hitY = rate.y != 0.0 && jumpLimit >= nextCross.y;
                            bool hitZ = rate.z != 0.0 && jumpLimit >= nextCross.z;
                            if (hitX) {
                                lastX = nextCross.x + floor((jumpLimit - nextCross.x) / ddaStep.x) * ddaStep.x;
                                skipExit = max(skipExit, lastX);
                            }
                            if (hitY) {
                                lastY = nextCross.y + floor((jumpLimit - nextCross.y) / ddaStep.y) * ddaStep.y;
                                skipExit = max(skipExit, lastY);
                            }
                            if (hitZ) {
                                lastZ = nextCross.z + floor((jumpLimit - nextCross.z) / ddaStep.z) * ddaStep.z;
                                skipExit = max(skipExit, lastZ);
                            }
                            skipExit = min(skipExit, partEnd);
                            if (skipExit > exit) {
                                exit = skipExit;
                                splitsSlice = false;
                                if (hitX) {
                                    nextCross.x = lastX + ddaStep.x;
                                }
                                if (hitY) {
                                    nextCross.y = lastY + ddaStep.y;
                                }
                                if (hitZ) {
                                    nextCross.z = lastZ + ddaStep.z;
                                }
                            }
                        } else if (splitsSlice && jumpLimit >= spanEnd && spanEnd > exit) {
                            exit = spanEnd;
                            splitsSlice = false;
                        }
                    }
                } else {
                    vec2 shares = lampCascadeShares(cascade,
                            (slotOrigin + ownInWindow) / ownSize);
                    if (part == 1) {
                        float weight = clamp((middle * bandRate - LAMP_BAND_START) / (LAMP_BAND_END - LAMP_BAND_START),
                                0.0, 1.0);
                        vec2 nextShares = hasNext ? lampCascadeSharesAt(cascade + 1, middle * direction)
                                : vec2(0.0, 1.0);
                        shares = mix(shares, nextShares, weight);
                    }
                    float level = lampFieldFade * lampLevelOfShares(shares);
                    if (level > 0.0) {
                        if (lampFroxelDepthDistance != distance) {
                            float startDepth = lampFroxelOpticalDepth(distance);
                            if (startDepth > lampFroxelRunningDepth) {
                                lampFroxelRunningDepth = startDepth;
                                lampFroxelRunningTransmittance = exp(-lampFroxelRunningDepth);
                            }
                            lampFroxelDepthDistance = distance;
                            lampFroxelDepthAtDistance = startDepth;
                        }
                        float exitDepth = splitsSlice
                                ? lampFroxelBoundaryOpticalDepth(lampFroxelNextSlice, exit)
                                : lampFroxelOpticalDepth(exit);
                        if (exitDepth > lampFroxelRunningDepth) {
                            float exitTransmittance = exp(-exitDepth);
                            lampFroxelLight += lampLiftOfLevel(level)
                                    * (lampFroxelRunningTransmittance - exitTransmittance);
                            lampFroxelRunningDepth = exitDepth;
                            lampFroxelRunningTransmittance = exitTransmittance;
                        }
                        lampFroxelDepthDistance = exit;
                        lampFroxelDepthAtDistance = exitDepth;
                    }
                }
                lampFroxelFlush(exit);
                if (lampFroxelRunningTransmittance < LAMP_LEAST_TRANSMITTANCE) {
                    lampFroxelFlush(LAMP_NO_CROSSING);
                    return;
                }
                if (!splitsSlice && !(exit < spanEnd)) {
                    walking = false;
                } else {
                    distance = exit;
                    if (!splitsSlice) {
                        if (nextCross.x <= exit) {
                            nextCross.x += ddaStep.x;
                        }
                        if (nextCross.y <= exit) {
                            nextCross.y += ddaStep.y;
                        }
                        if (nextCross.z <= exit) {
                            nextCross.z += ddaStep.z;
                        }
                    }
                }
            }
            // A walk that ran out of steps ends the march:
            if (walking) {
                lampFroxelFlush(LAMP_NO_CROSSING);
                return;
            }
        }
        regionStart = max(regionStart, bandEnd);
        ownSpan = nextSpan;
    }
    lampFroxelFlush(LAMP_NO_CROSSING);
}
