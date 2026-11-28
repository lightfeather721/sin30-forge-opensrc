#version 150

uniform sampler2D Glow;
in vec4 vertexColor;
in vec2 localPos;
out vec4 Sin30FragColor;

void main() {
    Sin30FragColor = vec4(vertexColor.rgb, vertexColor.a * texture(Glow, localPos).a);
}
