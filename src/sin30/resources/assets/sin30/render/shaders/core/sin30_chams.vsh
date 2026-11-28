#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
uniform mat4 Sin30ModelView;
uniform mat4 Sin30Projection;
uniform mat3 Sin30NormalMatrix;
in vec4 Position;
in vec3 Normal;
in vec2 UV0;
in vec2 UV1;
out float Sin30FogDistance;


// GLSL 120 port of the Fabric chams vertex stage. 1.8.9 feeds entity models through the fixed
// function pipeline, so position, normal and texture coordinates come off the built-in attributes
// rather than named ins, and the lightmap rides on texture unit 1 like vanilla puts it there.

out vec2 texCoord0;
out vec2 lightCoord;
out vec3 cameraRelative;
out vec3 surfaceNormal;

void main() {
    vec4 viewPosition = Sin30ModelView * Position;

    gl_Position = Sin30Projection * viewPosition;

    texCoord0 = vec4(UV0, 0.0, 1.0).xy;
    lightCoord = vec4(UV1, 0.0, 1.0).xy;
    cameraRelative = viewPosition.xyz;
    surfaceNormal = Sin30NormalMatrix * Normal;

    Sin30FogDistance = length(viewPosition.xyz);
}
