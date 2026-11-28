#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
uniform mat4 Sin30ModelView;
uniform mat4 Sin30Projection;
in vec4 Position;


out vec3 skyDir;

void main() {
    gl_Position = (Sin30Projection * Sin30ModelView) * Position;
    skyDir = Position.xyz;
}
