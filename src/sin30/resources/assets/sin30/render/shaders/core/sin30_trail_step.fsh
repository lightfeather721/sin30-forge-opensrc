#version 150
// Sin30 algorithms; sin30 OpenGL core-profile bindings.
out vec4 Sin30FragColor;


// GLSL 120 port of hand_trail_step.fsh, the smoke simulation itself. Only two things differ: the
// std140 blocks become plain uniforms, and the two loops whose bounds are computed at runtime run
// to a constant bound with an early break, because GLSL 120 will not take a variable bound.

uniform sampler2D PrevSampler;
uniform sampler2D SceneSampler;
uniform sampler2D MaskSampler;
uniform sampler2D NearSampler;

uniform vec2 uOutSize;

uniform vec4 uTrailMotion;
uniform vec4 uTrailShape;
uniform vec4 uTrailSwing;
uniform vec4 uTrailCamera;
uniform vec4 uTrailTiming;
uniform vec4 uGlowColor;

in vec2 texCoord;

const int TAPS = 12;
const int MAX_SWEEP = 6;
const int SLASH_TAPS = 16;
const float TAP_WEIGHT_SUM = 6.5;

float sampleMask(vec2 uv) {
    return texture(MaskSampler, clamp(uv, vec2(0.0), vec2(1.0))).r;
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float noise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);

    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));

    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float fbm(vec2 p) {
    float v = 0.0;
    float a = 0.5;

    for (int i = 0; i < 3; i++) {
        v += noise(p) * a;
        p = p * 2.04 + vec2(19.17, 7.31);
        a *= 0.5;
    }

    return v;
}

vec3 vividColor(vec3 color) {
    float peak = max(max(color.r, color.g), color.b);
    if (peak < 0.05) return uGlowColor.rgb;

    vec3 vivid = color / max(peak, 0.20);
    return clamp(mix(color, vivid, 0.36) * 1.05, 0.0, 1.0);
}

void addSource(vec2 sourceUv, float weight, inout vec3 color, inout float alpha) {
    float mask = sampleMask(sourceUv);
    if (mask <= 0.001) return;

    vec3 sceneColor = texture(SceneSampler, clamp(sourceUv, vec2(0.0), vec2(1.0))).rgb;
    float sourceWeight = mask * weight;
    color += mix(vividColor(sceneColor), uGlowColor.rgb, uTrailCamera.w) * sourceWeight;
    alpha += sourceWeight;
}

void gather(vec2 origin, vec2 texelSize, vec2 curlOffset, float noiseSeed, float spreadAmount,
            out vec3 color, out float alpha) {
    float time = uTrailMotion.x;
    float speedC = clamp(uTrailMotion.z, 0.35, 2.4);
    color = vec3(0.0);
    alpha = 0.0;

    // Every tap here is two texture fetches, run once per sweep step per pixel: the count is the
    // single most expensive number in the whole chain.
    for (int i = 0; i < TAPS; i++) {
        float fi = float(i);
        float angle = fi * 2.399963 + time * (0.18 + speedC * 0.09) + noiseSeed * 2.6;
        vec2 dir = vec2(cos(angle), sin(angle));
        float dist = 1.1 + fi * spreadAmount / 4.8;
        vec2 sourceUv = origin - dir * texelSize * dist - curlOffset * texelSize * (2.0 + fi * 0.39);
        float weight = (float(TAPS) - fi) / float(TAPS);
        addSource(sourceUv, weight, color, alpha);
    }
}

