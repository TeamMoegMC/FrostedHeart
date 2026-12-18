// FHShaders prepends the version line and defines VERTEX_SHADER or FRAGMENT_SHADER.
// Draws vanilla's moon quad using the active MOON_LOCATION texture while occluding it by cloudCube transmittance.

#ifdef VERTEX_SHADER
uniform mat4 modelViewProjection;
uniform mat3 skyToWorld;
uniform vec4 uvRect;

out vec2 texCoord;
out vec3 worldDirection;

const float MOON_HALF_SIZE = 20.0;
const float MOON_DISTANCE = -100.0;

void main() {
    vec3 localPosition;
    vec2 uv;
    if (gl_VertexID == 0) {
        localPosition = vec3(-MOON_HALF_SIZE, MOON_DISTANCE, MOON_HALF_SIZE);
        uv = vec2(uvRect.z, uvRect.w);
    } else if (gl_VertexID == 1) {
        localPosition = vec3(MOON_HALF_SIZE, MOON_DISTANCE, MOON_HALF_SIZE);
        uv = vec2(uvRect.x, uvRect.w);
    } else if (gl_VertexID == 2) {
        localPosition = vec3(-MOON_HALF_SIZE, MOON_DISTANCE, -MOON_HALF_SIZE);
        uv = vec2(uvRect.z, uvRect.y);
    } else {
        localPosition = vec3(MOON_HALF_SIZE, MOON_DISTANCE, -MOON_HALF_SIZE);
        uv = vec2(uvRect.x, uvRect.y);
    }
    texCoord = uv;
    worldDirection = skyToWorld * localPosition;
    gl_Position = modelViewProjection * vec4(localPosition, 1.0);
}
#endif

#ifdef FRAGMENT_SHADER
uniform sampler2D moonTexture;
uniform samplerCube cloudCube;
uniform vec4 colorModulator;
uniform vec4 cloudReprojParams;

in vec2 texCoord;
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
    vec4 moonSample = texture(moonTexture, texCoord) * colorModulator;
    fragColor = vec4(moonSample.rgb * visibility, moonSample.a);
}
#endif
