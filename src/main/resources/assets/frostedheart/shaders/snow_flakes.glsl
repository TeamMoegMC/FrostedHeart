// What every snowflake keeps for its whole life, derived from its index by hashes, as SnowFlakes does in Java.
// FHShaders prepends it to the update and the draw of the snowflakes.
// A flake's index is its texel in the state texture, row by row.

// The texels per row of the state texture, as SnowFlakes.STATE_WIDTH:
const int SNOW_STATE_WIDTH = 512;
const float SNOW_TWO_PI = 6.28318530718;
// The salts that make the hashes of one flake independent, as the SALT constants of SnowFlakes:
const uint SNOW_SALT_LEE = 0u;
const uint SNOW_SALT_POSITION_X = 1u;
const uint SNOW_SALT_POSITION_Y = 2u;
const uint SNOW_SALT_POSITION_Z = 3u;
const uint SNOW_SALT_FLUTTER_PHASE = 4u;
const uint SNOW_SALT_FALL = 5u;
const uint SNOW_SALT_SIZE = 6u;
const uint SNOW_SALT_FLUTTER_PERIOD = 7u;
const uint SNOW_SALT_FLUTTER_TURN = 8u;
const uint SNOW_SALT_FLUTTER_RADIUS = 9u;
const uint SNOW_SALT_BRIGHTNESS = 10u;
const uint SNOW_SALT_SHELTER = 11u;
const uint SNOW_SALT_SHAPE = 12u;
const uint SNOW_SALT_TURN = 13u;
const uint SNOW_SALT_TILT = 14u;
const uint SNOW_SALT_LEAVES = 15u;
// What the angle of a flake's flutter circle in its state is raised by while the flake is stopped, more than a full
// circle, as SnowFlakes.STOPPED_PHASE:
const float SNOW_STOPPED_PHASE = 8.0;
// The step between packed (visibility, face) codes in the w of a splat, which holds the seconds since the hit below
// it, as SnowFlakes.SPLAT_FACE_STRIDE, SPLAT_FACE_COUNT and SPLAT_VISIBILITY_STEPS:
const float SNOW_SPLAT_FACE_STRIDE = 16.0;
const int SNOW_SPLAT_FACE_COUNT = 6;
const int SNOW_SPLAT_VISIBILITY_STEPS = 31;
// The spreads of a flake's own values around the settings, as SnowFlakes:
const float SNOW_SLOWEST_FALL_SHARE = 0.6666667;
const float SNOW_FASTEST_FALL_SHARE = 1.3333333;
const float SNOW_SMALLEST_SIZE_SHARE = 0.5;
const float SNOW_LARGEST_SIZE_SHARE = 2.5;
const float SNOW_SIZE_SKEW = 3.0;
const float SNOW_SHORTEST_FLUTTER_PERIOD = 1.2;
const float SNOW_LONGEST_FLUTTER_PERIOD = 3.0;
const float SNOW_SMALLEST_FLUTTER_RADIUS_SHARE = 0.5;
const float SNOW_LARGEST_FLUTTER_RADIUS_SHARE = 1.5;
const float SNOW_DIMMEST_BRIGHTNESS_SHARE = 0.85;
const float SNOW_BRIGHTEST_BRIGHTNESS_SHARE = 1.15;
// The width of the share over which a flake fades out under cover, as SnowFlakes.SHELTER_SOFTNESS:
const float SNOW_SHELTER_SOFTNESS = 0.25;
// The crystal categories and shapes that flakes take, as SnowFlakes:
const int SNOW_CATEGORY_COUNT = 6;
const int SNOW_SHAPES_PER_CATEGORY = 8;
const int SNOW_SHAPE_COUNT = 48;
const float SNOW_DRAW_SHAPE_STRIDE = 8.0;
const float SNOW_MAX_STEP_BLOCKS = 3.5;
const float SNOW_MINIMUM_CENTER_STEP_BLOCKS = 0.25;
const float SNOW_INFLOW_TURBULENCE_FACTOR = 0.63661977;
// Two-scale periodic turbulence tile periods and RMS-preserving weights, as SnowTurbulence:
const float SNOW_TURB_PRIMARY_TILE = 64.0;
const float SNOW_TURB_SECONDARY_TILE = 41.0;
const float SNOW_TURB_PRIMARY_WEIGHT = 0.70710678;
const float SNOW_TURB_SECONDARY_WEIGHT = 0.70710678;
// Blowing grain capacity, category tag and ground-layer bounds, as SnowFlakes:
const int SNOW_CAPACITY = 131072;
const int SNOW_CATEGORY_FRAGMENT = 2;
const float SNOW_BLOWING_CATEGORY_OFFSET = 8.0;
const float SNOW_BLOWING_ENTRY_HEIGHT_MULTIPLES = 3.0;
const float SNOW_BLOWING_LAYER_TOP_MULTIPLES = 4.0;
const float SNOW_BLOWING_GROUND_FLUX_HEIGHT_MULTIPLES = 2.0;
const float SNOW_BLOWING_TURBULENCE_HORIZONTAL_REPEAT = 2.0;
const float SNOW_BLOWING_TURBULENCE_VERTICAL_ASPECT_PER_SCALE = 0.12;
const float SNOW_BLOWING_TURBULENCE_MIN_VERTICAL_ASPECT = 0.06;
const float SNOW_BLOWING_TURBULENCE_MAX_VERTICAL_ASPECT = 0.40;
const float SNOW_BLOWING_GRAIN_GROUND_CLEARANCE = 0.08;
const float SNOW_BLOWING_GROUND_FADE_HEIGHT = 0.2;
const float SNOW_BLOWING_GRAIN_MINIMUM_SIZE = 0.03;
const float SNOW_BLOWING_GRAIN_MINIMUM_DIAMETER = 0.02;

