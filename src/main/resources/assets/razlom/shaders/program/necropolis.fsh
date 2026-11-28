#version 150
// Цветокоррекция некрополя: свечение ярких мест, бирюзовые тени / тёплый свет, контраст, виньетка, зерно.
uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform float Time;
in vec2 texCoord;
out vec4 fragColor;

float hash(vec2 p) { return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453); }

void main() {
    vec3 c = texture(DiffuseSampler, texCoord).rgb;
    vec2 px = 1.0 / InSize;

    // дешёвое свечение: два кольца выборок, берём только яркое
    vec3 glow = vec3(0.0);
    for (int i = 0; i < 12; i++) {
        float a = float(i) * 0.5236;
        vec2 d = vec2(cos(a), sin(a));
        vec3 s1 = texture(DiffuseSampler, texCoord + d * px * 6.0).rgb;
        vec3 s2 = texture(DiffuseSampler, texCoord + d * px * 16.0).rgb;
        glow += max(s1 - 0.55, 0.0) * 1.0 + max(s2 - 0.55, 0.0) * 0.6;
    }
    c += glow / 12.0 * 0.9;

    // раздельное тонирование: тени в бирюзу, света тёплые
    float lum = dot(c, vec3(0.299, 0.587, 0.114));
    vec3 shadowTint = vec3(0.82, 1.06, 1.04);
    vec3 lightTint = vec3(1.07, 0.98, 0.88);
    c *= mix(shadowTint, lightTint, smoothstep(0.15, 0.75, lum));
    c += vec3(0.0, 0.012, 0.012) * (1.0 - lum);

    // контраст и лёгкое снижение насыщенности
    c = mix(c, c * c * (3.0 - 2.0 * c), 0.30);
    c = mix(vec3(lum), c, 0.92);

    c *= 1.1; // чуть светлее после контраста

    // виньетка
    vec2 v = texCoord - 0.5;
    v.x *= InSize.x / InSize.y;
    c *= 1.0 - 0.42 * pow(clamp(length(v) * 1.15, 0.0, 1.0), 2.4);

    // плёночное зерно
    c += (hash(texCoord * InSize + fract(Time) * 91.7) - 0.5) * 0.028;

    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
