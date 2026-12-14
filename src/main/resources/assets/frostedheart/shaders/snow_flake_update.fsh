// FHShaders prepends the version line, snow_flakes.glsl and snow_lee.glsl.
// Motion pass for near snowflakes: advances every flake's position, velocity, crystal category, block collision and
// splat into the ping-pong state, splat and velocity targets.
// A flake's state holds its position in the periodic box in xyz and the angle of its flutter circle in w, raised by
// SNOW_STOPPED_PHASE while stopped. Its splat holds the last hit point relative to the fixed splat origin block and in
// w its packed (visibility, face) code times SNOW_SPLAT_FACE_STRIDE plus age in seconds, or -1 when absent. Its
// velocity target holds its center velocity in blocks per second in xyz and its crystal category ordinal in w.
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
// 3D snow-share field for Zone 2 backward entry occlusion (32 to 64 blocks) and highest loaded surface for early-out:
uniform sampler3D snowField;
uniform int hasSnowField;
uniform int fieldMask;
uniform ivec3 shownMin;
uniform ivec3 shownMax;
uniform float highestSurface;
// The fog's eye and share volume for freezing a splat's shelter visibility at the hit:
uniform vec3 fogEye;
uniform vec3 fogEyeFraction;
uniform sampler2D shareVolume;
uniform int hasShareVolume;
uniform ivec3 shareLayout;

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
const int SNOW_REENTRY_INFLOW_FACE_SAMPLES = 4;
const int SNOW_REENTRY_TURB_FACE_SAMPLES = 2;
const float SNOW_SPLAT_LIFT = 0.01;
const float SNOW_SPLAT_SHARE_REACH = 0.5;

// The share of a cell given as an offset from the fog's eye block, as snowWalkCellShare reads the share volume. A cell
// outside the volume counts as open:
float snowCellShare(ivec3 cell) {
    if (any(lessThan(cell, ivec3(-shareLayout.y))) || any(greaterThan(cell, ivec3(shareLayout.x - shareLayout.y - 1)))) {
        return 1.0;
    }
    int slice = cell.y + shareLayout.y;
    int atlasX = cell.x + shareLayout.y + (slice % shareLayout.z) * shareLayout.x;
    int atlasY = cell.z + shareLayout.y + (slice / shareLayout.z) * shareLayout.x;
    return texelFetch(shareVolume, ivec2(atlasX, atlasY), 0).r;
}

// The share at a point given in blocks from the fog's eye block, blended between the eight surrounding cells:
float snowShareAt(vec3 point) {
    vec3 shifted = point - vec3(0.5);
    vec3 base = floor(shifted);
    vec3 weight = shifted - base;
    ivec3 cell = ivec3(base);
    float low = mix(mix(snowCellShare(cell), snowCellShare(cell + ivec3(1, 0, 0)), weight.x),
            mix(snowCellShare(cell + ivec3(0, 0, 1)), snowCellShare(cell + ivec3(1, 0, 1)), weight.x), weight.z);
    float high = mix(mix(snowCellShare(cell + ivec3(0, 1, 0)), snowCellShare(cell + ivec3(1, 1, 0)), weight.x),
            mix(snowCellShare(cell + ivec3(0, 1, 1)), snowCellShare(cell + ivec3(1, 1, 1)), weight.x), weight.z);
    return mix(low, high, weight.y);
}

// How much of a flake shows under the cover at a point given from the fog's eye:
float snowShelterWeight(uint flake, vec3 fromFogEye) {
    float share = hasShareVolume != 0 ? snowShareAt(fogEyeFraction + fromFogEye) : 1.0;
    return clamp((share - snowFlakeShelterThreshold(flake)) / SNOW_SHELTER_SOFTNESS, 0.0, 1.0);
}

// Combined shelter and lee visibility of a splat at the moment it hits a block face:
float snowSplatVisibilityAtHit(uint flake, vec3 hitPoint, int face) {
    vec3 normal = snowFaceNormal(face);
    vec3 center = hitPoint + normal * SNOW_SPLAT_LIFT;
    float shelter = snowShelterWeight(flake, center - fogEye + normal * SNOW_SPLAT_SHARE_REACH);
    return shelter * snowSplatLeeWeight(flake, center, cameraBlock, cameraFraction);
}
const float SNOW_REENTRY_FACE_INSET = 1.0e-3;
const int SNOW_ENTRY_OCCLUSION_ZONE1_MAX_STEPS = 96;
const int SNOW_ENTRY_OCCLUSION_ZONE2_MAX_STEPS = 80;
const float SNOW_ENTRY_OCCLUSION_ZONE2_STEP = 0.95;
const float SNOW_ENTRY_OCCLUSION_VERTICAL_RATIO = 0.05;
const int SNOW_FIELD_SHELTERED = 254;
const int SNOW_FIELD_UNREAD = 255;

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

