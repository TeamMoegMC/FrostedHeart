// FHShaders prepends the version line, snow_flakes.glsl and snow_lee.glsl.
// Motion pass for near snowflakes: advances every flake's position, velocity, crystal category, block collision and
// splat into the ping-pong state, splat and velocity targets.
// A flake's state holds its position in the periodic box in xyz and the angle of its flutter circle in w, raised by
// SNOW_STOPPED_PHASE while stopped. Its splat holds the last hit point relative to the fixed splat origin block and in
// w its face times SNOW_SPLAT_FACE_STRIDE plus age in seconds, or -1 when absent. Its velocity target holds its center
// velocity in blocks per second in xyz and its crystal category ordinal in w.
uniform sampler2D previousState;
uniform sampler2D previousVelocity;
uniform sampler3D turbulenceField;
uniform sampler2D previousSplats;
// Whether to place every flake from its hashes instead of advancing it:
uniform int fillState;
uniform float stepSeconds;
// The horizontal flake drift velocity along x and z, and the storm-blended base fall speed before crystal-type ratios:
uniform vec2 windVelocity;
uniform float baseFallSpeed;
// Scales each crystal type's aerodynamic response time tau = V / g; 0 turns inertia off:
uniform float inertiaScale;
// Turbulence RMS speed in blocks per second (0 turns turbulence off), tile scale >= 1, and wrapped eye UVs for both
// periodic turbulence reads:
uniform float turbulenceStrength;
uniform float turbulenceScale;
uniform vec3 turbEyeUv1;
uniform vec3 turbEyeUv2;
// The side of the periodic box and the mean radius of the flutter circles in blocks:
uniform float boxSide;
uniform float flutterRadius;
// The camera's position modulo the box's side at the last update and now, its motion since the last update, and its
// position relative to the fixed splat origin block:
uniform vec3 previousCameraInBox;
uniform vec3 cameraInBox;
uniform vec3 cameraStep;
uniform vec3 cameraFromSplatOrigin;
// Whether flakes collide, the ids of SnowShapeVolume, and the rows of SnowShapes in tiles as SnowShapeTextures:
uniform int collides;
uniform usampler3D shapeVolume;
uniform usampler2D shapeRows;
// The camera's block, the camera's place inside it, and the lowest corner of the shape volume from the camera's block:
uniform ivec3 cameraBlock;
uniform vec3 cameraFraction;
uniform ivec3 volumeCorner;
// The share of leaf blocks that a flake passes through, the seconds a splat shows, and the update counter for box
// re-entry reseeding:
uniform float leafPorosity;
uniform float splatSeconds;
uniform int frameCounter;
// Crystal mix weights for entry category choice, and per-category fall speed ratio and response time tau at inertia 1:
uniform float crystalWeights[SNOW_CATEGORY_COUNT];
uniform float typeFallShares[SNOW_CATEGORY_COUNT];
uniform float typeResponseSeconds[SNOW_CATEGORY_COUNT];
// First flake index allocated to blowing grains (SNOW_CAPACITY when none), exponential blowing layer scale height in
// blocks, and whether noLeavesHeights is bound for local ground height lookups:
uniform int blowingGrainStart;
uniform float blowingHeightScale;
uniform int hasNoLeavesHeights;

out vec4 nextState;
out vec4 nextSplat;
out vec4 nextVelocity;

// The cells per axis of the shape volume and the layout of its ids, as SnowShapeVolume.SIZE and SnowShapes:
const int SNOW_VOLUME_SIZE = 64;
const uint SNOW_SHAPE_MASK = 0x3FFFu;
const uint SNOW_LEAVES_FLAG = 0x4000u;
const uint SNOW_FLUID_FLAG = 0x8000u;
const uint SNOW_EMPTY_SHAPE = 0u;
const uint SNOW_FULL_SHAPE = 1u;
// The tiles across the rows texture, as SnowShapeTextures.SHAPES_PER_ROW:
const uint SNOW_SHAPES_PER_ROW = 64u;
// The longest move between two collision tests, the most tests of one frame, and the halvings that narrow a hit, as
// SnowFlakes:
const float SNOW_SUBSTEP_BLOCKS = 0.25;
const int SNOW_MOST_SUBSTEPS = 16;
const int SNOW_HIT_REFINEMENTS = 4;
const int SNOW_REENTRY_RIS_CANDIDATES = 8;

// A number from 0 to just below 1 for a flake and a block, below leafPorosity when the flake passes the block's leaves,
// as SnowFlakes.leafPassUnit:
float snowLeafPassUnit(uint flake, ivec3 block) {
    uint blockKey = snowHash(uint(block.x) * 73856093u ^ uint(block.y) * 19349663u ^ uint(block.z) * 83492791u);
    return float(snowHash((flake * 16u + SNOW_SALT_LEAVES) ^ blockKey) >> 8) * (1.0 / 16777216.0);
}

// The id of the shape that a point given from the camera lies in, or 0 when the flake passes the point, as
// SnowFlakes.hitIdAt:
uint snowHitId(vec3 point, uint flake) {
    vec3 local = cameraFraction + point;
    vec3 blockFloor = floor(local);
    ivec3 relativeBlock = ivec3(blockFloor);
    if (any(lessThan(relativeBlock, volumeCorner))
            || any(greaterThanEqual(relativeBlock, volumeCorner + ivec3(SNOW_VOLUME_SIZE)))) {
        return 0u;
    }
    ivec3 block = cameraBlock + relativeBlock;
    uint id = texelFetch(shapeVolume, block & ivec3(SNOW_VOLUME_SIZE - 1), 0).r;
    uint shape = id & SNOW_SHAPE_MASK;
    if (shape == SNOW_EMPTY_SHAPE) {
        return 0u;
    }
    if ((id & SNOW_LEAVES_FLAG) != 0u && snowLeafPassUnit(flake, block) < leafPorosity) {
        return 0u;
    }
    if (shape != SNOW_FULL_SHAPE) {
        ivec3 voxel = min(ivec3((local - blockFloor) * 16.0), ivec3(15));
        ivec2 texel = ivec2(int(shape % SNOW_SHAPES_PER_ROW) * 16 + voxel.z, int(shape / SNOW_SHAPES_PER_ROW) * 16
                + voxel.y);
        uint row = texelFetch(shapeRows, texel, 0).r;
        if (((row >> uint(voxel.x)) & 1u) == 0u) {
            return 0u;
        }
    }
    return id;
}

// Narrows a hit between a point the flake passes and a point inside a shape, and returns the face of the shape that the
// flake enters, numbered as Direction.get3DDataValue, with the point on that face in hitPoint, as SnowFlakes.hitFace:
int snowHitFace(vec3 passed, vec3 inside, uint flake, out vec3 hitPoint) {
    for (int refinement = 0; refinement < SNOW_HIT_REFINEMENTS; refinement++) {
        vec3 middle = 0.5 * (passed + inside);
        if (snowHitId(middle, flake) != 0u) {
            inside = middle;
        } else {
            passed = middle;
        }
    }
    vec3 direction = inside - passed;
    ivec3 passedVoxel = ivec3(floor((cameraFraction + passed) * 16.0));
    ivec3 insideVoxel = ivec3(floor((cameraFraction + inside) * 16.0));
    // The axis along which the flake crossed into another voxel, the one it moved along most when several:
    vec3 reach = abs(direction) * vec3(notEqual(passedVoxel, insideVoxel));
    if (!(max(reach.x, max(reach.y, reach.z)) > 0.0)) {
        reach = abs(direction);
    }
    int axis = reach.x >= reach.y && reach.x >= reach.z ? 0 : (reach.y >= reach.z ? 1 : 2);
    hitPoint = inside;
    hitPoint[axis] = float(max(passedVoxel[axis], insideVoxel[axis])) / 16.0 - cameraFraction[axis];
    if (axis == 0) {
        return direction.x > 0.0 ? 4 : 5;
    }
    if (axis == 1) {
        return direction.y > 0.0 ? 0 : 1;
    }
    return direction.z > 0.0 ? 2 : 3;
}

// Exact (1 - exp(-x)) / x with a five-term Taylor series for small x, as SnowFlakes.dragPhi1:
float snowDragPhi1(float ratio) {
    if (!(ratio > 0.0)) {
        return 1.0;
    }
    if (ratio < 0.05) {
        return 1.0 - ratio * (0.5 - ratio * (1.0 / 6.0 - ratio * (1.0 / 24.0 - ratio * (1.0 / 120.0))));
    }
    return (1.0 - exp(-ratio)) / ratio;
}

// Exact exponential drag integration toward target velocity, as SnowFlakes.dragStep:
void snowDragStep(vec3 velocity, vec3 targetVelocity, float dt, float tau, out vec3 nextVel, out vec3 displacement) {
    if (!(tau > 0.0)) {
        nextVel = targetVelocity;
        displacement = targetVelocity * dt;
        return;
    }
    float ratio = dt / tau;
    float decay = exp(-ratio);
    float phi1 = snowDragPhi1(ratio);
    vec3 delta = velocity - targetVelocity;
    nextVel = targetVelocity + delta * decay;
    displacement = (targetVelocity + delta * phi1) * dt;
}

// Expected inward flux across a box face with turbulence RMS step, as SnowFlakes.inflowFlux:
float snowInflowFlux(float meanInwardStep, float turbStep) {
    if (!(turbStep > 0.0)) {
        return max(0.0, meanInwardStep);
    }
    return 0.5 * (meanInwardStep + sqrt(meanInwardStep * meanInwardStep
            + SNOW_INFLOW_TURBULENCE_FACTOR * turbStep * turbStep));
}

// Exact rational proper rotation R in SO(3) (columns listed, matching SnowTurbulence.ROTATION_*) for the secondary
// turbulence read so it never aligns with the primary tile axes:
const mat3 SNOW_TURB_ROTATION = mat3(
        vec3(4.0 / 9.0, 8.0 / 9.0, 1.0 / 9.0),
        vec3(-4.0 / 9.0, 1.0 / 9.0, 8.0 / 9.0),
        vec3(7.0 / 9.0, -4.0 / 9.0, 4.0 / 9.0));

