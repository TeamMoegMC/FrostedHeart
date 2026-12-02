#version 150

// Stage 1 placeholder volumetric cloud march into one face of the RGBA16F cubemap.
// Output rgb holds unscaled linear cloud radiance (lightScale is applied in calculated_sky.fsh to avoid FP16 night
// subnormal banding), and output a holds linear transmittance T_cloud in [0, 1].

uniform int faceIndex;
uniform float faceSize;
uniform vec3 cameraPosition;
uniform float baseAltitude;
uniform float thickness;
uniform float curvatureRadius;
uniform vec3 sunDirection;

out vec4 fragColor;

const int MARCH_STEPS = 16;
const float MIN_TRANSMITTANCE = 6.0e-5;
const float EXTINCTION_SCALE = 0.012;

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

// Smooth world-anchored analytic placeholder field with clear sky gaps, soft edges, and opaque cores.
float analyticField(vec2 worldXZ) {
    vec2 scaledPrimary = worldXZ * 0.0022;
    vec2 scaledSecondary = worldXZ * 0.0049;
    float waveA = sin(scaledPrimary.x + 0.6 * cos(scaledPrimary.y * 0.85));
    float waveB = cos(scaledPrimary.y * 1.15 - 0.55 * sin(scaledPrimary.x * 0.75));
    float waveC = sin(scaledSecondary.x * 0.7 + scaledSecondary.y * 0.95);
    float combined = 0.45 * waveA + 0.35 * waveB + 0.20 * waveC;
    return smoothstep(-0.08, 0.62, combined);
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

    float stepLength = (tExit - tEnter) / float(MARCH_STEPS);
    vec3 accumulatedRadiance = vec3(0.0);
    float transmittance = 1.0;
    float sunAlignment = 0.5 + 0.5 * clamp(dot(direction, sunDirection), -1.0, 1.0);

    for (int stepIndex = 0; stepIndex < MARCH_STEPS; stepIndex++) {
        float distance = tEnter + (float(stepIndex) + 0.5) * stepLength;
        vec3 offset = direction * distance;
        float horizontalSquared = dot(offset.xz, offset.xz);
        float yAboveSea = cameraPosition.y + offset.y;
        float verticalRadius = curvatureRadius + yAboveSea;
        float altitudeAboveSea = yAboveSea + horizontalSquared
                / (sqrt(horizontalSquared + verticalRadius * verticalRadius) + verticalRadius);
        float heightFraction = clamp((altitudeAboveSea - baseAltitude) / thickness, 0.0, 1.0);

        float verticalProfile = smoothstep(0.0, 0.18, heightFraction) * smoothstep(1.0, 0.72, heightFraction);
        float horizontalField = analyticField(cameraPosition.xz + offset.xz);
        float density = horizontalField * verticalProfile;

        if (density > 1.0e-4) {
            float sigma = density * EXTINCTION_SCALE;
            float stepTransmittance = exp(-sigma * stepLength);
            vec3 sampleRadiance = mix(vec3(0.07, 0.08, 0.10), vec3(0.30, 0.32, 0.36), heightFraction)
                    * (0.85 + 0.30 * sunAlignment);
            accumulatedRadiance += transmittance * sampleRadiance * (1.0 - stepTransmittance);
            transmittance *= stepTransmittance;
            if (transmittance < MIN_TRANSMITTANCE) {
                break;
            }
        }
    }

    float distanceFade = 1.0 - smoothstep(maxHorizonDistance * 0.45, maxHorizonDistance * 0.95, tEnter);
    accumulatedRadiance *= distanceFade;
    transmittance = mix(1.0, transmittance, distanceFade);
    fragColor = vec4(accumulatedRadiance, transmittance);
}
