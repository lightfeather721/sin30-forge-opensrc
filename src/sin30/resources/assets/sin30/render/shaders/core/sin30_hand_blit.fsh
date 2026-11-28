#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
out vec4 Sin30FragColor;


// Straight copy, used to lay a finished pass over the scene and to carry the trail's feedback
// buffer from one frame's target into the other.

uniform sampler2D Sampler0;

in vec2 texCoord;

void main() {
    Sin30FragColor = texture(Sampler0, texCoord);
}
