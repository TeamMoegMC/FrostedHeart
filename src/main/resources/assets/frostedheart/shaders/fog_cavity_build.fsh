// FHShaders prepends the version line.
// Builds the wind-direction-free flat fog cavity enclosure map on a 512 by 512 world-aligned grid (1 block per texel),
// as FogCavity.scan describes it.
// Intermediate work passes write sloped wall maxima to outSloped (RGBA32F), the distance in steps of each sloped
// maximum to outDistance (RGBA16F), and the running best lip-capped mutual-enclosure (surfaceLift, brakeLift) pair to
// outBest (RG32F) in parallel by MRT.
// Passes 0..5 scan the cardinal axes (+X, -X, +Z, -Z in RGBA) up to 32 blocks at FOG_CAVITY_ENCLOSURE_SLOPE with
// 3-texel perpendicular wall erosion in pass 0 and multi-scale lift updates on every pass.
// Passes 6..11 scan the diagonal axes (+X+Z, -X-Z, +X-Z, -X+Z in RGBA) up to 23 diagonal steps (32.5 blocks).
// Passes 12..13 run a height-matched separable bilateral Gaussian over the accumulated lifts and publish
// (cavityHeight, cavityLip) into the published RG32F cavity target.
uniform sampler2D sourceMap;
uniform sampler2D sourceDistanceMap;
uniform sampler2D sourceBestMap;
uniform isampler2D noLeavesHeights;
uniform int passIndex;
uniform int stride;
uniform ivec2 cavityMin;
uniform ivec2 farHeightsMin;
out vec4 outSloped;
out vec4 outDistance;
out vec4 outBest;

const int FOG_CAVITY_MAP_SIZE = 512;
const int FOG_CAVITY_FAR_HEIGHTS_SIZE = 1024;
const int FOG_CAVITY_FAR_HEIGHTS_MASK = 1023;
const int FOG_CAVITY_UNKNOWN_HEIGHT = -32768;
const float FOG_CAVITY_NO_HEIGHT = -32768.0;
const float FOG_CAVITY_NO_HEIGHT_THRESHOLD = -30000.0;
const float FOG_CAVITY_ENCLOSURE_SLOPE = 0.65;
const float FOG_CAVITY_DIAGONAL_STEP = 1.41421356;
const int FOG_CAVITY_CARDINAL_FINAL_PASS = 5;
const int FOG_CAVITY_DIAGONAL_FIRST_PASS = 6;
const int FOG_CAVITY_DIAGONAL_FINAL_PASS = 11;
const int FOG_CAVITY_BLUR_X_PASS = 12;
const int FOG_CAVITY_BLUR_Z_PASS = 13;
const float FOG_CAVITY_MUTUAL_RAMP = 0.75;
const int FOG_CAVITY_BLUR_RADIUS = 5;
const float FOG_CAVITY_BLUR_SIGMA = 2.2;
const float FOG_CAVITY_BLUR_HEIGHT_TOLERANCE = 2.5;
const float FOG_CAVITY_MINIMUM_LIFT = 0.0001;

float rawHeightAt(ivec2 column) {
    if (any(lessThan(column, farHeightsMin))
            || any(greaterThanEqual(column, farHeightsMin + ivec2(FOG_CAVITY_FAR_HEIGHTS_SIZE)))) {
        return FOG_CAVITY_NO_HEIGHT;
    }
    int height = texelFetch(noLeavesHeights, column & ivec2(FOG_CAVITY_FAR_HEIGHTS_MASK), 0).r;
    if (height <= FOG_CAVITY_UNKNOWN_HEIGHT) {
        return FOG_CAVITY_NO_HEIGHT;
    }
    return float(height);
}

float sampleErodedWithDrop(ivec2 wallColumn, ivec2 perpDir, float drop) {
    float center = rawHeightAt(wallColumn);
    if (!(center > FOG_CAVITY_NO_HEIGHT_THRESHOLD)) {
        return FOG_CAVITY_NO_HEIGHT;
    }
    float minusH = rawHeightAt(wallColumn - perpDir);
    float plusH = rawHeightAt(wallColumn + perpDir);
    if (!(minusH > FOG_CAVITY_NO_HEIGHT_THRESHOLD) || !(plusH > FOG_CAVITY_NO_HEIGHT_THRESHOLD)) {
        return FOG_CAVITY_NO_HEIGHT;
    }
    float eroded = min(center, min(minusH, plusH));
    float value = eroded - drop;
    return value > FOG_CAVITY_NO_HEIGHT_THRESHOLD ? value : FOG_CAVITY_NO_HEIGHT;
}

float channelOf(vec4 value, int channel) {
    return channel == 0 ? value.r : (channel == 1 ? value.g : (channel == 2 ? value.b : value.a));
}

