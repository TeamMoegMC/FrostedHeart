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

in vec3 worldDirection;

out vec4 fragColor;

const float HORIZON_FADE = 0.08;

void main() {
    vec3 direction = normalize(worldDirection);
    float horizonFade = smoothstep(0.0, HORIZON_FADE, direction.y);
    float cloudTransmittance = mix(1.0, clamp(texture(cloudCube, direction).a, 0.0, 1.0), horizonFade);
    float visibility = cloudTransmittance * horizonFade;
    fragColor = vec4(colorModulator.rgb * visibility, colorModulator.a);
}
#endif
