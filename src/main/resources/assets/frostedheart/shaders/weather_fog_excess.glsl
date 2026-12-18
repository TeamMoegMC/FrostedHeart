// The excess of the froxel fog at a distance along a ray, which the fog composite and the snowflakes read the same way.
// FHShaders prepends it after weather_fog.glsl.
// The excess of every boundary of the froxel grid, four boundaries to a layer, one channel each:
uniform sampler2DArray excesses;
// The columns and rows of the froxel grid, the depth slices of a ray, the range in blocks of its last boundary, and the
// pixels per side of a column:
uniform int columnCount;
uniform int rowCount;
uniform int sliceCount;
uniform float rangeDistance;
uniform int divisor;

// The distance in blocks of the first slice boundary from the eye, as FogFroxelGrid.NEAR, below which the composite
// takes no excess:
const float FOG_FROXEL_NEAR = 1.0;

// The continuous boundary index of a distance along a ray, as FogFroxelGrid.slicePosition: 0 at or below
// FOG_FROXEL_NEAR and sliceCount at or past the range.
float fogFroxelSlicePosition(float distance, int sliceCount, float rangeDistance) {
    if (!(sliceCount > 0) || isnan(distance) || isinf(distance) || !(rangeDistance > FOG_FROXEL_NEAR)) {
        return 0.0;
    }
    if (!(distance > FOG_FROXEL_NEAR)) {
        return 0.0;
    }
    if (distance >= rangeDistance) {
        return float(sliceCount);
    }
    return float(sliceCount) * log(distance / FOG_FROXEL_NEAR) / log(rangeDistance / FOG_FROXEL_NEAR);
}

// The channel of an excess texel that holds a boundary, as FogFroxelGrid.channelOf: the red, green, blue or alpha of the
// texel for the channel 0, 1, 2 or 3:
float froxelChannel(vec4 texel, int channel) {
    if (channel == 0) {
        return texel.r;
    }
    if (channel == 1) {
        return texel.g;
    }
    if (channel == 2) {
        return texel.b;
    }
    return texel.a;
}

// The excess of a boundary of the froxel grid, which is the channel (boundaryIndex - 1) % 4 of the layer
// (boundaryIndex - 1) / 4, as FogFroxelGrid.layerOf and channelOf place it. The read is filtered across the columns of
// the grid and clamped to the array. The boundary must be 1 or a later one:
float froxelBoundaryExcess(vec2 uv, int boundaryIndex) {
    int layer = (boundaryIndex - 1) / 4;
    int channel = (boundaryIndex - 1) % 4;
    vec4 texel = textureLod(excesses, vec3(uv, float(layer)), 0.0);
    return froxelChannel(texel, channel);
}

float froxelInterpolatedExcess(vec2 uv, int lowBoundary, float frac) {
    if (lowBoundary <= 0) {
        return frac * textureLod(excesses, vec3(uv, 0.0), 0.0).r;
    }
    int lowLayer = (lowBoundary - 1) >> 2;
    int lowChannel = (lowBoundary - 1) & 3;
    int highLayer = lowBoundary >> 2;
    if (lowLayer == highLayer) {
        vec4 texel = textureLod(excesses, vec3(uv, float(lowLayer)), 0.0);
        if (lowChannel == 0) {
            return texel.r + frac * (texel.g - texel.r);
        }
        if (lowChannel == 1) {
            return texel.g + frac * (texel.b - texel.g);
        }
        return texel.b + frac * (texel.a - texel.b);
    }
    float belowExcess = textureLod(excesses, vec3(uv, float(lowLayer)), 0.0).a;
    float aboveExcess = textureLod(excesses, vec3(uv, float(highLayer)), 0.0).r;
    return belowExcess + frac * (aboveExcess - belowExcess);
}

// The share of the distance from the eye to the first slice boundary, clamped to [0, 1]:
float froxelNearEyeShare(float distance) {
    if (!(distance > 0.0) || !(sliceCount > 0) || isnan(distance) || isinf(distance)
            || !(rangeDistance > FOG_FROXEL_NEAR)) {
        return 0.0;
    }
    float firstBoundary = FOG_FROXEL_NEAR * pow(rangeDistance / FOG_FROXEL_NEAR, 1.0 / float(sliceCount));
    return min(distance / firstBoundary, 1.0);
}

