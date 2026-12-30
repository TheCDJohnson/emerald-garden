// The 2.5D picture of the Sonic games. The core gives every picture as three layers: the background, the level and the sprites
// (genesis/smooth.c). Here they stand behind each other. The game knows nothing of this, and everything the player can touch
// stays at its exact place on the screen:
//  - The front of the level is where it always was. Its edges go back into the picture, towards a point above the middle, so a
//    platform shows its top or its underside. That needs no knowledge of the level, only of which pixels are not see-through.
//  - The background is behind all of it, and may be out of focus.
//  - Sprites and the level throw soft shadows on what is behind them.
//  - Rings give light to the things around them.
// The numbers in the corner are drawn last, and nothing touches them.
#include "stage.h"
#include <GLES3/gl3.h>
#include <stdio.h>
#include <string.h>

#define ADVANCE_H 160 // lines of a Sonic Advance game
#define MOST_LINES (5 * STAGE_H) // of the picture before it goes to the window's size

#ifdef EG_DESKTOP
#define VERSION "#version 330 core\n"
#else
#define VERSION "#version 300 es\n"
#endif

static const char *VERTEX = VERSION
    "out highp vec2 uv;\n"
    "void main() { uv = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.0; gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0); }\n";

#define HEAD VERSION "precision highp float;\nin vec2 uv;\nout vec4 color;\n"

// A blur in one direction. way is the step between two samples, in parts of the picture.
static const char *BLUR = HEAD
    "uniform sampler2D from; uniform vec2 way; uniform float swap;\n"
    "void main() {\n"
    "  vec4 sum = vec4(0.0); float all = 0.0;\n"
    "  for (int i = -6; i <= 6; i++) { float k = float(i) / 3.0, w = exp(-k * k * 0.5); sum += texture(from, clamp(uv + way * float(i), 0.002, 0.998)) * w; all += w; }\n"
    "  sum /= all; color = swap > 0.5 ? vec4(sum.bgr, 1.0) : sum;\n"
    "}\n";

// What is not see-through: the level in r, the sprites in g. One that hides in a wall must not give itself away by its shadow.
static const char *MASK = HEAD
    "uniform sampler2D front, sprites;\n"
    "void main() { float s = texture(sprites, uv).a, f = texture(front, uv).a; color = vec4(step(0.4, f), s > 0.4 && !(f > 0.9 && s < 0.9) ? 1.0 : 0.0, 0.0, 1.0); }\n";

// What gives light: the yellow of the rings, which the core marks (LAYER_RING in genesis/smooth.h).
// The Sonic Advance games have bright skies, on which that light is a white fog, and it would flicker as their rings turn. There
// every pixel of a ring counts the same (calm), and STAGE only puts a little gold around it.
static const char *GLOW = HEAD
    "uniform sampler2D front, sprites; uniform float calm;\n"
    "vec3 lit(vec4 c) {\n"
    "  vec3 v = c.bgr; float most = max(v.r, max(v.g, v.b)), least = min(v.r, min(v.g, v.b));\n"
    "  return v * smoothstep(0.5, 0.62, dot(v, vec3(0.35, 0.5, 0.15))) * smoothstep(0.55, 0.8, most - least) * smoothstep(0.86, 0.98, v.r / max(v.g, 0.01));\n"
    "}\n"
    "void main() {\n"
    "  vec2 s = vec2(textureSize(sprites, 0)); vec3 sum = vec3(0.0);\n"
    "  for (int i = 0; i < 4; i++) {\n"
    "    ivec2 at = ivec2(uv * s - 0.5) + ivec2(i & 1, i >> 1);\n"
    "    vec4 a = texelFetch(sprites, at, 0), b = texelFetch(front, at, 0);\n"
    "    bool ring = abs(a.a * 255.0 - 140.0) < 2.0 && b.a <= 0.9 || abs(a.a * 255.0 - 243.0) < 2.0;\n"
    "    if (ring) sum += calm > 0.5 ? vec3(1.0, 0.72, 0.16) : lit(a) * smoothstep(0.75, 0.9, a.g / max(a.b, 0.01));\n"
    "  }\n"
    "  color = vec4(sum * 0.25, 1.0);\n"
    "}\n";

