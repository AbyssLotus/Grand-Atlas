#version 150

// The deep's darkness over a shader pack's finished frame (client/DeepDarkPass): dim pixels (the pack's
// own minimum light on unlit rock, dim fog) go to black, bright ones (torchlight, lava, glowing blocks)
// stay. Judged by the brightest channel, so warm torchlight counts in full.
uniform sampler2D DiffuseSampler;
uniform float Strength;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    vec3 c = texture(DiffuseSampler, texCoord).rgb;
    float v = max(c.r, max(c.g, c.b));
    float keep = smoothstep(0.03, 0.32, v);
    fragColor = vec4(c * mix(1.0, keep, Strength), 1.0);
}
