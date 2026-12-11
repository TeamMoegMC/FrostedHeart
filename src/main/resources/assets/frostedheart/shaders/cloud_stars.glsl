// FHShaders prepends the version line and defines VERTEX_SHADER or FRAGMENT_SHADER.
// Draws vanilla's starBuffer while occluding each star by cloudCube transmittance.

#ifdef VERTEX_SHADER
uniform mat4 modelViewProjection;
uniform mat3 skyToWorld;

in vec3 Position;

out vec3 worldDirection;

void main() {
    worldDirection = skyToWorld * Position;
    gl_Position = modelViewProjection * vec4(Position, 1.0);
}
#endif

#ifdef FRAGMENT_SHADER
uniform samplerCube cloudCube;
uniform vec4 colorModulator;
uniform vec4 cloudReprojParams;

in vec3 worldDirection;

out vec4 fragColor;

const float HORIZON_FADE = 0.08;

vec3 reprojectCloudDirection(vec3 dir) {
    if (cloudReprojParams.w <= 0.0 || (cloudReprojParams.x == 0.0 && cloudReprojParams.y == 0.0)) {
        return dir;
    }
    float approxDist = min(cloudReprojParams.z / max(dir.y, 0.08), cloudReprojParams.w);
    return normalize(dir * approxDist + vec3(cloudReprojParams.x, 0.0, cloudReprojParams.y));
}

void main() {
    vec3 direction = normalize(worldDirection);
    float horizonFade = smoothstep(0.0, HORIZON_FADE, direction.y);
    float cloudTransmittance = clamp(texture(cloudCube, reprojectCloudDirection(direction)).a, 0.0, 1.0);
    float visibility = cloudTransmittance * horizonFade;
    fragColor = vec4(colorModulator.rgb * visibility, colorModulator.a);
}
#endif
