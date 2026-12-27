// FHShaders prepends the version line.
// Builds the wind-aligned snowfall lee map into an RG32F 1024 by 1024 published target via RGBA32F work targets, as
// SnowLee.scan describes it.
// Pass 0 resamples the no-leaves far heights H, soft-capped relief softCap(H - S), and steep bluff wake at t = 1 upwind
// into RGB. Passes 1 to 7 run the doubling max-plus scan along x on all three channels without wrapping across the map
// edge. Pass 8 finishes the scan with stride 128, applies the 3-texel across-wind minimum to all three channels, writes
// the combined lee surface h = min(raw, max(S + rel, bluff)) to R, and writes the terrain-following slope
// clamp(w . grad S, -1, 1) to G. Pass 9 completes the 3-texel morphological opening with a 3-texel across-wind max and
// applies an across-wind Gaussian filter into the published RG32F target.
uniform sampler2D sourceMap;
uniform isampler2D noLeavesHeights;
uniform sampler2D smoothHeights;
uniform int passIndex;
uniform int stride;
uniform ivec2 leeAnchor;
uniform ivec2 farHeightsMin;
uniform ivec2 smoothMin;
uniform vec2 leeWindDirection;
uniform float leeSlope;
out vec4 fragColor;

const int SNOW_LEE_MAP_SIZE = 1024;
const float SNOW_LEE_HALF_SIZE = 512.0;
const int SNOW_LEE_FAR_HEIGHTS_SIZE = 1024;
const int SNOW_LEE_FAR_HEIGHTS_MASK = 1023;
const int SNOW_LEE_UNKNOWN_HEIGHT = -32768;
const float SNOW_LEE_NO_HEIGHT = -32768.0;
const float SNOW_LEE_NO_HEIGHT_THRESHOLD = -30000.0;
const float SNOW_LEE_SAMPLE_OFFSET = 0.25;
const int SNOW_SMOOTH_SCALE = 2;
const int SNOW_SMOOTH_SIZE = 512;
const float SNOW_SMOOTH_GRADIENT_STEP = 2.0;
const float SNOW_LEE_RELIEF_CAP_KNEE = 10.0;
const float SNOW_LEE_RELIEF_CAP_TAIL = 4.0;
const float SNOW_LEE_BLUFF_WAKE_SLOPE = 1.5;
const int SNOW_LEE_ACROSS_SMOOTH_RADIUS = 4;
const float SNOW_LEE_ACROSS_SMOOTH_SIGMA = 1.8;
const int SNOW_LEE_SCAN_PASSES = 8;
const int SNOW_LEE_SMOOTH_ACROSS_PASS = 9;

float softCapRelief(float relief) {
    if (!(relief > SNOW_LEE_RELIEF_CAP_KNEE)) {
        return relief;
    }
    return SNOW_LEE_RELIEF_CAP_KNEE + SNOW_LEE_RELIEF_CAP_TAIL
            * (1.0 - exp(-(relief - SNOW_LEE_RELIEF_CAP_KNEE) / SNOW_LEE_RELIEF_CAP_TAIL));
}

float sampleNoLeavesHeight(float u, float s) {
    float dx = u * leeWindDirection.x - s * leeWindDirection.y;
    float dz = u * leeWindDirection.y + s * leeWindDirection.x;
    ivec2 column = leeAnchor + ivec2(floor(dx), floor(dz));
    if (any(lessThan(column, farHeightsMin))
            || any(greaterThanEqual(column, farHeightsMin + ivec2(SNOW_LEE_FAR_HEIGHTS_SIZE)))) {
        return SNOW_LEE_NO_HEIGHT;
    }
    int height = texelFetch(noLeavesHeights, column & ivec2(SNOW_LEE_FAR_HEIGHTS_MASK), 0).r;
    if (height <= SNOW_LEE_UNKNOWN_HEIGHT) {
        return SNOW_LEE_NO_HEIGHT;
    }
    return float(height);
}