// Two-scale divergence-free turbulent air velocity in blocks per second at a flake offset from the camera, matching
// SnowTurbulence.sampleTwoScale:
vec3 snowTurbulenceAt(vec3 offsetFromCamera) {
    if (!(turbulenceStrength > 0.0)) {
        return vec3(0.0);
    }
    vec3 uv1 = turbEyeUv1 + offsetFromCamera / (SNOW_TURB_PRIMARY_TILE * turbulenceScale);
    vec3 u1 = texture(turbulenceField, uv1).xyz;
    vec3 rotated = SNOW_TURB_ROTATION * offsetFromCamera;
    vec3 uv2 = turbEyeUv2 + rotated / (SNOW_TURB_SECONDARY_TILE * turbulenceScale);
    vec3 u2 = texture(turbulenceField, uv2).xyz * SNOW_TURB_ROTATION;
    return (u1 * SNOW_TURB_PRIMARY_WEIGHT + u2 * SNOW_TURB_SECONDARY_WEIGHT) * turbulenceStrength;
}

// World-locked, divergence-free boundary-layer turbulence velocity for blowing snow grains: horizontally repeated by
// an exact integer factor and vertically squashed by alpha (u_y = alpha * v_y(x, y / alpha, z)) so div(u) stays
// identically zero across all 3 axes, matching SnowTurbulence.sampleTwoScaleBlowing:
vec3 snowBlowingTurbulenceAt(vec3 offsetFromCamera, float cameraWorldY) {
    if (!(turbulenceStrength > 0.0)) {
        return vec3(0.0);
    }
    float repeat = SNOW_BLOWING_TURBULENCE_HORIZONTAL_REPEAT;
    float verticalAspect = snowBlowingTurbulenceVerticalAspect(blowingHeightScale);
    float worldY = cameraWorldY + offsetFromCamera.y;
    vec3 stretchedOffset = vec3(offsetFromCamera.x, offsetFromCamera.y + (1.0 / verticalAspect - 1.0) * worldY,
            offsetFromCamera.z);
    vec3 uv1 = repeat * turbEyeUv1 + (repeat * stretchedOffset) / (SNOW_TURB_PRIMARY_TILE * turbulenceScale);
    vec3 u1 = texture(turbulenceField, uv1).xyz;
    vec3 rotated = SNOW_TURB_ROTATION * stretchedOffset;
    vec3 uv2 = repeat * turbEyeUv2 + (repeat * rotated) / (SNOW_TURB_SECONDARY_TILE * turbulenceScale);
    vec3 u2 = texture(turbulenceField, uv2).xyz * SNOW_TURB_ROTATION;
    vec3 velocity = (u1 * SNOW_TURB_PRIMARY_WEIGHT + u2 * SNOW_TURB_SECONDARY_WEIGHT) * turbulenceStrength;
    velocity.y *= verticalAspect;
    return velocity;
}

// Target air-plus-fall velocity and local flutter circle radius at a flake center offset from the camera:
vec3 snowTargetVelocity(vec3 offsetFromCamera, float ownFall, float cameraWorldY, float windSpeed, float radiusShare,
        out float outCircleRadius) {
    outCircleRadius = flutterRadius * radiusShare;
    float flakeWorldY = cameraWorldY + offsetFromCamera.y;
    float flakeColumn = (hasLeeMap != 0 || hasCavityMap != 0)
            ? snowLeeColumnHeight(offsetFromCamera, cameraBlock, cameraFraction) : SNOW_LEE_NO_HEIGHT;
    float windScale = 1.0;
    float sinkVelocity = 0.0;
    if (hasCavityMap != 0) {
        vec2 flakeCavity = snowCavitySampleAt(offsetFromCamera, cameraBlock, cameraFraction);
        float flakeBrakeHeight = snowCavityBrakeHeight(flakeCavity.x, flakeCavity.y, flakeColumn);
        float flakeOpen = snowBrakeOpenFactorAt(flakeWorldY, flakeBrakeHeight);
        windScale = snowCavityWindScale(flakeOpen);
        outCircleRadius = snowCavityCircleRadius(flutterRadius, flakeOpen, radiusShare);
        sinkVelocity = snowCavitySinkVelocity(offsetFromCamera, cameraBlock, cameraFraction, flakeBrakeHeight,
                windScale, windVelocity) + snowCavityDowndraftVelocity(windSpeed, windScale);
    }
    vec2 flakeWind = windVelocity * windScale;
    float verticalVelocity = -ownFall;
    if (hasLeeMap != 0) {
        vec2 leeSample = snowLeeSampleAt(offsetFromCamera);
        float flakeSmooth = snowSmoothHeightAt(offsetFromCamera);
        verticalVelocity = snowLeeVerticalVelocityAt(flakeWorldY, leeSample.x, flakeColumn, flakeSmooth,
                leeSample.y, ownFall, windSpeed * windScale, leeFallSpeed * windScale);
    }
    verticalVelocity += sinkVelocity;
    vec3 velocity = vec3(flakeWind.x, verticalVelocity, flakeWind.y);
    if (turbulenceStrength > 0.0) {
        velocity += snowTurbulenceAt(offsetFromCamera) * windScale;
    }
    return velocity;
}

// Exact integral of (windStep * s(y) - cameraStep) over [a, b] inside the smoothstep braking ramp, as
// SnowLee.sideRampIntegral:
float snowSideRampIntegral(float a, float b, float windStep, float cameraStep, float brakeHeight, float brakeLength) {
    float span = b - a;
    if (!(span > 0.0) || !(brakeLength > 0.0)) {
        return 0.0;
    }
    float rampStart = brakeHeight - brakeLength;
    float ta = clamp((a - rampStart) / brakeLength, 0.0, 1.0);
    float tb = clamp((b - rampStart) / brakeLength, 0.0, 1.0);
    float polyA = ta * ta * ta * (1.0 - 0.5 * ta);
    float polyB = tb * tb * tb * (1.0 - 0.5 * tb);
    return (windStep * SNOW_CAVITY_WIND_FLOOR - cameraStep) * span
            + windStep * (1.0 - SNOW_CAVITY_WIND_FLOOR) * brakeLength * (polyB - polyA);
}

// Root in (yBot, yTop) where windStep * s(y) - cameraStep crosses 0, or yTop when sign stays constant:
float snowSideSignSplit(float yBot, float yTop, float windStep, float cameraStep, float brakeHeight,
        float brakeLength) {
    if (!(yTop > yBot) || !(brakeLength > 0.0) || !(abs(windStep) > 1.0e-9)) {
        return yTop;
    }
    float targetScale = cameraStep / windStep;
    float botScale = snowBrakeWindScaleAt(yBot, brakeHeight);
    float topScale = snowBrakeWindScaleAt(yTop, brakeHeight);
    if (targetScale > botScale && targetScale < topScale && targetScale > SNOW_CAVITY_WIND_FLOOR
            && targetScale < 1.0) {
        float share = (targetScale - SNOW_CAVITY_WIND_FLOOR) / (1.0 - SNOW_CAVITY_WIND_FLOOR);
        float sineArg = clamp(1.0 - 2.0 * share, -1.0, 1.0);
        float tRoot = 0.5 - sin(asin(sineArg) / 3.0);
        float root = brakeHeight - brakeLength + brakeLength * tRoot;
        return clamp(root, yBot, yTop);
    }
    return yTop;
}

float snowSideFluxArea(float yMin, float yMax, float windStep, float cameraStep, float brakeHeight,
        float brakeLength) {
    float yBot = clamp(brakeHeight - brakeLength, yMin, yMax);
    float yTop = clamp(brakeHeight, yMin, yMax);
    float areaFloor = abs(windStep * SNOW_CAVITY_WIND_FLOOR - cameraStep) * max(0.0, yBot - yMin);
    float split = snowSideSignSplit(yBot, yTop, windStep, cameraStep, brakeHeight, brakeLength);
    float areaRamp1 = abs(snowSideRampIntegral(yBot, split, windStep, cameraStep, brakeHeight, brakeLength));
    float areaRamp2 = abs(snowSideRampIntegral(split, yTop, windStep, cameraStep, brakeHeight, brakeLength));
    float areaAbove = abs(windStep - cameraStep) * max(0.0, yMax - yTop);
    return areaFloor + areaRamp1 + areaRamp2 + areaAbove;
}

float snowSolveSideRampHeight(float a, float b, float targetArea, float windStep, float cameraStep, float brakeHeight,
        float brakeLength) {
    float lo = a;
    float hi = b;
    float y = 0.5 * (lo + hi);
    for (int iter = 0; iter < 8; iter++) {
        float fVal = abs(snowSideRampIntegral(a, y, windStep, cameraStep, brakeHeight, brakeLength)) - targetArea;
        if (fVal < 0.0) {
            lo = y;
        } else {
            hi = y;
        }
        float deriv = abs(windStep * snowBrakeWindScaleAt(y, brakeHeight) - cameraStep);
        float next = deriv > 1.0e-7 ? y - fVal / deriv : 0.5 * (lo + hi);
        if (!(next > lo && next < hi)) {
            next = 0.5 * (lo + hi);
        }
        y = next;
    }
    return y;
}

float snowSampleSideHeight(float yMin, float yMax, float windStep, float cameraStep, float brakeHeight,
        float brakeLength, float unit) {
    float yBot = clamp(brakeHeight - brakeLength, yMin, yMax);
    float yTop = clamp(brakeHeight, yMin, yMax);
    float areaFloor = abs(windStep * SNOW_CAVITY_WIND_FLOOR - cameraStep) * max(0.0, yBot - yMin);
    float split = snowSideSignSplit(yBot, yTop, windStep, cameraStep, brakeHeight, brakeLength);
    float areaRamp1 = abs(snowSideRampIntegral(yBot, split, windStep, cameraStep, brakeHeight, brakeLength));
    float areaRamp2 = abs(snowSideRampIntegral(split, yTop, windStep, cameraStep, brakeHeight, brakeLength));
    float areaAbove = abs(windStep - cameraStep) * max(0.0, yMax - yTop);
    float totalArea = areaFloor + areaRamp1 + areaRamp2 + areaAbove;
    if (!(totalArea > 0.0)) {
        return yMin + unit * (yMax - yMin);
    }
    float target = unit * totalArea;
    if (target < areaFloor) {
        return yMin + clamp(target / areaFloor, 0.0, 1.0) * (yBot - yMin);
    }
    target -= areaFloor;
    if (target < areaRamp1) {
        return snowSolveSideRampHeight(yBot, split, target, windStep, cameraStep, brakeHeight, brakeLength);
    }
    target -= areaRamp1;
    if (target < areaRamp2) {
        return snowSolveSideRampHeight(split, yTop, target, windStep, cameraStep, brakeHeight, brakeLength);
    }
    target -= areaRamp2;
    if (areaAbove > 0.0) {
        return yTop + clamp(target / areaAbove, 0.0, 1.0) * (yMax - yTop);
    }
    return yTop;
}

