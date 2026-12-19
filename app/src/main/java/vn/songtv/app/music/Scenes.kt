package vn.songtv.app.music

/**
 * The ambient scene library: each scene is a small GLSL ES 1.00 fragment program drawn full
 * screen by [AmbientRenderer]. Everything is generated on the GPU (no downloaded videos, nothing
 * that needs a network), coloured by the artwork ([A]/[B] uniforms) and moved by the measured
 * audio ([BASS]/[LVL], 0 when nothing can be measured).
 *
 * Conventions: y points up, p = centred coordinates (height = 1), uv = 0..1. Only constant loop
 * bounds, explicit floats, and smoothstep with edge0 < edge1 (the only form the spec defines).
 */
object Scenes {
    data class Scene(
        val id: String, val name: String, val group: String, val desc: String,
        /** Two colours for the preview swatch in the library (ARGB). */
        val swatch: Pair<Long, Long>,
        val moods: Set<Mood>,
        val glsl: String,
    )

    const val ARTWORK = "artwork"

    val HEADER = """
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
uniform vec2 R;
uniform float T;
uniform vec3 A;
uniform vec3 B;
uniform float BASS;
uniform float LVL;
uniform float BRIGHT;
uniform float ALPHA;
float h11(float p) { p = fract(p * 0.1031); p *= p + 33.33; p *= p + p; return fract(p); }
float h21(vec2 p) { vec3 p3 = fract(vec3(p.xyx) * 0.1031); p3 += dot(p3, p3.yzx + 33.33); return fract((p3.x + p3.y) * p3.z); }
float n2(vec2 p) {
  vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);
  return mix(mix(h21(i), h21(i + vec2(1.0, 0.0)), f.x), mix(h21(i + vec2(0.0, 1.0)), h21(i + vec2(1.0, 1.0)), f.x), f.y);
}
float fbm(vec2 p) { float v = 0.0; float a = 0.5; for (int i = 0; i < 4; i++) { v += a * n2(p); p = p * 2.03 + vec2(1.7, 9.2); a *= 0.5; } return v; }
float n1(float x) { float i = floor(x); float f = fract(x); f = f * f * (3.0 - 2.0 * f); return mix(h11(i), h11(i + 1.0), f); }
float ridge(float x) { return n1(x) * 0.6 + n1(x * 2.3 + 5.0) * 0.28 + n1(x * 5.1 + 11.0) * 0.12; }
float fall(float a, float b, float d) { return 1.0 - smoothstep(a, b, d); }
float band(float a, float b, float x) { return smoothstep(a - 0.004, a + 0.004, x) * fall(b - 0.004, b + 0.004, x); }
vec3 stars(vec2 p, float scale, float th) {
  vec2 q = p * scale; vec2 id = floor(q); vec2 f = fract(q) - 0.5; float h = h21(id);
  vec2 o = vec2(h - 0.5, fract(h * 17.0) - 0.5) * 0.7; float d = length(f - o);
  float tw = 0.6 + 0.4 * sin(T * (1.0 + h * 3.0) + h * 40.0);
  return vec3(step(th, h) * fall(0.0, 0.07, d) * tw) * mix(vec3(0.8, 0.85, 1.0), vec3(1.0, 0.9, 0.75), fract(h * 7.0));
}
vec3 bokeh(vec2 p, float scale, float drift, vec3 c1, vec3 c2, float th) {
  vec2 q = p * scale + vec2(T * drift, T * drift * 0.3); vec2 id = floor(q); vec2 f = fract(q) - 0.5; float h = h21(id + scale);
  vec2 o = vec2(h - 0.5, fract(h * 7.0) - 0.5) * 0.3; float r = 0.17 + 0.16 * fract(h * 3.1);
  float m = fall(r * 0.55, r, length(f - o)) * step(th, h);
  return mix(c1, c2, fract(h * 5.0)) * m * (0.75 + 0.25 * sin(T * 0.7 + h * 30.0));
}
float flakes(vec2 p, float sc, float sp, float sz) {
  vec2 q = p * sc; q.y += T * sp; q.x += sin(q.y * 0.5 + T * 0.3) * 0.3;
  vec2 id = floor(q); vec2 f = fract(q) - 0.5; float h = h21(id);
  vec2 o = vec2(h - 0.5, fract(h * 11.0) - 0.5) * 0.7;
  return fall(sz * 0.3, sz, length(f - o)) * step(0.35, h);
}
"""

    val MAIN = """
void main() {
  vec2 uv = gl_FragCoord.xy / R;
  vec2 p = (gl_FragCoord.xy - 0.5 * R) / R.y;
  vec3 c = scene(uv, p);
  c *= 1.0 - 0.42 * dot(p * 0.85, p * 0.85);
  float lum = max(c.r, max(c.g, c.b));
  c += (h21(gl_FragCoord.xy + fract(T * 7.0) * 113.0) - 0.5) * 0.02 * smoothstep(0.0, 0.05, lum);
  c *= BRIGHT;
  gl_FragColor = vec4(max(c, vec3(0.0)), ALPHA);
}
"""

    private const val CITY = """
vec3 cityBg(vec2 p) {
  vec3 c = mix(vec3(0.06, 0.045, 0.10), vec3(0.015, 0.02, 0.05), clamp(p.y + 0.5, 0.0, 1.0));
  c += vec3(1.0, 0.55, 0.25) * 0.16 * exp(-abs(p.y + 0.32) * 6.0);
  c += bokeh(p, 2.0, 0.008, vec3(1.0, 0.62, 0.3), A, 0.42) * 0.6;
  c += bokeh(p + 7.0, 3.2, 0.012, vec3(1.0, 0.85, 0.6), B, 0.55) * 0.38;
  c += bokeh(p + 3.0, 5.0, 0.02, vec3(1.0, 0.4, 0.3), vec3(0.5, 0.8, 1.0), 0.7) * 0.22;
  return c;
}
"""