// Valid-only bilinear sample of S at an offset in blocks from smoothMin, matching SnowLee.sampleSmoothBilinear:
float sampleSmoothHeightFromMin(vec2 fromSmoothMin) {
    float windowSpan = float(SNOW_SMOOTH_SIZE * SNOW_SMOOTH_SCALE);
    if (fromSmoothMin.x < 0.0 || fromSmoothMin.x >= windowSpan
            || fromSmoothMin.y < 0.0 || fromSmoothMin.y >= windowSpan) {
        return SNOW_LEE_NO_HEIGHT;
    }
    vec2 f = fromSmoothMin / float(SNOW_SMOOTH_SCALE) - vec2(0.5);
    ivec2 base = ivec2(floor(f));
    vec2 frac = clamp(f - vec2(base), 0.0, 1.0);
    int cx0 = clamp(base.x, 0, SNOW_SMOOTH_SIZE - 1);
    int cz0 = clamp(base.y, 0, SNOW_SMOOTH_SIZE - 1);
    int cx1 = clamp(base.x + 1, 0, SNOW_SMOOTH_SIZE - 1);
    int cz1 = clamp(base.y + 1, 0, SNOW_SMOOTH_SIZE - 1);
    float s00 = texelFetch(smoothHeights, ivec2(cx0, cz0), 0).r;
    float s10 = texelFetch(smoothHeights, ivec2(cx1, cz0), 0).r;
    float s01 = texelFetch(smoothHeights, ivec2(cx0, cz1), 0).r;
    float s11 = texelFetch(smoothHeights, ivec2(cx1, cz1), 0).r;
    float w00 = (1.0 - frac.x) * (1.0 - frac.y);
    float w10 = frac.x * (1.0 - frac.y);
    float w01 = (1.0 - frac.x) * frac.y;
    float w11 = frac.x * frac.y;
    float sum = 0.0;
    float weightSum = 0.0;
    if (s00 > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
        sum += s00 * w00;
        weightSum += w00;
    }
    if (s10 > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
        sum += s10 * w10;
        weightSum += w10;
    }
    if (s01 > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
        sum += s01 * w01;
        weightSum += w01;
    }
    if (s11 > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
        sum += s11 * w11;
        weightSum += w11;
    }
    return weightSum > 0.0 ? sum / weightSum : SNOW_LEE_NO_HEIGHT;
}

float sampleSmoothWind(float u, float s) {
    float dx = u * leeWindDirection.x - s * leeWindDirection.y;
    float dz = u * leeWindDirection.y + s * leeWindDirection.x;
    vec2 fromSmoothMin = vec2(leeAnchor - smoothMin) + vec2(dx, dz);
    return sampleSmoothHeightFromMin(fromSmoothMin);
}

