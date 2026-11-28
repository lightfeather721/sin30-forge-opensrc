#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
uniform mat4 Sin30ModelView;
uniform mat4 Sin30Projection;
in vec4 Position;
in vec2 UV0;


// Shared vertex stage for every hand-effect pass: the quad is drawn in 0..1 with an orthographic
// projection, so the position doubles as the texture coordinate.

out vec2 texCoord;

void main() {
    gl_Position = (Sin30Projection * Sin30ModelView) * Position;
    texCoord = vec4(UV0, 0.0, 1.0).xy;
}
