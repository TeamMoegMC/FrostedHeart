// FHShaders prepends the version line.
// Builds a two-step 16x16 Hi-Z depth tile texture (RG32F) for snowfall occlusion and behind-translucent early culling:
// .r stores the conservative maximum opaque depth over each tile (culling flakes strictly behind opaque geometry),
// .g stores the conservative minimum effective translucent depth over each tile (tDepth where tDepth < opaqueDepth,
// else 1.0, culling behind-translucent quads that cannot satisfy tDepth < z <= opaqueDepth).

uniform sampler2D sourceA;
uniform sampler2D sourceB;
uniform ivec2 sourceSize;
uniform int reductionPass;
uniform int hasTranslucentDepth;

out vec4 depthTile;

void main() {
    ivec2 base = ivec2(gl_FragCoord.xy) * 4;
    ivec2 maxCoord = max(sourceSize - ivec2(1), ivec2(0));
    float maxOpaque = 0.0;
    float minTranslucent = 1.0;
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
    } else {
        for (int dy = 0; dy < 4; dy++) {
            int y = min(base.y + dy, maxCoord.y);
            for (int dx = 0; dx < 4; dx++) {
                int x = min(base.x + dx, maxCoord.x);
                vec2 tile = texelFetch(sourceA, ivec2(x, y), 0).rg;
                maxOpaque = max(maxOpaque, tile.r);
                minTranslucent = min(minTranslucent, tile.g);
            }
        }
    }
    depthTile = vec4(maxOpaque, minTranslucent, 0.0, 1.0);
}
