#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
out vec4 Sin30FragColor;


uniform sampler2D DiffuseSampler;

uniform vec4 ColorModulate;

in vec2 texCoord;

void main(){
    Sin30FragColor = texture(DiffuseSampler, texCoord) * ColorModulate;
}