// The sloped wall maximum (x) of one direction and its distance in steps (y), extended by the wall stride steps
// further along offset. The nearer wall wins a tie:
vec2 scanWall(ivec2 pos, ivec2 offset, int channel, float drop) {
    vec2 wall = vec2(channelOf(texelFetch(sourceMap, pos, 0), channel),
            channelOf(texelFetch(sourceDistanceMap, pos, 0), channel));
    ivec2 samplePos = pos + offset;
    if (samplePos.x >= 0 && samplePos.x < FOG_CAVITY_MAP_SIZE
            && samplePos.y >= 0 && samplePos.y < FOG_CAVITY_MAP_SIZE) {
        float neighbor = channelOf(texelFetch(sourceMap, samplePos, 0), channel);
        if (neighbor > FOG_CAVITY_NO_HEIGHT_THRESHOLD && neighbor - drop > wall.x) {
            wall = vec2(neighbor - drop,
                    channelOf(texelFetch(sourceDistanceMap, samplePos, 0), channel) + float(stride));
        }
    }
    return wall;
}

// Lip-capped mutual-enclosure (surfaceLift, brakeLift) pair for one opposing-wall axis, as FogCavity.combineAxisLifts:
vec2 combineAxisLifts(vec2 positive, vec2 negative, float stepSlope, float columnHeight) {
    if (!(columnHeight > FOG_CAVITY_NO_HEIGHT_THRESHOLD)
            || !(positive.x > FOG_CAVITY_NO_HEIGHT_THRESHOLD)
            || !(negative.x > FOG_CAVITY_NO_HEIGHT_THRESHOLD)) {
        return vec2(0.0);
    }
    float posLip = positive.x + stepSlope * positive.y;
    float negLip = negative.x + stepSlope * negative.y;
    float lowerLip = min(posLip, negLip);
    float cappedPos = lowerLip - stepSlope * positive.y;
    float cappedNeg = lowerLip - stepSlope * negative.y;
    float mutualMargin = min(cappedPos, cappedNeg) - columnHeight;
    if (!(mutualMargin > 0.0)) {
        return vec2(0.0);
    }
    float t = clamp(mutualMargin / FOG_CAVITY_MUTUAL_RAMP, 0.0, 1.0);
    float gate = t * t * (3.0 - 2.0 * t);
    float rawSurfaceLift = max(0.0, 0.5 * (cappedPos + cappedNeg) - columnHeight);
    float rawBrakeLift = max(rawSurfaceLift, lowerLip - columnHeight);
    return vec2(gate * rawSurfaceLift, gate * rawBrakeLift);
}

