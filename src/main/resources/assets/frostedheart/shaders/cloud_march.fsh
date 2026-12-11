#version 150

// Volumetric cloud ray-march into one face of the RGBA16F cubemap.
// Output rgb holds unscaled linear cloud radiance (lightScale is applied in calculated_sky.fsh to avoid FP16 night
// subnormal banding), and output a holds pure linear cloud transmittance T_cloud in [0, 1].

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
uniform vec3 directLight;
uniform vec3 skyTopLight;
uniform vec3 skyHorizonLight;
uniform vec3 groundBounceLight;
uniform vec3 phaseParams;
uniform vec2 scatteringParams;
uniform ivec2 stepCounts;

out vec4 fragColor;

const float PI = 3.141592653589793;
const int HARD_MAX_ITERATIONS = 80;
const int HARD_MAX_LIGHT_STEPS = 5;
const float MIN_TRANSMITTANCE = 6.0e-5;
const float EXTINCTION_SCALE = 0.045;

// Normalized 3-octave multi-scattering (a = 0.55 normalized to sum = 1, b = 0.45, c = 0.50).
const float MS_WEIGHT_0 = 0.539811;
const float MS_WEIGHT_1 = 0.296896;
const float MS_WEIGHT_2 = 0.163293;
const float MS_TAU_DECAY = 0.45;
const float MS_PHASE_DECAY = 0.50;
// Converts 1/(4*pi) spherical phase normalization to conservative hemispherical multi-scatter reflectance (albedo/pi).
const float MULTI_SCATTER_ALBEDO_SCALE = 3.6;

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

float henyeyGreenstein(float cosTheta, float asymmetry) {
    float g2 = asymmetry * asymmetry;
    float denominator = max(1.0 + g2 - 2.0 * asymmetry * cosTheta, 1.0e-4);
    return (1.0 - g2) / (4.0 * PI * denominator * sqrt(denominator));
}