    val ALL: List<Scene> = listOf(
        // ---------------- Nature ----------------
        Scene("rain", "Mưa bên cửa kính", "Thiên nhiên", "Giọt mưa trượt trên kính, đèn thành phố mờ phía sau",
            0xFF1B2440 to 0xFFFFA24A, setOf(Mood.CHILL, Mood.SAD, Mood.MELANCHOLIC, Mood.PEACEFUL), CITY + """
vec3 scene(vec2 uv, vec2 p) {
  float aspect = R.x / R.y; vec2 q = vec2(uv.x * aspect, uv.y);
  vec2 off = vec2(0.0); float clear = 0.0; float spec = 0.0;
  vec2 g = q * 11.0; vec2 gid = floor(g); vec2 gf = fract(g) - 0.5; float gh = h21(gid);
  vec2 go = vec2(gh - 0.5, fract(gh * 9.0) - 0.5) * 0.5; float life = fract(T * 0.04 + gh);
  float rr = 0.12 + 0.12 * fract(gh * 5.3);
  vec2 dv = gf - go;
  float dr = fall(rr * 0.75, rr, length(dv * vec2(1.0, 0.85))) * step(0.6, gh) * smoothstep(0.0, 0.15, life) * fall(0.85, 1.0, life);
  off -= dv * dr * 0.2; clear = max(clear, dr);
  spec += fall(0.0, rr * 0.35, length(dv - vec2(-rr * 0.3, rr * 0.38))) * dr;
  for (int L = 0; L < 2; L++) {
    float fl = float(L); float cols = 5.0 + fl * 4.0; float cx = q.x * cols; float id = floor(cx);
    float h = h11(id + fl * 31.0); float on = step(0.3, h);
    float fx = fract(cx) - 0.5 - (h - 0.5) * 0.4 + sin(q.y * 9.0 + h * 6.0) * 0.05;
    float y = 1.15 - fract(T * (0.03 + 0.05 * h) + h * 7.0) * 1.3;
    float dy = q.y - y;
    vec2 hv = vec2(fx, dy * cols * 0.75);
    float head = fall(0.11, 0.18, length(hv)) * on;
    float trail = fall(0.015, 0.05, abs(fx)) * step(0.0, dy) * fall(0.0, 0.5, dy) * on;
    float by = fract(dy * 16.0) - 0.5;
    float beads = fall(0.1, 0.2, length(vec2(fx * 3.0, by))) * trail * step(0.5, fract(dy * 5.0 + h));
    off -= hv * head * 0.06;
    clear = max(clear, max(head, trail * 0.55 + beads * 0.0));
    spec += fall(0.0, 0.06, length(hv - vec2(-0.05, 0.07))) * head;
  }
  vec3 sharp = cityBg(p + off);
  vec3 fog = cityBg(p) * 0.42 + vec3(0.03, 0.035, 0.05);
  vec3 c = mix(fog, sharp * 1.3, clear);
  return c + vec3(0.9, 0.95, 1.0) * spec * 0.6;
}
"""),
        Scene("ocean", "Đại dương đêm", "Thiên nhiên", "Sóng biển chậm, ánh trăng trải trên mặt nước",
            0xFF0A1530 to 0xFFE8E6D0, setOf(Mood.SAD, Mood.MELANCHOLIC, Mood.PEACEFUL, Mood.DREAMY), """
vec3 scene(vec2 uv, vec2 p) {
  float hz = -0.08; vec2 moon = vec2(0.38, 0.27);
  if (p.y > hz) {
    vec3 sky = mix(vec3(0.05, 0.07, 0.16), vec3(0.01, 0.015, 0.04), clamp((p.y - hz) * 1.6, 0.0, 1.0));
    sky += stars(p, 70.0, 0.93) * 0.9;
    float md = length(p - moon);
    sky += vec3(0.95, 0.95, 0.88) * fall(0.055, 0.062, md);
    sky += vec3(0.5, 0.6, 0.9) * 0.25 * exp(-md * 7.0) + A * 0.06 * exp(-md * 3.0);
    float cl = fbm(vec2(p.x * 2.0 + T * 0.01, p.y * 5.0));
    return mix(sky, vec3(0.08, 0.09, 0.16), smoothstep(0.55, 0.8, cl) * 0.6);
  }
  float depth = hz - p.y; float z = 0.08 / (depth + 0.02);
  float w = sin(p.x * 3.6 * z + T * 0.9 + n2(vec2(p.x * 3.0 * z, z * 4.0 + T * 0.2)) * 6.0) * 0.5 + 0.5;
  vec3 sea = mix(vec3(0.03, 0.05, 0.11), vec3(0.005, 0.01, 0.03), clamp(depth * 2.5, 0.0, 1.0));
  float col = exp(-abs(p.x - moon.x) * (6.0 + 0.25 / (depth + 0.03)));
  float sparkle = smoothstep(0.62, 0.95, n2(vec2(p.x * 60.0, p.y * 300.0 + T * 3.0))) * col;
  sea += vec3(0.85, 0.85, 0.8) * (col * 0.25 * w + sparkle * 0.9) * (1.0 + BASS * 0.4) + A * 0.04 * w;
  float foamLine = -0.42 + 0.03 * sin(p.x * 4.0 + T * 0.6) + 0.02 * sin(T * 0.37);
  sea += vec3(0.6, 0.7, 0.8) * fall(0.0, 0.05, abs(p.y - foamLine)) * n2(vec2(p.x * 20.0, T)) * 0.25;
  return sea;
}
"""),
        Scene("mist", "Núi rừng sương mù", "Thiên nhiên", "Các dãy núi chồng lớp, sương trôi chậm",
            0xFF5C6878 to 0xFFB8B0A6, setOf(Mood.PEACEFUL, Mood.NOSTALGIC, Mood.MELANCHOLIC), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(0.70, 0.66, 0.62), vec3(0.32, 0.38, 0.48), uv.y);
  c = mix(c, A * 0.6 + 0.25, 0.12);
  c += vec3(1.0, 0.85, 0.6) * 0.25 * exp(-length(p - vec2(-0.45, 0.25)) * 3.0);
  for (int i = 0; i < 5; i++) {
    float fi = float(i); float base = 0.12 - fi * 0.11; float amp = 0.22 - fi * 0.02;
    float y = base + (ridge(p.x * (1.2 + fi * 0.7) + fi * 13.0 + T * 0.002 * (fi + 1.0)) - 0.5) * amp * 2.0;
    c = mix(c, mix(vec3(0.42, 0.47, 0.55), vec3(0.06, 0.09, 0.1), fi / 4.0), fall(y - 0.004, y + 0.004, p.y));
    float fog = fbm(vec2(p.x * 2.0 + T * 0.03 * (fi + 1.0), p.y * 4.0 + fi * 3.0));
    c = mix(c, vec3(0.8, 0.82, 0.85), smoothstep(0.35, 0.85, fog) * 0.35 * (1.0 - fi * 0.12) * fall(y - 0.1, y + 0.15, p.y));
  }
  return c * 0.85;
}
"""),
        Scene("sunset", "Hoàng hôn trên biển", "Thiên nhiên", "Mặt trời lặn, mây vàng, sóng lấp lánh",
            0xFFFF8A40 to 0xFF3A1E50, setOf(Mood.ROMANTIC, Mood.HAPPY, Mood.NOSTALGIC), """
vec3 scene(vec2 uv, vec2 p) {
  float hz = -0.1; vec2 sun = vec2(0.1, -0.02 + 0.01 * sin(T * 0.05));
  float sd = length(p - sun);
  if (p.y > hz) {
    float sy = clamp((p.y - hz) * 1.6, 0.0, 1.0);
    vec3 sky = mix(vec3(1.0, 0.55, 0.25), vec3(0.25, 0.12, 0.35), sy);
    sky = mix(sky, vec3(0.06, 0.05, 0.15), sy * sy);
    sky += vec3(1.0, 0.7, 0.35) * exp(-sd * 5.0) * 0.6;
    sky = mix(sky, vec3(1.0, 0.9, 0.7), fall(0.07, 0.075, sd));
    float cl = fbm(vec2(p.x * 1.6 + T * 0.008, p.y * 7.0));
    vec3 cc = mix(vec3(0.35, 0.15, 0.25), vec3(1.0, 0.55, 0.35), exp(-sd * 2.0));
    return mix(sky, cc, smoothstep(0.5, 0.75, cl) * 0.75 * smoothstep(hz, hz + 0.08, p.y));
  }
  float depth = hz - p.y;
  vec3 sea = mix(vec3(0.5, 0.25, 0.2), vec3(0.08, 0.05, 0.12), clamp(depth * 2.2, 0.0, 1.0));
  float col = exp(-abs(p.x - sun.x) * (4.0 + 0.3 / (depth + 0.02)));
  float wv = smoothstep(0.5, 0.9, n2(vec2(p.x * 40.0 * (depth + 0.1), p.y * 200.0 + T * 2.0)));
  sea += vec3(1.0, 0.7, 0.4) * col * (0.35 + wv * 0.8) * (1.0 + BASS * 0.3);
  float shore = -0.38 + 0.02 * sin(p.x * 3.0 + T * 0.4);
  return mix(sea, vec3(0.25, 0.15, 0.12), fall(shore - 0.01, shore + 0.01, p.y));
}
"""),
        Scene("snow", "Tuyết rơi", "Thiên nhiên", "Đêm tuyết yên tĩnh, rừng thông dưới ánh trăng",
            0xFF101A30 to 0xFFDDE6F5, setOf(Mood.PEACEFUL, Mood.NOSTALGIC, Mood.DREAMY), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(0.10, 0.13, 0.22), vec3(0.02, 0.03, 0.08), uv.y);
  c += vec3(0.6, 0.7, 0.9) * 0.2 * exp(-length(p - vec2(-0.35, 0.3)) * 4.0);
  float y1 = -0.12 + (ridge(p.x * 2.0 + 3.0) - 0.5) * 0.25;
  c = mix(c, vec3(0.07, 0.09, 0.14), fall(y1 - 0.004, y1 + 0.004, p.y));
  float tx = p.x * 9.0; float tid = floor(tx); float tf = fract(tx) - 0.5; float th = h11(tid);
  float treeTop = -0.18 + th * 0.18; float wdt = (treeTop - p.y) * 0.45;
  float tree = step(abs(tf), wdt) * step(p.y, treeTop) * step(0.3, th);
  c = mix(c, vec3(0.02, 0.04, 0.05), tree);
  float ground = -0.34 + 0.02 * sin(p.x * 2.0);
  c = mix(c, vec3(0.55, 0.6, 0.7), fall(ground - 0.005, ground + 0.005, p.y) * (0.6 + 0.2 * n2(p * 30.0)));
  c += flakes(p, 7.0, 0.35, 0.10) * 0.55 + flakes(p + 3.0, 13.0, 0.6, 0.12) * 0.4 + flakes(p + 9.0, 4.0, 0.22, 0.08) * 0.8;
  return c;
}
"""),
        Scene("blossom", "Hoa anh đào", "Thiên nhiên", "Cánh hoa hồng bay trong nắng chiều",
            0xFFF2A6C0 to 0xFF6A4A80, setOf(Mood.ROMANTIC, Mood.HAPPY, Mood.DREAMY), """
float petal(vec2 p, float sc, float sp) {
  vec2 q = p * sc; q.y += T * sp; q.x += T * sp * 0.6 + sin(q.y * 0.7 + T * 0.4) * 0.4;
  vec2 id = floor(q); vec2 f = fract(q) - 0.5; float h = h21(id);
  float a = h * 6.28 + T * (0.5 + h);
  vec2 r = mat2(cos(a), -sin(a), sin(a), cos(a)) * (f - vec2(h - 0.5, fract(h * 7.0) - 0.5) * 0.5);
  return fall(0.06, 0.1, length(r * vec2(1.0, 2.0))) * step(0.45, h);
}
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(0.95, 0.72, 0.65), vec3(0.42, 0.32, 0.55), uv.y);
  c += vec3(1.0, 0.85, 0.7) * 0.3 * exp(-length(p - vec2(0.5, 0.2)) * 3.0);
  c += bokeh(p, 4.0, 0.01, vec3(1.0, 0.8, 0.85), vec3(1.0, 0.95, 0.8), 0.6) * 0.18;
  float br = smoothstep(0.25, 0.75, fbm(p * 3.0 + vec2(0.0, 1.0))) * smoothstep(0.1, 0.5, p.y) * smoothstep(-0.2, 0.6, -p.x);
  c = mix(c, vec3(0.98, 0.7, 0.8), br * 0.6);
  vec3 pc = vec3(1.0, 0.72, 0.82);
  c = mix(c, pc, petal(p, 6.0, 0.12) * 0.85);
  c = mix(c, pc * 1.05, petal(p + 4.0, 10.0, 0.2) * 0.7);
  return c * 0.8;
}
"""),
        Scene("fireflies", "Đom đóm trong rừng", "Thiên nhiên", "Rừng đêm, sương mờ và những đốm sáng lập lòe",
            0xFF0A1A14 to 0xFFD8FF7A, setOf(Mood.DREAMY, Mood.PEACEFUL, Mood.CHILL), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(0.03, 0.08, 0.07), vec3(0.01, 0.03, 0.06), uv.y);
  c += vec3(0.3, 0.5, 0.6) * 0.25 * exp(-length(p - vec2(0.2, 0.45)) * 2.0);
  for (int i = 0; i < 3; i++) {
    float fi = float(i); float x = p.x * (4.0 + fi * 3.0) + fi * 7.0; float id = floor(x); float h = h11(id + fi * 20.0);
    float trunk = step(abs(fract(x) - 0.5), 0.05 + 0.06 * h) * step(0.4, h);
    c = mix(c, vec3(0.008, 0.015, 0.012) * (1.0 + fi), trunk * (0.95 - fi * 0.2));
    c = mix(c, vec3(0.16, 0.26, 0.24), smoothstep(0.4, 0.9, fbm(vec2(p.x * 2.0 + T * 0.02 * (fi + 1.0), p.y * 3.0 + fi))) * 0.22);
  }
  float ground = -0.38 + 0.03 * n1(p.x * 3.0);
  c = mix(c, vec3(0.01, 0.025, 0.02), fall(ground - 0.01, ground + 0.01, p.y));
  for (int i = 0; i < 30; i++) {
    float fi = float(i); float h = h11(fi * 7.31 + 2.0);
    vec2 pos = vec2(sin(T * (0.07 + h * 0.05) + fi * 2.1) * 0.85, -0.38 + 0.65 * fract(h * 3.0) + sin(T * (0.13 + h * 0.07) + fi) * 0.1);
    float blink = 0.25 + 0.75 * pow(max(0.0, sin(T * (0.6 + h) + fi * 3.0)), 3.0);
    float d = length(p - pos);
    c += vec3(0.85, 1.0, 0.45) * (fall(0.0, 0.009, d) * 1.2 + exp(-d * 28.0) * 0.55) * blink * (1.0 + BASS * 0.5);
  }
  return c;
}
"""),
        // ---------------- Cinematic ----------------
        Scene("fireplace", "Lò sưởi ấm áp", "Điện ảnh", "Ngọn lửa cháy nhẹ, than hồng và ánh cam lan tỏa",
            0xFF2A1208 to 0xFFFF8A30, setOf(Mood.CHILL, Mood.ROMANTIC, Mood.NOSTALGIC, Mood.PEACEFUL), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = vec3(0.02, 0.012, 0.008) + vec3(0.05, 0.025, 0.015) * (1.0 - uv.y);
  float flick = 0.85 + 0.1 * sin(T * 7.3) * sin(T * 3.1 + 1.0) + 0.2 * BASS;
  c += vec3(1.0, 0.42, 0.12) * 0.45 * exp(-2.6 * length(p - vec2(0.0, -0.42))) * flick;
  vec2 q = p - vec2(0.0, -0.36);
  float n = fbm(vec2(q.x * 3.2, q.y * 2.0 - T * 1.5));
  float body = abs(q.x) * 1.7 + max(q.y, 0.0) * 1.15 - n * 0.62;
  float f = fall(0.0, 0.5, body) * smoothstep(-0.05, 0.03, q.y) * clamp(1.25 - q.y * 1.5, 0.0, 1.0);
  vec3 fc = mix(vec3(0.55, 0.07, 0.02), vec3(1.0, 0.5, 0.1), smoothstep(0.15, 0.55, f));
  fc = mix(fc, vec3(1.0, 0.88, 0.6), smoothstep(0.7, 1.0, f));
  c += fc * f * 1.35;
  float lg = abs(q.y + 0.03 - 0.03 * sin(q.x * 7.0));
  float logs = fall(0.035, 0.05, lg) * fall(0.42, 0.5, abs(q.x));
  c = mix(c, vec3(0.07, 0.035, 0.02) + vec3(1.0, 0.3, 0.06) * 0.5 * n * n, logs * 0.92);
  for (int i = 0; i < 16; i++) {
    float fi = float(i); float h = h11(fi * 3.7 + 1.0); float t = fract(T * (0.07 + 0.06 * h) + h);
    vec2 e = vec2((h - 0.5) * 0.6 + 0.06 * sin(T * 1.3 + fi), -0.36 + t * 1.0);
    c += vec3(1.0, 0.55, 0.18) * fall(0.003, 0.012, length(p - e)) * (1.0 - t) * 1.6;
  }
  float frame = clamp(smoothstep(0.62, 0.66, abs(p.x)) + smoothstep(0.30, 0.34, p.y), 0.0, 1.0);
  return c * (1.0 - 0.6 * frame);
}
"""),
        Scene("cozy", "Căn phòng ấm", "Điện ảnh", "Đèn vàng, rèm khẽ lay, mưa đêm ngoài cửa sổ",
            0xFF2E1A10 to 0xFFFFB060, setOf(Mood.CHILL, Mood.PEACEFUL, Mood.NOSTALGIC, Mood.SAD), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 wall = mix(vec3(0.10, 0.06, 0.04), vec3(0.05, 0.03, 0.025), uv.y);
  vec2 lamp = vec2(0.52, 0.02);
  wall += vec3(1.0, 0.62, 0.3) * 0.55 * exp(-length(p - lamp) * 2.8) * (0.95 + 0.05 * sin(T * 2.0));
  vec2 wc = vec2(-0.3, 0.1); vec2 wd = abs(p - wc) - vec2(0.26, 0.24);
  float inWin = fall(0.0, 0.004, max(wd.x, wd.y));
  vec3 outside = mix(vec3(0.02, 0.03, 0.08), vec3(0.05, 0.06, 0.14), uv.y) + bokeh(p, 9.0, 0.01, vec3(1.0, 0.7, 0.35), A, 0.6) * 0.5;
  float rid = floor(p.x * 120.0); float rf = fract(p.y * 2.0 + T * 1.8 + h11(rid) * 5.0);
  outside += vec3(0.5, 0.6, 0.8) * step(0.9, h11(rid)) * fall(0.0, 0.12, rf) * 0.35;
  float mull = clamp(fall(0.004, 0.008, abs(p.x - wc.x)) + fall(0.004, 0.008, abs(p.y - wc.y)), 0.0, 1.0);
  outside = mix(outside, vec3(0.05, 0.03, 0.02), mull);
  vec3 c = mix(wall, outside, inWin);
  float sway = 0.012 * sin(T * 0.5);
  float cur = (band(-0.66 + sway, -0.5 + sway, p.x) + band(-0.1 - sway, 0.06 - sway, p.x)) * step(-0.32, p.y);
  float folds = 0.6 + 0.4 * sin(p.x * 90.0 + sin(p.y * 3.0 + T * 0.6) * 1.5);
  vec3 cloth = vec3(0.35, 0.12, 0.08) * folds * (0.5 + 0.8 * exp(-length(p - lamp) * 1.5));
  c = mix(c, cloth, clamp(cur, 0.0, 1.0));
  float floorM = fall(-0.33, -0.32, p.y);
  c = mix(c, vec3(0.08, 0.045, 0.03) + vec3(1.0, 0.6, 0.3) * 0.15 * exp(-abs(p.x - lamp.x) * 3.0), floorM);
  for (int i = 0; i < 12; i++) {
    float fi = float(i); float h = h11(fi * 5.1 + 3.0);
    vec2 m = lamp + vec2(sin(T * 0.1 + fi) * 0.25, fract(h + T * 0.01) * 0.5 - 0.25);
    c += vec3(1.0, 0.8, 0.5) * fall(0.0, 0.006, length(p - m)) * 0.6;
  }
  return c;
}
"""),
        Scene("lounge", "Phòng nghe vinyl", "Điện ảnh", "Ánh đèn hổ phách, những đốm sáng trôi chậm kiểu analog",
            0xFF2A160C to 0xFFFFB45A, setOf(Mood.CHILL, Mood.ROMANTIC, Mood.NOSTALGIC), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(0.06, 0.03, 0.02), vec3(0.02, 0.012, 0.012), uv.y);
  c += bokeh(p, 2.2, 0.01, vec3(1.0, 0.6, 0.25), vec3(1.0, 0.4, 0.2), 0.5) * 0.5 * (1.0 + BASS * 0.5);
  c += bokeh(p + 5.0, 3.5, -0.015, vec3(1.0, 0.75, 0.45), A, 0.55) * 0.35;
  c += bokeh(p + 9.0, 6.0, 0.02, A, vec3(1.0, 0.8, 0.5), 0.65) * 0.2;
  float ray = pow(max(0.0, 1.0 - abs(p.x + 0.3 - p.y * 0.6) * 2.5), 3.0) * smoothstep(-0.5, 0.5, p.y);
  return c + vec3(1.0, 0.75, 0.45) * ray * 0.12 * (0.8 + 0.2 * sin(T * 0.3));
}
"""),
        Scene("neon", "Phố neon về đêm", "Điện ảnh", "Thành phố mưa, cửa sổ neon và sương tím",
            0xFF2A0A3A to 0xFF35E0FF, setOf(Mood.ENERGETIC, Mood.DARK), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(0.25, 0.05, 0.25), vec3(0.02, 0.02, 0.07), clamp(p.y * 1.3 + 0.4, 0.0, 1.0));
  c += B * 0.15 * exp(-abs(p.y + 0.1) * 4.0);
  for (int L = 0; L < 3; L++) {
    float fl = float(L); float sc = 14.0 - fl * 4.0; float x = p.x * sc + fl * 17.0 + T * 0.01 * (fl + 1.0);
    float id = floor(x); float h = h11(id + fl * 50.0);
    float top = 0.22 - fl * 0.14 + h * 0.3;
    if (p.y < top) {
      vec3 bc = mix(vec3(0.03, 0.02, 0.06), vec3(0.008, 0.008, 0.015), fl / 2.0);
      vec2 wq = vec2(fract(x) * (5.0 + fl * 3.0), p.y * sc * (4.0 + fl * 4.0)); vec2 wid = floor(wq) + id * 7.0;
      float lit = step(0.72, h21(wid)); float win = step(0.35, fract(wq.x)) * step(0.4, fract(wq.y));
      vec3 wcol = mix(A, mix(vec3(0.2, 0.9, 1.0), vec3(1.0, 0.3, 0.7), h21(wid + 3.0)), 0.6);
      c = bc + wcol * lit * win * (0.55 + 0.45 * sin(T * 0.5 + h21(wid) * 30.0)) * 1.0 * (0.6 + fl * 0.2) * (1.0 + LVL * 0.5);
    }
    if (L < 2) c = mix(c, vec3(0.2, 0.08, 0.25), 0.2);
  }
  c += A * 0.12 * exp(-abs(p.y + 0.45) * 10.0);
  vec2 rq = vec2(p.x * 90.0, p.y * 3.0 + T * 2.5); float rid = floor(rq.x); float rf = fract(rq.y + h11(rid) * 7.0);
  c += vec3(0.6, 0.7, 0.9) * step(0.93, h11(rid)) * smoothstep(0.0, 0.1, rf) * fall(0.1, 0.35, rf) * 0.25;
  return c;
}
"""),
        Scene("japan", "Đêm Nhật Bản", "Điện ảnh", "Trăng tròn, núi xa và đèn lồng đỏ",
            0xFF140E24 to 0xFFFF5A3A, setOf(Mood.NOSTALGIC, Mood.PEACEFUL, Mood.DREAMY), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(0.12, 0.06, 0.14), vec3(0.02, 0.02, 0.06), uv.y);
  vec2 moon = vec2(0.3, 0.22); float md = length(p - moon);
  c += vec3(1.0, 0.95, 0.85) * fall(0.12, 0.125, md) + vec3(1.0, 0.8, 0.6) * 0.18 * exp(-md * 4.0);
  c += stars(p, 60.0, 0.95) * 0.5;
  float y1 = -0.02 + (ridge(p.x * 1.3 + 2.0) - 0.5) * 0.35;
  c = mix(c, vec3(0.08, 0.05, 0.12), fall(y1 - 0.004, y1 + 0.004, p.y));
  float y2 = -0.2 + (ridge(p.x * 2.5 + 9.0) - 0.5) * 0.15;
  c = mix(c, vec3(0.03, 0.02, 0.05), fall(y2 - 0.004, y2 + 0.004, p.y));
  for (int i = 0; i < 7; i++) {
    float fi = float(i); vec2 lp = vec2(-0.75 + fi * 0.25, -0.28 + 0.03 * sin(fi * 1.7) + 0.006 * sin(T + fi));
    float d = length((p - lp) * vec2(1.0, 0.8));
    c += vec3(1.0, 0.35, 0.15) * (fall(0.018, 0.022, d) * 1.2 + exp(-d * 18.0) * 0.4) * (0.9 + 0.1 * sin(T * 3.0 + fi));
  }
  return c;
}
"""),
        Scene("cinema", "Rạp chiếu tối", "Điện ảnh", "Chùm sáng máy chiếu xuyên qua bụi trong phòng tối",
            0xFF050508 to 0xFFB0B8D0, setOf(Mood.DARK, Mood.MELANCHOLIC), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = vec3(0.012, 0.01, 0.016);
  vec2 scr = vec2(0.0, 0.18);
  vec2 sd = abs(p - scr) - vec2(0.62, 0.22);
  float screen = fall(0.0, 0.01, max(sd.x, sd.y));
  float img = 0.55 + 0.25 * fbm(p * 3.0 + vec2(T * 0.05, 0.0));
  vec3 sc = mix(A, B, 0.5 + 0.5 * sin(T * 0.1)) * img;
  c += sc * screen * 0.3;
  c += sc * 0.15 * exp(-max(max(sd.x, sd.y), 0.0) * 6.0);
  vec2 src = vec2(0.15, -0.55);
  vec2 d = p - src; vec2 to = scr - src;
  float along = dot(d, normalize(to)) / length(to);
  float across = abs(d.x * to.y - d.y * to.x) / length(to);
  float beam = fall(0.0, 0.03 + along * 0.22, across) * smoothstep(0.0, 0.1, along) * fall(0.9, 1.0, along);
  float dust = fbm(vec2(across * 30.0, along * 6.0 - T * 0.05));
  c += vec3(0.75, 0.8, 0.95) * beam * (0.06 + 0.12 * dust);
  for (int r = 0; r < 3; r++) {
    float fr = float(r); float y = -0.36 - fr * 0.07;
    float seats = 0.012 * (1.0 - abs(fract(p.x * (9.0 - fr * 1.5)) - 0.5) * 2.0);
    c = mix(c, vec3(0.005, 0.004, 0.008), fall(y + seats - 0.004, y + seats + 0.004, p.y) * step(y - 0.1, p.y));
  }
  return c;
}
"""),
        // ---------------- Fantasy ----------------
        Scene("galaxy", "Dải ngân hà", "Kỳ ảo", "Bầu trời đầy sao và dải bụi vũ trụ",
            0xFF060818 to 0xFF8A7CFF, setOf(Mood.DREAMY, Mood.PEACEFUL, Mood.DARK), """