vec3 scanTexel(ivec2 pos) {
    vec3 value = texelFetch(sourceMap, pos, 0).rgb;
    if (pos.x >= stride) {
        vec3 upwind = texelFetch(sourceMap, ivec2(pos.x - stride, pos.y), 0).rgb;
        float drop = leeSlope * float(stride);
        float bluffDrop = max(leeSlope, SNOW_LEE_BLUFF_WAKE_SLOPE) * float(stride);
        if (upwind.x > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
            value.x = max(value.x, upwind.x - drop);
        }
        if (upwind.y > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
            value.y = max(value.y, upwind.y - drop);
        }
        if (upwind.z > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
            value.z = max(value.z, upwind.z - bluffDrop);
        }
    }
    return value;
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    if (passIndex == 0) {
        float u = float(texel.x) - SNOW_LEE_HALF_SIZE + 0.5;
        float s = float(texel.y) - SNOW_LEE_HALF_SIZE + 0.5;
        float upwindU = u - 1.0;
        float height = max(sampleNoLeavesHeight(upwindU - SNOW_LEE_SAMPLE_OFFSET, s),
                sampleNoLeavesHeight(upwindU + SNOW_LEE_SAMPLE_OFFSET, s));
        if (height > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
            float rawValue = height - leeSlope;
            float smoothUpwind = sampleSmoothWind(upwindU, s);
            float relValue = smoothUpwind > SNOW_LEE_NO_HEIGHT_THRESHOLD
                    ? softCapRelief(height - smoothUpwind) - leeSlope : SNOW_LEE_NO_HEIGHT;
            float bluffSlope = max(leeSlope, SNOW_LEE_BLUFF_WAKE_SLOPE);
            float bluffValue = height - bluffSlope;
            fragColor = vec4(rawValue, relValue, bluffValue, 0.0);
        } else {
            fragColor = vec4(SNOW_LEE_NO_HEIGHT, SNOW_LEE_NO_HEIGHT, SNOW_LEE_NO_HEIGHT, 0.0);
        }
        return;
    }
    if (passIndex < SNOW_LEE_SCAN_PASSES) {
        fragColor = vec4(scanTexel(texel), 0.0);
        return;
    }
    if (passIndex == SNOW_LEE_SCAN_PASSES) {
        vec3 scanned = scanTexel(texel);
        vec3 minus = scanTexel(ivec2(texel.x, max(texel.y - 1, 0)));
        vec3 plus = scanTexel(ivec2(texel.x, min(texel.y + 1, SNOW_LEE_MAP_SIZE - 1)));
        vec3 eroded = min(scanned, min(minus, plus));
        float u = float(texel.x) - SNOW_LEE_HALF_SIZE + 0.5;
        float s = float(texel.y) - SNOW_LEE_HALF_SIZE + 0.5;
        float smoothHere = sampleSmoothWind(u, s);
        float leeHeight;
        if (!(eroded.x > SNOW_LEE_NO_HEIGHT_THRESHOLD)) {
            leeHeight = SNOW_LEE_NO_HEIGHT;
        } else if (eroded.y > SNOW_LEE_NO_HEIGHT_THRESHOLD && smoothHere > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
            float wake = smoothHere + eroded.y;
            if (eroded.z > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
                wake = max(wake, eroded.z);
            }
            leeHeight = min(eroded.x, wake);
        } else {
            leeHeight = eroded.x;
        }
        float smoothForward = sampleSmoothWind(u + SNOW_SMOOTH_GRADIENT_STEP, s);
        float smoothBackward = sampleSmoothWind(u - SNOW_SMOOTH_GRADIENT_STEP, s);
        float terrainSlope = 0.0;
        if (smoothForward > SNOW_LEE_NO_HEIGHT_THRESHOLD && smoothBackward > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
            terrainSlope = clamp((smoothForward - smoothBackward) / (2.0 * SNOW_SMOOTH_GRADIENT_STEP), -1.0, 1.0);
        }
        fragColor = vec4(leeHeight, terrainSlope, 0.0, 0.0);
        return;
    }
    float centerSlope = texelFetch(sourceMap, texel, 0).g;
    float h[2 * SNOW_LEE_ACROSS_SMOOTH_RADIUS + 3];
    int centerIdx = SNOW_LEE_ACROSS_SMOOTH_RADIUS + 1;
    for (int k = 0; k < 2 * SNOW_LEE_ACROSS_SMOOTH_RADIUS + 3; k++) {
        int sampleY = clamp(texel.y + k - centerIdx, 0, SNOW_LEE_MAP_SIZE - 1);
        h[k] = texelFetch(sourceMap, ivec2(texel.x, sampleY), 0).r;
    }
    float centerDilated = max(h[centerIdx - 1], max(h[centerIdx], h[centerIdx + 1]));
    if (!(centerDilated > SNOW_LEE_NO_HEIGHT_THRESHOLD)) {
        fragColor = vec4(SNOW_LEE_NO_HEIGHT, centerSlope, 0.0, 0.0);
        return;
    }
    float acc = 0.0;
    float weightSum = 0.0;
    for (int offset = -SNOW_LEE_ACROSS_SMOOTH_RADIUS; offset <= SNOW_LEE_ACROSS_SMOOTH_RADIUS; offset++) {
        int idx = offset + centerIdx;
        float dilated = max(h[idx - 1], max(h[idx], h[idx + 1]));
        if (dilated > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
            float scaled = float(offset) / SNOW_LEE_ACROSS_SMOOTH_SIGMA;
            float weight = exp(-0.5 * scaled * scaled);
            acc += weight * dilated;
            weightSum += weight;
        }
    }
    float smoothed = weightSum > 0.0 ? acc / weightSum : SNOW_LEE_NO_HEIGHT;
    fragColor = vec4(smoothed, centerSlope, 0.0, 0.0);
}
