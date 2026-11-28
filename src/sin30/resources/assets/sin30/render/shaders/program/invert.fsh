#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
out vec4 Sin30FragColor;


uniform sampler2D DiffuseSampler;

in vec2 texCoord;

uniform float InverseAmount;

void main(){
    vec4 diffuseColor = texture(DiffuseSampler, texCoord);
    vec4 invertColor = 1.0 - diffuseColor;
    vec4 outColor = mix(diffuseColor, invertColor, InverseAmount);
    Sin30FragColor = vec4(outColor.rgb, 1.0);
}
