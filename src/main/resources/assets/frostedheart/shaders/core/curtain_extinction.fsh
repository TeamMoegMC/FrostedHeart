#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform mat4 InverseClip;
uniform mat4 Clip;
uniform vec3 BoxMin;
uniform vec3 BoxMax;
uniform vec4 TerrainUV; // eye UV, UV per block, eye world Y
uniform vec2 TerrainRange; // minimum and maximum height relative to the eye
uniform vec4 StormColor; // RGB and core visibility in blocks
uniform vec4 SurfaceUV;
uniform float ShelterDistance;
uniform int Pass; // 0: opaque colour, 1: first scattering depth for later translucent layers
in vec2 clipXY;
out vec4 fragColor;

float groundAt(vec3 p) {
    if (TerrainRange.x == TerrainRange.y) return TerrainRange.x;
    vec2 worldOffset = p.x * SurfaceUV.xy + p.z * SurfaceUV.yx;
    return textureLod(Sampler2, TerrainUV.xy + worldOffset * TerrainUV.z, 0.0).r - TerrainUV.w;
}

// Intersect a ray interval with the half-space p + t*d <= limit, including horizontal rays.
vec2 below(vec2 span, float p, float d, float limit) {
    if (abs(d) < 1e-7) return p <= limit ? span : vec2(1.0, 0.0);
    float t = (limit - p) / d;
    return d > 0.0 ? vec2(span.x, min(span.y, t)) : vec2(max(span.x, t), span.y);
}

vec2 joinSpans(vec2 a, vec2 b) {
    if (a.y <= a.x) return b;
    if (b.y <= b.x) return a;
    return vec2(min(a.x, b.x), max(a.y, b.y));
}

// Below the shoulder, airborne snow reaches all the way down to the first solid scene surface.
// Above it, the front keeps its elliptical nose. Y is measured from the local ground estimate.
vec2 snowSpan(vec3 p, vec3 d, vec2 invXZ, vec2 lower, vec2 upper, float crest, float reach, float lengthT) {
    vec2 a = (lower - p.xz) * invXZ, b = (upper - p.xz) * invXZ;
    vec2 near = min(a, b), far = max(a, b);
    vec2 span = below(vec2(max(0.0, max(near.x, near.y)), min(lengthT, min(far.x, far.y))), p.y, d.y, crest);
    float shoulder = upper.y - reach;
    if (span.y <= span.x || p.z + max(d.z * span.x, d.z * span.y) <= shoulder
            || p.y + max(d.y * span.x, d.y * span.y) <= 4.0) return span;
    vec2 body = joinSpans(below(span, p.z, d.z, shoulder), below(span, p.y, d.y, 4.0));
    vec2 radii = max(vec2(reach, crest - 4.0), vec2(0.01));
    vec2 origin = (p.zy - vec2(shoulder, 4.0)) / radii;
    vec2 direction = d.zy / radii;
    float speed2 = dot(direction, direction);
    if (speed2 < 1e-14) return dot(origin, origin) <= 1.0 ? span : body;
    float cross = origin.x * direction.y - origin.y * direction.x;
    float disc = speed2 - cross * cross;
    if (disc <= 0.0) return body;
    float centre = -dot(origin, direction), root = sqrt(disc);
    return joinSpans(body, vec2(max(span.x, (centre - root) / speed2), min(span.y, (centre + root) / speed2)));
}

void writeScatterDepth(vec3 ray, float t) {
    vec4 hit = Clip * vec4(ray * t, 1.0);
    gl_FragDepth = clamp(0.5 * hit.z / hit.w + 0.5, 0.0, 1.0);
    fragColor = vec4(0.0);
}

void writeSnow(float light, float column) {
    float transmission = max(0.0, (exp2(-6.643856 * column / StormColor.a) - 0.01) / 0.99);
    fragColor = vec4(StormColor.rgb * light, 1.0 - transmission);
    gl_FragDepth = gl_FragCoord.z;
}