float dualLobePhase(float cosTheta, float forwardG, float backG, float backWeight) {
    return mix(henyeyGreenstein(cosTheta, forwardG), henyeyGreenstein(cosTheta, backG), backWeight);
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

float sampleDensityWithWeather(vec2 worldXZ, float heightFraction, float coverage, float cloudType, float densityScale,
        bool applyErosion, out float coarseDensity) {
    coarseDensity = 0.0;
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
    coarseDensity = baseCloud * densityScale;
    if (!applyErosion || baseCloud <= 1.0e-4) {
        return coarseDensity;
    }

    vec3 erosionCoord = vec3(shearedXZ / EROSION_TILE_METERS, heightFraction * 1.8 - morphPhase * 0.5);
    float detailNoise = texture(shapeNoise, erosionCoord).g;
    float erosionModifier = mix(detailNoise, 1.0 - detailNoise, clamp(heightFraction * 4.0, 0.0, 1.0));
    float erosionStrength = mix(0.36, 0.24, cloudType);
    float erodedCloud = remapClamped(baseCloud, erosionModifier * erosionStrength, 1.0, 0.0, 1.0);
    float baseTaper = mix(0.55, 1.0, smoothstep(0.0, 0.18, heightFraction));
    return erodedCloud * baseTaper * densityScale;
}

float sampleDensity(vec2 worldXZ, float heightFraction, bool applyErosion, out float coverage, out float cloudType,
        out float densityScale, out float coarseDensity) {
    sampleCloudWeather(worldXZ, coverage, cloudType, densityScale);
    return sampleDensityWithWeather(worldXZ, heightFraction, coverage, cloudType, densityScale, applyErosion,
            coarseDensity);
}

float sampleRawHeightFraction(vec3 offset) {
    float horizontalSquared = dot(offset.xz, offset.xz);
    float yAboveSea = cameraPosition.y + offset.y;
    float verticalRadius = curvatureRadius + yAboveSea;
    float altitudeAboveSea = yAboveSea + horizontalSquared
            / (sqrt(horizontalSquared + verticalRadius * verticalRadius) + verticalRadius);
    return (altitudeAboveSea - baseAltitude) / thickness;
}

float marchLightOpticalDepth(vec3 originOffset, vec2 anchorXZ, float localCoverage, float localCloudType,
        float localDensityScale, float lightJitter, float lowSunStretch, int lightSteps) {
    float opticalDepth = 0.0;
    float distanceStart = 0.0;
    for (int tap = 0; tap < HARD_MAX_LIGHT_STEPS; tap++) {
        if (tap >= lightSteps) {
            break;
        }
        float stepLength;
        if (lightSteps <= 3) {
            if (tap == 0) {
                stepLength = 0.08 * thickness;
            } else if (tap == 1) {
                stepLength = 0.22 * thickness;
            } else {
                stepLength = 0.56 * thickness * lowSunStretch;
            }
        } else if (lightSteps == 4) {
            if (tap == 0) {
                stepLength = 0.06 * thickness;
            } else if (tap == 1) {
                stepLength = 0.12 * thickness;
            } else if (tap == 2) {
                stepLength = 0.24 * thickness;
            } else {
                stepLength = 0.48 * thickness * lowSunStretch;
            }
        } else {
            if (tap == 0) {
                stepLength = 0.05 * thickness;
            } else if (tap == 1) {
                stepLength = 0.10 * thickness;
            } else if (tap == 2) {
                stepLength = 0.18 * thickness;
            } else if (tap == 3) {
                stepLength = 0.30 * thickness;
            } else {
                stepLength = 0.48 * thickness * lowSunStretch;
            }
        }
        float sampleDistance = distanceStart + (0.35 + 0.30 * lightJitter) * stepLength;
        distanceStart += stepLength;

        vec3 lightOffset = originOffset + sunDirection * sampleDistance;
        float rawLightHeight = sampleRawHeightFraction(lightOffset);
        if (rawLightHeight <= 0.0 || rawLightHeight >= 1.0) {
            break;
        }

        vec2 lightXZ = anchorXZ + lightOffset.xz;
        float unusedCoarse;
        float tapDensity;
        if (tap == 0) {
            tapDensity = sampleDensityWithWeather(lightXZ, rawLightHeight, localCoverage, localCloudType,
                    localDensityScale, true, unusedCoarse);
        } else if (tap == 1) {
            tapDensity = sampleDensityWithWeather(lightXZ, rawLightHeight, localCoverage, localCloudType,
                    localDensityScale, false, unusedCoarse) * 0.80;
        } else {
            float farCoverage;
            float farCloudType;
            float farDensityScale;
            tapDensity = sampleDensity(lightXZ, rawLightHeight, false, farCoverage, farCloudType, farDensityScale,
                    unusedCoarse) * 0.80;
        }
        opticalDepth += tapDensity * EXTINCTION_SCALE * stepLength;
    }
    return opticalDepth;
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

    int viewSteps = clamp(stepCounts.x, 16, 64);
    int lightSteps = clamp(stepCounts.y, 3, HARD_MAX_LIGHT_STEPS);
    int maxIterations = min(HARD_MAX_ITERATIONS, viewSteps + 16);

    float pathLength = max(tExit - tEnter, 1.0);
    float fineStep = pathLength / float(viewSteps);
    float coarseStep = fineStep * 2.0;
    float jitter = interleavedGradientNoise(gl_FragCoord.xy, faceIndex);
    float rayDistance = tEnter + jitter * fineStep;

    float cosTheta = clamp(dot(direction, sunDirection), -1.0, 1.0);
    float forwardG = phaseParams.x;
    float backG = phaseParams.y;
    float backWeight = phaseParams.z;
    float phase0 = dualLobePhase(cosTheta, forwardG, backG, backWeight);
    float phase1 = dualLobePhase(cosTheta, forwardG * MS_PHASE_DECAY, backG * MS_PHASE_DECAY, backWeight);
    float phase2 = dualLobePhase(cosTheta, forwardG * MS_PHASE_DECAY * MS_PHASE_DECAY,
            backG * MS_PHASE_DECAY * MS_PHASE_DECAY, backWeight);
    float sunRelax = smoothstep(0.25, 0.85, cosTheta);
    float powderStrength = scatteringParams.x;
    float groundBounceWeight = scatteringParams.y;
    bool hasDirectLight = dot(directLight, vec3(1.0)) > 1.0e-6;
    float lowSunStretch = mix(1.0, 2.2, 1.0 - smoothstep(0.05, 0.35, max(sunDirection.y, 0.0)));

    vec2 anchorXZ = cameraPosition.xz * parallaxScale;
    vec3 accumulatedRadiance = vec3(0.0);
    float transmittance = 1.0;

    bool inCloud = false;
    int zeroFineSteps = 0;

    for (int iteration = 0; iteration < HARD_MAX_ITERATIONS; iteration++) {
        if (iteration >= maxIterations || rayDistance >= tExit) {
            break;
        }
        vec3 offset = direction * rayDistance;
        float heightFraction = clamp(sampleRawHeightFraction(offset), 0.0, 1.0);
        vec2 worldXZ = anchorXZ + offset.xz;

        float coverage;
        float cloudType;
        float densityScale;
        float coarseDensity;

        if (!inCloud) {
            float coarseSample = sampleDensity(worldXZ, heightFraction, false, coverage, cloudType, densityScale,
                    coarseDensity);
            if (coarseSample > 1.0e-3) {
                rayDistance = max(tEnter, rayDistance - fineStep);
                inCloud = true;
                zeroFineSteps = 0;
            } else {
                rayDistance += coarseStep;
            }
            continue;
        }

        float density = sampleDensity(worldXZ, heightFraction, true, coverage, cloudType, densityScale, coarseDensity);
        if (density > 1.0e-4) {
            zeroFineSteps = 0;
            float sigma = density * EXTINCTION_SCALE;
            float stepTransmittance = exp(-sigma * fineStep);

            vec3 directScattered = vec3(0.0);
            if (hasDirectLight) {
                float lightJitter = fract(jitter + 0.61803399 * float(iteration));
                float lightOpticalDepth = marchLightOpticalDepth(offset, anchorXZ, coverage, cloudType, densityScale,
                        lightJitter, lowSunStretch, lightSteps);
                float multiScatter =
                        MS_WEIGHT_0 * exp(-lightOpticalDepth) * phase0
                        + MS_WEIGHT_1 * exp(-lightOpticalDepth * MS_TAU_DECAY) * phase1
                        + MS_WEIGHT_2 * exp(-lightOpticalDepth * MS_TAU_DECAY * MS_TAU_DECAY) * phase2;
                float powderRaw = 1.0 - exp(-lightOpticalDepth * 2.0);
                float heightRelax = mix(0.0, 0.45, smoothstep(0.35, 0.95, heightFraction));
                float powderFactor = mix(mix(1.0, powderRaw, powderStrength * (1.0 - heightRelax)), 1.0, sunRelax);
                directScattered = directLight * (multiScatter * MULTI_SCATTER_ALBEDO_SCALE * powderFactor);
            }

            float skyTopWeight = mix(0.20, 0.85, smoothstep(0.0, 0.85, heightFraction));
            float skyHorizonWeight = 0.28 * (1.0 - abs(2.0 * heightFraction - 1.0) * 0.5);
            float groundWeight = (1.0 - smoothstep(0.0, 0.70, heightFraction)) * groundBounceWeight;
            float skyAo = mix(1.0, 0.35, clamp(coarseDensity * 1.15, 0.0, 1.0) * (1.0 - heightFraction * 0.75));
            float groundAo = mix(1.0, 0.45, clamp(coarseDensity * 1.10, 0.0, 1.0));
            vec3 ambientScattered = 0.5 * ((skyTopLight * skyTopWeight + skyHorizonLight * skyHorizonWeight) * skyAo
                    + groundBounceLight * (groundWeight * groundAo));

            vec3 sampleRadiance = directScattered + ambientScattered;
            // Energy-conserving analytical slab integration for pure scattering (sigma_s = sigma_t):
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

    fragColor = vec4(accumulatedRadiance, transmittance);
}
