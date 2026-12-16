#version 150

// Minimal fragment stage paired with cloud_visibility.vsh; color writes are masked off during the query.
out vec4 fragColor;

void main() {
    fragColor = vec4(0.0);
}