float snowTurbulentSideFluxArea(float yMin, float yMax, float windStep, float cameraStep, float turbStep,
        float brakeHeight, float brakeLength, float inwardSign) {
    float yBot = clamp(brakeHeight - brakeLength, yMin, yMax);
    float yTop = clamp(brakeHeight, yMin, yMax);
    float area = snowInflowFlux(inwardSign * (windStep * SNOW_CAVITY_WIND_FLOOR - cameraStep),
            turbStep * SNOW_CAVITY_WIND_FLOOR) * max(0.0, yBot - yMin);
    float rampSpan = yTop - yBot;
    if (rampSpan > 0.0) {
        float binWidth = rampSpan * 0.25;
        for (int bin = 0; bin < 4; bin++) {
            float midY = yBot + (float(bin) + 0.5) * binWidth;
            float scale = snowBrakeWindScaleAt(midY, brakeHeight);
            area += snowInflowFlux(inwardSign * (windStep * scale - cameraStep), turbStep * scale) * binWidth;
        }
    }
    area += snowInflowFlux(inwardSign * (windStep - cameraStep), turbStep) * max(0.0, yMax - yTop);
    return area;
}

float snowSampleTurbulentSideHeight(float yMin, float yMax, float windStep, float cameraStep, float turbStep,
        float brakeHeight, float brakeLength, float inwardSign, float unit) {
    float yBot = clamp(brakeHeight - brakeLength, yMin, yMax);
    float yTop = clamp(brakeHeight, yMin, yMax);
    float areaFloor = snowInflowFlux(inwardSign * (windStep * SNOW_CAVITY_WIND_FLOOR - cameraStep),
            turbStep * SNOW_CAVITY_WIND_FLOOR) * max(0.0, yBot - yMin);
    float rampSpan = yTop - yBot;
    float binWidth = rampSpan > 0.0 ? rampSpan * 0.25 : 0.0;
    float binArea0 = 0.0;
    float binArea1 = 0.0;
    float binArea2 = 0.0;
    float binArea3 = 0.0;
    if (rampSpan > 0.0) {
        float scale0 = snowBrakeWindScaleAt(yBot + 0.5 * binWidth, brakeHeight);
        float scale1 = snowBrakeWindScaleAt(yBot + 1.5 * binWidth, brakeHeight);
        float scale2 = snowBrakeWindScaleAt(yBot + 2.5 * binWidth, brakeHeight);
        float scale3 = snowBrakeWindScaleAt(yBot + 3.5 * binWidth, brakeHeight);
        binArea0 = snowInflowFlux(inwardSign * (windStep * scale0 - cameraStep), turbStep * scale0) * binWidth;
        binArea1 = snowInflowFlux(inwardSign * (windStep * scale1 - cameraStep), turbStep * scale1) * binWidth;
        binArea2 = snowInflowFlux(inwardSign * (windStep * scale2 - cameraStep), turbStep * scale2) * binWidth;
        binArea3 = snowInflowFlux(inwardSign * (windStep * scale3 - cameraStep), turbStep * scale3) * binWidth;
    }
    float areaAbove = snowInflowFlux(inwardSign * (windStep - cameraStep), turbStep) * max(0.0, yMax - yTop);
    float totalArea = areaFloor + binArea0 + binArea1 + binArea2 + binArea3 + areaAbove;
    if (!(totalArea > 0.0)) {
        return yMin + unit * (yMax - yMin);
    }
    float target = unit * totalArea;
    if (target < areaFloor) {
        return yMin + clamp(target / areaFloor, 0.0, 1.0) * (yBot - yMin);
    }
    target -= areaFloor;
    if (target < binArea0) {
        return yBot + clamp(target / binArea0, 0.0, 1.0) * binWidth;
    }
    target -= binArea0;
    if (target < binArea1) {
        return yBot + binWidth + clamp(target / binArea1, 0.0, 1.0) * binWidth;
    }
    target -= binArea1;
    if (target < binArea2) {
        return yBot + 2.0 * binWidth + clamp(target / binArea2, 0.0, 1.0) * binWidth;
    }
    target -= binArea2;
    if (target < binArea3) {
        return yBot + 3.0 * binWidth + clamp(target / binArea3, 0.0, 1.0) * binWidth;
    }
    target -= binArea3;
    if (areaAbove > 0.0) {
        return yTop + clamp(target / areaAbove, 0.0, 1.0) * (yMax - yTop);
    }
    return yTop;
}