// The 32-bit mix of a value, as SnowFlakes.hash:
uint snowHash(uint value) {
    uint mixed = value;
    mixed ^= mixed >> 16;
    mixed *= 0x7feb352du;
    mixed ^= mixed >> 15;
    mixed *= 0x846ca68bu;
    mixed ^= mixed >> 16;
    return mixed;
}

// A number from 0 to just below 1 that only the flake and the salt decide, as SnowFlakes.unit:
float snowFlakeUnit(uint flake, uint salt) {
    return float(snowHash(flake * 16u + salt) >> 8) * (1.0 / 16777216.0);
}

uint snowFlakeIndex(ivec2 texel) {
    return uint(texel.y * SNOW_STATE_WIDTH + texel.x);
}

// The flake's fall speed as a share of the median fall speed:
float snowFlakeFallShare(uint flake) {
    return mix(SNOW_SLOWEST_FALL_SHARE, SNOW_FASTEST_FALL_SHARE, snowFlakeUnit(flake, SNOW_SALT_FALL));
}

// The flake's width as a share of the mean width, mostly small with a few large clumps:
float snowFlakeSizeShare(uint flake) {
    return mix(SNOW_SMALLEST_SIZE_SHARE, SNOW_LARGEST_SIZE_SHARE,
            pow(snowFlakeUnit(flake, SNOW_SALT_SIZE), SNOW_SIZE_SKEW));
}

// The shape the flake takes, as SnowFlakes.shapeIndex:
int snowFlakeShapeIndex(uint flake) {
    return int(snowHash(flake * 16u + SNOW_SALT_SHAPE) % uint(SNOW_SHAPE_COUNT));
}

// The shape layer within the flake's crystal category, as SnowFlakes.shapeIndexForCategory:
int snowFlakeShapeForCategory(uint flake, int category) {
    int clamped = clamp(category, 0, SNOW_CATEGORY_COUNT - 1);
    return clamped * SNOW_SHAPES_PER_CATEGORY
            + int(snowHash(flake * 16u + SNOW_SALT_SHAPE) % uint(SNOW_SHAPES_PER_CATEGORY));
}

// The clump shape layer for a splat, depending only on flake index, as SnowFlakes.splatShapeIndex:
int snowSplatShapeIndex(uint flake) {
    return snowFlakeShapeForCategory(flake, 0);
}

// Independent uniform hash in [0, 1) for choosing a crystal category on entry, as SnowFlakes.entryCategoryUnit:
float snowEntryCategoryUnit(uint flake, uint counter) {
    uint reseed = snowHash(flake ^ (counter * 0x9e3779b9u));
    return float(snowHash(reseed + 5u) >> 8) * (1.0 / 16777216.0);
}

// Picks a crystal category ordinal from a uniform hash unit and weights summing to 1, as SnowCrystalMix.chooseCategory:
int snowChooseCategory(float unit, float weights[SNOW_CATEGORY_COUNT]) {
    float cumulative = 0.0;
    int lastPositive = 0;
    for (int category = 0; category < SNOW_CATEGORY_COUNT; category++) {
        float weight = weights[category];
        if (weight > 0.0) {
            lastPositive = category;
            cumulative += weight;
            if (unit < cumulative) {
                return category;
            }
        }
    }
    return lastPositive;
}

// The radians per second at which the flake circles while it falls, with a sign for the way it turns:
float snowFlakeFlutterRate(uint flake) {
    float period = mix(SNOW_SHORTEST_FLUTTER_PERIOD, SNOW_LONGEST_FLUTTER_PERIOD,
            snowFlakeUnit(flake, SNOW_SALT_FLUTTER_PERIOD));
    float turn = snowFlakeUnit(flake, SNOW_SALT_FLUTTER_TURN) < 0.5 ? -1.0 : 1.0;
    return turn * SNOW_TWO_PI / period;
}