static const char *STAGE = HEAD
    "uniform sampler2D back, soft_back, front, sprites, edge, wide, glow;\n"
    "uniform float calm;\n"
    "uniform vec4 look;\n" // blur, depth, shadows, light
    "vec2 size;\n"
    "vec4 level(vec2 p) { return any(lessThan(p, vec2(0.0))) || any(greaterThanEqual(p, size)) ? vec4(0.0) : texelFetch(front, ivec2(p), 0); }\n"
    "void main() {\n"
    "  size = vec2(textureSize(front, 0));\n"
    "  vec2 p = uv * size, one = 1.0 / size, far = one * size.y / 224.0;\n"
    "  vec4 s = texelFetch(sprites, ivec2(p), 0), f = texelFetch(front, ivec2(p), 0);\n"
    "  if (s.a > 0.1 && s.a < 0.4) { color = vec4(s.bgr, 1.0); return; }\n"
    "  bool figure = s.a > 0.4 && !(f.a > 0.9 && s.a < 0.9);\n"
    "  vec3 c; float shade = 1.0;\n"
    "  vec2 e = vec2(texture(edge, uv + vec2(one.x, 0.0)).r - texture(edge, uv - vec2(one.x, 0.0)).r,\n"
    "                texture(edge, uv + vec2(0.0, one.y)).r - texture(edge, uv - vec2(0.0, one.y)).r);\n"
    // The light comes from the upper left. In the level's middle there are no edges, so nothing changes there.
    "  float relief = clamp(dot(e, vec2(0.5, 0.9)) * 2.2, -0.28, 0.32) * look.w;\n"
    "  float under = texture(edge, uv - vec2(3.0, 4.0) * far).g;\n"
    "  if (figure) c = s.bgr;\n"
    "  else if (f.a > 0.4) { c = f.bgr * (1.0 + relief); shade -= 0.5 * under * look.z; }\n"
    "  else {\n"
    // Less to the sides than up and down, or a thin pillar would turn into a wall.
    "    vec2 eye = vec2(0.5, 0.3) * size, way = (p - eye) * vec2(0.5, 1.0); float hit = 0.0;\n"
    "    if (look.y > 0.0) for (int i = 1; i <= 24; i++) {\n"
    "      float t = float(i) / 24.0; vec2 q = p + way * t * look.y;\n"
    "      float a = level(q).a;\n"
    "      if (a > 0.47 && (a < 0.9 || a > 0.97) || a > 0.4 && t < 0.2) {\n"
    // A little inside, because the outermost pixels are mostly a dark outline.
    "        vec4 in3 = level(q + normalize(way) * 3.0), in1 = level(q + normalize(way) * 1.5), at = level(q);\n"
    "        c = in3.a > 0.4 ? in3.bgr : in1.a > 0.4 ? in1.bgr : at.bgr;\n"
    // Tops catch the light, undersides and walls do not. Further back it is darker.
    "        float top = clamp(way.y / (abs(way.x) + abs(way.y) + 1.0), -1.0, 1.0);\n"
    "        c *= mix(0.6, 0.82, top * 0.5 + 0.5) * (1.0 - 0.45 * t); hit = 1.0;\n"
    "        shade -= 0.45 * under * look.z; break;\n"
    "      }\n"
    "    }\n"
    "    if (hit < 0.5) {\n"
    "      c = look.x > 0.0 ? texture(soft_back, uv).rgb : texelFetch(back, ivec2(p), 0).bgr;\n"
    "      vec2 thrown = texture(wide, uv - vec2(7.0, 9.0) * far).rg;\n"
    "      shade -= look.z * min(0.55, 0.45 * thrown.r + 0.3 * thrown.g);\n"
    "    }\n"
    "  }\n"
    "  c *= shade;\n"
    "  vec3 g = texture(glow, uv).rgb * look.w;\n"
    "  c = calm > 0.5 ? c + (1.0 - c) * g * (figure ? 0.25 : 0.8) : c * (1.0 - 0.1 * look.w + g * 5.0) + g * 0.9;\n"
    "  color = vec4(c, 1.0);\n"
    "}\n";