vec3 scene(vec2 uv, vec2 p) {
  float a = T * 0.004; vec2 q = mat2(cos(a), -sin(a), sin(a), cos(a)) * p;
  vec3 c = vec3(0.008, 0.01, 0.03);
  float d = (q.y - q.x * 0.35) * 2.6; float bnd = exp(-d * d);
  float n = fbm(q * 2.2 + vec2(T * 0.01, 0.0)); float m = fbm(q * 4.5 - vec2(0.0, T * 0.008));
  c += mix(B, A, m) * bnd * n * 1.3 * (1.0 + LVL * 0.3);
  c += vec3(1.0, 0.85, 0.7) * exp(-length(q - vec2(0.1, 0.03)) * 3.5) * 0.35;
  c += vec3(0.6, 0.5, 0.9) * bnd * 0.12;
  c *= 1.0 - smoothstep(0.5, 0.8, fbm(q * 6.0 + 2.0)) * bnd * 0.6;
  c += stars(q, 40.0, 0.86) + stars(q + 3.0, 90.0, 0.88) * 0.8 + stars(q + 7.0, 160.0, 0.9) * 0.6;
  return c;
}
"""),
        Scene("nebula", "Tinh vân", "Kỳ ảo", "Những đám mây vũ trụ cuộn chậm theo màu bìa album",
            0xFF1A0630 to 0xFFFF6AD0, setOf(Mood.DREAMY, Mood.ENERGETIC, Mood.DARK), """