// The radius of the flake's circle as a share of the flutter setting:
float snowFlakeFlutterRadiusShare(uint flake) {
    return mix(SNOW_SMALLEST_FLUTTER_RADIUS_SHARE, SNOW_LARGEST_FLUTTER_RADIUS_SHARE,
            snowFlakeUnit(flake, SNOW_SALT_FLUTTER_RADIUS));
}

float snowFlakeBrightnessShare(uint flake) {
    return mix(SNOW_DIMMEST_BRIGHTNESS_SHARE, SNOW_BRIGHTEST_BRIGHTNESS_SHARE,
            snowFlakeUnit(flake, SNOW_SALT_BRIGHTNESS));
}

// The snow share below which the flake is hidden under cover, from 0 to 1 - SNOW_SHELTER_SOFTNESS:
float snowFlakeShelterThreshold(uint flake) {
    return snowFlakeUnit(flake, SNOW_SALT_SHELTER) * (1.0 - SNOW_SHELTER_SOFTNESS);
}

// The lee share below which the flake is hidden in a lee, from 0 to 1 - SNOW_SHELTER_SOFTNESS:
float snowFlakeLeeThreshold(uint flake) {
    return snowFlakeUnit(flake, SNOW_SALT_LEE) * (1.0 - SNOW_SHELTER_SOFTNESS);
}

// A position wrapped into the box of the given side, from 0 up to the side:
vec3 snowWrap(vec3 position, float side) {
    return position - side * floor(position / side);
}

// The offset of the copy nearest the camera, given a position minus the camera's position in the box, as
// SnowFlakes.nearestCopyOffset:
vec3 snowNearestOffset(vec3 offset, float side) {
    return offset - side * floor(offset / side + 0.5);
}

// Where a flake sits on its flutter circle, from the point its path passes:
vec3 snowFlutterOffset(float phase, float circleRadius) {
    return vec3(cos(phase), 0.0, sin(phase)) * circleRadius;
}

// Vertical aspect ratio alpha for divergence-free blowing-layer turbulence squashing, as
// SnowFlakes.blowingTurbulenceVerticalAspect:
float snowBlowingTurbulenceVerticalAspect(float blowingHeightScale) {
    float safeScale = max(0.5, blowingHeightScale);
    return clamp(SNOW_BLOWING_TURBULENCE_VERTICAL_ASPECT_PER_SCALE * safeScale,
            SNOW_BLOWING_TURBULENCE_MIN_VERTICAL_ASPECT, SNOW_BLOWING_TURBULENCE_MAX_VERTICAL_ASPECT);
}

// Entry height in blocks above local ground from the truncated exponential profile over [0, 3 * blowingHeightScale],
// as SnowFlakes.blowingGrainEntryHeight:
float snowBlowingGrainEntryHeight(float unit, float blowingHeightScale) {
    if (!(blowingHeightScale > 0.0)) {
        return 0.0;
    }
    float factor = 1.0 - exp(-SNOW_BLOWING_ENTRY_HEIGHT_MULTIPLES);
    float inside = max(1.0e-7, 1.0 - clamp(unit, 0.0, 1.0) * factor);
    return -blowingHeightScale * log(inside);
}

// Encodes a new splat's face (0..5) and visibility in [0, 1] at age 0 into splat.w, as SnowFlakes.newSplatW:
float snowNewSplatW(int face, float visibility) {
    int level = int(floor(clamp(visibility, 0.0, 1.0) * float(SNOW_SPLAT_VISIBILITY_STEPS) + 0.5));
    return float(level * SNOW_SPLAT_FACE_COUNT + face) * SNOW_SPLAT_FACE_STRIDE;
}

// The packed (visibility, face) code stored above age in splat.w, as SnowFlakes.splatCode:
int snowSplatCode(float w) {
    return int(floor(w / SNOW_SPLAT_FACE_STRIDE));
}

// The block face (0..5) decoded from a splat code, as SnowFlakes.splatFace:
int snowSplatFace(int code) {
    return code % SNOW_SPLAT_FACE_COUNT;
}

// The quantized visibility in [0, 1] decoded from a splat code, as SnowFlakes.splatVisibility:
float snowSplatVisibility(int code) {
    return float(code / SNOW_SPLAT_FACE_COUNT) / float(SNOW_SPLAT_VISIBILITY_STEPS);
}

// The outward normal of a block face numbered as Direction.get3DDataValue:
vec3 snowFaceNormal(int face) {
    if (face == 0) {
        return vec3(0.0, -1.0, 0.0);
    }
    if (face == 1) {
        return vec3(0.0, 1.0, 0.0);
    }
    if (face == 2) {
        return vec3(0.0, 0.0, -1.0);
    }
    if (face == 3) {
        return vec3(0.0, 0.0, 1.0);
    }
    return face == 4 ? vec3(-1.0, 0.0, 0.0) : vec3(1.0, 0.0, 0.0);
}