static const char *COPY = HEAD
    "uniform sampler2D from; uniform vec2 turn, game, window; uniform float sharp;\n" // turn.y is 1 to put the first line at the top of the window
    "void main() {\n"
    "  vec2 at = vec2(uv.x, turn.y > 0.5 ? 1.0 - uv.y : uv.y);\n"
    // The window is seldom a whole number of times as large as the game's picture. Pixels of different sizes would shimmer as the
    // level moves, and a plain stretch is soft. So everything keeps its place, and two neighbors mix only on the line between
    // them, over two thirds of a pixel of the screen.
    "  if (sharp > 0.5) {\n"
    "    vec2 fine = vec2(textureSize(from, 0)) / game, p = at * game, seam = floor(p + 0.5), d = p - seam;\n"
    "    vec2 mixed = clamp(d * window / game * 1.5, -0.5, 0.5) / fine;\n"
    "    at = mix(p, seam + mixed, vec2(lessThan(abs(d), 0.5 / fine + 0.0001))) / game;\n"
    "  }\n"
    "  color = vec4(texture(from, at).rgb, 1.0);\n"
    "}\n";

struct target { GLuint texture, frame; int w, h; };
static GLuint blur, mask, glow, stage, copy, nothing;
static GLuint given[4];  // back, front, sprites, flat
static int given_w[4], given_h[4];
static struct target soft[2], edge[2], broad[2], light[2], full;
static char why[400];

static GLuint program(const char *source, const char *const *samplers) {
    GLuint p = glCreateProgram();
    const char *text[2] = {VERTEX, source};
    for (int i = 0; i < 2; i++) {
        GLuint s = glCreateShader(i ? GL_FRAGMENT_SHADER : GL_VERTEX_SHADER);
        glShaderSource(s, 1, &text[i], NULL);
        glCompileShader(s);
        GLint ok;
        glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
        if (!ok && !why[0]) glGetShaderInfoLog(s, sizeof why, NULL, why);
        glAttachShader(p, s);
        glDeleteShader(s);
    }
    glLinkProgram(p);
    GLint ok;
    glGetProgramiv(p, GL_LINK_STATUS, &ok);
    if (!ok) { if (!why[0]) snprintf(why, sizeof why, "a shader does not link"); return 0; }
    glUseProgram(p);
    for (int i = 0; samplers[i]; i++) glUniform1i(glGetUniformLocation(p, samplers[i]), i);
    return p;
}

static void filter(GLint how) {
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, how);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, how);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
}

static void give(int i, const uint32_t *pixels, int w, int h) {
    glBindTexture(GL_TEXTURE_2D, given[i]);
    if (given_w[i] != w || given_h[i] != h) {
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        // The background and flat pictures are also looked at between their pixels.
        filter(i == 0 || i == 3 ? GL_LINEAR : GL_NEAREST);
        given_w[i] = w;
        given_h[i] = h;
    } else glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
}

static void size(struct target *t, int w, int h) {
    if (t->w != w || t->h != h) {
        if (!t->texture) { glGenTextures(1, &t->texture); glGenFramebuffers(1, &t->frame); }
        glBindTexture(GL_TEXTURE_2D, t->texture);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, NULL);
        filter(GL_LINEAR);
        glBindFramebuffer(GL_FRAMEBUFFER, t->frame);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, t->texture, 0);
        t->w = w;
        t->h = h;
    }
    glBindFramebuffer(GL_FRAMEBUFFER, t->frame);
    glViewport(0, 0, w, h);
}

static void textures(const GLuint *t, int n) {
    for (int i = 0; i < n; i++) { glActiveTexture(GL_TEXTURE0 + i); glBindTexture(GL_TEXTURE_2D, t[i]); }
    glActiveTexture(GL_TEXTURE0);
}

static void draw(void) { glDrawArrays(GL_TRIANGLES, 0, 3); }

// Blurs from into t[0], w x h, as far as reach lines of a picture with STAGE_H of them, which is wide such lines wide. swap puts
// red and blue in their places.
static void soften(GLuint from, struct target *t, int w, int h, float reach, float wide, bool swap) {
    glUseProgram(blur);
    for (int i = 0; i < 2; i++) {
        struct target *to = t + 1 - i;
        size(to, w, h);
        textures(i ? &t[1].texture : &from, 1);
        glUniform2f(glGetUniformLocation(blur, "way"), i ? 0 : reach / 3 / wide, i ? reach / 3 / STAGE_H : 0);
        glUniform1f(glGetUniformLocation(blur, "swap"), swap && !i);
        draw();
    }
}

