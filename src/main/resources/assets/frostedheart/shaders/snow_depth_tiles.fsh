// FHShaders prepends the version line (and USE_TEXTURE_GATHER under OpenGL 4.0+).
// Builds a three-step 4x4 Hi-Z depth tile pyramid (RG32F) for fog inject culling, snowfall occlusion, and
// behind-translucent early culling:
// .r stores the conservative maximum opaque depth over each tile (culling work strictly behind opaque geometry),
// .g stores the conservative minimum effective translucent depth over each tile (tDepth where tDepth < opaqueDepth,
// else 1.0, culling behind-translucent quads that cannot satisfy tDepth < z <= opaqueDepth).
// reductionPass: 0 = full-res depth reduction, 1 = RG32F tile reduction, 2 = opaque-only RG32F tile reduction.

uniform sampler2D sourceA;
uniform sampler2D sourceB;
uniform ivec2 sourceSize;
uniform int reductionPass;
uniform int hasTranslucentDepth;

out vec4 depthTile;

float max4(vec4 v) {
    vec2 m = max(v.xy, v.zw);
    return max(m.x, m.y);
}

float min4(vec4 v) {
    vec2 m = min(v.xy, v.zw);
    return min(m.x, m.y);
}

void main() {
    ivec2 base = ivec2(gl_FragCoord.xy) * 4;
    float maxOpaque = 0.0;
    float minTranslucent = 1.0;
#ifdef USE_TEXTURE_GATHER
    if (base.x + 3 < sourceSize.x && base.y + 3 < sourceSize.y) {
        vec2 invSize = 1.0 / vec2(sourceSize);
        vec2 uv00 = (vec2(base) + vec2(1.0, 1.0)) * invSize;
        vec2 uv10 = (vec2(base) + vec2(3.0, 1.0)) * invSize;
        vec2 uv01 = (vec2(base) + vec2(1.0, 3.0)) * invSize;
        vec2 uv11 = (vec2(base) + vec2(3.0, 3.0)) * invSize;
        vec4 o00 = textureGather(sourceA, uv00, 0);
        vec4 o10 = textureGather(sourceA, uv10, 0);
        vec4 o01 = textureGather(sourceA, uv01, 0);
        vec4 o11 = textureGather(sourceA, uv11, 0);
        maxOpaque = max4(max(max(o00, o10), max(o01, o11)));
        if (reductionPass == 0) {
            if (hasTranslucentDepth != 0) {
                vec4 t00 = textureGather(sourceB, uv00, 0);
                vec4 t10 = textureGather(sourceB, uv10, 0);
                vec4 t01 = textureGather(sourceB, uv01, 0);
                vec4 t11 = textureGather(sourceB, uv11, 0);
                vec4 e00 = mix(vec4(1.0), t00, lessThan(t00, o00));
                vec4 e10 = mix(vec4(1.0), t10, lessThan(t10, o10));
                vec4 e01 = mix(vec4(1.0), t01, lessThan(t01, o01));
                vec4 e11 = mix(vec4(1.0), t11, lessThan(t11, o11));
                minTranslucent = min4(min(min(e00, e10), min(e01, e11)));
            }
        } else if (reductionPass == 1) {
            vec4 t00 = textureGather(sourceA, uv00, 1);
            vec4 t10 = textureGather(sourceA, uv10, 1);
            vec4 t01 = textureGather(sourceA, uv01, 1);
            vec4 t11 = textureGather(sourceA, uv11, 1);
            minTranslucent = min4(min(min(t00, t10), min(t01, t11)));
        }
        depthTile = vec4(maxOpaque, minTranslucent, 0.0, 1.0);
        return;
    }
#endif
    ivec2 maxCoord = max(sourceSize - ivec2(1), ivec2(0));
    if (reductionPass == 0) {
        for (int dy = 0; dy < 4; dy++) {
            int y = min(base.y + dy, maxCoord.y);
            for (int dx = 0; dx < 4; dx++) {
                int x = min(base.x + dx, maxCoord.x);
                ivec2 coord = ivec2(x, y);
                float opaqueDepth = texelFetch(sourceA, coord, 0).r;
                maxOpaque = max(maxOpaque, opaqueDepth);
                if (hasTranslucentDepth != 0) {
                    float tDepth = texelFetch(sourceB, coord, 0).r;
                    if (tDepth < opaqueDepth) {
                        minTranslucent = min(minTranslucent, tDepth);
                    }
                }
            }
        }
    } else if (reductionPass == 1) {
        for (int dy = 0; dy < 4; dy++) {
            int y = min(base.y + dy, maxCoord.y);
            for (int dx = 0; dx < 4; dx++) {
                int x = min(base.x + dx, maxCoord.x);
                vec2 tile = texelFetch(sourceA, ivec2(x, y), 0).rg;
                maxOpaque = max(maxOpaque, tile.r);
                minTranslucent = min(minTranslucent, tile.g);
            }
        }
    } else {
        for (int dy = 0; dy < 4; dy++) {
            int y = min(base.y + dy, maxCoord.y);
            for (int dx = 0; dx < 4; dx++) {
                int x = min(base.x + dx, maxCoord.x);
                maxOpaque = max(maxOpaque, texelFetch(sourceA, ivec2(x, y), 0).r);
            }
        }
    }
    depthTile = vec4(maxOpaque, minTranslucent, 0.0, 1.0);
}