void main() {
    float time = uTrailMotion.x;
    float intensity = uTrailMotion.y;
    float speed = uTrailMotion.z;
    float trailLength = uTrailMotion.w;
    float trailSoftness = uTrailShape.x;
    float trailBlur = uTrailShape.y;
    float smoke = uTrailShape.z;
    float activity = uTrailShape.w;
    float trailFade = uTrailSwing.x;
    float slash = uTrailSwing.y;
    float slashDir = uTrailSwing.z;
    float swingHand = uTrailSwing.w;
    vec2 camShift = uTrailCamera.xy;
    float reset = uTrailCamera.z;
    float frameScale = clamp(uTrailTiming.x * 60.0, 0.35, 2.4);
    float pixelScale = clamp(uTrailTiming.y, 0.05, 1.0);

    // Every offset below is written in texels of this pass, and this pass may be running at a
    // fraction of the screen: folding the fraction in here keeps the smoke the same size on
    // screen whatever resolution it is simulated at.
    vec2 texelSize = vec2(pixelScale) / max(uOutSize, vec2(1.0));

    // Most of the screen is nowhere near the hand and holds no trail, and for those pixels the
    // gather below would search a neighbourhood that cannot contain anything. Two samples decide
    // it: the dilated proximity map, and whatever the trail already left here.
    float nearHand = texture(NearSampler, texCoord).r;

    if (nearHand <= 0.002 && texture(PrevSampler, texCoord).a <= 0.01) {
        Sin30FragColor = vec4(0.0);
        return;
    }

    float topDistance = 1.0 - texCoord.y;
    float topEdgeFade = smoothstep(0.012, 0.085, topDistance);
    float intensityC = clamp(intensity, 0.0, 1.5);
    float speedC = clamp(speed, 0.35, 2.4);
    float lengthC = clamp(trailLength, 0.1, 1.0);
    float softness = clamp(trailSoftness, 0.55, 2.0);
    float blurRadius = clamp(trailBlur, 0.45, 2.5);
    float smokeC = clamp(smoke, 0.0, 0.8);
    float activityC = clamp(activity, 0.0, 1.0);
    float fadeSetting = clamp(trailFade, 0.55, 0.96);
    float slashC = clamp(slash, 0.0, 1.0);
    float slashDirection = slashDir < 0.0 ? -1.0 : 1.0;
    float handMask = swingHand == 0.0
        ? 0.0
        : (swingHand > 0.0
            ? smoothstep(0.40, 0.58, texCoord.x)
            : 1.0 - smoothstep(0.42, 0.60, texCoord.x));
    // The sweep is driven by the swing's own progress, not by the strength left in it, so the arc
    // travels the blade's path once instead of snapping to wherever the fade happens to be.
    float slashReturn = smoothstep(0.0, 1.0, clamp(uTrailTiming.z, 0.0, 1.0));
    vec2 slashAxis = normalize(mix(vec2(0.88 * slashDirection, -0.48),
                                   vec2(-0.58 * slashDirection, 0.24),
                                   slashReturn));
    vec2 slashNormal = vec2(-slashAxis.y, slashAxis.x);

    float n = fbm(texCoord * vec2(34.0, 29.0) + vec2(time * 0.13 * speedC, -time * 0.10 * speedC));
    vec2 curl = vec2(
        fbm(texCoord * 28.0 + vec2(time * 0.20 * speedC, 3.1)),
        fbm(texCoord * 31.0 + vec2(8.4, -time * 0.17 * speedC))
    ) - 0.5;

    vec2 prevUv = texCoord + camShift;
    prevUv += curl * texelSize * (1.9 + blurRadius * 1.35) * frameScale;

    float idle = (1.0 - activityC);
    vec2 sway = vec2(
        sin(time * 0.85 * speedC),
        cos(time * 0.55 * speedC) * 0.32
    );
    prevUv += sway * texelSize * idle * (6.5 + blurRadius * 5.5 + lengthC * 4.0) * frameScale;

    vec4 prev = texture(PrevSampler, clamp(prevUv, vec2(0.0), vec2(1.0)));
    vec2 edge = step(vec2(0.0), prevUv) * step(prevUv, vec2(1.0));
    prev *= edge.x * edge.y * (1.0 - reset);

    float fade = mix(max(0.72, fadeSetting - 0.04), fadeSetting, min(softness, 1.8) / 1.8);
    fade = mix(fade - activityC * 0.010, 0.955, slashC * handMask * 0.18);
    fade = pow(clamp(fade, 0.0, 1.0), frameScale);
    prev.rgb *= fade;
    prev.a *= fade;
    prev *= topEdgeFade;

    if (prev.a < 0.006) {
        prev = vec4(0.0);
    }

    float spreadAmount = 2.2 + blurRadius * 2.85 + lengthC * 7.5;

    vec3 sourceColor = vec3(0.0);
    float sourceAlpha = 0.0;

    // Drifting smoke that has left the hand behind still has to be faded and advected, but there
    // is nothing left for the gather to find, so it stops paying for it.
    if (nearHand > 0.002) {
        float sweepPixels = length(camShift * max(uOutSize, vec2(1.0)) / pixelScale);
        int steps = int(min(floor(sweepPixels / 26.0) + 1.0, float(MAX_SWEEP)));

        for (int k = 0; k < MAX_SWEEP; k++) {
            if (k >= steps) break;

            vec3 sweptColor;
            float sweptAlpha;
            gather(texCoord + camShift * (float(k) / float(steps)), texelSize, curl, n, spreadAmount,
                    sweptColor, sweptAlpha);

            if (sweptAlpha > sourceAlpha) {
                sourceAlpha = sweptAlpha;
                sourceColor = sweptColor;
            }
        }

        if (slashC > 0.001) {
            float slashLength = 7.5 + blurRadius * 6.0 + lengthC * 12.0;

            for (int i = 0; i < SLASH_TAPS; i++) {
                float t = float(i) / float(SLASH_TAPS - 1);
                float arc = sin(t * 3.1415927);
                float curve = t - 0.45;
                vec2 slashOffset = slashAxis * texelSize * ((t - 0.18) * slashLength * 8.0);
                slashOffset += slashNormal * texelSize * ((curve * curve * 30.0 - 4.5) * arc);
                slashOffset += curl * texelSize * (1.4 + t * 2.0);
                vec2 sourceUv = texCoord - slashOffset * (0.72 + slashC * 0.42);
                float weight = slashC * handMask * arc * (1.55 - t * 0.45) * (1.00 + activityC * 0.55)
                        * (26.0 / float(SLASH_TAPS));
                addSource(sourceUv, weight, sourceColor, sourceAlpha);
            }
        }
    }

    float body = sampleMask(texCoord);
    float outside = 1.0 - body * 0.97;
    float wisps = mix(0.45, 1.16, fbm(texCoord * 104.0 + vec2(-time * 0.34 * speedC, time * 0.23 * speedC)));

    float newAlpha = smoothstep(0.022, 0.20, sourceAlpha / (TAP_WEIGHT_SUM * 0.379));
    newAlpha *= outside * wisps;
    newAlpha *= (0.22 + intensityC * 0.24 + smokeC * 0.30 + activityC * 0.10 + slashC * handMask * 0.28);
    newAlpha *= topEdgeFade;

    vec3 newColor = sourceAlpha > 0.001 ? sourceColor / sourceAlpha : uGlowColor.rgb;
    vec3 slashColor = clamp(mix(newColor, uGlowColor.rgb, 0.32) * (1.0 + slashC * handMask * 0.45), 0.0, 1.0);
    newColor = mix(newColor, slashColor, slashC * handMask * 0.70);
    vec3 outColor = mix(prev.rgb, newColor, clamp(newAlpha * (2.9 + slashC * 1.4), 0.0, 0.86));
    float outAlpha = clamp(prev.a + newAlpha * (1.0 - prev.a), 0.0, 0.82 + slashC * 0.08);

    if (outAlpha < 0.005) {
        outColor = vec3(0.0);
        outAlpha = 0.0;
    }

    Sin30FragColor = vec4(outColor, outAlpha);
}