vec3 scene(vec2 uv, vec2 p) {
  vec2 q = p * 1.4; float t = T * 0.03;
  vec2 w = vec2(fbm(q + vec2(0.0, t)), fbm(q + vec2(5.2, 1.3) - t));
  float n = fbm(q + 2.5 * w + vec2(t * 0.5));
  vec3 c = mix(vec3(0.01, 0.0, 0.03), B * 0.7, smoothstep(0.25, 0.75, n));
  c = mix(c, A, smoothstep(0.55, 0.95, n * w.x * 1.6));
  c += vec3(1.0, 0.85, 0.95) * pow(max(n - 0.6, 0.0) * 2.5, 3.0) * (0.6 + BASS * 0.6);
  return (c + stars(p, 80.0, 0.9) * 0.8) * 0.9;
}
"""),
        Scene("aurora", "Cực quang", "Kỳ ảo", "Dải sáng xanh tím uốn lượn trên núi tuyết",
            0xFF04121A to 0xFF4AFFB0, setOf(Mood.DREAMY, Mood.PEACEFUL, Mood.HAPPY), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(0.0, 0.02, 0.05), vec3(0.01, 0.03, 0.08), uv.y) + stars(p, 70.0, 0.9) * 0.8;
  for (int i = 0; i < 3; i++) {
    float fi = float(i);
    float y0 = 0.02 + fi * 0.09 + 0.08 * sin(p.x * 1.6 + T * 0.15 + fi * 2.0) + 0.05 * n1(p.x * 3.0 + T * 0.2 + fi * 7.0);
    float d = p.y - y0;
    float cur = smoothstep(-0.01, 0.01, d) * exp(-max(d, 0.0) * 6.0);
    float rays = 0.5 + 0.5 * n1(p.x * 25.0 + T * 0.3 + fi * 13.0);
    vec3 col = mix(mix(vec3(0.1, 1.0, 0.6), vec3(0.6, 0.3, 1.0), fi / 2.0), A, 0.2);
    c += col * cur * rays * 0.45 * (1.0 + LVL * 0.4);
  }
  float y = -0.25 + (ridge(p.x * 3.0) - 0.5) * 0.22;
  c = mix(c, vec3(0.05, 0.07, 0.1), fall(y - 0.004, y + 0.004, p.y));
  return c;
}
"""),
        Scene("clouds", "Mây mộng mơ", "Kỳ ảo", "Biển mây pastel trôi trong nắng sớm",
            0xFFB8C8F0 to 0xFFFFD0E0, setOf(Mood.DREAMY, Mood.HAPPY, Mood.PEACEFUL, Mood.ROMANTIC), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(1.0, 0.72, 0.68), vec3(0.32, 0.38, 0.75), smoothstep(-0.5, 0.5, p.y));
  c += vec3(1.0, 0.9, 0.7) * 0.45 * exp(-length(p - vec2(-0.45, 0.12)) * 2.8);
  for (int i = 0; i < 3; i++) {
    float fi = float(i);
    vec2 cq = vec2(p.x * (1.1 + fi * 0.5) + T * 0.01 * (fi + 1.0) + fi * 5.0, p.y * (2.4 + fi) + fi * 2.0);
    float n = fbm(cq);
    float m = smoothstep(0.48, 0.66, n) * fall(0.05 - fi * 0.2, 0.45 - fi * 0.2, p.y);
    float shade = smoothstep(0.48, 0.8, fbm(cq + vec2(0.0, 0.15)));
    vec3 cc = mix(vec3(0.62, 0.55, 0.72), vec3(1.0, 0.96, 0.96), shade);
    c = mix(c, mix(cc, A * 0.5 + 0.5, 0.15), m * 0.92);
  }
  return c * 0.82;
}
"""),
        Scene("fluid", "Dòng màu trừu tượng", "Kỳ ảo", "Dải màu và ánh sáng uốn theo nhạc",
            0xFF140A2A to 0xFF7A5CFF, setOf(Mood.ENERGETIC, Mood.DREAMY, Mood.HAPPY), """