void main() {
    float depth = 1.0;
    if (Pass == 0) {
        ivec2 size = textureSize(Sampler0, 0);
        ivec2 pixel = clamp(ivec2((clipXY * 0.5 + 0.5) * vec2(size)), ivec2(0), size - 1);
        depth = texelFetch(Sampler0, pixel, 0).r;
    }
    vec4 point = InverseClip * vec4(clipXY, depth * 2.0 - 1.0, 1.0);
    vec3 endpoint = point.xyz / point.w;
    float distance = max(length(endpoint), 0.0001);
    vec3 ray = endpoint / distance;
    vec3 localRay = vec3(dot(ray.xz, SurfaceUV.xy), ray.y, dot(ray.xz, SurfaceUV.yx));
    vec3 inv = mix(vec3(-1), vec3(1), greaterThanEqual(localRay, vec3(0))) / max(abs(localRay), vec3(1e-7));
    vec3 a = BoxMin * inv, b = BoxMax * inv, near = min(a, b), far = max(a, b);
    float entry = max(0.0, max(near.x, max(near.y, near.z)));
    float exitT = min(far.x, min(far.y, far.z));
    float end = min(exitT, distance);
    if (end <= max(entry, ShelterDistance)) discard;

    vec3 start = localRay * entry;
    vec2 profile = textureLod(Sampler1, vec2(SurfaceUV.z + start.x / 192.0, SurfaceUV.w), 0.0).rg;
    float flank = smoothstep(0.0, 28.0, min(start.x - BoxMin.x, BoxMax.x - start.x));
    // Keep the broad front coherent; wind texture makes shallow variations in its skyline.
    float crest = mix(8.0, 47.0 + 8.0 * profile.r, flank);
    vec2 lower = BoxMin.xz, upper = BoxMax.xz;
    upper.y -= min(6.0 + 2.0 * (1.0 - profile.g), 0.20 * (upper.y - lower.y));
    float reach = min(29.0 + 4.0 * profile.g, 0.65 * (upper.y - lower.y));
    vec2 inset = min(vec2(4.0, 11.0 + 2.0 * profile.g), (upper - lower) * 0.25);
    float coreCrest = crest - min(14.0, 0.25 * (crest + 32.0));
    float target = StormColor.a;
    if (Pass == 1) {
        float q = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
        target *= -log2(0.01 + 0.99 * q) / 6.643856;
    }
    vec2 coreMin = lower + inset, coreMax = upper - inset;
    float coreReach = max(0.01, reach - inset.y);
    if (entry == 0.0) {
        // Bound the entire eye-to-stop segment using the lowest terrain in this patch. If even this
        // lower crown contains the segment, both passes have a closed-form answer with density one.
        float stop = ShelterDistance + target;
        vec3 tip = localRay * min(end, stop);
        vec3 low = min(vec3(0.0), tip), high = max(vec3(0.0), tip);
        float height = high.y - TerrainRange.x;
        vec2 nose = max(vec2(0.0), vec2(high.z - (coreMax.y - coreReach), height - 4.0))
                  / vec2(coreReach, max(coreCrest - 4.0, 0.01));
        if (all(greaterThanEqual(low.xz, coreMin)) && all(lessThanEqual(high.xz, coreMax))
                && height <= coreCrest && dot(nose, nose) <= 1.0) {
            if (Pass == 0) writeSnow(0.966, min(end - ShelterDistance, target));
            else if (stop <= end) writeScatterDepth(ray, stop);
            else discard;
            return;
        }
    }
    float ground = groundAt(start);
    float shellDensity = mix(0.15, 0.018, smoothstep(0.48 * crest, crest, start.y - ground));
    // Fixed knots on the whole band keep the terrain model identical for opaque and translucent depths.
    const float knots[3] = float[3](24.0, 64.0, 128.0);
    float t = entry, column = 0.0, surfaceT = exitT;
    for (int i = 0; i < 4; i++) {
        float nextT = exitT;
        if (i < 3 && TerrainRange.x != TerrainRange.y) nextT = min(exitT, entry + knots[i]);
        float nextGround = groundAt(localRay * nextT);
        vec3 p = localRay * t, d = localRay;
        p.y -= ground;
        d.y -= (nextGround - ground) / (nextT - t);
        vec2 outer = snowSpan(p, d, inv.xz, lower, upper, crest, reach, nextT - t);
        if (outer.y > outer.x) {
            surfaceT = min(surfaceT, t + outer.x);
            outer.x = max(outer.x, ShelterDistance - t);
            outer.y = min(outer.y, end - t);
            if (outer.y > outer.x) {
                vec2 core = snowSpan(p, d, inv.xz, coreMin, coreMax, coreCrest, coreReach, nextT - t);
                core = vec2(max(outer.x, core.x), min(outer.y, core.y));
                float dense = max(0.0, core.y - core.x);
                float added = shellDensity * (outer.y - outer.x) + (1.0 - shellDensity) * dense;
                if (Pass == 1 && column + added >= target) {
                    float need = max(0.0, target - column);
                    float hitT = outer.x + need / shellDensity;
                    float fore = shellDensity * (core.x - outer.x);
                    if (dense > 0.0 && need > fore) {
                        float into = need - fore;
                        hitT = core.x + min(into, dense) + max(0.0, into - dense) / shellDensity;
                    }
                    writeScatterDepth(ray, t + hitT);
                    return;
                }
                column += added;
            }
        }
        if (nextT >= end || column >= target) break;
        ground = nextGround;
        t = nextT;
    }
    if (Pass == 1 || column <= 0.0) discard;
    // Wind bands describe a distant face. Inside, a sample at a fixed radius would paint a sphere around the eye.
    float light = 0.966;
    float face = smoothstep(0.0, 28.0, surfaceT);
    if (face > 0.0) {
        vec3 hit = localRay * (surfaceT + min(5.0, 0.5 * (end - surfaceT)));
        float height = hit.y - groundAt(hit);
        float crossUV = SurfaceUV.z + hit.x / 192.0;
        float downwind = hit.z - BoxMax.z;
        vec2 airUV = vec2(4.0 * crossUV + height / 140.0, (height + 0.22 * downwind) / 26.0 + 4.0 * SurfaceUV.w);
        vec2 sheets = textureLod(Sampler1, airUV, 0.0).ba;
        vec2 driftUV = vec2(9.0 * crossUV + 0.08 * sheets.x, (height - 0.17 * downwind) / 10.0 + 12.0 * SurfaceUV.w);
        float spindrift = textureLod(Sampler1, driftUV, 0.0).a;
        float low = 1.0 - smoothstep(1.5, 13.0, height);
        float fine = 1.0 - 0.8 * smoothstep(35.0, 150.0, surfaceT);
        light += face * (0.042 * clamp(height / crest, 0.0, 1.0) + 0.088 * (sheets.x - 0.5)
                + fine * (0.085 * (sheets.y - 0.15) + 0.17 * low * (spindrift - 0.15)));
    }
    writeSnow(light, column);
}
