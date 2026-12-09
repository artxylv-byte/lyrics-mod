#version 330

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <artlyrics:sky.glsl>

// Puts the lyrics into the sky. The words were drawn into their own layer (Sampler0, premultiplied); here they
// get light around them, soft edges and a little shimmer, fade into the haze near the horizon, and are laid
// into the sky before the land and clouds are drawn, so those pass in front of them.
uniform sampler2D Sampler0;

layout(std140) uniform ArtlyricsLyrics {
    // x: seconds, y: look (0 starlight, 1 smoke, 2 neon, 3 clean, 4 ember, 5 frost, 6 aurora, 7 glitch), z: glow, w: daylight (0..1)
    vec4 LyricParams;
    // x: radians one font pixel covers, y: soft shadow (0..1)
    vec4 LyricParams2;
};

in vec3 viewDir;
in vec2 screenUv;

out vec4 fragColor;

vec4 ringAvg(vec2 uv, vec2 texel, float r, float rot) {
    vec4 s = vec4(0.0);
    for (int i = 0; i < 8; i++) {
        float a = rot + float(i) * 0.7853982;
        s += texture(Sampler0, uv + vec2(cos(a), sin(a)) * r * texel);
    }
    return s * 0.125;
}

void main() {
    vec2 size = vec2(textureSize(Sampler0, 0));
    vec2 texel = 1.0 / size;
    // Screen pixels per font pixel, so the light scales with the letters.
    float fp = clamp(LyricParams2.x * size.y * ProjMat[1][1] * 0.5, 0.25, 40.0);
    float t = LyricParams.x;
    int look = int(LyricParams.y + 0.5);
    float glow = LyricParams.z;
    float day = LyricParams.w;
    vec2 uv = screenUv;

    // Below the horizon the words sink out of sight (see the end): skip those pixels at once.
    if (normalize(viewDir).y < -0.05) {
        discard;
    }
    // Most of the screen has no words near it: skip it quickly.
    vec4 probe = texture(Sampler0, uv) + ringAvg(uv, texel, 5.0 * fp, 0.2) + ringAvg(uv, texel, 10.0 * fp, 0.6);
    if (probe.a < 0.0015) {
        discard;
    }

    // The air shimmers a little.
    vec2 q = gl_FragCoord.xy / (fp * 7.0);
    vec2 shimmer = (vec2(art_noise2(q + vec2(t * 0.55, -t * 0.35)), art_noise2(q.yx - vec2(t * 0.45, t * 0.3))) - 0.5) * 0.45 * fp * texel;
    vec2 suv = uv + (look == 1 ? vec2(0.0) : shimmer);

    vec4 core = texture(Sampler0, suv) * 0.55 + ringAvg(suv, texel, 0.55 * fp, 0.0) * 0.45;
    vec4 g1 = ringAvg(suv, texel, 2.0 * fp, 0.2);
    vec4 g2 = (ringAvg(suv, texel, 4.5 * fp, 0.6) + ringAvg(suv, texel, 4.5 * fp, 0.99)) * 0.5;
    vec4 g3 = ringAvg(suv, texel, 9.0 * fp, 0.1);
    vec3 tint = core.a > 0.02 ? core.rgb / core.a : (g1.a > 0.005 ? g1.rgb / g1.a : (g2.a > 0.002 ? g2.rgb / g2.a : vec3(1.0)));

    vec3 rgb;
    float a;
    if (look == 1) {
        // Smoke: puffy trails like an aeroplane's skywriting, drifting and curling in the wind.
        vec2 p = gl_FragCoord.xy / fp;
        vec2 wind = vec2(t * 0.5, t * 0.2);
        vec2 off = (vec2(art_fbm2(p * 0.11 + wind * 0.05, 3), art_fbm2(p * 0.11 + 7.3 - wind * 0.04, 3)) - 0.5) * 2.8 * fp * texel;
        vec2 wuv = uv + off;
        float a0 = texture(Sampler0, wuv).a;
        float a1 = ringAvg(wuv, texel, 1.6 * fp, 0.3).a;
        float a2 = ringAvg(wuv, texel, 3.4 * fp, 0.8).a;
        float body = a0 * 0.4 + a1 * 0.45 + a2 * 0.4;
        float puff = art_fbm2(p * 0.32 + wind * 0.1, 4);
        float dens = smoothstep(0.1, 0.55, body * (0.5 + 0.95 * puff));
        float above = ringAvg(wuv + vec2(0.0, 1.8 * fp) * texel, texel, 2.0 * fp, 0.0).a;
        float lit = art_sat(0.62 + (body - above) * 2.2);
        vec3 smokeDay = mix(vec3(0.70, 0.72, 0.78), vec3(1.0, 0.99, 0.97), lit);
        vec3 smokeNight = mix(tint * 0.45, tint * 1.05, lit);
        vec3 c = mix(smokeNight, mix(smokeDay, tint, 0.15), day);
        a = dens * 0.92;
        rgb = c * a + g2.rgb * glow * 0.35 * (1.0 - day);
    } else if (look == 2) {
        // Neon: a white-hot tube of light in the letter's color, buzzing faintly.
        float flick = 0.95 + 0.05 * sin(t * 37.0) * sin(t * 23.0);
        vec3 halo = g1.rgb * 0.7 + g2.rgb * 0.55 + g3.rgb * 0.4;
        // The tube: the letter's color, whiter in the middle of each stroke.
        float inner = smoothstep(0.55, 1.0, core.a);
        vec3 tube = mix(tint * 1.05, vec3(1.0), inner * 0.45) * core.a;
        rgb = tube * flick + halo * glow * mix(1.4, 0.7, day) * flick;
        a = core.a * 0.97 + g2.a * 0.22 * day;
    } else if (look == 3) {
        // Clean: just the words, crisp, with a faint light around them.
        vec4 sharp = texture(Sampler0, suv) * 0.8 + ringAvg(suv, texel, 0.35 * fp, 0.0) * 0.2;
        rgb = sharp.rgb + (g1.rgb * 0.3 + g2.rgb * 0.15) * glow;
        a = sharp.a;
        core = sharp;
    } else if (look == 4) {
        // Ember: letters burning in the sky. Flames lick up from every stroke and sparks drift off.
        vec2 p = gl_FragCoord.xy / fp;
        float flame = 0.0;
        for (int i = 1; i <= 10; i++) {
            float k = float(i);
            // Look further down for letters the higher up this pixel is, wobbling through moving noise.
            vec2 wob = vec2((art_noise2(p * 0.12 + vec2(k * 1.7, -t * 2.6)) - 0.5) * 1.7 * k, -1.15 * k) * fp * texel;
            flame += ringAvg(uv + wob, texel, 0.9 * fp, k).a * (1.0 - k / 11.0);
        }
        flame *= 0.3 * smoothstep(0.3, 0.8, art_fbm2(p * vec2(0.25, 0.12) + vec2(0.0, -t * 1.8), 3) + 0.2);
        float heat = core.a;
        float flameA = art_sat(flame * 0.8) * (1.0 - heat);
        vec3 fire = mix(vec3(0.92, 0.2, 0.05), vec3(1.0, 0.66, 0.16), art_sat(flame * 1.6));
        vec3 hot = mix(tint, vec3(1.0, 0.93, 0.72), 0.55);
        // Sparks: tiny points rising above the words.
        vec2 sc = vec2(p.x * 0.35, p.y * 0.35 - t * 1.4);
        float sh = art_hash12(floor(sc));
        float spark = art_sat(step(0.86, sh) * smoothstep(0.14, 0.0, length(fract(sc) - 0.5)) * g3.a * 6.0);
        float flick = 0.9 + 0.1 * sin(t * 17.0 + p.x * 0.3);
        rgb = hot * heat * flick + fire * flameA + vec3(1.0, 0.72, 0.32) * spark * 0.9 + g2.rgb * glow * 0.45;
        a = art_sat(heat * 0.97 + flameA + spark * 0.6);
    } else if (look == 5) {
        // Frost: letters of ice with frosted rims, crystals glinting and a little cold mist around them.
        vec2 p = gl_FragCoord.xy / fp;
        vec4 sharp = texture(Sampler0, suv) * 0.75 + ringAvg(suv, texel, 0.4 * fp, 0.0) * 0.25;
        float facet = floor(art_noise2(p * 0.45 + 2.0) * 5.0) / 5.0;
        vec3 ice = mix(tint, vec3(0.86, 0.95, 1.0), 0.55) * (0.78 + 0.4 * facet);
        float rim = g1.a * (1.0 - sharp.a);
        vec2 cell = floor(gl_FragCoord.xy / max(2.0, fp * 1.2));
        float h = art_hash12(cell + 7.0);
        float glint = pow(max(sin(t * (1.5 + h * 2.5) + h * 30.0), 0.0), 24.0) * step(0.75, h);
        float mistA = g3.a * 0.3 * glow * mix(1.0, 0.4, day);
        rgb = ice * sharp.a + vec3(0.92, 0.98, 1.0) * rim * 0.85 + vec3(1.0) * glint * sharp.a + vec3(0.75, 0.88, 1.0) * mistA;
        a = art_sat(sharp.a + rim * 0.7 + mistA);
        core = sharp;
    } else if (look == 6) {
        // Aurora: the letters fill with slowly flowing bands of northern light, and curtains of it rise from them.
        vec2 p = gl_FragCoord.xy / fp;
        float band = art_fbm2(vec2(p.x * 0.04 + t * 0.12, p.y * 0.015), 3);
        vec3 aur = mix(mix(vec3(0.30, 1.0, 0.68), vec3(0.45, 0.48, 1.0), art_sat(band * 1.6)), vec3(0.95, 0.45, 0.95), art_sat(band * 2.0 - 1.0));
        aur = mix(aur, tint, 0.3);
        float curtain = 0.0;
        for (int i = 1; i <= 10; i++) {
            float k = float(i);
            curtain += ringAvg(uv - vec2(0.0, 1.45 * k) * fp * texel, texel, 0.8 * fp, k).a * (1.0 - k / 11.0);
        }
        curtain *= 1.1;
        float rays = 0.55 + 0.45 * sin(p.x * 0.9 + t * 1.3 + art_noise2(vec2(p.x * 0.2, t * 0.3)) * 6.0);
        float curtainA = curtain * 0.22 * rays * (1.0 - core.a) * glow * mix(1.0, 0.45, day);
        rgb = aur * core.a * 1.05 + aur * curtainA + g2.rgb * glow * 0.35;
        a = art_sat(core.a * 0.96 + curtainA);
    } else if (look == 7) {
        // Glitch: a broken screen in the sky. The colors split apart and slices jump sideways now and then.
        float frame = floor(t * 12.0);
        float row = floor(gl_FragCoord.y / (fp * 3.0));
        float jump = step(0.9, art_hash12(vec2(row, frame))) * (art_hash12(vec2(frame, row + 3.0)) - 0.5) * 8.0;
        float split = (1.2 + 1.8 * step(0.85, art_hash12(vec2(frame, 1.0)))) * fp;
        vec2 base = uv + vec2(jump * fp, 0.0) * texel;
        vec4 mid = texture(Sampler0, base);
        float r = texture(Sampler0, base + vec2(split, 0.0) * texel).a;
        float b = texture(Sampler0, base - vec2(split, 0.0) * texel).a;
        vec3 col = mid.a > 0.02 ? mid.rgb / mid.a : tint;
        float scan = 0.82 + 0.18 * step(0.5, fract(gl_FragCoord.y / max(2.0, fp * 0.8)));
        rgb = (col * mid.a * 0.75 + vec3(1.0, 0.2, 0.45) * r * 0.55 + vec3(0.25, 0.6, 1.0) * b * 0.55) * scan + g2.rgb * glow * 0.3;
        a = art_sat(max(max(r, mid.a), b) * 0.95);
    } else {
        // Starlight: letters made of light, glowing into the sky, with specks that twinkle.
        vec3 halo = g1.rgb * 0.55 + g2.rgb * 0.42 + g3.rgb * 0.3;
        vec2 cell = floor(gl_FragCoord.xy / max(2.0, fp * 0.9));
        float h = art_hash12(cell);
        float twinkle = pow(max(sin(t * (2.0 + h * 3.0) + h * 40.0), 0.0), 16.0) * step(0.8, h);
        // By day the light around the letters is lost in the bright sky, so they get deeper and a soft shade.
        rgb = core.rgb * mix(1.08, 0.82, day) + vec3(1.0, 0.97, 0.9) * twinkle * core.a * 0.85 + halo * glow * mix(1.7, 0.45, day);
        a = core.a * 0.95 + g2.a * 0.28 * day;
    }

    // A soft shadow just below and to the right of the letters, so light words read on light clouds.
    float shadowAmt = LyricParams2.y;
    if (shadowAmt > 0.0) {
        vec2 o = vec2(-0.9, 0.9) * fp * texel;
        float sh = texture(Sampler0, suv + o).a * 0.5 + ringAvg(suv + o, texel, 0.9 * fp, 0.4).a * 0.5;
        float sa = sh * 0.55 * shadowAmt * (1.0 - a);
        a += sa;
    }

    // Far down near the horizon the words sink into the haze, like anything in the sky.
    vec3 d = normalize(viewDir);
    float horizon = smoothstep(-0.05, 0.06, d.y);
    float haze = (1.0 - smoothstep(0.0, 0.32, d.y)) * 0.45;
    rgb = mix(rgb, FogColor.rgb * a, haze);
    rgb *= horizon;
    a *= horizon;
    rgb += vec3((art_hash12(gl_FragCoord.xy + 3.0) - 0.5) / 255.0) * a;
    fragColor = vec4(clamp(rgb, 0.0, 1.0), clamp(a, 0.0, 1.0));
}