vec3 scene(vec2 uv, vec2 p) {
  float t = T * 0.08 * (1.0 + LVL * 0.6); vec2 q = p * 1.8;
  vec2 w1 = vec2(fbm(q + vec2(t, 0.0)), fbm(q + vec2(3.1, -t)));
  vec2 w2 = vec2(fbm(q + 3.0 * w1 + vec2(1.7, 9.2) + t * 0.5), fbm(q + 3.0 * w1 + vec2(8.3, 2.8) - t * 0.4));
  float n = fbm(q + 3.5 * w2);
  vec3 c = mix(vec3(0.02, 0.01, 0.05), A, smoothstep(0.3, 0.8, n));
  c = mix(c, B, smoothstep(0.4, 0.9, w2.x) * 0.7);
  c = mix(c, vec3(0.95, 0.85, 1.0), pow(smoothstep(0.65, 1.0, n), 3.0) * (0.5 + BASS));
  return c * 0.85;
}
"""),
        Scene("tunnel", "Đường hầm neon", "Năng lượng", "Đường hầm ánh sáng lao về phía trước, tia laser theo nhịp",
            0xFF0A0420 to 0xFF00E5FF, setOf(Mood.ENERGETIC), """
vec3 scene(vec2 uv, vec2 p) {
  float r = length(p); float a = atan(p.y, p.x);
  float z = 0.35 / max(r, 0.02) + T * (0.6 + LVL * 0.8);
  float rings = pow(abs(sin(z * 3.14159)), 18.0);
  float spokes = pow(abs(sin(a * 6.0 + z * 0.2)), 40.0);
  vec3 c1 = mix(A, vec3(0.0, 0.9, 1.0), 0.4); vec3 c2 = mix(B, vec3(1.0, 0.2, 0.8), 0.5);
  vec3 c = vec3(0.01, 0.005, 0.03);
  float fade = smoothstep(0.02, 0.5, r);
  c += mix(c1, c2, 0.5 + 0.5 * sin(z * 0.5)) * rings * fade * (0.7 + BASS * 0.8);
  c += c2 * spokes * fade * 0.35;
  c += vec3(1.0) * exp(-r * 14.0) * 0.5;
  for (int i = 0; i < 4; i++) {
    float fi = float(i); float la = T * (0.3 + fi * 0.13) + fi * 1.7;
    vec2 dir = vec2(cos(la), sin(la));
    float d = abs(p.x * dir.y - p.y * dir.x);
    c += mix(c1, c2, fi / 3.0) * fall(0.0, 0.006, d) * (0.4 + BASS) * 0.5;
  }
  return c;
}
"""),
        Scene("stage", "Sân khấu hòa nhạc", "Năng lượng", "Đèn sân khấu quét qua làn khói, đám đông phía dưới",
            0xFF120818 to 0xFFFF4FA0, setOf(Mood.ENERGETIC, Mood.HAPPY), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(0.02, 0.01, 0.04), vec3(0.06, 0.02, 0.08), uv.y);
  float haze = fbm(vec2(p.x * 2.0 + T * 0.05, p.y * 2.0 - T * 0.03));
  for (int i = 0; i < 6; i++) {
    float fi = float(i);
    vec2 src = vec2(-0.75 + fi * 0.3, 0.55);
    float ang = sin(T * (0.35 + fi * 0.07) + fi * 2.0) * 0.6;
    vec2 dir = vec2(sin(ang), -cos(ang));
    vec2 d = p - src;
    float along = dot(d, dir);
    float across = abs(d.x * dir.y - d.y * dir.x);
    float beam = fall(0.0, 0.02 + along * 0.12, across) * step(0.0, along);
    vec3 col = mod(fi, 2.0) < 1.0 ? mix(A, vec3(1.0, 0.3, 0.7), 0.4) : mix(B, vec3(0.3, 0.6, 1.0), 0.4);
    c += col * beam * (0.25 + 0.5 * haze) * (0.7 + BASS * 0.9);
    c += col * fall(0.0, 0.03, length(p - src)) * 1.5;
  }
  float crowd = -0.36 + 0.035 * n1(p.x * 18.0) + 0.02 * sin(p.x * 40.0 + T * 2.0) * BASS;
  c = mix(c, vec3(0.008, 0.005, 0.012), fall(crowd - 0.005, crowd + 0.005, p.y));
  return c;
}
"""),
        Scene("hall", "Nhà hát giao hưởng", "Điện ảnh", "Mái vòm ấm, ánh đèn vàng và những hạt bụi vàng lơ lửng",
            0xFF1A1006 to 0xFFE8C070, setOf(Mood.PEACEFUL, Mood.DREAMY, Mood.NOSTALGIC), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(0.07, 0.04, 0.02), vec3(0.02, 0.012, 0.008), uv.y);
  float x = p.x * 4.0; float cell = fract(x) - 0.5;
  float arch = 0.18 + sqrt(max(0.0, 0.25 - cell * cell)) * 0.35;
  float col = fall(0.06, 0.08, abs(cell)) * 0.0 + step(0.42, abs(cell));
  float inArch = step(p.y, arch) * step(-0.3, p.y);
  c = mix(c, vec3(0.14, 0.08, 0.035), inArch * (1.0 - col) * 0.6);
  c = mix(c, vec3(0.03, 0.018, 0.01), col * step(-0.3, p.y) * step(p.y, 0.5));
  c += vec3(1.0, 0.75, 0.4) * 0.35 * exp(-length(p - vec2(0.0, -0.1)) * 2.4);
  float stagey = -0.3;
  c = mix(c, vec3(0.1, 0.055, 0.025) + vec3(1.0, 0.7, 0.35) * 0.12 * exp(-abs(p.x) * 2.0), fall(stagey - 0.005, stagey + 0.005, p.y));
  for (int i = 0; i < 26; i++) {
    float fi = float(i); float h = h11(fi * 4.13 + 1.0);
    vec2 m = vec2((h - 0.5) * 1.8 + sin(T * 0.07 + fi) * 0.05, fract(h * 7.0 + T * (0.006 + h * 0.008)) * 1.0 - 0.5);
    c += vec3(1.0, 0.82, 0.45) * (fall(0.0, 0.005, length(p - m)) + exp(-length(p - m) * 60.0) * 0.4) * (0.6 + 0.4 * sin(T + fi));
  }
  return c;
}
"""),
        Scene("highway", "Xa lộ hoàng hôn", "Hoài cổ", "Con đường lưới neon chạy về mặt trời retro",
            0xFF2A0A40 to 0xFFFF8A3A, setOf(Mood.NOSTALGIC, Mood.HAPPY, Mood.ENERGETIC), """
