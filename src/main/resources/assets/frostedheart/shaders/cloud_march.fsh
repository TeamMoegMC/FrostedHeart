#version 150

// Volumetric cloud ray-march into one face of the RGBA16F cubemap.
// Output rgb holds unscaled linear cloud radiance (lightScale is applied in calculated_sky.fsh to avoid FP16 night
// subnormal banding), and output a holds linear transmittance T_cloud in [0, 1].

uniform sampler3D shapeNoise;
uniform sampler2D weatherMap;

uniform int faceIndex;
uniform float faceSize;
uniform vec3 cameraPosition;
uniform float baseAltitude;
uniform float thickness;
uniform float curvatureRadius;
uniform float parallaxScale;
uniform vec3 sunDirection;
uniform vec2 cloudScroll;
uniform float morphPhase;
uniform vec2 windDirection;
uniform float globalCoverage;
uniform float globalCloudType;
uniform float globalDensityScale;

out vec4 fragColor;

const float FINE_STEP_COUNT = 48.0;
const int MAX_ITERATIONS = 64;
const float MIN_TRANSMITTANCE = 6.0e-5;
const float EXTINCTION_SCALE = 0.028;

// Exact divisors of CloudMotion.SCROLL_WRAP_METERS (65536.0) so horizontal wrap is seamless.
const float WEATHER_TILE_METERS = 16384.0;
const float WEATHER_MACRO_TILE_METERS = 32768.0;
const float SHAPE_TILE_METERS = 2048.0;
const float EROSION_TILE_METERS = 512.0;

vec3 faceDirection(int face, float u, float v) {
    vec3 rawDirection;
    if (face == 0) {
        rawDirection = vec3(1.0, -v, -u);
    } else if (face == 1) {
        rawDirection = vec3(-1.0, -v, u);
    } else if (face == 2) {
        rawDirection = vec3(u, 1.0, v);
    } else if (face == 3) {
        rawDirection = vec3(u, -1.0, -v);
    } else if (face == 4) {
        rawDirection = vec3(u, -v, 1.0);
    } else {
        rawDirection = vec3(-u, -v, -1.0);
    }
    return normalize(rawDirection);
}

float remap(float value, float lowIn, float highIn, float lowOut, float highOut) {
    return lowOut + ((value - lowIn) / max(highIn - lowIn, 1.0e-5)) * (highOut - lowOut);
}

float remapClamped(float value, float lowIn, float highIn, float lowOut, float highOut) {
    return clamp(remap(value, lowIn, highIn, lowOut, highOut), min(lowOut, highOut), max(lowOut, highOut));
}

float interleavedGradientNoise(vec2 pixelCoord, int face) {
    vec2 shifted = pixelCoord + vec2(float(face) * 17.0, float(face) * 31.0);
    return fract(52.9829189 * fract(dot(shifted, vec2(0.06711056, 0.00583715))));
}

// Single seam for horizontal weather queries so a future sweeping storm front can modulate coverage, type, and density.
void sampleCloudWeather(vec2 worldXZ, out float coverage, out float cloudType, out float densityScale) {
    vec2 drifted = worldXZ - cloudScroll;
    vec2 uvPrimary = drifted / WEATHER_TILE_METERS;
    vec2 rotated = vec2(drifted.y, -drifted.x);
    vec2 uvMacro = (rotated + vec2(4096.0, 12288.0)) / WEATHER_MACRO_TILE_METERS;

    vec2 weatherPrimary = texture(weatherMap, uvPrimary).rg;
    vec2 weatherMacro = texture(weatherMap, uvMacro).rg;
    float footprint = clamp(0.68 * weatherPrimary.r + 0.32 * weatherMacro.r, 0.0, 1.0);
    float typeNoise = clamp(0.65 * weatherPrimary.g + 0.35 * weatherMacro.g, 0.0, 1.0);

    float contrastEnvelope = 1.0 - abs(2.0 * globalCoverage - 1.0);
    coverage = clamp(globalCoverage + (footprint - 0.5) * contrastEnvelope * 0.95, 0.0, 1.0);
    cloudType = clamp(globalCloudType + (typeNoise - 0.5) * 0.25, 0.0, 1.0);
    densityScale = globalDensityScale;
}

// Cold-world vertical profiles: 0 = thin polar stratus, 0.5 = winter stratocumulus, 1 = deep nimbostratus.
float heightGradient(float heightFraction, float cloudType) {
    float stratus = smoothstep(0.02, 0.10, heightFraction) * smoothstep(0.38, 0.20, heightFraction);
    float stratocumulus = smoothstep(0.0, 0.10, heightFraction) * smoothstep(0.76, 0.46, heightFraction);
    float nimbostratus = smoothstep(0.0, 0.08, heightFraction) * smoothstep(1.0, 0.78, heightFraction);

    float lowBlend = clamp(cloudType * 2.0, 0.0, 1.0);
    float highBlend = clamp(cloudType * 2.0 - 1.0, 0.0, 1.0);
    return mix(mix(stratus, stratocumulus, lowBlend), nimbostratus, highBlend);
}

