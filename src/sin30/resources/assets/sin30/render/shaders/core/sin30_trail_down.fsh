#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
out vec4 Sin30FragColor;


// GLSL 120 port of hand_trail_down.fsh: dual-Kawase downsample.

uniform sampler2D Sampler0;
uniform vec2 uSourceSize;
uniform float uBlur;

in vec2 texCoord;

void main() {
    vec2 halfPixel = (0.5 / max(uSourceSize, vec2(1.0))) * uBlur;

    vec4 sum = texture(Sampler0, texCoord) * 4.0;
    sum += texture(Sampler0, texCoord - halfPixel);
    sum += texture(Sampler0, texCoord + halfPixel);
    sum += texture(Sampler0, texCoord + vec2(halfPixel.x, -halfPixel.y));
    sum += texture(Sampler0, texCoord - vec2(halfPixel.x, -halfPixel.y));

    Sin30FragColor = sum / 8.0;
}
