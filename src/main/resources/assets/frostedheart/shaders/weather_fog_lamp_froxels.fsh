// FHShaders prepends the version line, the LAMP_LIGHT_FIELD define, weather_fog.glsl, weather_fog_excess.glsl,
// lamp_light.glsl and weather_fog_lamp_froxels.glsl.
// OpenGL 4.1 build of the lamp froxels: each draw covers the froxel columns and marches the stretch of every column's
// ray from the boundary before firstSlice to the boundary of lastSlice, carrying on from the light and the largest
// optical depth that the draw before it left in carryInput. It writes the light at its boundaries into the layers
// attached to its slice outputs and the light and depth at its end into carryOut, so the draws together walk each ray
// once. In self test mode the columns are the rays of the self test and the grid is 64 by 1.
uniform sampler2D carryInput;
uniform int firstSlice;
uniform int lastSlice;
out vec4 froxelLamp0;
out vec4 froxelLamp1;
out vec4 froxelLamp2;
out vec4 froxelLamp3;
out vec4 froxelLamp4;
out vec4 froxelLamp5;
out vec4 froxelLamp6;
out vec4 carryOut;

// The boundaries one draw writes, one per slice output. This must match LampFogMarch:
const int LAMP_FROXEL_SLICES_PER_PASS = 7;

vec3 lampFroxelPassLights[LAMP_FROXEL_SLICES_PER_PASS];

void lampFroxelEmit(int slice, vec3 light) {
    lampFroxelPassLights[slice - firstSlice] = light;
}

void main() {
    ivec2 texel = ivec2(gl_FragCoord.xy);
    for (int index = 0; index < LAMP_FROXEL_SLICES_PER_PASS; index++) {
        lampFroxelPassLights[index] = vec3(0.0);
    }
    if (selfTest == 0 && !lampFroxelColumnIsLit(texel.x, texel.y)) {
        lampFroxelLight = vec3(0.0);
        lampFroxelRunningDepth = 0.0;
    } else {
        float endDistance = lampFroxelPrepare(texel.x, texel.y);
        float marchStart = 0.0;
        if (firstSlice > 1) {
            vec4 carry = texelFetch(carryInput, texel, 0);
            lampFroxelLight = carry.rgb;
            lampFroxelRunningDepth = carry.a;
            marchStart = lampFroxelBoundary(firstSlice - 1);
        }
        lampFroxelMarch(marchStart, min(endDistance, lampFroxelBoundary(lastSlice)), firstSlice, lastSlice);
    }
    froxelLamp0 = vec4(lampFroxelPassLights[0], 0.0);
    froxelLamp1 = vec4(lampFroxelPassLights[1], 0.0);
    froxelLamp2 = vec4(lampFroxelPassLights[2], 0.0);
    froxelLamp3 = vec4(lampFroxelPassLights[3], 0.0);
    froxelLamp4 = vec4(lampFroxelPassLights[4], 0.0);
    froxelLamp5 = vec4(lampFroxelPassLights[5], 0.0);
    froxelLamp6 = vec4(lampFroxelPassLights[6], 0.0);
    carryOut = vec4(lampFroxelLight, lampFroxelRunningDepth);
}