// Tests whether a camera-block-relative point inside relBlock lies in a filled voxel of a non-full SnowShapes shape:
bool snowBlockVoxelFilled(uint shape, vec3 localPoint, ivec3 relBlock) {
    ivec3 voxel = clamp(ivec3(floor((localPoint - vec3(relBlock)) * 16.0)), ivec3(0), ivec3(15));
    ivec2 texel = ivec2(int(shape % SNOW_SHAPES_PER_ROW) * 16 + voxel.z,
            int(shape / SNOW_SHAPES_PER_ROW) * 16 + voxel.y);
    uint row = texelFetch(shapeRows, texel, 0).r;
    return ((row >> uint(voxel.x)) & 1u) != 0u;
}

// Traces backward from a falling flake's entry point along its mean incoming trajectory (without instantaneous
// turbulence and strictly upward) through Zone 1 (SnowShapeVolume 3D DDA), Zone 2 (SnowField with terrain-following
// hill lift), and Zone 3 (noLeavesHeights) so roofs and walls beyond halfSide stop entering flakes. Matches
// SnowFlakes.isEntryOccluded:
bool snowEntryOccluded(vec3 startOffset, uint flake, vec2 meanWind, float meanDownSpeed, float cameraWorldY) {
    if (snowHitId(startOffset, flake) != 0u) {
        return true;
    }
    float startWorldY = cameraWorldY + startOffset.y;
    if (startWorldY >= highestSurface) {
        return false;
    }
    float safeDown = max(meanDownSpeed, 1.0e-4);
    float horizWind = length(meanWind);
    vec3 rawBaseDir = vec3(-meanWind.x, safeDown, -meanWind.y);
    vec3 baseDir = rawBaseDir / length(rawBaseDir);
    float baseHoriz = length(baseDir.xz);
    bool nearVertical = baseHoriz <= SNOW_ENTRY_OCCLUSION_VERTICAL_RATIO * baseDir.y;

    float zone1Up = safeDown;
    if (hasLeeMap != 0 && !nearVertical && horizWind > 1.0e-4) {
        float localSlope = snowLeeSampleAt(startOffset).y;
        if (localSlope < 0.0) {
            float localSmooth = snowSmoothHeightAt(startOffset);
            if (localSmooth > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
                float heightFade = 1.0 - clamp((startWorldY - localSmooth) / SNOW_TERRAIN_FOLLOW_HEIGHT, 0.0, 1.0);
                zone1Up += (-localSlope) * horizWind * heightFade;
            }
        }
    }
    vec3 rawZ1Dir = vec3(-meanWind.x, zone1Up, -meanWind.y);
    vec3 z1Dir = rawZ1Dir / length(rawZ1Dir);

    vec3 localStart = cameraFraction + startOffset;
    ivec3 relBlock = ivec3(floor(localStart));
    ivec3 cellStep = ivec3(0);
    vec3 tMax = vec3(1.0e30);
    vec3 tDelta = vec3(1.0e30);
    if (z1Dir.x > 1.0e-6) {
        cellStep.x = 1;
        tMax.x = (float(relBlock.x + 1) - localStart.x) / z1Dir.x;
        tDelta.x = 1.0 / z1Dir.x;
    } else if (z1Dir.x < -1.0e-6) {
        cellStep.x = -1;
        tMax.x = (float(relBlock.x) - localStart.x) / z1Dir.x;
        tDelta.x = -1.0 / z1Dir.x;
    }
    if (z1Dir.y > 1.0e-6) {
        cellStep.y = 1;
        tMax.y = (float(relBlock.y + 1) - localStart.y) / z1Dir.y;
        tDelta.y = 1.0 / z1Dir.y;
    }
    if (z1Dir.z > 1.0e-6) {
        cellStep.z = 1;
        tMax.z = (float(relBlock.z + 1) - localStart.z) / z1Dir.z;
        tDelta.z = 1.0 / z1Dir.z;
    } else if (z1Dir.z < -1.0e-6) {
        cellStep.z = -1;
        tMax.z = (float(relBlock.z) - localStart.z) / z1Dir.z;
        tDelta.z = -1.0 / z1Dir.z;
    }

    float tEnter = 0.0;
    for (int stepIndex = 0; stepIndex < SNOW_ENTRY_OCCLUSION_ZONE1_MAX_STEPS; stepIndex++) {
        if (any(lessThan(relBlock, volumeCorner))
                || any(greaterThanEqual(relBlock, volumeCorner + ivec3(SNOW_VOLUME_SIZE)))) {
            break;
        }
        ivec3 worldBlock = cameraBlock + relBlock;
        if (float(worldBlock.y) >= highestSurface) {
            return false;
        }
        float tExit = min(tMax.x, min(tMax.y, tMax.z));
        uint id = texelFetch(shapeVolume, worldBlock & ivec3(SNOW_VOLUME_SIZE - 1), 0).r;
        uint shape = id & SNOW_SHAPE_MASK;
        if (shape != SNOW_EMPTY_SHAPE) {
            bool leafPasses = (id & SNOW_LEAVES_FLAG) != 0u && snowLeafPassUnit(flake, worldBlock) < leafPorosity;
            if (!leafPasses) {
                if (shape == SNOW_FULL_SHAPE) {
                    return true;
                }
                float seg = max(0.0, tExit - tEnter);
                if (snowBlockVoxelFilled(shape, localStart + z1Dir * (tEnter + 0.25 * seg), relBlock)
                        || snowBlockVoxelFilled(shape, localStart + z1Dir * (tEnter + 0.5 * seg), relBlock)
                        || snowBlockVoxelFilled(shape, localStart + z1Dir * (tEnter + 0.75 * seg), relBlock)) {
                    return true;
                }
            }
        }
        if (tMax.x <= tMax.y && tMax.x <= tMax.z) {
            tEnter = tMax.x;
            tMax.x += tDelta.x;
            relBlock.x += cellStep.x;
        } else if (tMax.y <= tMax.z) {
            tEnter = tMax.y;
            tMax.y += tDelta.y;
            relBlock.y += cellStep.y;
        } else {
            tEnter = tMax.z;
            tMax.z += tDelta.z;
            relBlock.z += cellStep.z;
        }
    }

    vec3 rayOffset = startOffset + z1Dir * tEnter;
    if (hasSnowField != 0) {
        for (int stepIndex = 0; stepIndex < SNOW_ENTRY_OCCLUSION_ZONE2_MAX_STEPS; stepIndex++) {
            vec3 local = cameraFraction + rayOffset;
            ivec3 worldBlock = cameraBlock + ivec3(floor(local));
            if (float(worldBlock.y) >= highestSurface) {
                return false;
            }
            if (any(lessThan(worldBlock, shownMin)) || any(greaterThan(worldBlock, shownMax))) {
                break;
            }
            int fieldByte = int(texelFetch(snowField, worldBlock & ivec3(fieldMask), 0).r * 255.0 + 0.5);
            if (fieldByte == SNOW_FIELD_UNREAD) {
                break;
            }
            if (fieldByte >= SNOW_FIELD_SHELTERED) {
                return true;
            }
            if (nearVertical && fieldByte == 0) {
                return false;
            }
            float stepYRate = baseDir.y;
            if (hasLeeMap != 0 && !nearVertical) {
                float leeSlope = snowLeeSampleAt(rayOffset).y;
                if (leeSlope < 0.0) {
                    float smoothH = snowSmoothHeightAt(rayOffset);
                    if (smoothH > SNOW_LEE_NO_HEIGHT_THRESHOLD) {
                        float worldY = cameraWorldY + rayOffset.y;
                        float heightFade = 1.0 - clamp((worldY - smoothH) / SNOW_TERRAIN_FOLLOW_HEIGHT, 0.0, 1.0);
                        stepYRate = baseDir.y + (-leeSlope) * baseHoriz * heightFade;
                    }
                }
            }
            float maxComponent = max(max(abs(baseDir.x), abs(baseDir.z)), abs(stepYRate));
            float stepSize = SNOW_ENTRY_OCCLUSION_ZONE2_STEP / max(maxComponent, 1.0e-4);
            rayOffset += vec3(baseDir.x, stepYRate, baseDir.z) * stepSize;
        }
    }

    float endWorldY = cameraWorldY + rayOffset.y;
    if (endWorldY >= highestSurface) {
        return false;
    }
    if (hasNoLeavesHeights != 0) {
        float columnHeight = snowLeeColumnHeight(rayOffset, cameraBlock, cameraFraction);
        if (columnHeight > SNOW_LEE_NO_HEIGHT_THRESHOLD && endWorldY < columnHeight) {
            return true;
        }
    }
    return false;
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

// Target air-plus-fall velocity, local flutter circle radius, and turbulence-free mean wind/downward speed (for entry
// occlusion) at a flake center offset from the camera:
vec3 snowTargetVelocity(vec3 offsetFromCamera, float ownFall, float cameraWorldY, float windSpeed, float radiusShare,
        out float outCircleRadius, out vec2 outMeanWind, out float outMeanDownSpeed) {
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
    outMeanWind = flakeWind;
    outMeanDownSpeed = max(ownFall, ownFall - min(0.0, sinkVelocity));
    float verticalVelocity = -ownFall;
    if (hasLeeMap != 0) {
        vec2 leeSample = snowLeeSampleAt(offsetFromCamera);
        float localWindSpeed = windSpeed * windScale;
        bool collisionOverhang = snowCollisionOwnsOverhang(flakeWorldY, flakeColumn, collides != 0);
        bool needSmooth = (collides == 0 && flakeWorldY < flakeColumn - SNOW_OVERHANG_MARGIN)
                || (abs(leeSample.y) > 1.0e-6 && localWindSpeed > SNOW_LEE_MINIMUM_WIND_SPEED);
        float flakeSmooth = needSmooth ? snowSmoothHeightAt(offsetFromCamera) : SNOW_LEE_NO_HEIGHT;
        float effectiveLeeHeight = collisionOverhang ? SNOW_LEE_NO_HEIGHT : leeSample.x;
        verticalVelocity = snowLeeVerticalVelocityAt(flakeWorldY, effectiveLeeHeight, flakeColumn, flakeSmooth,
                leeSample.y, ownFall, localWindSpeed, leeFallSpeed * windScale);
    }
    verticalVelocity += sinkVelocity;
    vec3 velocity = vec3(flakeWind.x, verticalVelocity, flakeWind.y);
    if (turbulenceStrength > 0.0) {
        velocity += snowTurbulenceAt(offsetFromCamera) * windScale;
    }
    return velocity;
}

// Drift velocity for a stopped falling flake using its own column's cavity braking height, downdraft, and local
// divergence-free turbulence so stopped flakes match box-face re-entry flux without reading the camera column or
// piling up along crosswind walls. Matches SnowLee.stoppedVelocity:
vec3 snowStoppedVelocity(vec3 offsetFromCamera, float ownFall, float cameraWorldY, float windSpeed) {
    float windScale = 1.0;
    float downdraft = 0.0;
    if (hasCavityMap != 0) {
        float flakeColumn = snowLeeColumnHeight(offsetFromCamera, cameraBlock, cameraFraction);
        vec2 flakeCavity = snowCavitySampleAt(offsetFromCamera, cameraBlock, cameraFraction);
        float flakeBrakeHeight = snowCavityBrakeHeight(flakeCavity.x, flakeCavity.y, flakeColumn);
        windScale = snowBrakeWindScaleAt(cameraWorldY + offsetFromCamera.y, flakeBrakeHeight);
        downdraft = snowCavityDowndraftVelocity(windSpeed, windScale);
    }
    vec3 velocity = vec3(windVelocity.x * windScale, -ownFall + downdraft, windVelocity.y * windScale);
    if (turbulenceStrength > 0.0) {
        velocity += snowTurbulenceAt(offsetFromCamera) * windScale;
    }
    return velocity;
}

// Uniform-flow six-face box re-entry when turbulence, lee and cavity braking are all off:
vec3 snowReenterBoxUniform(uint flake, uint counter, float relStepX, float relStepY, float relStepZ, float side,
        out vec3 outEntryFacePoint) {
    uint reseed = snowHash(flake ^ (counter * 0x9e3779b9u));
    float pickUnit = (float(snowHash(reseed + 1u) >> 8) + 0.5) * (1.0 / 16777216.0);
    float depthUnit = (float(snowHash(reseed + 2u) >> 8) + 0.5) * (1.0 / 16777216.0);
    float firstUnit = (float(snowHash(reseed + 3u) >> 8) + 0.5) * (1.0 / 16777216.0);
    float secondUnit = (float(snowHash(reseed + 4u) >> 8) + 0.5) * (1.0 / 16777216.0);
    float halfSide = 0.5 * side;
    float fluxX = abs(relStepX);
    float fluxTop = max(0.0, -relStepY);
    float fluxBottom = max(0.0, relStepY);
    float fluxZ = abs(relStepZ);
    float totalFlux = fluxX + fluxTop + fluxBottom + fluxZ;
    if (!(totalFlux > 1.0e-6) || max(max(fluxX, fluxZ), max(fluxTop, fluxBottom)) >= side) {
        vec3 uniformPos = (vec3(depthUnit, firstUnit, secondUnit) - vec3(0.5)) * side;
        outEntryFacePoint = uniformPos;
        return uniformPos;
    }
    float pick = pickUnit * totalFlux;
    if (pick < fluxX) {
        float inwardSign = relStepX > 0.0 ? 1.0 : -1.0;
        float faceX = -inwardSign * halfSide;
        float y = (firstUnit - 0.5) * side;
        float z = (secondUnit - 0.5) * side;
        outEntryFacePoint = vec3(faceX + inwardSign * SNOW_REENTRY_FACE_INSET, y, z);
        return vec3(faceX + inwardSign * depthUnit * fluxX, y, z);
    }
    if (pick < fluxX + fluxTop) {
        float x = (firstUnit - 0.5) * side;
        float z = (secondUnit - 0.5) * side;
        outEntryFacePoint = vec3(x, halfSide - SNOW_REENTRY_FACE_INSET, z);
        return vec3(x, halfSide - depthUnit * fluxTop, z);
    }
    if (pick < fluxX + fluxTop + fluxBottom) {
        float x = (firstUnit - 0.5) * side;
        float z = (secondUnit - 0.5) * side;
        outEntryFacePoint = vec3(x, -halfSide + SNOW_REENTRY_FACE_INSET, z);
        return vec3(x, -halfSide + depthUnit * fluxBottom, z);
    }
    float inwardSign = relStepZ > 0.0 ? 1.0 : -1.0;
    float faceZ = -inwardSign * halfSide;
    float x = (firstUnit - 0.5) * side;
    float y = (secondUnit - 0.5) * side;
    outEntryFacePoint = vec3(x, y, faceZ + inwardSign * SNOW_REENTRY_FACE_INSET);
    return vec3(x, y, faceZ + inwardSign * depthUnit * fluxZ);
}

int snowReentryFaceSampleCount(float maxMeanInward, float turbStep) {
    if (maxMeanInward > 1.0e-7) {
        return SNOW_REENTRY_INFLOW_FACE_SAMPLES;
    }
    if (turbStep > 0.0) {
        return SNOW_REENTRY_TURB_FACE_SAMPLES;
    }
    return 0;
}

// Local inward relative step along one box face normal at facePoint, evaluating only the fields needed for that axis:
float snowFaceLocalInward(vec3 facePoint, int axis, float inwardSign, float ownFall, float cameraWorldY,
        float windSpeed) {
    float faceWorldY = cameraWorldY + facePoint.y;
    float windScale = 1.0;
    float flakeColumn = SNOW_LEE_NO_HEIGHT;
    float sinkVelocity = 0.0;
    if (hasCavityMap != 0 || (axis == 1 && hasLeeMap != 0)) {
        flakeColumn = snowLeeColumnHeight(facePoint, cameraBlock, cameraFraction);
    }
    if (hasCavityMap != 0) {
        vec2 flakeCavity = snowCavitySampleAt(facePoint, cameraBlock, cameraFraction);
        float flakeBrakeHeight = snowCavityBrakeHeight(flakeCavity.x, flakeCavity.y, flakeColumn);
        windScale = snowBrakeWindScaleAt(faceWorldY, flakeBrakeHeight);
        if (axis == 1) {
            sinkVelocity = snowCavitySinkVelocity(facePoint, cameraBlock, cameraFraction, flakeBrakeHeight, windScale,
                    windVelocity) + snowCavityDowndraftVelocity(windSpeed, windScale);
        }
    }
    vec3 localTurb = turbulenceStrength > 0.0 ? snowTurbulenceAt(facePoint) * (windScale * stepSeconds) : vec3(0.0);
    if (axis == 0) {
        return (windVelocity.x * windScale * stepSeconds + localTurb.x - cameraStep.x) * inwardSign;
    }
    if (axis == 2) {
        return (windVelocity.y * windScale * stepSeconds + localTurb.z - cameraStep.z) * inwardSign;
    }
    float verticalVelocity = -ownFall;
    if (hasLeeMap != 0) {
        vec2 leeSample = snowLeeSampleAt(facePoint);
        float localWindSpeed = windSpeed * windScale;
        bool collisionOverhang = snowCollisionOwnsOverhang(faceWorldY, flakeColumn, collides != 0);
        bool needSmooth = (collides == 0 && faceWorldY < flakeColumn - SNOW_OVERHANG_MARGIN)
                || (abs(leeSample.y) > 1.0e-6 && localWindSpeed > SNOW_LEE_MINIMUM_WIND_SPEED);
        float flakeSmooth = needSmooth ? snowSmoothHeightAt(facePoint) : SNOW_LEE_NO_HEIGHT;
        float effectiveLeeHeight = collisionOverhang ? SNOW_LEE_NO_HEIGHT : leeSample.x;
        verticalVelocity = snowLeeVerticalVelocityAt(faceWorldY, effectiveLeeHeight, flakeColumn, flakeSmooth, leeSample.y,
                ownFall, localWindSpeed, leeFallSpeed * windScale);
    }
    verticalVelocity += sinkVelocity;
    return (verticalVelocity * stepSeconds + localTurb.y - cameraStep.y) * inwardSign;
}

// Places a flake leaving the box onto one of the six faces weighted by its own local inward velocity
// max(0, (v_target(p) - v_camera) . n_in) via stratified per-face weighted reservoir sampling without reading the
// camera column, matching SnowLee.reenterBoxVolumetric:
vec3 snowReenterBoxVolumetric(uint flake, uint counter, float ownFall, float cameraWorldY, float windSpeed,
        float side, out vec3 outEntryFacePoint) {
    float halfSide = 0.5 * side;
    float windStepX = windVelocity.x * stepSeconds;
    float windStepZ = windVelocity.y * stepSeconds;
    float ownFallStep = ownFall * stepSeconds;
    float turbStep = turbulenceStrength * stepSeconds;
    float safeDowndraft = cavityDowndraft > 0.0 ? min(1.0, cavityDowndraft) : 0.0;
    float cavityDownStep = hasCavityMap != 0
            ? windSpeed * (safeDowndraft + SNOW_CAVITY_SLOPE_LIMIT) * stepSeconds : 0.0;
    float leeDownStep = hasLeeMap != 0
            ? max(0.0, leeFallSpeed - ownFall) * stepSeconds + windSpeed * stepSeconds : 0.0;
    float leeUpStep = hasLeeMap != 0 ? windSpeed * stepSeconds : 0.0;

    float maxNegX = windStepX - cameraStep.x;
    float maxPosX = -(windStepX - cameraStep.x);
    float maxNegZ = windStepZ - cameraStep.z;
    float maxPosZ = -(windStepZ - cameraStep.z);
    if (hasCavityMap != 0) {
        maxNegX = max(maxNegX, windStepX * SNOW_CAVITY_WIND_FLOOR - cameraStep.x);
        maxPosX = max(maxPosX, -(windStepX * SNOW_CAVITY_WIND_FLOOR - cameraStep.x));
        maxNegZ = max(maxNegZ, windStepZ * SNOW_CAVITY_WIND_FLOOR - cameraStep.z);
        maxPosZ = max(maxPosZ, -(windStepZ * SNOW_CAVITY_WIND_FLOOR - cameraStep.z));
    }
    float maxTop = ownFallStep + cavityDownStep + leeDownStep + cameraStep.y;
    float maxBottom = -ownFallStep + leeUpStep - cameraStep.y;

    int faceSamples[6];
    faceSamples[0] = snowReentryFaceSampleCount(maxNegX, turbStep);
    faceSamples[1] = snowReentryFaceSampleCount(maxPosX, turbStep);
    faceSamples[2] = snowReentryFaceSampleCount(maxTop, turbStep);
    faceSamples[3] = snowReentryFaceSampleCount(maxBottom, turbStep);
    faceSamples[4] = snowReentryFaceSampleCount(maxNegZ, turbStep);
    faceSamples[5] = snowReentryFaceSampleCount(maxPosZ, turbStep);
    int totalSamples = faceSamples[0] + faceSamples[1] + faceSamples[2] + faceSamples[3]
            + faceSamples[4] + faceSamples[5];
    float maxEnvelope = max(max(max(0.0, maxNegX), max(0.0, maxPosX)),
            max(max(max(0.0, maxTop), max(0.0, maxBottom)), max(max(0.0, maxNegZ), max(0.0, maxPosZ)))) + turbStep;
    if (totalSamples <= 0 || maxEnvelope >= side) {
        uint reseed = snowHash(flake ^ (counter * 0x9e3779b9u));
        float depthUnit = (float(snowHash(reseed + 2u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float firstUnit = (float(snowHash(reseed + 3u) >> 8) + 0.5) * (1.0 / 16777216.0);
        float secondUnit = (float(snowHash(reseed + 4u) >> 8) + 0.5) * (1.0 / 16777216.0);
        vec3 uniformPos = (vec3(depthUnit, firstUnit, secondUnit) - vec3(0.5)) * side;
        outEntryFacePoint = uniformPos;
        return uniformPos;
    }

    float weightSum = 0.0;
    bool found = false;
    vec3 bestPos = vec3(0.0);
    vec3 bestFace = vec3(0.0);
    bool hasFallback = false;
    vec3 fallbackPos = vec3(0.0);
    vec3 fallbackFace = vec3(0.0);
    float fallbackInward = -1.0e30;
    int candidateIndex = 0;
    bool checkInteriorHorizontal = hasCavityMap != 0 || turbulenceStrength > 0.0;

    for (int face = 0; face < 6; face++) {
        int sampleCount = faceSamples[face];
        if (sampleCount <= 0) {
            continue;
        }
        float invCount = 1.0 / float(sampleCount);
        int axis = face < 2 ? 0 : (face < 4 ? 1 : 2);
        float inwardSign = (face == 0 || face == 3 || face == 4) ? 1.0 : -1.0;
        vec3 inwardNormal = axis == 0 ? vec3(inwardSign, 0.0, 0.0)
                : (axis == 1 ? vec3(0.0, inwardSign, 0.0) : vec3(0.0, 0.0, inwardSign));
        bool checkInterior = axis != 1 && checkInteriorHorizontal;
        for (int sampleIndex = 0; sampleIndex < sampleCount; sampleIndex++) {
            uint reseed = snowHash(flake ^ (counter * 0x9e3779b9u) ^ (uint(candidateIndex) * 0x85ebca6bu));
            candidateIndex++;
            float depthUnit = (float(snowHash(reseed + 2u) >> 8) + 0.5) * (1.0 / 16777216.0);
            float firstUnit = (float(snowHash(reseed + 3u) >> 8) + 0.5) * (1.0 / 16777216.0);
            float secondUnit = (float(snowHash(reseed + 4u) >> 8) + 0.5) * (1.0 / 16777216.0);
            float selectUnit = (float(snowHash(reseed + 6u) >> 8) + 0.5) * (1.0 / 16777216.0);
            vec3 facePoint;
            if (axis == 0) {
                facePoint = vec3(-inwardSign * halfSide, (firstUnit - 0.5) * side, (secondUnit - 0.5) * side);
            } else if (axis == 1) {
                facePoint = vec3((firstUnit - 0.5) * side, -inwardSign * halfSide, (secondUnit - 0.5) * side);
            } else {
                facePoint = vec3((firstUnit - 0.5) * side, (secondUnit - 0.5) * side, -inwardSign * halfSide);
            }
            vec3 probePoint = facePoint + inwardNormal * SNOW_REENTRY_FACE_INSET;
            float localInward = snowFaceLocalInward(probePoint, axis, inwardSign, ownFall, cameraWorldY, windSpeed);
            if (!hasFallback || localInward > fallbackInward) {
                float fallbackDepth = depthUnit * min(max(0.0, localInward), side);
                fallbackPos = clamp(facePoint + inwardNormal * fallbackDepth, vec3(-halfSide), vec3(halfSide));
                fallbackFace = probePoint;
                fallbackInward = localInward;
                hasFallback = true;
            }
            if (localInward > 0.0) {
                float effectiveInward = localInward;
                float depth = depthUnit * min(localInward, side);
                vec3 candidatePos = clamp(facePoint + inwardNormal * depth, vec3(-halfSide), vec3(halfSide));
                if (checkInterior) {
                    float interiorInward = snowFaceLocalInward(candidatePos, axis, inwardSign, ownFall, cameraWorldY,
                            windSpeed);
                    effectiveInward = min(localInward, max(0.0, interiorInward));
                    if (effectiveInward > 0.0) {
                        depth = depthUnit * min(effectiveInward, side);
                        candidatePos = clamp(facePoint + inwardNormal * depth, vec3(-halfSide), vec3(halfSide));
                    }
                }
                if (effectiveInward > 0.0) {
                    float weight = effectiveInward * invCount;
                    weightSum += weight;
                    if (!found || selectUnit * weightSum < weight) {
                        bestPos = candidatePos;
                        bestFace = probePoint;
                        found = true;
                    }
                }
            }
        }
    }

    if (found) {
        outEntryFacePoint = bestFace;
        return bestPos;
    }
    outEntryFacePoint = fallbackFace;
    return fallbackPos;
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
        if (abs(leeSample.y) > 1.0e-6) {
            float flakeSmooth = snowSmoothHeightAt(offsetFromCamera);
            float fade = clamp(1.0 - max(0.0, flakeWorldY - flakeSmooth) / SNOW_TERRAIN_FOLLOW_HEIGHT, 0.0, 1.0);
            terrainFollow = leeSample.y * windSpeed * windScale * fade;
        }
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
        vec3 blowingStoppedVel = vec3(windVelocity.x, windSpeed < 0.1 ? -ownFall : 0.0, windVelocity.y);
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
                placedVel = blowingStoppedVel;
            }
            nextState = vec4(placed, placedPhase + (placedStopped ? SNOW_STOPPED_PHASE : 0.0));
            nextSplat = vec4(0.0, 0.0, 0.0, -1.0);
            nextVelocity = vec4(placedVel, encodedCategory);
            return;
        }

        bool stopped = state.w >= SNOW_STOPPED_PHASE;
        float phase = stopped ? state.w - SNOW_STOPPED_PHASE : state.w;
        if (splat.w >= 0.0) {
            float code = floor(splat.w / SNOW_SPLAT_FACE_STRIDE);
            float age = splat.w - code * SNOW_SPLAT_FACE_STRIDE + stepSeconds;
            splat.w = age < splatSeconds ? code * SNOW_SPLAT_FACE_STRIDE + age : -1.0;
        }
        vec3 pathStart = snowNearestOffset(state.xyz - previousCameraInBox, boxSide) - cameraStep;
        float circleRadius = flutterRadius * radiusShare;
        float currentCavityOpen = 1.0;
        float currentGround = SNOW_LEE_NO_HEIGHT;
        float turn = snowFlakeFlutterRate(flake) * stepSeconds;
        vec3 nextVel;
        vec3 step;
        if (stopped) {
            nextVel = blowingStoppedVel;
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
                                nextVel = blowingStoppedVel;
                            }
                            break;
                        }
                        stopped = true;
                        if (splatSeconds > 0.0) {
                            float visibility = snowSplatVisibilityAtHit(flake, hitPoint, face);
                            if (visibility * float(SNOW_SPLAT_VISIBILITY_STEPS) >= 0.5) {
                                splat = vec4(cameraFromSplatOrigin + hitPoint, snowNewSplatW(face, visibility));
                            }
                        }
                    } else {
                        stopped = true;
                    }
                    nextVel = blowingStoppedVel;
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
                nextVel = blowingStoppedVel;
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
        vec2 placedMeanWind;
        float placedMeanDown;
        vec3 placedVel = snowTargetVelocity(placedCenter, ownFall, cameraWorldY, windSpeed, radiusShare,
                placedCircleRadius, placedMeanWind, placedMeanDown);
        vec3 drawn = placedCenter + snowFlutterOffset(placedPhase, placedCircleRadius);
        bool placedInside = collides != 0
                && snowEntryOccluded(drawn, flake, placedMeanWind, placedMeanDown, cameraWorldY);
        if (placedInside) {
            placedVel = snowStoppedVelocity(placedCenter, ownFall, cameraWorldY, windSpeed);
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
        float code = floor(splat.w / SNOW_SPLAT_FACE_STRIDE);
        float age = splat.w - code * SNOW_SPLAT_FACE_STRIDE + stepSeconds;
        splat.w = age < splatSeconds ? code * SNOW_SPLAT_FACE_STRIDE + age : -1.0;
    }
    vec3 pathStart = snowNearestOffset(state.xyz - previousCameraInBox, boxSide) - cameraStep;
    float ownFall = baseFallSpeed * typeFallShares[category] * snowFlakeFallShare(flake);
    float circleRadius = flutterRadius * radiusShare;
    float turn = snowFlakeFlutterRate(flake) * stepSeconds;
    vec3 nextVel;
    vec3 step;
    if (stopped) {
        nextVel = snowStoppedVelocity(pathStart, ownFall, cameraWorldY, windSpeed);
        step = nextVel * stepSeconds;
    } else {
        vec2 unusedMeanWind;
        float unusedMeanDown;
        vec3 targetVel = snowTargetVelocity(pathStart, ownFall, cameraWorldY, windSpeed, radiusShare, circleRadius,
                unusedMeanWind, unusedMeanDown);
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
        vec3 entryFacePoint = vec3(0.0);
        bool hasEntryFace = false;
        if (turbulenceStrength > 0.0 || hasLeeMap != 0 || hasCavityMap != 0) {
            vec3 entryOffset = snowReenterBoxVolumetric(flake, uint(frameCounter), ownFall, cameraWorldY, windSpeed,
                    boxSide, entryFacePoint);
            position = snowWrap(cameraInBox + entryOffset, boxSide);
            hasEntryFace = true;
        } else if (inertiaScale > 0.0) {
            vec3 entryOffset = snowReenterBoxUniform(flake, uint(frameCounter),
                    windVelocity.x * stepSeconds - cameraStep.x, -ownFall * stepSeconds - cameraStep.y,
                    windVelocity.y * stepSeconds - cameraStep.z, boxSide, entryFacePoint);
            position = snowWrap(cameraInBox + entryOffset, boxSide);
            hasEntryFace = true;
        }
        vec3 nextCenter = snowNearestOffset(position - cameraInBox, boxSide);
        float entryCircleRadius;
        vec2 entryMeanWind;
        float entryMeanDown;
        vec3 entryVel = snowTargetVelocity(nextCenter, ownFall, cameraWorldY, windSpeed, radiusShare,
                entryCircleRadius, entryMeanWind, entryMeanDown);
        vec3 drawn = nextCenter + snowFlutterOffset(nextPhase, entryCircleRadius);
        bool faceBlocked = collides != 0 && hasEntryFace && snowHitId(entryFacePoint, flake) != 0u;
        stopped = faceBlocked
                || (collides != 0 && snowEntryOccluded(drawn, flake, entryMeanWind, entryMeanDown, cameraWorldY));
        if (stopped) {
            nextVel = snowStoppedVelocity(nextCenter, ownFall, cameraWorldY, windSpeed);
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
                    float visibility = snowSplatVisibilityAtHit(flake, hitPoint, face);
                    if (visibility * float(SNOW_SPLAT_VISIBILITY_STEPS) >= 0.5) {
                        splat = vec4(cameraFromSplatOrigin + hitPoint, snowNewSplatW(face, visibility));
                    }
                }
                nextVel = snowStoppedVelocity(pathEnd, ownFall, cameraWorldY, windSpeed);
                break;
            }
            previous = point;
        }
    }

    nextState = vec4(position, nextPhase + (stopped ? SNOW_STOPPED_PHASE : 0.0));
    nextSplat = splat;
    nextVelocity = vec4(nextVel, float(category));
}