float sampleDensity(vec2 worldXZ, float heightFraction, bool applyErosion) {
    float coverage;
    float cloudType;
    float densityScale;
    sampleCloudWeather(worldXZ, coverage, cloudType, densityScale);
    if (coverage <= 1.0e-4) {
        return 0.0;
    }

    float verticalProfile = heightGradient(heightFraction, cloudType);
    if (verticalProfile <= 1.0e-4) {
        return 0.0;
    }

    vec2 shearedXZ = worldXZ - cloudScroll - windDirection * (heightFraction * thickness * 0.45);
    vec3 shapeCoord = vec3(shearedXZ / SHAPE_TILE_METERS, heightFraction * 0.65 + morphPhase * 0.25);
    float baseShape = texture(shapeNoise, shapeCoord).r;

    float shapedCloud = baseShape * verticalProfile;
    float baseCloud = remapClamped(shapedCloud, 1.0 - coverage, 1.0, 0.0, 1.0);
    if (!applyErosion || baseCloud <= 1.0e-4) {
        return baseCloud * densityScale;
    }

    vec3 erosionCoord = vec3(shearedXZ / EROSION_TILE_METERS, heightFraction * 1.8 - morphPhase * 0.5);
    float detailNoise = texture(shapeNoise, erosionCoord).g;
    float erosionModifier = mix(detailNoise, 1.0 - detailNoise, clamp(heightFraction * 4.0, 0.0, 1.0));
    float erosionStrength = mix(0.36, 0.24, cloudType);
    float erodedCloud = remapClamped(baseCloud, erosionModifier * erosionStrength, 1.0, 0.0, 1.0);
    float baseTaper = mix(0.55, 1.0, smoothstep(0.0, 0.18, heightFraction));
    return erodedCloud * baseTaper * densityScale;
}

float sampleHeightFraction(vec3 offset) {
    float horizontalSquared = dot(offset.xz, offset.xz);
    float yAboveSea = cameraPosition.y + offset.y;
    float verticalRadius = curvatureRadius + yAboveSea;
    float altitudeAboveSea = yAboveSea + horizontalSquared
            / (sqrt(horizontalSquared + verticalRadius * verticalRadius) + verticalRadius);
    return clamp((altitudeAboveSea - baseAltitude) / thickness, 0.0, 1.0);
}

void main() {
    vec2 uv = (gl_FragCoord.xy / faceSize) * 2.0 - 1.0;
    vec3 direction = faceDirection(faceIndex, uv.x, uv.y);
    if (direction.y <= 0.0) {
        fragColor = vec4(0.0, 0.0, 0.0, 1.0);
        return;
    }

    float observerRadius = curvatureRadius + cameraPosition.y;
    float deltaEnter = baseAltitude - cameraPosition.y;
    float deltaExit = deltaEnter + thickness;
    float projection = observerRadius * direction.y;
    float discriminantEnter = deltaEnter * (2.0 * observerRadius + deltaEnter);
    float discriminantExit = deltaExit * (2.0 * observerRadius + deltaExit);
    float tEnter = discriminantEnter / (sqrt(projection * projection + discriminantEnter) + projection);
    float tExit = discriminantExit / (sqrt(projection * projection + discriminantExit) + projection);
    float maxHorizonDistance = sqrt(discriminantExit);

    float pathLength = max(tExit - tEnter, 1.0);
    float fineStep = pathLength / FINE_STEP_COUNT;
    float coarseStep = fineStep * 2.0;
    float jitter = interleavedGradientNoise(gl_FragCoord.xy, faceIndex);
    float rayDistance = tEnter + jitter * fineStep;

    vec2 anchorXZ = cameraPosition.xz * parallaxScale;
    vec3 accumulatedRadiance = vec3(0.0);
    float transmittance = 1.0;
    float sunAlignment = 0.5 + 0.5 * clamp(dot(direction, sunDirection), -1.0, 1.0);

    bool inCloud = false;
    int zeroFineSteps = 0;

    for (int iteration = 0; iteration < MAX_ITERATIONS; iteration++) {
        if (rayDistance >= tExit) {
            break;
        }
        vec3 offset = direction * rayDistance;
        float heightFraction = sampleHeightFraction(offset);
        vec2 worldXZ = anchorXZ + offset.xz;

        if (!inCloud) {
            float coarseDensity = sampleDensity(worldXZ, heightFraction, false);
            if (coarseDensity > 1.0e-3) {
                rayDistance = max(tEnter, rayDistance - fineStep);
                inCloud = true;
                zeroFineSteps = 0;
            } else {
                rayDistance += coarseStep;
            }
            continue;
        }

        float density = sampleDensity(worldXZ, heightFraction, true);
        if (density > 1.0e-4) {
            zeroFineSteps = 0;
            float sigma = density * EXTINCTION_SCALE;
            float stepTransmittance = exp(-sigma * fineStep);
            // Stage 2 simple top-to-bottom height shading so silhouette, erosion, and motion can be judged cleanly.
            vec3 sampleRadiance = mix(vec3(0.06, 0.07, 0.09), vec3(0.32, 0.34, 0.38), heightFraction)
                    * (0.82 + 0.36 * sunAlignment);
            accumulatedRadiance += transmittance * sampleRadiance * (1.0 - stepTransmittance);
            transmittance *= stepTransmittance;
            if (transmittance < MIN_TRANSMITTANCE) {
                break;
            }
        } else {
            zeroFineSteps++;
            if (zeroFineSteps >= 4) {
                inCloud = false;
            }
        }
        rayDistance += fineStep;
    }

    float distanceFade = 1.0 - smoothstep(maxHorizonDistance * 0.45, maxHorizonDistance * 0.95, tEnter);
    accumulatedRadiance *= distanceFade;
    transmittance = mix(1.0, transmittance, distanceFade);
    fragColor = vec4(accumulatedRadiance, transmittance);
}
