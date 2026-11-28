#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
out vec4 Sin30FragColor;


// Dual-Kawase downsample. Unlike the Fabric build's pass the texture coordinate is already in the
// destination's 0..1 space, so no rescale is needed here — only the source texel size.

uniform sampler2D Sampler0;
uniform vec2 uSourceSize;

in vec2 texCoord;

const float OFFSET = 2.0;

void main() {
    vec2 halfpixel = (1.0 / uSourceSize) * OFFSET;

    vec3 sum = texture(Sampler0, texCoord).rgb * 4.0;
    sum += texture(Sampler0, texCoord - halfpixel).rgb;
    sum += texture(Sampler0, texCoord + halfpixel).rgb;
    sum += texture(Sampler0, texCoord + vec2(halfpixel.x, -halfpixel.y)).rgb;
    sum += texture(Sampler0, texCoord - vec2(halfpixel.x, -halfpixel.y)).rgb;

    Sin30FragColor = vec4(sum / 8.0, 1.0);
}