vec2 pickBestLifts(vec2 first, vec2 second) {
    if (second.x > first.x) {
        return second;
    }
    if (first.x > second.x) {
        return first;
    }
    return vec2(first.x, max(first.y, second.y));
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    ivec2 world = cavityMin + texel;
    float colH = rawHeightAt(world);
    if (passIndex == 0) {
        float drop = FOG_CAVITY_ENCLOSURE_SLOPE;
        float plusX = sampleErodedWithDrop(world + ivec2(1, 0), ivec2(0, 1), drop);
        float minusX = sampleErodedWithDrop(world + ivec2(-1, 0), ivec2(0, 1), drop);
        float plusZ = sampleErodedWithDrop(world + ivec2(0, 1), ivec2(1, 0), drop);
        float minusZ = sampleErodedWithDrop(world + ivec2(0, -1), ivec2(1, 0), drop);
        outSloped = vec4(plusX, minusX, plusZ, minusZ);
        outDistance = vec4(1.0);
        vec2 axisX = combineAxisLifts(vec2(plusX, 1.0), vec2(minusX, 1.0), drop, colH);
        vec2 axisZ = combineAxisLifts(vec2(plusZ, 1.0), vec2(minusZ, 1.0), drop, colH);
        outBest = vec4(pickBestLifts(axisX, axisZ), 0.0, 0.0);
        return;
    }
    if (passIndex <= FOG_CAVITY_CARDINAL_FINAL_PASS) {
        float drop = FOG_CAVITY_ENCLOSURE_SLOPE * float(stride);
        vec2 plusX = scanWall(texel, ivec2(stride, 0), 0, drop);
        vec2 minusX = scanWall(texel, ivec2(-stride, 0), 1, drop);
        vec2 plusZ = scanWall(texel, ivec2(0, stride), 2, drop);
        vec2 minusZ = scanWall(texel, ivec2(0, -stride), 3, drop);
        vec2 prevBest = texelFetch(sourceBestMap, texel, 0).rg;
        vec2 axisX = combineAxisLifts(plusX, minusX, FOG_CAVITY_ENCLOSURE_SLOPE, colH);
        vec2 axisZ = combineAxisLifts(plusZ, minusZ, FOG_CAVITY_ENCLOSURE_SLOPE, colH);
        vec2 best = pickBestLifts(prevBest, pickBestLifts(axisX, axisZ));
        outSloped = vec4(plusX.x, minusX.x, plusZ.x, minusZ.x);
        outDistance = vec4(plusX.y, minusX.y, plusZ.y, minusZ.y);
        outBest = vec4(best, 0.0, 0.0);
        return;
    }
    float diagSlope = FOG_CAVITY_ENCLOSURE_SLOPE * FOG_CAVITY_DIAGONAL_STEP;
    if (passIndex == FOG_CAVITY_DIAGONAL_FIRST_PASS) {
        float pp = sampleErodedWithDrop(world + ivec2(1, 1), ivec2(1, -1), diagSlope);
        float mm = sampleErodedWithDrop(world + ivec2(-1, -1), ivec2(1, -1), diagSlope);
        float pm = sampleErodedWithDrop(world + ivec2(1, -1), ivec2(1, 1), diagSlope);
        float mp = sampleErodedWithDrop(world + ivec2(-1, 1), ivec2(1, 1), diagSlope);
        vec2 prevBest = texelFetch(sourceBestMap, texel, 0).rg;
        vec2 axisD1 = combineAxisLifts(vec2(pp, 1.0), vec2(mm, 1.0), diagSlope, colH);
        vec2 axisD2 = combineAxisLifts(vec2(pm, 1.0), vec2(mp, 1.0), diagSlope, colH);
        vec2 best = pickBestLifts(prevBest, pickBestLifts(axisD1, axisD2));
        outSloped = vec4(pp, mm, pm, mp);
        outDistance = vec4(1.0);
        outBest = vec4(best, 0.0, 0.0);
        return;
    }
    if (passIndex <= FOG_CAVITY_DIAGONAL_FINAL_PASS) {
        float diagDrop = diagSlope * float(stride);
        vec2 pp = scanWall(texel, ivec2(stride, stride), 0, diagDrop);
        vec2 mm = scanWall(texel, ivec2(-stride, -stride), 1, diagDrop);
        vec2 pm = scanWall(texel, ivec2(stride, -stride), 2, diagDrop);
        vec2 mp = scanWall(texel, ivec2(-stride, stride), 3, diagDrop);
        vec2 prevBest = texelFetch(sourceBestMap, texel, 0).rg;
        vec2 axisD1 = combineAxisLifts(pp, mm, diagSlope, colH);
        vec2 axisD2 = combineAxisLifts(pm, mp, diagSlope, colH);
        vec2 best = pickBestLifts(prevBest, pickBestLifts(axisD1, axisD2));
        outSloped = vec4(pp.x, mm.x, pm.x, mp.x);
        outDistance = vec4(pp.y, mm.y, pm.y, mp.y);
        outBest = vec4(best, 0.0, 0.0);
        return;
    }
    if (passIndex == FOG_CAVITY_BLUR_X_PASS) {
        outSloped = vec4(0.0);
        outDistance = vec4(0.0);
        if (!(colH > FOG_CAVITY_NO_HEIGHT_THRESHOLD)) {
            outBest = vec4(0.0);
            return;
        }
        vec2 acc = vec2(0.0);
        float weightSum = 0.0;
        for (int offset = -FOG_CAVITY_BLUR_RADIUS; offset <= FOG_CAVITY_BLUR_RADIUS; offset++) {
            int sampleX = clamp(texel.x + offset, 0, FOG_CAVITY_MAP_SIZE - 1);
            float sampleH = rawHeightAt(cavityMin + ivec2(sampleX, texel.y));
            if (sampleH > FOG_CAVITY_NO_HEIGHT_THRESHOLD
                    && abs(sampleH - colH) <= FOG_CAVITY_BLUR_HEIGHT_TOLERANCE) {
                float scaled = float(offset) / FOG_CAVITY_BLUR_SIGMA;
                float weight = exp(-0.5 * scaled * scaled);
                acc += weight * texelFetch(sourceBestMap, ivec2(sampleX, texel.y), 0).rg;
                weightSum += weight;
            }
        }
        vec2 smoothed = weightSum > 0.0 ? acc / weightSum : vec2(0.0);
        outBest = vec4(smoothed, 0.0, 0.0);
        return;
    }
    vec2 published = vec2(FOG_CAVITY_NO_HEIGHT);
    if (colH > FOG_CAVITY_NO_HEIGHT_THRESHOLD) {
        vec2 acc = vec2(0.0);
        float weightSum = 0.0;
        for (int offset = -FOG_CAVITY_BLUR_RADIUS; offset <= FOG_CAVITY_BLUR_RADIUS; offset++) {
            int sampleZ = clamp(texel.y + offset, 0, FOG_CAVITY_MAP_SIZE - 1);
            float sampleH = rawHeightAt(cavityMin + ivec2(texel.x, sampleZ));
            if (sampleH > FOG_CAVITY_NO_HEIGHT_THRESHOLD
                    && abs(sampleH - colH) <= FOG_CAVITY_BLUR_HEIGHT_TOLERANCE) {
                float scaled = float(offset) / FOG_CAVITY_BLUR_SIGMA;
                float weight = exp(-0.5 * scaled * scaled);
                acc += weight * texelFetch(sourceBestMap, ivec2(texel.x, sampleZ), 0).rg;
                weightSum += weight;
            }
        }
        vec2 smoothed = weightSum > 0.0 ? acc / weightSum : vec2(0.0);
        if (smoothed.x > FOG_CAVITY_MINIMUM_LIFT) {
            published = vec2(colH + smoothed.x, colH + max(smoothed.x, smoothed.y));
        }
    }
    outSloped = vec4(published, 0.0, 0.0);
    outDistance = vec4(0.0);
    outBest = vec4(0.0);
}