// Places a flake leaving the camera's box onto one of the six box faces weighted by expected local inflow, matching
// SnowLee.reenterBoxOffset:
vec3 snowReenterBoxOffset(uint flake, uint counter, float windStepX, float cameraStepX, float relStepTopY,
        float relStepBottomY, float windStepZ, float cameraStepZ, float cameraWorldY, float centerBrakeHeight,
        float turbStep, float side) {
    uint reseed = snowHash(flake ^ (counter * 0x9e3779b9u));
    float pickUnit = (float(snowHash(reseed + 1u) >> 8) + 0.5) * (1.0 / 16777216.0);
    float depthUnit = (float(snowHash(reseed + 2u) >> 8) + 0.5) * (1.0 / 16777216.0);
    float firstUnit = (float(snowHash(reseed + 3u) >> 8) + 0.5) * (1.0 / 16777216.0);
    float secondUnit = (float(snowHash(reseed + 4u) >> 8) + 0.5) * (1.0 / 16777216.0);
    float halfSide = 0.5 * side;
    float yMin = cameraWorldY - halfSide;
    float yMax = cameraWorldY + halfSide;
    float safeBrakeLength = max(0.0, cavityBrakeLength);
    bool profiled = centerBrakeHeight > SNOW_LEE_NO_HEIGHT_THRESHOLD && centerBrakeHeight > yMin;

    if (!(turbStep > 0.0)) {
        float fluxX = profiled
                ? snowSideFluxArea(yMin, yMax, windStepX, cameraStepX, centerBrakeHeight, safeBrakeLength) / side
                : abs(windStepX - cameraStepX);
        float fluxTop = max(0.0, -relStepTopY);
        float fluxBottom = max(0.0, relStepBottomY);
        float fluxZ = profiled
                ? snowSideFluxArea(yMin, yMax, windStepZ, cameraStepZ, centerBrakeHeight, safeBrakeLength) / side
                : abs(windStepZ - cameraStepZ);
        float totalFlux = fluxX + fluxTop + fluxBottom + fluxZ;
        if (!(totalFlux > 1.0e-6) || max(max(fluxX, fluxZ), max(fluxTop, fluxBottom)) >= side) {
            return (vec3(depthUnit, firstUnit, secondUnit) - vec3(0.5)) * side;
        }
        float pick = pickUnit * totalFlux;
        if (pick < fluxX) {
            if (!profiled) {
                float relStepX = windStepX - cameraStepX;
                float x = (relStepX > 0.0 ? -1.0 : 1.0) * (halfSide - depthUnit * fluxX);
                return vec3(x, (firstUnit - 0.5) * side, (secondUnit - 0.5) * side);
            }
            float worldY = snowSampleSideHeight(yMin, yMax, windStepX, cameraStepX, centerBrakeHeight, safeBrakeLength,
                    firstUnit);
            float localStep = windStepX * snowBrakeWindScaleAt(worldY, centerBrakeHeight) - cameraStepX;
            float clampedStep = min(abs(localStep), side);
            float x = (localStep > 0.0 ? -1.0 : 1.0) * (halfSide - depthUnit * clampedStep);
            return vec3(x, clamp(worldY - cameraWorldY, -halfSide, halfSide), (secondUnit - 0.5) * side);
        }
        if (pick < fluxX + fluxTop) {
            return vec3((firstUnit - 0.5) * side, halfSide - depthUnit * fluxTop, (secondUnit - 0.5) * side);
        }
        if (pick < fluxX + fluxTop + fluxBottom) {
            return vec3((firstUnit - 0.5) * side, -halfSide + depthUnit * fluxBottom, (secondUnit - 0.5) * side);
        }
        if (!profiled) {
            float relStepZ = windStepZ - cameraStepZ;
            float z = (relStepZ > 0.0 ? -1.0 : 1.0) * (halfSide - depthUnit * fluxZ);
            return vec3((firstUnit - 0.5) * side, (secondUnit - 0.5) * side, z);
        }
        float worldY = snowSampleSideHeight(yMin, yMax, windStepZ, cameraStepZ, centerBrakeHeight, safeBrakeLength,
                secondUnit);
        float localStep = windStepZ * snowBrakeWindScaleAt(worldY, centerBrakeHeight) - cameraStepZ;
        float clampedStep = min(abs(localStep), side);
        float z = (localStep > 0.0 ? -1.0 : 1.0) * (halfSide - depthUnit * clampedStep);
        return vec3((firstUnit - 0.5) * side, clamp(worldY - cameraWorldY, -halfSide, halfSide), z);
    }

    float fluxNegX;
    float fluxPosX;
    float fluxTop;
    float fluxBottom;
    float fluxNegZ;
    float fluxPosZ;
    if (!profiled) {
        float relStepX = windStepX - cameraStepX;
        float relStepZ = windStepZ - cameraStepZ;
        fluxNegX = snowInflowFlux(relStepX, turbStep);
        fluxPosX = snowInflowFlux(-relStepX, turbStep);
        fluxTop = snowInflowFlux(-relStepTopY, turbStep);
        fluxBottom = snowInflowFlux(relStepBottomY, turbStep);
        fluxNegZ = snowInflowFlux(relStepZ, turbStep);
        fluxPosZ = snowInflowFlux(-relStepZ, turbStep);
    } else {
        float topTurb = turbStep * snowBrakeWindScaleAt(yMax, centerBrakeHeight);
        float bottomTurb = turbStep * snowBrakeWindScaleAt(yMin, centerBrakeHeight);
        fluxNegX = snowTurbulentSideFluxArea(yMin, yMax, windStepX, cameraStepX, turbStep, centerBrakeHeight,
                safeBrakeLength, 1.0) / side;
        fluxPosX = snowTurbulentSideFluxArea(yMin, yMax, windStepX, cameraStepX, turbStep, centerBrakeHeight,
                safeBrakeLength, -1.0) / side;
        fluxTop = snowInflowFlux(-relStepTopY, topTurb);
        fluxBottom = snowInflowFlux(relStepBottomY, bottomTurb);
        fluxNegZ = snowTurbulentSideFluxArea(yMin, yMax, windStepZ, cameraStepZ, turbStep, centerBrakeHeight,
                safeBrakeLength, 1.0) / side;
        fluxPosZ = snowTurbulentSideFluxArea(yMin, yMax, windStepZ, cameraStepZ, turbStep, centerBrakeHeight,
                safeBrakeLength, -1.0) / side;
    }
    float totalFlux = fluxNegX + fluxPosX + fluxTop + fluxBottom + fluxNegZ + fluxPosZ;
    float maxFlux = max(max(fluxNegX, fluxPosX), max(max(fluxTop, fluxBottom), max(fluxNegZ, fluxPosZ)));
    if (!(totalFlux > 1.0e-6) || maxFlux >= side) {
        return (vec3(depthUnit, firstUnit, secondUnit) - vec3(0.5)) * side;
    }
    float pick = pickUnit * totalFlux;
    if (pick < fluxNegX) {
        if (!profiled) {
            return vec3(-halfSide + depthUnit * min(fluxNegX, side), (firstUnit - 0.5) * side,
                    (secondUnit - 0.5) * side);
        }
        float worldY = snowSampleTurbulentSideHeight(yMin, yMax, windStepX, cameraStepX, turbStep, centerBrakeHeight,
                safeBrakeLength, 1.0, firstUnit);
        float localScale = snowBrakeWindScaleAt(worldY, centerBrakeHeight);
        float localInflow = snowInflowFlux(windStepX * localScale - cameraStepX, turbStep * localScale);
        return vec3(-halfSide + depthUnit * min(localInflow, side), clamp(worldY - cameraWorldY, -halfSide, halfSide),
                (secondUnit - 0.5) * side);
    }
    if (pick < fluxNegX + fluxPosX) {
        if (!profiled) {
            return vec3(halfSide - depthUnit * min(fluxPosX, side), (firstUnit - 0.5) * side,
                    (secondUnit - 0.5) * side);
        }
        float worldY = snowSampleTurbulentSideHeight(yMin, yMax, windStepX, cameraStepX, turbStep, centerBrakeHeight,
                safeBrakeLength, -1.0, firstUnit);
        float localScale = snowBrakeWindScaleAt(worldY, centerBrakeHeight);
        float localInflow = snowInflowFlux(-(windStepX * localScale - cameraStepX), turbStep * localScale);
        return vec3(halfSide - depthUnit * min(localInflow, side), clamp(worldY - cameraWorldY, -halfSide, halfSide),
                (secondUnit - 0.5) * side);
    }
    if (pick < fluxNegX + fluxPosX + fluxTop) {
        return vec3((firstUnit - 0.5) * side, halfSide - depthUnit * min(fluxTop, side), (secondUnit - 0.5) * side);
    }
    if (pick < fluxNegX + fluxPosX + fluxTop + fluxBottom) {
        return vec3((firstUnit - 0.5) * side, -halfSide + depthUnit * min(fluxBottom, side),
                (secondUnit - 0.5) * side);
    }
    if (pick < fluxNegX + fluxPosX + fluxTop + fluxBottom + fluxNegZ) {
        if (!profiled) {
            return vec3((firstUnit - 0.5) * side, (secondUnit - 0.5) * side,
                    -halfSide + depthUnit * min(fluxNegZ, side));
        }
        float worldY = snowSampleTurbulentSideHeight(yMin, yMax, windStepZ, cameraStepZ, turbStep, centerBrakeHeight,
                safeBrakeLength, 1.0, secondUnit);
        float localScale = snowBrakeWindScaleAt(worldY, centerBrakeHeight);
        float localInflow = snowInflowFlux(windStepZ * localScale - cameraStepZ, turbStep * localScale);
        return vec3((firstUnit - 0.5) * side, clamp(worldY - cameraWorldY, -halfSide, halfSide),
                -halfSide + depthUnit * min(localInflow, side));
    }
    if (!profiled) {
        return vec3((firstUnit - 0.5) * side, (secondUnit - 0.5) * side, halfSide - depthUnit * min(fluxPosZ, side));
    }
    float worldY = snowSampleTurbulentSideHeight(yMin, yMax, windStepZ, cameraStepZ, turbStep, centerBrakeHeight,
            safeBrakeLength, -1.0, secondUnit);
    float localScale = snowBrakeWindScaleAt(worldY, centerBrakeHeight);
    float localInflow = snowInflowFlux(-(windStepZ * localScale - cameraStepZ), turbStep * localScale);
    return vec3((firstUnit - 0.5) * side, clamp(worldY - cameraWorldY, -halfSide, halfSide),
            halfSide - depthUnit * min(localInflow, side));
}

