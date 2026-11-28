#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
out vec4 Sin30FragColor;


// Dual-Kawase upsample, the tent filter that pairs with sin30_fog_down.

uniform sampler2D Sampler0;
uniform vec2 uSourceSize;

in vec2 texCoord;

const float OFFSET = 2.0;

void main() {
    vec2 halfpixel = (1.0 / uSourceSize) * OFFSET;

    vec3 sum = texture(Sampler0, texCoord + vec2(-halfpixel.x * 2.0, 0.0)).rgb;
    sum += texture(Sampler0, texCoord + vec2(-halfpixel.x, halfpixel.y)).rgb * 2.0;
    sum += texture(Sampler0, texCoord + vec2(0.0, halfpixel.y * 2.0)).rgb;
    sum += texture(Sampler0, texCoord + vec2(halfpixel.x, halfpixel.y)).rgb * 2.0;
    sum += texture(Sampler0, texCoord + vec2(halfpixel.x * 2.0, 0.0)).rgb;
    sum += texture(Sampler0, texCoord + vec2(halfpixel.x, -halfpixel.y)).rgb * 2.0;
    sum += texture(Sampler0, texCoord + vec2(0.0, -halfpixel.y * 2.0)).rgb;
    sum += texture(Sampler0, texCoord + vec2(-halfpixel.x, -halfpixel.y)).rgb * 2.0;

    Sin30FragColor = vec4(sum / 12.0, 1.0);
}
