#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
uniform mat4 Sin30ModelView;
uniform mat4 Sin30Projection;
in vec4 Position;
in vec2 UV0;


// Geometry pass: the hand is drawn a second time through this, so it has to follow whatever
// transform the fixed-function pipeline is already carrying.

out vec2 texCoord0;

void main() {
    gl_Position = ((Sin30Projection * Sin30ModelView) * Position);
    texCoord0 = vec4(UV0, 0.0, 1.0).xy;
}
