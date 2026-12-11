#version 150

// Fullscreen triangle placed at z_ndc = 1.0 for the GL_ANY_SAMPLES_PASSED sky visibility probe.
void main() {
    vec2 position = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0);
    gl_Position = vec4(position, 1.0, 1.0);
}