// Places a flake leaving the box onto one of the six faces weighted by local inward velocity
// max(0, (v_target(p) - v_camera) . n_in) via streaming weighted reservoir sampling, matching
// SnowLee.reenterBoxTurbulent:
vec3 snowReenterBoxTurbulent(uint flake, uint counter, float windStepX, float cameraStepX, float relStepTopY,
        float relStepBottomY, float windStepZ, float cameraStepZ, float cameraWorldY, float centerBrakeHeight,
        float turbStep, float side) {
    float halfSide = 0.5 * side;
    float yMin = cameraWorldY - halfSide;
    float yMax = cameraWorldY + halfSide;
    float safeBrakeLength = max(0.0, cavityBrakeLength);
    bool profiled = centerBrakeHeight > SNOW_LEE_NO_HEIGHT_THRESHOLD && centerBrakeHeight > yMin;
    float topScale = profiled ? snowBrakeWindScaleAt(yMax, centerBrakeHeight) : 1.0;
    float bottomScale = profiled ? snowBrakeWindScaleAt(yMin, centerBrakeHeight) : 1.0;

    float fluxNegX;
    float fluxPosX;
    float fluxTop;
    float fluxBottom;
    float fluxNegZ;
    float fluxPosZ;
    if (!profiled) {
        float relStepX = windStepX - cameraStepX;
        float relStepZ = windStepZ - cameraStepZ;
        fluxNegX = snowInflowFlux(relStepX, turbStep);
        fluxPosX = snowInflowFlux(-relStepX, turbStep);
        fluxTop = snowInflowFlux(-relStepTopY, turbStep);
        fluxBottom = snowInflowFlux(relStepBottomY, turbStep);
        fluxNegZ = snowInflowFlux(relStepZ, turbStep);
        fluxPosZ = snowInflowFlux(-relStepZ, turbStep);
    } else {
        float topTurb = turbStep * topScale;
        float bottomTurb = turbStep * bottomScale;
        fluxNegX = snowTurbulentSideFluxArea(yMin, yMax, windStepX, cameraStepX, turbStep, centerBrakeHeight,
                safeBrakeLength, 1.0) / side;
        fluxPosX = snowTurbulentSideFluxArea(yMin, yMax, windStepX, cameraStepX, turbStep, centerBrakeHeight,
                safeBrakeLength, -1.0) / side;
        fluxTop = snowInflowFlux(-relStepTopY, topTurb);
        fluxBottom = snowInflowFlux(relStepBottomY, bottomTurb);
        fluxNegZ = snowTurbulentSideFluxArea(yMin, yMax, windStepZ, cameraStepZ, turbStep, centerBrakeHeight,
                safeBrakeLength, 1.0) / side;
        fluxPosZ = snowTurbulentSideFluxArea(yMin, yMax, windStepZ, cameraStepZ, turbStep, centerBrakeHeight,
                safeBrakeLength, -1.0) / side;
    }
    float totalFlux = fluxNegX + fluxPosX + fluxTop + fluxBottom + fluxNegZ + fluxPosZ;
    float maxFlux = max(max(fluxNegX, fluxPosX), max(max(fluxTop, fluxBottom), max(fluxNegZ, fluxPosZ)));
    if (!(totalFlux > 1.0e-6) || maxFlux >= side) {
        uint reseed = snowHash(flake ^ (counter * 0x9e3779b9u));
        float depthUnit = (float(snowHash(reseed + 2u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float firstUnit = (float(snowHash(reseed + 3u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float secondUnit = (float(snowHash(reseed + 4u) >> 8) + 0.5) * (1.0 / 16777216.0);
        return (vec3(depthUnit, firstUnit, secondUnit) - vec3(0.5)) * side;
    }

    float weightSum = 0.0;
    bool found = false;
    vec3 bestFace = vec3(0.0);
    vec3 bestNormal = vec3(0.0);
    float bestInward = 0.0;
    float bestDepthUnit = 0.5;
    vec3 fallback = vec3(0.0);

    for (int candidate = 0; candidate < SNOW_REENTRY_RIS_CANDIDATES; candidate++) {
        uint reseed = snowHash(flake ^ (counter * 0x9e3779b9u) ^ (uint(candidate) * 0x85ebca6bu));
        float pickUnit = (float(snowHash(reseed + 1u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float depthUnit = (float(snowHash(reseed + 2u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float firstUnit = (float(snowHash(reseed + 3u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float secondUnit = (float(snowHash(reseed + 4u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float selectUnit = (float(snowHash(reseed + 6u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float pick = pickUnit * totalFlux;

        vec3 facePoint;
        vec3 inwardNormal;
        float proposalFlux;
        float meanInward;
        float localScale = 1.0;
        if (pick < fluxNegX) {
            inwardNormal = vec3(1.0, 0.0, 0.0);
            if (!profiled) {
                facePoint = vec3(-halfSide, (firstUnit - 0.5) * side, (secondUnit - 0.5) * side);
                proposalFlux = fluxNegX;
            } else {
                float worldY = snowSampleTurbulentSideHeight(yMin, yMax, windStepX, cameraStepX, turbStep,
                        centerBrakeHeight, safeBrakeLength, 1.0, firstUnit);
                localScale = snowBrakeWindScaleAt(worldY, centerBrakeHeight);
                facePoint = vec3(-halfSide, clamp(worldY - cameraWorldY, -halfSide, halfSide),
                        (secondUnit - 0.5) * side);
                proposalFlux = snowInflowFlux(windStepX * localScale - cameraStepX, turbStep * localScale);
            }
            meanInward = windStepX * localScale - cameraStepX;
        } else if (pick < fluxNegX + fluxPosX) {
            inwardNormal = vec3(-1.0, 0.0, 0.0);
            if (!profiled) {
                facePoint = vec3(halfSide, (firstUnit - 0.5) * side, (secondUnit - 0.5) * side);
                proposalFlux = fluxPosX;
            } else {
                float worldY = snowSampleTurbulentSideHeight(yMin, yMax, windStepX, cameraStepX, turbStep,
                        centerBrakeHeight, safeBrakeLength, -1.0, firstUnit);
                localScale = snowBrakeWindScaleAt(worldY, centerBrakeHeight);
                facePoint = vec3(halfSide, clamp(worldY - cameraWorldY, -halfSide, halfSide),
                        (secondUnit - 0.5) * side);
                proposalFlux = snowInflowFlux(-(windStepX * localScale - cameraStepX), turbStep * localScale);
            }
            meanInward = -(windStepX * localScale - cameraStepX);
        } else if (pick < fluxNegX + fluxPosX + fluxTop) {
            inwardNormal = vec3(0.0, -1.0, 0.0);
            facePoint = vec3((firstUnit - 0.5) * side, halfSide, (secondUnit - 0.5) * side);
            proposalFlux = fluxTop;
            localScale = topScale;
            meanInward = -relStepTopY;
        } else if (pick < fluxNegX + fluxPosX + fluxTop + fluxBottom) {
            inwardNormal = vec3(0.0, 1.0, 0.0);
            facePoint = vec3((firstUnit - 0.5) * side, -halfSide, (secondUnit - 0.5) * side);
            proposalFlux = fluxBottom;
            localScale = bottomScale;
            meanInward = relStepBottomY;
        } else if (pick < fluxNegX + fluxPosX + fluxTop + fluxBottom + fluxNegZ) {
            inwardNormal = vec3(0.0, 0.0, 1.0);
            if (!profiled) {
                facePoint = vec3((firstUnit - 0.5) * side, (secondUnit - 0.5) * side, -halfSide);
                proposalFlux = fluxNegZ;
            } else {
                float worldY = snowSampleTurbulentSideHeight(yMin, yMax, windStepZ, cameraStepZ, turbStep,
                        centerBrakeHeight, safeBrakeLength, 1.0, secondUnit);
                localScale = snowBrakeWindScaleAt(worldY, centerBrakeHeight);
                facePoint = vec3((firstUnit - 0.5) * side, clamp(worldY - cameraWorldY, -halfSide, halfSide),
                        -halfSide);
                proposalFlux = snowInflowFlux(windStepZ * localScale - cameraStepZ, turbStep * localScale);
            }
            meanInward = windStepZ * localScale - cameraStepZ;
        } else {
            inwardNormal = vec3(0.0, 0.0, -1.0);
            if (!profiled) {
                facePoint = vec3((firstUnit - 0.5) * side, (secondUnit - 0.5) * side, halfSide);
                proposalFlux = fluxPosZ;
            } else {
                float worldY = snowSampleTurbulentSideHeight(yMin, yMax, windStepZ, cameraStepZ, turbStep,
                        centerBrakeHeight, safeBrakeLength, -1.0, secondUnit);
                localScale = snowBrakeWindScaleAt(worldY, centerBrakeHeight);
                facePoint = vec3((firstUnit - 0.5) * side, clamp(worldY - cameraWorldY, -halfSide, halfSide),
                        halfSide);
                proposalFlux = snowInflowFlux(-(windStepZ * localScale - cameraStepZ), turbStep * localScale);
            }
            meanInward = -(windStepZ * localScale - cameraStepZ);
        }

        if (candidate == 0) {
            fallback = facePoint + inwardNormal * (depthUnit * min(proposalFlux, side));
        }

        vec3 localTurb = snowTurbulenceAt(facePoint) * (localScale * stepSeconds);
        float localInward = meanInward + dot(localTurb, inwardNormal);
        if (proposalFlux > 1.0e-7 && localInward > 0.0) {
            float weight = localInward / proposalFlux;
            weightSum += weight;
            if (!found || selectUnit * weightSum < weight) {
                bestFace = facePoint;
                bestNormal = inwardNormal;
                bestInward = localInward;
                bestDepthUnit = depthUnit;
                found = true;
            }
        }
    }

    if (found) {
        return clamp(bestFace + bestNormal * (bestDepthUnit * min(bestInward, side)), vec3(-halfSide), vec3(halfSide));
    }
    return fallback;
}

// Target air velocity for a blowing snow grain: strictly 3D equal-axis divergence-free turbulence plus flake wind,
// terrain following, gentle upper-layer settling, and cavity settling inside sheltered pits:
vec3 snowBlowingTargetVelocity(vec3 offsetFromCamera, float ownFall, float cameraWorldY, float windSpeed,
        float radiusShare, out float outCircleRadius, out float outCavityOpen, out float outGroundHeight) {
    outCircleRadius = flutterRadius * radiusShare;
    float flakeWorldY = cameraWorldY + offsetFromCamera.y;
    outGroundHeight = hasNoLeavesHeights != 0
            ? snowLeeColumnHeight(offsetFromCamera, cameraBlock, cameraFraction) : SNOW_LEE_NO_HEIGHT;
    float windScale = 1.0;
    outCavityOpen = 1.0;
    if (hasCavityMap != 0) {
        vec2 flakeCavity = snowCavitySampleAt(offsetFromCamera, cameraBlock, cameraFraction);
        float flakeBrakeHeight = snowCavityBrakeHeight(flakeCavity.x, flakeCavity.y, outGroundHeight);
        outCavityOpen = snowBrakeOpenFactorAt(flakeWorldY, flakeBrakeHeight);
        windScale = snowCavityWindScale(outCavityOpen);
        outCircleRadius = snowCavityCircleRadius(flutterRadius, outCavityOpen, radiusShare);
    }
    float heightAboveGround = outGroundHeight > SNOW_LEE_NO_HEIGHT_THRESHOLD
            ? max(0.0, flakeWorldY - outGroundHeight) : 0.0;
    float terrainFollow = 0.0;
    if (hasLeeMap != 0) {
        vec2 leeSample = snowLeeSampleAt(offsetFromCamera);
        float flakeSmooth = snowSmoothHeightAt(offsetFromCamera);
        float fade = clamp(1.0 - max(0.0, flakeWorldY - flakeSmooth) / SNOW_TERRAIN_FOLLOW_HEIGHT, 0.0, 1.0);
        terrainFollow = leeSample.y * windSpeed * windScale * fade;
    }
    float safeScale = max(0.5, blowingHeightScale);
    float topSettle = smoothstep(safeScale, SNOW_BLOWING_ENTRY_HEIGHT_MULTIPLES * safeScale, heightAboveGround);
    float cavitySettle = 1.0 - windScale;
    float settle = ownFall * max(topSettle, cavitySettle);
    vec3 velocity = vec3(windVelocity.x * windScale, terrainFollow - settle, windVelocity.y * windScale);
    if (turbulenceStrength > 0.0) {
        velocity += snowBlowingTurbulenceAt(offsetFromCamera, cameraWorldY) * windScale;
    }
    return velocity;
}

float snowBlowingCavityOpenAt(vec3 offsetXZ, float worldY, float columnHeight) {
    if (hasCavityMap == 0) {
        return 1.0;
    }
    vec2 cavity = snowCavitySampleAt(offsetXZ, cameraBlock, cameraFraction);
    float brakeHeight = snowCavityBrakeHeight(cavity.x, cavity.y, columnHeight);
    return snowBrakeOpenFactorAt(worldY, brakeHeight);
}

// Places a blowing snow grain on initial fill / role switch (uniform XZ, truncated exponential height above local
// noLeavesHeights) or on re-entry (four vertical box faces + open-ground turbulent updrafts via RIS when turbulence is
// on), matching SnowFlakes.blowingGrainReenterOffset / blowingGrainReenterTurbulent:
vec3 snowBlowingGrainEntryOffset(uint flake, uint counter, bool fillPlacement, float windStepX, float cameraStepX,
        float windStepZ, float cameraStepZ, float turbStep, float cameraWorldY, float side, out bool outValid) {
    float halfSide = 0.5 * side;
    if (fillPlacement) {
        float entryX = (snowFlakeUnit(flake, SNOW_SALT_POSITION_X) - 0.5) * side;
        float entryZ = (snowFlakeUnit(flake, SNOW_SALT_POSITION_Z) - 0.5) * side;
        float heightUnit = snowFlakeUnit(flake, SNOW_SALT_POSITION_Y);
        float entryGround = hasNoLeavesHeights != 0
                ? snowLeeColumnHeight(vec3(entryX, 0.0, entryZ), cameraBlock, cameraFraction) : SNOW_LEE_NO_HEIGHT;
        if (!(entryGround > SNOW_LEE_NO_HEIGHT_THRESHOLD)) {
            outValid = false;
            return vec3(entryX, 0.0, entryZ);
        }
        float worldY = entryGround + SNOW_BLOWING_GRAIN_GROUND_CLEARANCE
                + snowBlowingGrainEntryHeight(heightUnit, blowingHeightScale);
        float offsetY = worldY - cameraWorldY;
        float cavOpen = snowBlowingCavityOpenAt(vec3(entryX, 0.0, entryZ), worldY, entryGround);
        outValid = abs(offsetY) < halfSide && cavOpen >= 0.25;
        return vec3(entryX, clamp(offsetY, -halfSide + 0.01, halfSide - 0.01), entryZ);
    }

    float relStepX = windStepX - cameraStepX;
    float relStepZ = windStepZ - cameraStepZ;
    float fluxNegX = snowInflowFlux(relStepX, turbStep);
    float fluxPosX = snowInflowFlux(-relStepX, turbStep);
    float fluxNegZ = snowInflowFlux(relStepZ, turbStep);
    float fluxPosZ = snowInflowFlux(-relStepZ, turbStep);
    float sideFluxSum = fluxNegX + fluxPosX + fluxNegZ + fluxPosZ;
    float maxSideFlux = max(max(fluxNegX, fluxPosX), max(fluxNegZ, fluxPosZ));

    if (!(turbStep > 0.0) || !(sideFluxSum > 1.0e-6) || maxSideFlux >= side) {
        uint reseed = snowHash(flake ^ (counter * 0x9e3779b9u));
        float pickUnit = (float(snowHash(reseed + 1u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float depthUnit = (float(snowHash(reseed + 2u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float alongUnit = (float(snowHash(reseed + 3u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float heightUnit = (float(snowHash(reseed + 4u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float entryX;
        float entryZ;
        if (!(sideFluxSum > 1.0e-6) || maxSideFlux >= side) {
            entryX = (depthUnit - 0.5) * side;
            entryZ = (alongUnit - 0.5) * side;
        } else {
            float pick = pickUnit * sideFluxSum;
            if (pick < fluxNegX) {
                entryX = -halfSide + depthUnit * min(fluxNegX, side);
                entryZ = (alongUnit - 0.5) * side;
            } else if (pick < fluxNegX + fluxPosX) {
                entryX = halfSide - depthUnit * min(fluxPosX, side);
                entryZ = (alongUnit - 0.5) * side;
            } else if (pick < fluxNegX + fluxPosX + fluxNegZ) {
                entryX = (alongUnit - 0.5) * side;
                entryZ = -halfSide + depthUnit * min(fluxNegZ, side);
            } else {
                entryX = (alongUnit - 0.5) * side;
                entryZ = halfSide - depthUnit * min(fluxPosZ, side);
            }
        }
        float entryGround = hasNoLeavesHeights != 0
                ? snowLeeColumnHeight(vec3(entryX, 0.0, entryZ), cameraBlock, cameraFraction) : SNOW_LEE_NO_HEIGHT;
        if (!(entryGround > SNOW_LEE_NO_HEIGHT_THRESHOLD)) {
            outValid = false;
            return vec3(entryX, 0.0, entryZ);
        }
        float worldY = entryGround + SNOW_BLOWING_GRAIN_GROUND_CLEARANCE
                + snowBlowingGrainEntryHeight(heightUnit, blowingHeightScale);
        float offsetY = worldY - cameraWorldY;
        float cavOpen = snowBlowingCavityOpenAt(vec3(entryX, 0.0, entryZ), worldY, entryGround);
        outValid = abs(offsetY) < halfSide && cavOpen >= 0.25;
        return vec3(entryX, clamp(offsetY, -halfSide + 0.01, halfSide - 0.01), entryZ);
    }

    float safeScale = max(0.5, blowingHeightScale);
    float layerHeight = SNOW_BLOWING_ENTRY_HEIGHT_MULTIPLES * safeScale;
    float verticalAspect = snowBlowingTurbulenceVerticalAspect(blowingHeightScale);
    float groundProposalFlux = snowInflowFlux(0.0, verticalAspect * turbStep);
    float groundFluxHeight = SNOW_BLOWING_GROUND_FLUX_HEIGHT_MULTIPLES * safeScale;
    float groundWeight = groundProposalFlux * (side / groundFluxHeight);
    float totalWeight = sideFluxSum + groundWeight;

    float weightSum = 0.0;
    bool found = false;
    float bestX = 0.0;
    float bestWorldY = cameraWorldY;
    float bestZ = 0.0;
    float bestGround = SNOW_LEE_NO_HEIGHT;
    float bestCavityOpen = 1.0;
    float fallbackX = 0.0;
    float fallbackWorldY = cameraWorldY;
    float fallbackZ = 0.0;
    float fallbackGround = SNOW_LEE_NO_HEIGHT;
    float fallbackCavityOpen = 1.0;

    for (int candidate = 0; candidate < SNOW_REENTRY_RIS_CANDIDATES; candidate++) {
        uint reseed = snowHash(flake ^ (counter * 0x9e3779b9u) ^ (uint(candidate) * 0x85ebca6bu));
        float pickUnit = (float(snowHash(reseed + 1u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float depthUnit = (float(snowHash(reseed + 2u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float alongUnit = (float(snowHash(reseed + 3u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float heightUnit = (float(snowHash(reseed + 4u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float selectUnit = (float(snowHash(reseed + 6u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float pick = pickUnit * totalWeight;

        float candX;
        float candZ;
        float candGround;
        float candWorldY;
        float candCavityOpen = 1.0;
        float weight = 0.0;
        if (pick < sideFluxSum) {
            float faceX;
            float faceZ;
            vec2 normalXZ;
            float proposalFlux;
            if (pick < fluxNegX) {
                faceX = -halfSide;
                faceZ = (alongUnit - 0.5) * side;
                normalXZ = vec2(1.0, 0.0);
                proposalFlux = fluxNegX;
            } else if (pick < fluxNegX + fluxPosX) {
                faceX = halfSide;
                faceZ = (alongUnit - 0.5) * side;
                normalXZ = vec2(-1.0, 0.0);
                proposalFlux = fluxPosX;
            } else if (pick < fluxNegX + fluxPosX + fluxNegZ) {
                faceX = (alongUnit - 0.5) * side;
                faceZ = -halfSide;
                normalXZ = vec2(0.0, 1.0);
                proposalFlux = fluxNegZ;
            } else {
                faceX = (alongUnit - 0.5) * side;
                faceZ = halfSide;
                normalXZ = vec2(0.0, -1.0);
                proposalFlux = fluxPosZ;
            }
            candGround = hasNoLeavesHeights != 0
                    ? snowLeeColumnHeight(vec3(faceX, 0.0, faceZ), cameraBlock, cameraFraction) : SNOW_LEE_NO_HEIGHT;
            float sampleOffsetY = candGround > SNOW_LEE_NO_HEIGHT_THRESHOLD
                    ? (candGround + SNOW_BLOWING_GRAIN_GROUND_CLEARANCE
                            + snowBlowingGrainEntryHeight(heightUnit, blowingHeightScale)) - cameraWorldY
                    : 0.0;
            vec3 localTurb = snowBlowingTurbulenceAt(vec3(faceX, sampleOffsetY, faceZ), cameraWorldY) * stepSeconds;
            float localInward = dot(vec2(relStepX + localTurb.x, relStepZ + localTurb.z), normalXZ);
            float depth = depthUnit * min(max(0.0, localInward), side);
            candX = clamp(faceX + normalXZ.x * depth, -halfSide, halfSide);
            candZ = clamp(faceZ + normalXZ.y * depth, -halfSide, halfSide);
            candGround = hasNoLeavesHeights != 0
                    ? snowLeeColumnHeight(vec3(candX, 0.0, candZ), cameraBlock, cameraFraction) : SNOW_LEE_NO_HEIGHT;
            candWorldY = candGround > SNOW_LEE_NO_HEIGHT_THRESHOLD
                    ? candGround + SNOW_BLOWING_GRAIN_GROUND_CLEARANCE
                            + snowBlowingGrainEntryHeight(heightUnit, blowingHeightScale)
                    : cameraWorldY;
            if (candGround > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
                candCavityOpen = snowBlowingCavityOpenAt(vec3(candX, 0.0, candZ), candWorldY, candGround);
            }
            if (proposalFlux > 1.0e-7 && localInward > 0.0) {
                weight = localInward / proposalFlux;
            }
        } else {
            candX = (alongUnit - 0.5) * side;
            candZ = (heightUnit - 0.5) * side;
            candGround = hasNoLeavesHeights != 0
                    ? snowLeeColumnHeight(vec3(candX, 0.0, candZ), cameraBlock, cameraFraction) : SNOW_LEE_NO_HEIGHT;
            candWorldY = candGround + SNOW_BLOWING_GRAIN_GROUND_CLEARANCE;
            if (candGround > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
                candCavityOpen = snowBlowingCavityOpenAt(vec3(candX, 0.0, candZ), candGround + 0.25, candGround);
                if (candCavityOpen >= 0.5) {
                    vec3 localTurb = snowBlowingTurbulenceAt(vec3(candX, candWorldY - cameraWorldY, candZ),
                            cameraWorldY) * stepSeconds;
                    float localUp = localTurb.y;
                    if (groundProposalFlux > 1.0e-7 && localUp > 0.0) {
                        weight = localUp / groundProposalFlux;
                        candWorldY += depthUnit * min(localUp, layerHeight);
                    }
                }
            }
        }

        if (candidate == 0) {
            fallbackX = candX;
            fallbackWorldY = candWorldY;
            fallbackZ = candZ;
            fallbackGround = candGround;
            fallbackCavityOpen = candCavityOpen;
        }
        if (weight > 0.0) {
            weightSum += weight;
            if (!found || selectUnit * weightSum < weight) {
                bestX = candX;
                bestWorldY = candWorldY;
                bestZ = candZ;
                bestGround = candGround;
                bestCavityOpen = candCavityOpen;
                found = true;
            }
        }
    }

    float chosenX = found ? bestX : fallbackX;
    float chosenWorldY = found ? bestWorldY : fallbackWorldY;
    float chosenZ = found ? bestZ : fallbackZ;
    float chosenGround = found ? bestGround : fallbackGround;
    float chosenCavityOpen = found ? bestCavityOpen : fallbackCavityOpen;
    if (!(chosenGround > SNOW_LEE_NO_HEIGHT_THRESHOLD)) {
        outValid = false;
        return vec3(chosenX, 0.0, chosenZ);
    }
    float offsetY = chosenWorldY - cameraWorldY;
    outValid = abs(offsetY) < halfSide && chosenCavityOpen >= 0.25;
    return vec3(chosenX, clamp(offsetY, -halfSide + 0.01, halfSide - 0.01), chosenZ);
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    uint flake = snowFlakeIndex(texel);
    float radiusShare = snowFlakeFlutterRadiusShare(flake);
    float windSpeed = length(windVelocity);
    float cameraWorldY = float(cameraBlock.y) + cameraFraction.y;
    float halfSide = 0.5 * boxSide;
    float centerColumn = (hasLeeMap != 0 || hasCavityMap != 0)
            ? snowLeeColumnHeight(vec3(0.0), cameraBlock, cameraFraction) : SNOW_LEE_NO_HEIGHT;
    vec2 centerCavity = hasCavityMap != 0
            ? snowCavitySampleAt(vec3(0.0), cameraBlock, cameraFraction) : vec2(SNOW_LEE_NO_HEIGHT);
    float centerBrakeHeight = hasCavityMap != 0
            ? snowCavityBrakeHeight(centerCavity.x, centerCavity.y, centerColumn) : SNOW_LEE_NO_HEIGHT;

    bool isBlowingGrain = int(flake) >= blowingGrainStart;
    vec4 state = vec4(0.0);
    vec4 splat = vec4(0.0, 0.0, 0.0, -1.0);
    vec4 velCat = vec4(0.0);
    bool roleChanged = false;
    if (fillState == 0) {
        state = texelFetch(previousState, texel, 0);
        splat = texelFetch(previousSplats, texel, 0);
        velCat = texelFetch(previousVelocity, texel, 0);
        if (!(stepSeconds > 0.0)) {
            nextState = state;
            nextSplat = splat;
            nextVelocity = velCat;
            return;
        }
        bool wasBlowingGrain = velCat.w >= SNOW_BLOWING_CATEGORY_OFFSET - 0.5;
        roleChanged = isBlowingGrain != wasBlowingGrain;
    }

    if (isBlowingGrain) {
        float encodedCategory = float(SNOW_CATEGORY_FRAGMENT) + SNOW_BLOWING_CATEGORY_OFFSET;
        float ownFall = baseFallSpeed * typeFallShares[SNOW_CATEGORY_FRAGMENT] * snowFlakeFallShare(flake);
        if (fillState != 0 || roleChanged) {
            bool valid;
            vec3 entryOffset = snowBlowingGrainEntryOffset(flake, uint(frameCounter), true,
                    windVelocity.x * stepSeconds, cameraStep.x, windVelocity.y * stepSeconds, cameraStep.z,
                    turbulenceStrength * stepSeconds, cameraWorldY, boxSide, valid);
            vec3 placed = snowWrap(cameraInBox + entryOffset, boxSide);
            float placedPhase = snowFlakeUnit(flake, SNOW_SALT_FLUTTER_PHASE) * SNOW_TWO_PI;
            float placedCircleRadius;
            float placedCavityOpen;
            float placedGround;
            vec3 placedVel = snowBlowingTargetVelocity(entryOffset, ownFall, cameraWorldY, windSpeed, radiusShare,
                    placedCircleRadius, placedCavityOpen, placedGround);
            vec3 drawn = entryOffset + snowFlutterOffset(placedPhase, placedCircleRadius);
            bool placedStopped = !valid || (collides != 0 && snowHitId(drawn, flake) != 0u);
            if (placedStopped) {
                vec2 stoppedWind = windVelocity * snowBrakeWindScaleAt(cameraWorldY + entryOffset.y, centerBrakeHeight);
                placedVel = vec3(stoppedWind.x, windSpeed < 0.1 ? -ownFall : 0.0, stoppedWind.y);
            }
            nextState = vec4(placed, placedPhase + (placedStopped ? SNOW_STOPPED_PHASE : 0.0));
            nextSplat = vec4(0.0, 0.0, 0.0, -1.0);
            nextVelocity = vec4(placedVel, encodedCategory);
            return;
        }

        bool stopped = state.w >= SNOW_STOPPED_PHASE;
        float phase = stopped ? state.w - SNOW_STOPPED_PHASE : state.w;
        if (splat.w >= 0.0) {
            float face = floor(splat.w / SNOW_SPLAT_FACE_STRIDE);
            float age = splat.w - face * SNOW_SPLAT_FACE_STRIDE + stepSeconds;
            splat.w = age < splatSeconds ? face * SNOW_SPLAT_FACE_STRIDE + age : -1.0;
        }
        vec3 pathStart = snowNearestOffset(state.xyz - previousCameraInBox, boxSide) - cameraStep;
        float circleRadius = flutterRadius * radiusShare;
        float currentCavityOpen = 1.0;
        float currentGround = SNOW_LEE_NO_HEIGHT;
        float turn = snowFlakeFlutterRate(flake) * stepSeconds;
        vec3 nextVel;
        vec3 step;
        if (stopped) {
            vec2 stoppedWind = windVelocity * snowBrakeWindScaleAt(cameraWorldY + pathStart.y, centerBrakeHeight);
            nextVel = vec3(stoppedWind.x, windSpeed < 0.1 ? -ownFall : 0.0, stoppedWind.y);
            step = nextVel * stepSeconds;
        } else {
            vec3 targetVel = snowBlowingTargetVelocity(pathStart, ownFall, cameraWorldY, windSpeed, radiusShare,
                    circleRadius, currentCavityOpen, currentGround);
            float tau = inertiaScale > 0.0 ? inertiaScale * typeResponseSeconds[SNOW_CATEGORY_FRAGMENT] : 0.0;
            snowDragStep(velCat.xyz, targetVel, stepSeconds, tau, nextVel, step);
            if (inertiaScale > 0.0 || turbulenceStrength > 0.0) {
                float flutterMove = length(snowFlutterOffset(phase + turn, circleRadius)
                        - snowFlutterOffset(phase, circleRadius));
                float maxCenterStep = max(SNOW_MINIMUM_CENTER_STEP_BLOCKS, SNOW_MAX_STEP_BLOCKS - flutterMove);
                float stepLength = length(step);
                if (stepLength > maxCenterStep) {
                    step *= maxCenterStep / stepLength;
                }
            }
        }

        vec3 position = snowWrap(state.xyz + step, boxSide);
        float nextPhase = mod(phase + turn, SNOW_TWO_PI);
        vec3 pathEnd = pathStart + step;
        float maxLayerHeight = SNOW_BLOWING_LAYER_TOP_MULTIPLES * max(0.5, blowingHeightScale);
        bool loftedOut = !stopped && currentGround > SNOW_LEE_NO_HEIGHT_THRESHOLD
                && (cameraWorldY + pathEnd.y - currentGround) > maxLayerHeight;
        bool needReenter = any(greaterThanEqual(abs(pathEnd), vec3(halfSide))) || loftedOut;

        if (!needReenter && !stopped && collides != 0) {
            vec3 previous = pathStart + snowFlutterOffset(phase, circleRadius);
            vec3 end = pathEnd + snowFlutterOffset(phase + turn, circleRadius);
            int substeps = clamp(int(ceil(length(end - previous) / SNOW_SUBSTEP_BLOCKS)), 1, SNOW_MOST_SUBSTEPS);
            for (int substep = 1; substep <= substeps; substep++) {
                float share = float(substep) / float(substeps);
                vec3 point = pathStart + step * share + snowFlutterOffset(phase + turn * share, circleRadius);
                uint id = snowHitId(point, flake);
                if (id != 0u) {
                    bool startedInside = substep == 1 && snowHitId(previous, flake) != 0u;
                    if (!startedInside && (id & SNOW_FLUID_FLAG) == 0u) {
                        vec3 hitPoint;
                        int face = snowHitFace(previous, point, flake, hitPoint);
                        if (face == 1) {
                            if (currentCavityOpen >= 0.5) {
                                needReenter = true;
                            } else {
                                stopped = true;
                                vec2 stoppedWind = windVelocity
                                        * snowBrakeWindScaleAt(cameraWorldY + pathEnd.y, centerBrakeHeight);
                                nextVel = vec3(stoppedWind.x, windSpeed < 0.1 ? -ownFall : 0.0, stoppedWind.y);
                            }
                            break;
                        }
                        stopped = true;
                        if (splatSeconds > 0.0) {
                            splat = vec4(cameraFromSplatOrigin + hitPoint, float(face) * SNOW_SPLAT_FACE_STRIDE);
                        }
                    } else {
                        stopped = true;
                    }
                    vec2 stoppedWind = windVelocity * snowBrakeWindScaleAt(cameraWorldY + pathEnd.y, centerBrakeHeight);
                    nextVel = vec3(stoppedWind.x, windSpeed < 0.1 ? -ownFall : 0.0, stoppedWind.y);
                    break;
                }
                previous = point;
            }
        }

        if (needReenter) {
            bool valid;
            vec3 entryOffset = snowBlowingGrainEntryOffset(flake, uint(frameCounter), false,
                    windVelocity.x * stepSeconds, cameraStep.x, windVelocity.y * stepSeconds, cameraStep.z,
                    turbulenceStrength * stepSeconds, cameraWorldY, boxSide, valid);
            position = snowWrap(cameraInBox + entryOffset, boxSide);
            vec3 nextCenter = snowNearestOffset(position - cameraInBox, boxSide);
            float entryCircleRadius;
            float entryCavityOpen;
            float entryGround;
            vec3 entryVel = snowBlowingTargetVelocity(nextCenter, ownFall, cameraWorldY, windSpeed, radiusShare,
                    entryCircleRadius, entryCavityOpen, entryGround);
            vec3 drawn = nextCenter + snowFlutterOffset(nextPhase, entryCircleRadius);
            stopped = !valid || (collides != 0 && snowHitId(drawn, flake) != 0u);
            if (stopped) {
                vec2 stoppedWind = windVelocity * snowBrakeWindScaleAt(cameraWorldY + nextCenter.y, centerBrakeHeight);
                nextVel = vec3(stoppedWind.x, windSpeed < 0.1 ? -ownFall : 0.0, stoppedWind.y);
            } else {
                nextVel = entryVel;
            }
        }

        nextState = vec4(position, nextPhase + (stopped ? SNOW_STOPPED_PHASE : 0.0));
        nextSplat = splat;
        nextVelocity = vec4(nextVel, encodedCategory);
        return;
    }

    if (fillState != 0 || roleChanged) {
        int category = snowChooseCategory(snowEntryCategoryUnit(flake, uint(frameCounter)), crystalWeights);
        float ownFall = baseFallSpeed * typeFallShares[category] * snowFlakeFallShare(flake);
        vec3 placed = vec3(snowFlakeUnit(flake, SNOW_SALT_POSITION_X), snowFlakeUnit(flake, SNOW_SALT_POSITION_Y),
                snowFlakeUnit(flake, SNOW_SALT_POSITION_Z)) * boxSide;
        float placedPhase = snowFlakeUnit(flake, SNOW_SALT_FLUTTER_PHASE) * SNOW_TWO_PI;
        vec3 placedCenter = snowNearestOffset(placed - cameraInBox, boxSide);
        float placedCircleRadius;
        vec3 placedVel = snowTargetVelocity(placedCenter, ownFall, cameraWorldY, windSpeed, radiusShare,
                placedCircleRadius);
        vec3 drawn = placedCenter + snowFlutterOffset(placedPhase, placedCircleRadius);
        bool placedInside = collides != 0 && snowHitId(drawn, flake) != 0u;
        if (placedInside) {
            vec2 stoppedWind = windVelocity * snowBrakeWindScaleAt(cameraWorldY + placedCenter.y, centerBrakeHeight);
            placedVel = vec3(stoppedWind.x, -ownFall, stoppedWind.y);
        }
        nextState = vec4(placed, placedPhase + (placedInside ? SNOW_STOPPED_PHASE : 0.0));
        nextSplat = vec4(0.0, 0.0, 0.0, -1.0);
        nextVelocity = vec4(placedVel, float(category));
        return;
    }

    bool stopped = state.w >= SNOW_STOPPED_PHASE && collides != 0;
    float phase = state.w >= SNOW_STOPPED_PHASE ? state.w - SNOW_STOPPED_PHASE : state.w;
    int category = clamp(int(floor(velCat.w + 0.5)), 0, SNOW_CATEGORY_COUNT - 1);
    if (splat.w >= 0.0) {
        float face = floor(splat.w / SNOW_SPLAT_FACE_STRIDE);
        float age = splat.w - face * SNOW_SPLAT_FACE_STRIDE + stepSeconds;
        splat.w = age < splatSeconds ? face * SNOW_SPLAT_FACE_STRIDE + age : -1.0;
    }
    vec3 pathStart = snowNearestOffset(state.xyz - previousCameraInBox, boxSide) - cameraStep;
    float ownFall = baseFallSpeed * typeFallShares[category] * snowFlakeFallShare(flake);
    float circleRadius = flutterRadius * radiusShare;
    float turn = snowFlakeFlutterRate(flake) * stepSeconds;
    vec3 nextVel;
    vec3 step;
    if (stopped) {
        // Stopped flakes move with the wind of their own height under the center column's braking profile, so flakes
        // stopped on roofs and rims above the brake height leave at full wind while flakes below it stay braked:
        vec2 stoppedWind = windVelocity * snowBrakeWindScaleAt(cameraWorldY + pathStart.y, centerBrakeHeight);
        nextVel = vec3(stoppedWind.x, -ownFall, stoppedWind.y);
        step = nextVel * stepSeconds;
    } else {
        vec3 targetVel = snowTargetVelocity(pathStart, ownFall, cameraWorldY, windSpeed, radiusShare, circleRadius);
        float tau = inertiaScale > 0.0 ? inertiaScale * typeResponseSeconds[category] : 0.0;
        snowDragStep(velCat.xyz, targetVel, stepSeconds, tau, nextVel, step);
        if (inertiaScale > 0.0 || turbulenceStrength > 0.0) {
            float flutterMove = length(snowFlutterOffset(phase + turn, circleRadius)
                    - snowFlutterOffset(phase, circleRadius));
            float maxCenterStep = max(SNOW_MINIMUM_CENTER_STEP_BLOCKS, SNOW_MAX_STEP_BLOCKS - flutterMove);
            float stepLength = length(step);
            if (stepLength > maxCenterStep) {
                step *= maxCenterStep / stepLength;
            }
        }
    }

    vec3 position = snowWrap(state.xyz + step, boxSide);
    float nextPhase = mod(phase + turn, SNOW_TWO_PI);
    vec3 pathEnd = pathStart + step;
    if (any(greaterThanEqual(abs(pathEnd), vec3(halfSide)))) {
        category = snowChooseCategory(snowEntryCategoryUnit(flake, uint(frameCounter)), crystalWeights);
        ownFall = baseFallSpeed * typeFallShares[category] * snowFlakeFallShare(flake);
        bool cavityInBox = centerBrakeHeight > SNOW_LEE_NO_HEIGHT_THRESHOLD
                && centerBrakeHeight > cameraWorldY - halfSide;
        if (inertiaScale > 0.0 || turbulenceStrength > 0.0 || hasLeeMap != 0 || cavityInBox) {
            float topVelocityY = -ownFall;
            float bottomVelocityY = -ownFall;
            float topWindScale = snowBrakeWindScaleAt(cameraWorldY + halfSide, centerBrakeHeight);
            float bottomWindScale = snowBrakeWindScaleAt(cameraWorldY - halfSide, centerBrakeHeight);
            if (hasLeeMap != 0) {
                vec2 centerLee = snowLeeSampleAt(vec3(0.0));
                float centerSmooth = snowSmoothHeightAt(vec3(0.0));
                topVelocityY = snowLeeVerticalVelocityAt(cameraWorldY + halfSide, centerLee.x, centerColumn,
                        centerSmooth, centerLee.y, ownFall, windSpeed * topWindScale, leeFallSpeed * topWindScale);
                bottomVelocityY = snowLeeVerticalVelocityAt(cameraWorldY - halfSide, centerLee.x, centerColumn,
                        centerSmooth, centerLee.y, ownFall, windSpeed * bottomWindScale,
                        leeFallSpeed * bottomWindScale);
            }
            topVelocityY += snowCavityDowndraftVelocity(windSpeed, topWindScale);
            bottomVelocityY += snowCavityDowndraftVelocity(windSpeed, bottomWindScale);
            vec3 entryOffset;
            if (turbulenceStrength > 0.0) {
                entryOffset = snowReenterBoxTurbulent(flake, uint(frameCounter),
                        windVelocity.x * stepSeconds, cameraStep.x, topVelocityY * stepSeconds - cameraStep.y,
                        bottomVelocityY * stepSeconds - cameraStep.y, windVelocity.y * stepSeconds, cameraStep.z,
                        cameraWorldY, centerBrakeHeight, turbulenceStrength * stepSeconds, boxSide);
            } else {
                entryOffset = snowReenterBoxOffset(flake, uint(frameCounter),
                        windVelocity.x * stepSeconds, cameraStep.x, topVelocityY * stepSeconds - cameraStep.y,
                        bottomVelocityY * stepSeconds - cameraStep.y, windVelocity.y * stepSeconds, cameraStep.z,
                        cameraWorldY, centerBrakeHeight, 0.0, boxSide);
            }
            position = snowWrap(cameraInBox + entryOffset, boxSide);
        }
        vec3 nextCenter = snowNearestOffset(position - cameraInBox, boxSide);
        float entryCircleRadius;
        vec3 entryVel = snowTargetVelocity(nextCenter, ownFall, cameraWorldY, windSpeed, radiusShare,
                entryCircleRadius);
        vec3 drawn = nextCenter + snowFlutterOffset(nextPhase, entryCircleRadius);
        stopped = collides != 0 && snowHitId(drawn, flake) != 0u;
        if (stopped) {
            vec2 stoppedWind = windVelocity * snowBrakeWindScaleAt(cameraWorldY + nextCenter.y, centerBrakeHeight);
            nextVel = vec3(stoppedWind.x, -ownFall, stoppedWind.y);
        } else {
            nextVel = entryVel;
        }
    } else if (!stopped && collides != 0) {
        vec3 previous = pathStart + snowFlutterOffset(phase, circleRadius);
        vec3 end = pathEnd + snowFlutterOffset(phase + turn, circleRadius);
        int substeps = clamp(int(ceil(length(end - previous) / SNOW_SUBSTEP_BLOCKS)), 1, SNOW_MOST_SUBSTEPS);
        for (int substep = 1; substep <= substeps; substep++) {
            float share = float(substep) / float(substeps);
            vec3 point = pathStart + step * share + snowFlutterOffset(phase + turn * share, circleRadius);
            uint id = snowHitId(point, flake);
            if (id != 0u) {
                stopped = true;
                // A flake that a new block or a newly read cell put inside a shape stops without a splat:
                bool startedInside = substep == 1 && snowHitId(previous, flake) != 0u;
                if (!startedInside && splatSeconds > 0.0 && (id & SNOW_FLUID_FLAG) == 0u) {
                    vec3 hitPoint;
                    int face = snowHitFace(previous, point, flake, hitPoint);
                    splat = vec4(cameraFromSplatOrigin + hitPoint, float(face) * SNOW_SPLAT_FACE_STRIDE);
                }
                vec2 stoppedWind = windVelocity * snowBrakeWindScaleAt(cameraWorldY + pathEnd.y, centerBrakeHeight);
                nextVel = vec3(stoppedWind.x, -ownFall, stoppedWind.y);
                break;
            }
            previous = point;
        }
    }

    nextState = vec4(position, nextPhase + (stopped ? SNOW_STOPPED_PHASE : 0.0));
    nextSplat = splat;
    nextVelocity = vec4(nextVel, float(category));
}
