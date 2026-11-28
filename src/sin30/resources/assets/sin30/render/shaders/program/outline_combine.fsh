#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
out vec4 Sin30FragColor;


uniform sampler2D DiffuseSampler;
uniform sampler2D OutlineSampler;

in vec2 texCoord;
in vec2 oneTexel;

void main(){
    vec4 diffuseTexel = texture(DiffuseSampler, texCoord);
    vec4 outlineTexel = texture(OutlineSampler, texCoord);
    Sin30FragColor = vec4(diffuseTexel.rgb + diffuseTexel.rgb * outlineTexel.rgb * vec3(0.75), 1.0);
}