// The excess of the walked optical depth over the analytic height fog at a distance along a ray, as
// FogFroxelGrid.excessAtDistance: 0 at or below 0, ramped linearly to boundary 1 before boundary 1, the last boundary
// at or past the range, and else the linear blend in slice position between the boundaries that surround the distance.
// The read takes the columns of the grid bilinearly at uv:
float froxelExcessAtDistance(float distance, vec2 uv) {
    if (!(distance > 0.0) || !(sliceCount > 0) || isnan(distance) || isinf(distance)
            || !(rangeDistance > FOG_FROXEL_NEAR)) {
        return 0.0;
    }
    if (distance >= rangeDistance) {
        return froxelBoundaryExcess(uv, sliceCount);
    }
    float position = min(float(sliceCount), fogFroxelSlicePosition(distance, sliceCount, rangeDistance));
    if (position < 1.0) {
        return froxelNearEyeShare(distance) * textureLod(excesses, vec3(uv, 0.0), 0.0).r;
    }
    int lowBoundary = int(floor(position));
    if (!(position > float(lowBoundary))) {
        return froxelBoundaryExcess(uv, lowBoundary);
    }
    return froxelInterpolatedExcess(uv, lowBoundary, position - float(lowBoundary));
}

#ifdef LAMP_FROXEL_INSCATTER
// The lamp light that the fog scatters toward the eye along each column's ray up to each slice boundary, one layer per
// boundary from boundary 1, which LampFogPass marches. hasLampFroxels is 0 in frames without it. lampLiftMax is the
// brightest lamp color a level gives the fog, which bounds the light the fog in front of a point can add.
uniform sampler2DArray lampFroxels;
uniform int hasLampFroxels;
uniform vec3 lampLiftMax;
uniform ivec4 lampFroxelBounds;
uniform int lampFroxelActiveSlices;

// The lamp light marched up to a boundary, read across the columns of the grid at uv:
vec3 froxelBoundaryLamp(vec2 uv, int boundaryIndex) {
    int clampedBoundary = lampFroxelActiveSlices > 0 ? min(boundaryIndex, lampFroxelActiveSlices) : boundaryIndex;
    return textureLod(lampFroxels, vec3(uv, float(clampedBoundary - 1)), 0.0).rgb;
}

// The excess of froxelExcessAtDistance, and the lamp light that the fog adds in front of a point at the distance,
// blended between the boundaries around it as the excess is, and ramped linearly toward 0 at the eye before the first
// boundary. LampFogMarch.froxelLampAtDistance is the Java twin of the lamp light.
void froxelExcessAndLampAtDistance(float distance, vec2 uv, out float outExcess, out vec3 outLamp) {
    outExcess = 0.0;
    outLamp = vec3(0.0);
    if (!(distance > 0.0) || !(sliceCount > 0) || isnan(distance) || isinf(distance)
            || !(rangeDistance > FOG_FROXEL_NEAR)) {
        return;
    }
    bool readLamp = hasLampFroxels != 0 && lampFroxelActiveSlices > 0;
    if (readLamp) {
        vec2 froxelPos = uv * vec2(columnCount, rowCount) - vec2(0.5);
        ivec2 lowCol = ivec2(floor(froxelPos));
        if (lowCol.x + 1 < lampFroxelBounds.x || lowCol.x > lampFroxelBounds.z
                || lowCol.y + 1 < lampFroxelBounds.y || lowCol.y > lampFroxelBounds.w) {
            readLamp = false;
        }
    }
    if (distance >= rangeDistance) {
        outExcess = froxelBoundaryExcess(uv, sliceCount);
        if (readLamp) {
            outLamp = froxelBoundaryLamp(uv, sliceCount);
        }
        return;
    }
    float position = min(float(sliceCount), fogFroxelSlicePosition(distance, sliceCount, rangeDistance));
    if (position < 1.0) {
        float share = froxelNearEyeShare(distance);
        outExcess = share * textureLod(excesses, vec3(uv, 0.0), 0.0).r;
        if (readLamp) {
            outLamp = share * froxelBoundaryLamp(uv, 1);
        }
        return;
    }
    int lowBoundary = int(floor(position));
    if (!(position > float(lowBoundary))) {
        outExcess = froxelBoundaryExcess(uv, lowBoundary);
        if (readLamp) {
            outLamp = froxelBoundaryLamp(uv, lowBoundary);
        }
        return;
    }
    float frac = position - float(lowBoundary);
    outExcess = froxelInterpolatedExcess(uv, lowBoundary, frac);
    if (readLamp) {
        if (lowBoundary >= lampFroxelActiveSlices) {
            outLamp = froxelBoundaryLamp(uv, lampFroxelActiveSlices);
        } else {
            vec3 belowLamp = froxelBoundaryLamp(uv, lowBoundary);
            vec3 aboveLamp = froxelBoundaryLamp(uv, lowBoundary + 1);
            outLamp = belowLamp + frac * (aboveLamp - belowLamp);
        }
    }
}
#endif