vec3 scene(vec2 uv, vec2 p) {
  float hz = -0.05;
  if (p.y > hz) {
    vec3 sky = mix(vec3(0.95, 0.35, 0.45), vec3(0.12, 0.04, 0.22), smoothstep(hz, 0.5, p.y));
    vec2 sc = vec2(0.0, 0.12); float sd = length(p - sc);
    float stripes = step(sc.y - 0.02, p.y) + step(0.35 + (sc.y - p.y) * 2.5, fract(p.y * 34.0));
    vec3 sun = mix(vec3(1.0, 0.85, 0.3), vec3(1.0, 0.3, 0.5), smoothstep(-0.1, 0.3, p.y - sc.y + 0.2));
    sky = mix(sky, sun, fall(0.2, 0.205, sd) * clamp(stripes, 0.0, 1.0));
    sky += vec3(1.0, 0.4, 0.5) * 0.2 * exp(-sd * 3.0);
    sky += stars(p, 60.0, 0.94) * 0.4 * smoothstep(0.2, 0.5, p.y);
    float m = hz + (ridge(p.x * 2.5 + 4.0) - 0.3) * 0.22;
    return mix(sky, vec3(0.12, 0.03, 0.2), fall(m - 0.003, m + 0.003, p.y));
  }
  float depth = hz - p.y;
  float z = 0.25 / (depth + 0.01);
  float gx = abs(fract(p.x * z * 1.2) - 0.5);
  float gz = abs(fract(z * 2.5 + T * 1.2) - 0.5);
  float grid = fall(0.0, 0.04 * z * 0.3 + 0.02, min(gx, gz) / max(z * 0.15, 0.3));
  vec3 c = vec3(0.06, 0.01, 0.1);
  c += mix(vec3(1.0, 0.2, 0.8), A, 0.3) * grid * smoothstep(0.0, 0.25, depth) * (0.8 + BASS * 0.6);
  c += vec3(1.0, 0.35, 0.5) * 0.25 * exp(-depth * 8.0);
  return c;
}
"""),
        Scene("smoke", "Lounge khói jazz", "Điện ảnh", "Khói thuốc trôi chậm, biển hiệu neon phản chiếu trên quầy",
            0xFF120A10 to 0xFFFF6A80, setOf(Mood.CHILL, Mood.ROMANTIC, Mood.NOSTALGIC, Mood.DARK), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(0.05, 0.025, 0.03), vec3(0.015, 0.01, 0.015), uv.y);
  vec2 sign = vec2(0.35, 0.22);
  vec2 sd = abs(p - sign) - vec2(0.16, 0.035);
  float box = length(max(sd, 0.0)) + min(max(sd.x, sd.y), 0.0) - 0.02;
  float tube = fall(0.003, 0.01, abs(box)) + fall(0.003, 0.009, length(p - sign - vec2(-0.08, 0.0)) - 0.02) + fall(0.003, 0.009, abs(p.y - sign.y) + max(abs(p.x - sign.x - 0.05) - 0.07, 0.0));
  vec3 neon = mix(A, vec3(1.0, 0.35, 0.5), 0.5);
  c += neon * tube * 1.4 + neon * 0.35 * exp(-length(p - sign) * 3.5);
  vec2 lamp = vec2(-0.45, 0.3);
  c += vec3(1.0, 0.7, 0.35) * 0.55 * exp(-length(p - lamp) * 3.0);
  float bar = -0.22;
  float refl = fall(bar - 0.004, bar + 0.004, p.y);
  vec2 rp = vec2(p.x, 2.0 * bar - p.y);
  vec3 r = neon * 0.18 * exp(-length(rp - sign) * 5.0) + vec3(1.0, 0.7, 0.35) * 0.1 * exp(-length(rp - lamp) * 4.0);
  c = mix(c, vec3(0.04, 0.02, 0.015) + r * (0.6 + 0.4 * n2(vec2(p.x * 30.0, p.y * 4.0))), refl);
  vec2 q = p * 1.6 + vec2(T * 0.02, -T * 0.035);
  float s = fbm(q + vec2(fbm(q + T * 0.01), 0.0));
  c += mix(vec3(0.55, 0.5, 0.55), neon * 0.6, 0.25) * smoothstep(0.38, 0.85, s) * 0.8 * smoothstep(-0.25, 0.35, p.y) * (0.5 + 0.5 * exp(-length(p - lamp) * 1.5) + 0.4 * exp(-length(p - sign) * 2.0));
  return c;
}
"""),
        Scene("underwater", "Dưới lòng đại dương", "Thiên nhiên", "Tia nắng xuyên mặt nước, gợn sáng và bọt khí",
            0xFF03202E to 0xFF5AE0FF, setOf(Mood.PEACEFUL, Mood.DREAMY, Mood.CHILL), """
vec3 scene(vec2 uv, vec2 p) {
  vec3 c = mix(vec3(0.0, 0.05, 0.09), vec3(0.02, 0.25, 0.38), uv.y);
  vec2 q = p * 6.0;
  float cau = 0.0;
  for (int i = 0; i < 3; i++) {
    float fi = float(i);
    q += vec2(sin(q.y * 0.9 + T * 0.6 + fi), cos(q.x * 0.8 - T * 0.5 + fi)) * 0.35;
    cau += pow(abs(sin(q.x) * sin(q.y)), 2.0);
  }
  c += vec3(0.4, 0.85, 1.0) * cau * 0.06 * smoothstep(-0.3, 0.5, p.y);
  for (int i = 0; i < 5; i++) {
    float fi = float(i); float x0 = -0.7 + fi * 0.35 + 0.05 * sin(T * 0.2 + fi);
    float ray = fall(0.0, 0.05 + (0.5 - p.y) * 0.08, abs(p.x - x0 - (0.5 - p.y) * 0.2));
    c += vec3(0.5, 0.9, 1.0) * ray * 0.08 * (0.6 + 0.4 * sin(T * 0.4 + fi * 2.0));
  }
  for (int i = 0; i < 18; i++) {
    float fi = float(i); float h = h11(fi * 6.7 + 3.0);
    vec2 b = vec2((h - 0.5) * 1.8 + sin(T * 0.8 + fi) * 0.02, fract(h * 5.0 + T * (0.03 + h * 0.04)) * 1.1 - 0.55);
    float d = length(p - b); float r = 0.006 + h * 0.008;
    c += vec3(0.7, 0.95, 1.0) * (fall(r * 0.6, r, d) - fall(0.0, r * 0.6, d) * 0.6) * 0.6;
  }
  float floorY = -0.4 + 0.04 * n1(p.x * 4.0);
  c = mix(c, vec3(0.01, 0.04, 0.05), fall(floorY - 0.01, floorY + 0.01, p.y));
  return c * (0.8 + LVL * 0.3);
}
"""),
        Scene("oled", "Đen tuyền OLED", "Tối giản", "Nền đen tuyệt đối, chỉ còn nội dung bài hát",
            0xFF000000 to 0xFF101010, setOf(Mood.DARK), """
vec3 scene(vec2 uv, vec2 p) { return vec3(0.0); }
"""),
    )

    fun byId(id: String) = ALL.firstOrNull { it.id == id }
    val groups get() = ALL.map { it.group }.distinct()
}
