// FHShaders prepends the version line and the stage's define.
// GPU Pass 2B for far-field snow: scans each active 32-texel strip rasterized by snow_far_generate.glsl in
// farGenerateFramebuffer and compacts surviving texel coordinates into 1-uint entries in farVisibleTF.

const int FAR_BATCH_SIZE = 32;
const int FAR_STRIPS_PER_ROW = 32;
const int FAR_STRIP_ATLAS_STRIPS = 32768;
const int FAR_TEXEL_Y_SHIFT = 10;
const float FAR_LEAST_ALPHA = 1.0 / 512.0;

#ifdef VERTEX_SHADER
uniform sampler2D farDrawColorWeight;

flat out uint vMask;
flat out uint vBaseTexel;

void main() {
    int stripIndex = gl_VertexID;
    if (stripIndex < 0 || stripIndex >= FAR_STRIP_ATLAS_STRIPS) {
        vMask = 0u;
        vBaseTexel = 0u;
        return;
    }
    int stripRow = stripIndex / FAR_STRIPS_PER_ROW;
    int stripCol = stripIndex - stripRow * FAR_STRIPS_PER_ROW;
    int baseX = stripCol * FAR_BATCH_SIZE;
    uint mask = 0u;
    for (int bit = 0; bit < FAR_BATCH_SIZE; bit++) {
        if (texelFetch(farDrawColorWeight, ivec2(baseX + bit, stripRow), 0).a > FAR_LEAST_ALPHA) {
            mask |= (1u << uint(bit));
        }
    }
    vMask = mask;
    vBaseTexel = (uint(stripRow) << uint(FAR_TEXEL_Y_SHIFT)) | uint(baseX);
}
#endif

#ifdef GEOMETRY_SHADER
layout(points) in;
layout(points, max_vertices = 32) out;

flat in uint vMask[];
flat in uint vBaseTexel[];

flat out uint farVisibleTexel;

void main() {
    uint mask = vMask[0];
    if (mask == 0u) {
        return;
    }
    uint base = vBaseTexel[0];
    for (uint chunk = 0u; chunk < uint(FAR_BATCH_SIZE); chunk += 8u) {
        uint byteMask = (mask >> chunk) & 0xFFu;
        if (byteMask != 0u) {
            for (uint bit = 0u; bit < 8u; bit++) {
                if (((byteMask >> bit) & 1u) != 0u) {
                    farVisibleTexel = base + chunk + bit;
                    EmitVertex();
                    EndPrimitive();
                }
            }
        }
    }
}
#endif
