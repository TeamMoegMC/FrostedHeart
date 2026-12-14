// FHShaders prepends the version line and the stage's define.
// GPU Pass 2B for far-field snow: scans each active 8x4 batch tile rasterized by snow_far_generate.glsl in
// farGenerateFramebuffer and emits 1-uint packed texel coordinates (y << 10) | x for every surviving visible flake
// into farVisibleTransformFeedback.

const int FAR_BATCH_SIZE = 32;
const int FAR_BATCH_TILE_WIDTH = 8;
const int FAR_BATCH_TILE_HEIGHT = 4;
const int FAR_TILES_PER_ROW = 128;
const int FAR_STRIP_ATLAS_STRIPS = 65536;
const int FAR_TEXEL_Y_SHIFT = 10;
const float FAR_LEAST_ALPHA = 1.0 / 512.0;

#ifdef VERTEX_SHADER
uniform sampler2D farDrawColorWeight;

flat out uint vMask;
flat out ivec2 vTileOrigin;

void main() {
    int stripIndex = gl_VertexID;
    if (stripIndex < 0 || stripIndex >= FAR_STRIP_ATLAS_STRIPS) {
        vMask = 0u;
        vTileOrigin = ivec2(0);
        return;
    }
    int tileRow = stripIndex / FAR_TILES_PER_ROW;
    int tileCol = stripIndex - tileRow * FAR_TILES_PER_ROW;
    int baseX = tileCol * FAR_BATCH_TILE_WIDTH;
    int baseY = tileRow * FAR_BATCH_TILE_HEIGHT;
    uint mask = 0u;
    for (int dy = 0; dy < FAR_BATCH_TILE_HEIGHT; dy++) {
        int rowOffset = dy * FAR_BATCH_TILE_WIDTH;
        for (int dx = 0; dx < FAR_BATCH_TILE_WIDTH; dx++) {
            if (abs(texelFetch(farDrawColorWeight, ivec2(baseX + dx, baseY + dy), 0).a) > FAR_LEAST_ALPHA) {
                mask |= (1u << uint(rowOffset + dx));
            }
        }
    }
    vMask = mask;
    vTileOrigin = ivec2(baseX, baseY);
}
#endif

#ifdef GEOMETRY_SHADER
layout(points) in;
layout(points, max_vertices = 32) out;

flat in uint vMask[];
flat in ivec2 vTileOrigin[];

flat out uint farVisibleTexel;

void main() {
    uint mask = vMask[0];
    if (mask == 0u) {
        return;
    }
    ivec2 origin = vTileOrigin[0];
    for (uint row = 0u; row < uint(FAR_BATCH_TILE_HEIGHT); row++) {
        uint rowMask = (mask >> (row * uint(FAR_BATCH_TILE_WIDTH))) & 0xFFu;
        if (rowMask != 0u) {
            uint yBits = uint(origin.y + int(row)) << uint(FAR_TEXEL_Y_SHIFT);
            for (uint col = 0u; col < uint(FAR_BATCH_TILE_WIDTH); col++) {
                if (((rowMask >> col) & 1u) != 0u) {
                    farVisibleTexel = yBits | uint(origin.x + int(col));
                    EmitVertex();
                    EndPrimitive();
                }
            }
        }
    }
}
#endif
