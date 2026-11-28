#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
uniform mat4 Sin30ModelView;
uniform mat4 Sin30Projection;
in vec4 Position;
out float Sin30FogDistance;


// The glint pass draws the block's baked model through the fixed-function pipeline, so position,
// colour and texture coordinates arrive on the built-in attributes. `uOrigin` is the block's own
// minimum corner in the same camera-relative space the tessellator was translated into, which is
// what turns the vertex into a block-local coordinate the fragment stage can work in.

uniform vec4 uOrigin;
uniform vec4 uWorld;

out vec3 patternPos;
out float objectY;
out vec3 cameraRelative;

void main() {
    vec4 viewPosition = Sin30ModelView * Position;

    gl_Position = Sin30Projection * viewPosition;


    vec3 local = Position.xyz - uOrigin.xyz;

    // The block's own coordinates carry the aurora, wrapped to a short period so neighbouring
    // blocks stay continuous with each other and the noise never runs out of precision.
    patternPos = local + uWorld.xyz;
    objectY = Position.y;

    cameraRelative = viewPosition.xyz;

    Sin30FogDistance = length(viewPosition.xyz);
}
