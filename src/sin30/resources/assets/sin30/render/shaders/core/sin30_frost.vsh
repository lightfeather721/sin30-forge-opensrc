#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
uniform mat4 Sin30ModelView;
uniform mat4 Sin30Projection;
in vec4 Position;
in vec4 Color;
in vec2 UV0;


out vec4 vertexColor;
out vec2 localPos;

void main() {
    gl_Position = (Sin30Projection * Sin30ModelView) * Position;

    vertexColor = Color;
    localPos = vec4(UV0, 0.0, 1.0).xy;
}