const char *stage_open(void) {
    why[0] = 0;
    memset(given_w, 0, sizeof given_w);
    memset(soft, 0, sizeof soft); memset(edge, 0, sizeof edge); memset(broad, 0, sizeof broad); memset(light, 0, sizeof light); memset(&full, 0, sizeof full);
    glGenVertexArrays(1, &nothing);
    glBindVertexArray(nothing);
    glGenTextures(4, given);
    static const char *const FROM[] = {"from", NULL}, *const TWO[] = {"front", "sprites", NULL},
        *const ALL[] = {"back", "soft_back", "front", "sprites", "edge", "wide", "glow", NULL};
    blur = program(BLUR, FROM);
    mask = program(MASK, TWO);
    glow = program(GLOW, TWO);
    stage = program(STAGE, ALL);
    copy = program(COPY, FROM);
    if (!why[0] && glGetError()) snprintf(why, sizeof why, "OpenGL says no");
    return why[0] ? why : NULL;
}

void stage_draw(const struct stage_picture *p, const struct stage_look *look, int out_w, int out_h, int x, int y) {
    GLint window;
    glGetIntegerv(GL_FRAMEBUFFER_BINDING, &window);
    glDisable(GL_BLEND);
    glDisable(GL_DEPTH_TEST);
    glDisable(GL_SCISSOR_TEST);
    glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
    glBindVertexArray(nothing);
    GLuint last;
    glActiveTexture(GL_TEXTURE0);
    if (p->back) {
        const int w = p->w, h = p->h;
        const float wide = (float)w * STAGE_H / h;
        give(0, p->back, w, h);
        give(1, p->front, w, h);
        give(2, p->sprites, w, h);
        const GLuint two[2] = {given[1], given[2]};
        if (look->blur) soften(given[0], soft, w, h, 0.1f + (look->blur == 1 ? 1.3f : 3.2f) * look->much, wide, true);
        size(&edge[1], w, h);
        glUseProgram(mask);
        textures(two, 2);
        draw();
        // edge[1] is both the start and the way there, so the first blur goes through broad.
        soften(edge[1].texture, broad, w, h, 1.4f, wide, false);
        struct target t = edge[0]; edge[0] = broad[0]; broad[0] = t;
        soften(edge[0].texture, broad, w / 2, h / 2, 4.0f, wide, false);
        size(&full, w / 2, h / 2);
        const float calm = h == ADVANCE_H;
        glUseProgram(glow);
        glUniform1f(glGetUniformLocation(glow, "calm"), calm);
        textures(two, 2);
        draw();
        soften(full.texture, light, w / 2, h / 2, calm > 0 ? 11.0f : 9.0f, wide, false);
        // Whole numbers of screen pixels first and then to the window's size, so all of the game's pixels look the same.
        int scale = (out_h + h - 1) / h;
        scale = scale < 1 ? 1 : scale > MOST_LINES / h ? MOST_LINES / h : scale;
        static struct target big;
        static GLuint owner;
        if (owner != stage) { memset(&big, 0, sizeof big); owner = stage; }
        size(&big, w * scale, h * scale);
        glUseProgram(stage);
        const GLuint all[7] = {given[0], look->blur ? soft[0].texture : given[0], given[1], given[2], edge[0].texture, broad[0].texture, light[0].texture};
        textures(all, 7);
        glUniform1f(glGetUniformLocation(stage, "calm"), calm);
        glUniform4f(glGetUniformLocation(stage, "look"), look->blur > 0, (look->depth == 0 ? 0 : look->depth == 1 ? 0.07f : 0.14f) * look->much, look->shadows ? look->much : 0, look->light ? look->much : 0);
        draw();
        last = big.texture;
    } else {
        give(3, p->flat, p->w, p->h);
        last = given[3];
    }
    glBindFramebuffer(GL_FRAMEBUFFER, (GLuint)window);
    glViewport(x, y, out_w, out_h);
    glUseProgram(copy);
    textures(&last, 1);
    glUniform2f(glGetUniformLocation(copy, "turn"), 0, 1);
    glUniform2f(glGetUniformLocation(copy, "game"), (float)p->w, (float)p->h);
    glUniform2f(glGetUniformLocation(copy, "window"), (float)out_w, (float)out_h);
    glUniform1f(glGetUniformLocation(copy, "sharp"), look->sharp);
    draw();
}
