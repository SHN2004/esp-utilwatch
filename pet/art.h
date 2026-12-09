// Ukiyo's drawings, in kawaii line art: thick ink outlines on white paper. Colour 1 is ink and
// 0 is paper; pet.ino flips the panel (SH1106 "inverse display") so ink shows black on white.
// Only u8g2 drawing calls, no Arduino I/O, so tools/pet_preview.cpp can render them on the Mac.
// The includer defines a global `u8g2` before including this. Keep coordinates >= 0: u8g2's are
// unsigned, so a shape centred off the left or top edge wraps instead of clipping.
#pragma once
#include <cstdint>
#include <cmath>
#include <cstring>
#include <cstdio>

enum Stage { KITTEN, TEEN, GROWN };
const char *const STAGE_NAMES[] = {"kitten", "teen", "grown"};
enum Mood { M_NORMAL, M_HAPPY, M_SLEEPY, M_SAD, M_HUNGRY, M_SULK, M_ASLEEP };
enum Face { F_NORMAL, F_HAPPY, F_BLUSH, F_WINK, F_BLEGH, F_SLEEP };
enum Item { FISH, ONIGIRI, HEART, CHILI };

inline void ink() { u8g2.setDrawColor(1); }
inline void paper() { u8g2.setDrawColor(0); }

// ---- outlined shapes: an ink shape with a paper one inside, so later shapes overlap cleanly ----

void blob(int cx, int cy, int rx, int ry, int t = 2) {
  ink();
  u8g2.drawFilledEllipse(cx, cy, rx, ry);
  paper();
  if (rx > t && ry > t) u8g2.drawFilledEllipse(cx, cy, rx - t, ry - t);
  ink();
}

// A triangle with rounded corners and a t px outline.
void outlinedTri(int x0, int y0, int x1, int y1, int x2, int y2, int t = 2) {
  int xs[] = {x0, x1, x2}, ys[] = {y0, y1, y2};
  float mx = (x0 + x1 + x2) / 3.0f, my = (y0 + y1 + y2) / 3.0f;
  int ix[3], iy[3];
  for (int i = 0; i < 3; i++) {
    float dx = mx - xs[i], dy = my - ys[i], len = sqrtf(dx * dx + dy * dy);
    float k = len > 0 ? (t * 2.2f) / len : 0;  // a corner moves in ~2x the edge inset
    ix[i] = lroundf(xs[i] + dx * k);
    iy[i] = lroundf(ys[i] + dy * k);
  }
  ink();
  u8g2.drawTriangle(x0, y0, x1, y1, x2, y2);
  for (int i = 0; i < 3; i++) u8g2.drawDisc(xs[i], ys[i], 1);
  paper();
  u8g2.drawTriangle(ix[0], iy[0], ix[1], iy[1], ix[2], iy[2]);
  ink();
}

// Diagonal hatching, the blush from a felt-tip drawing.
void blush(int cx, int cy, int n) {
  ink();
  for (int k = 0; k < n; k++) u8g2.drawLine(cx - n + 2 * k, cy + 1, cx - n + 2 * k + 2, cy - 1);
}

void drawHeart(int cx, int cy, int r) {
  ink();
  u8g2.drawDisc(cx - r, cy - r * 3 / 4, r);
  u8g2.drawDisc(cx + r, cy - r * 3 / 4, r);
  u8g2.drawTriangle(cx - (2 * r - 1), cy - r * 3 / 8, cx + (2 * r - 1), cy - r * 3 / 8, cx, cy + 2 * r);
  if (r >= 3) {  // a glint
    paper();
    u8g2.drawPixel(cx - r - 1, cy - r);
    ink();
  }
}

// Her bow: two solid rounded loops and a knot, ringed in paper so it pops off any outline.
void drawBow(int cx, int cy, int s) {
  paper();
  u8g2.drawFilledEllipse(cx - s - 1, cy, s + 1, s * 3 / 4 + 2);
  u8g2.drawFilledEllipse(cx + s + 1, cy, s + 1, s * 3 / 4 + 2);
  ink();
  u8g2.drawFilledEllipse(cx - s - 1, cy, s, s * 3 / 4 + 1);
  u8g2.drawFilledEllipse(cx + s + 1, cy, s, s * 3 / 4 + 1);
  paper();
  u8g2.drawDisc(cx, cy, s / 2 + 2);
  if (s >= 4) {  // glints on the loops
    u8g2.drawDisc(cx - s - 1, cy - s / 3, 1);
    u8g2.drawDisc(cx + s - 1, cy - s / 3, 1);
  }
  ink();
  u8g2.drawDisc(cx, cy, s / 2 + 1);
}

// Her crescent-moon mark.
void drawMoon(int cx, int cy, int r) {
  ink();
  u8g2.drawDisc(cx, cy, r);
  paper();
  u8g2.drawDisc(cx + r / 2 + 1, cy - r / 2, r);
  ink();
}

void drawItem(Item kind, int x, int y) {
  switch (kind) {
    case FISH:
      outlinedTri(x + 2, y, x + 6, y - 3, x + 6, y + 3, 1);
      blob(x - 1, y, 4, 3, 1);
      u8g2.drawPixel(x - 3, y - 1);
      break;
    case ONIGIRI:
      outlinedTri(x, y - 5, x - 5, y + 4, x + 5, y + 4, 1);
      u8g2.drawBox(x - 2, y + 1, 5, 4);  // nori
      break;
    case HEART: drawHeart(x, y - 1, 3); break;
    case CHILI:
      for (int d = -1; d <= 1; d++) u8g2.drawLine(x - 4 + d, y + 4, x + 2 + d, y - 2);
      u8g2.drawDisc(x + 2, y - 2, 2);
      u8g2.drawLine(x + 3, y - 4, x + 5, y - 6);  // stem
      paper();
      u8g2.drawLine(x - 2, y + 1, x, y - 1);  // shine
      ink();
      break;
  }
}

// ---- the eyes screen (home) ----

const int EYE_LX = 40, EYE_RX = 88, EYE_CY = 28;
const int EYE_RXS[] = {12, 11, 10}, EYE_RYS[] = {14, 15, 15};  // kitten eyes are rounder

// One big glossy eye. side = -1 left, +1 right. open is 0-100 (blinks).
void paintEye(int cx, int dy, Stage st, Mood mood, int side, int open, int lookX, int lookY) {
  int rx = EYE_RXS[st], ry = EYE_RYS[st], cy = EYE_CY + dy;
  ink();
  if (mood == M_HAPPY) {  // ^ arcs
    u8g2.drawDisc(cx, cy + 6, rx);
    paper();
    u8g2.drawDisc(cx, cy + 11, rx - 1);
    u8g2.drawBox(cx - rx - 1, cy + 6, 2 * rx + 3, 20);
    ink();
    return;
  }
  if (mood == M_ASLEEP || mood == M_SULK) {  // U arcs, or flat grumpy lids
    if (mood == M_SULK) {
      for (int k = 0; k < 3; k++) u8g2.drawLine(cx - rx, cy + k - side * 2, cx + rx, cy + k + side * 2);
      return;
    }
    u8g2.drawDisc(cx, cy - 4, rx);
    paper();
    u8g2.drawDisc(cx, cy - 9, rx - 1);
    u8g2.drawBox(cx - rx - 1, 0, 2 * rx + 3, cy - 4);
    ink();
    for (int k = -1; k <= 1; k += 2) u8g2.drawLine(cx + k * (rx - 2), cy + 4, cx + k * (rx + 1), cy + 7);  // lashes
    return;
  }
  int x = cx + lookX * 3 / 10, y = cy + lookY * 3 / 10;
  int h = ry * open / 100;
  if (h < 3) {
    u8g2.drawBox(x - rx, y - 1, 2 * rx + 1, 3);
    return;
  }
  u8g2.drawFilledEllipse(x, y, rx, h);
  if (h > 8) {  // glossy shines: a big one up-left, a small one down-right
    paper();
    u8g2.drawFilledEllipse(x - rx / 3 - 1, y - h / 3 - 1, rx / 3 + 1, h / 4 + 1);
    u8g2.drawDisc(x + rx / 3 + 1, y + h / 3, mood == M_SAD ? 3 : 2);
    if (mood == M_SAD || mood == M_HUNGRY) u8g2.drawDisc(x + rx / 2, y - h / 2 + 3, 1);  // watery sparkle
    ink();
  }
  if (st == GROWN) {  // lashes flick out at the outer top
    int ox = x + side * (rx - 2), oy = y - h + 4;
    u8g2.drawLine(ox, oy, ox + side * 5, oy - 4);
    u8g2.drawLine(ox + side * 2, oy + 3, ox + side * 7, oy);
  }
  if (mood == M_SLEEPY) {  // a heavy lid across the top half
    paper();
    u8g2.drawBox(x - rx - 1, y - h - 1, 2 * rx + 3, h);
    ink();
    u8g2.drawBox(x - rx - 1, y - 1, 2 * rx + 3, 2);
  }
}

// The home screen: big eyes, a tiny nose and mouth, blush and her bow.
// t is a running time in ms for the little animations; dy slides everything down (the peek).
void drawEyesScreen(Stage st, Mood mood, int open, int lookX, int lookY, int dy, uint32_t t) {
  if (mood == M_HUNGRY) lookX = 0, lookY = -10;  // eyeing the snack bubble
  paintEye(EYE_LX, dy, st, mood, -1, open, lookX, lookY);
  paintEye(EYE_RX, dy, st, mood, 1, open, lookX, lookY);
  if (mood != M_SULK) {
    blush(EYE_LX - 14, 48 + dy, 5);
    blush(EYE_RX + 14, 48 + dy, 5);
  }
  drawBow(108, 9 + dy, st == KITTEN ? 7 : 8);
  if (st != KITTEN && dy < 20 && mood != M_HUNGRY) drawMoon(64, 7 + dy, 3);

  int mx = 64, my = 47 + dy;
  u8g2.drawFilledEllipse(mx, my - 3, 2, 1);  // nose
  bool frown = mood == M_SAD || mood == M_SULK;
  int arcs = frown ? U8G2_DRAW_UPPER_LEFT | U8G2_DRAW_UPPER_RIGHT : U8G2_DRAW_LOWER_LEFT | U8G2_DRAW_LOWER_RIGHT;
  if (frown) my += 4;
  u8g2.drawCircle(mx - 3, my, 3, arcs);
  u8g2.drawCircle(mx + 3, my, 3, arcs);
  if (mood == M_ASLEEP) u8g2.drawCircle(mx, my + 7, 2);  // a little snore bubble... of breath
  if (st != KITTEN && !frown && mood != M_ASLEEP) {   // fang
    u8g2.drawLine(mx + 3, my + 3, mx + 5, my + 6);
    u8g2.drawLine(mx + 5, my + 6, mx + 6, my + 3);
  }

  if (mood == M_HUNGRY) {  // a thought bubble with an onigiri, and drool
    paper();
    u8g2.drawDisc(64, 9, 10);
    ink();
    u8g2.drawCircle(64, 9, 9);
    u8g2.drawCircle(64, 9, 8);
    u8g2.drawDisc(58, 22, 2);
    drawItem(ONIGIRI, 64, 9);
    int d = (t / 150) % 6;
    u8g2.drawVLine(mx - 6, my + 2, 2 + d / 2);
    u8g2.drawDisc(mx - 6, my + 3 + d / 2, 1);
  }
  if (mood == M_SAD) {  // a fat tear that slides down
    int ty = EYE_CY + 16 + dy + (t / 120) % 14;
    if (ty < 62) {
      blob(EYE_LX + 9, ty, 3, 3, 1);
      outlinedTri(EYE_LX + 7, ty - 1, EYE_LX + 11, ty - 1, EYE_LX + 9, ty - 6, 1);
      paper();
      u8g2.drawBox(EYE_LX + 8, ty - 2, 3, 2);
      ink();
    }
  }
  u8g2.setFont(u8g2_font_haxrcorp4089_tr);
  if (mood == M_SULK) u8g2.drawStr(2, 10, "hmph!");
  if (mood == M_ASLEEP || mood == M_SLEEPY) {  // z's float up one at a time
    int n = mood == M_ASLEEP ? (t / 700) % 4 : 1;
    if (n > 0) u8g2.drawStr(4, 20, "z");
    if (n > 1) u8g2.drawStr(10, 13, "z");
    u8g2.setFont(u8g2_font_helvB08_tr);
    if (n > 2) u8g2.drawStr(16, 9, "Z");
  }
}

// ---- her whole self ----

struct Dims {
  int hrx, hry, ear, brx, bry, wing;
};
const Dims DIMS[] = {{13, 10, 6, 7, 5, 6}, {16, 12, 8, 8, 6, 9}, {18, 13, 9, 9, 7, 12}};  // kitten, teen, grown

// Head with ears and bow, face in ink. (cx, cy) is the head's centre.
void drawHead(int cx, int cy, Stage st, Face face) {
  const Dims &d = DIMS[st];
  for (int s = -1; s <= 1; s += 2)
    outlinedTri(cx + s * (d.hrx - 1), cy - d.hry / 3, cx + s * d.hrx / 4, cy - d.hry + 1, cx + s * (d.hrx - 1), cy - d.hry - d.ear);
  for (int s = -1; s <= 1; s += 2)  // inner ear
    u8g2.drawLine(cx + s * (d.hrx - 3), cy - d.hry - d.ear + 5, cx + s * (d.hrx - 5), cy - d.hry + 1);
  blob(cx, cy, d.hrx, d.hry);

  int ex = d.hrx * 45 / 100, ey = cy + 1;
  for (int s = -1; s <= 1; s += 2) {  // s = -1 left eye, +1 right eye
    int x = cx + s * ex;
    if (face == F_NORMAL || (face == F_WINK && s > 0)) {
      int er = st == KITTEN ? 2 : 1;
      u8g2.drawFilledEllipse(x, ey, er, er + 2);
      paper();
      u8g2.drawPixel(x - 1 + (er == 1), ey - 1);
      ink();
    } else if (face == F_HAPPY || face == F_WINK) {  // ^
      for (int k = 0; k < 2; k++) {
        u8g2.drawLine(x - 3, ey + 1 + k, x, ey - 2 + k);
        u8g2.drawLine(x, ey - 2 + k, x + 3, ey + 1 + k);
      }
    } else if (face == F_BLUSH) {  // > <
      for (int k = 0; k < 2; k++) {
        u8g2.drawLine(x + s * 3, ey - 2 + k, x - s * 1, ey + k);
        u8g2.drawLine(x - s * 1, ey + k, x + s * 3, ey + 2 + k);
      }
    } else if (face == F_BLEGH) {  // x x
      u8g2.drawLine(x - 2, ey - 2, x + 2, ey + 2);
      u8g2.drawLine(x - 2, ey + 2, x + 2, ey - 2);
    } else {  // F_SLEEP: closed U
      u8g2.drawCircle(x, ey - 1, 3, U8G2_DRAW_LOWER_LEFT | U8G2_DRAW_LOWER_RIGHT);
    }
    blush(cx + s * (d.hrx * 68 / 100), ey + 4, face == F_BLUSH ? 4 : 3);
  }
  u8g2.drawBox(cx - 1, ey + 2, 3, 2);  // nose
  if (face == F_BLEGH) {
    u8g2.drawBox(cx - 2, ey + 5, 5, 2);
    blob(cx + 1, ey + 8, 2, 2, 1);  // tongue out
  } else {
    int my = ey + 5;
    u8g2.drawPixel(cx - 2, my);
    u8g2.drawPixel(cx - 1, my + 1);
    u8g2.drawPixel(cx, my);
    u8g2.drawPixel(cx + 1, my + 1);
    u8g2.drawPixel(cx + 2, my);
  }
  if (st != KITTEN) drawMoon(cx, cy - d.hry + 5, 2);
  drawBow(cx + d.hrx - 3, cy - d.hry, st == KITTEN ? 4 : 5);
}

// Wings, feet, round body and her big head on top. by is the y of her feet; flap moves the wings.
void drawSelf(int cx, int by, Stage st, Face face, int flap) {
  const Dims &d = DIMS[st];
  int bcy = by - d.bry - 2, hcy = bcy - d.bry - d.hry + 5;
  for (int s = -1; s <= 1; s += 2) {  // bat wings
    int rx = cx + s * (d.brx - 3), tipX = cx + s * (d.brx + d.wing), tipY = bcy - d.bry - 3 - flap;
    outlinedTri(rx, bcy - 3, tipX, tipY, cx + s * (d.brx + d.wing / 2), bcy + 3);
  }
  blob(cx - 4, by - 2, 4, 3);  // feet
  blob(cx + 4, by - 2, 4, 3);
  blob(cx, bcy, d.brx, d.bry);
  blob(cx - d.brx + 2, bcy + 1, 3, 2, 1);  // paws
  blob(cx + d.brx - 2, bcy + 1, 3, 2, 1);
  drawHead(cx, hcy, st, face);
}

// ---- screens ----

void bar(int x, int y, int w, int v) {
  u8g2.drawRFrame(x, y, w, 8, 3);
  int f = (w - 4) * v / 100;
  if (f >= 2) u8g2.drawRBox(x + 2, y + 2, f, 4, 1);
}

void drawStatus(Stage st, int food, int joy, int energy, uint32_t ageMin, bool asleep, uint32_t t) {
  drawSelf(30, 61, st, asleep ? F_SLEEP : F_NORMAL, (t / 300) % 2 * 2);
  const int vals[] = {food, joy, energy};
  for (int i = 0; i < 3; i++) {
    int y = 4 + i * 14;
    if (i == 0) drawItem(ONIGIRI, 70, y + 4);
    if (i == 1) drawHeart(70, y + 3, 3);
    if (i == 2) drawMoon(70, y + 4, 4);
    bar(79, y, 46, vals[i]);
  }
  char line[24];
  uint32_t h = ageMin / 60;
  snprintf(line, sizeof line, "%s  %lud %luh", STAGE_NAMES[st], (unsigned long)(h / 24), (unsigned long)(h % 24));
  u8g2.setFont(u8g2_font_haxrcorp4089_tr);
  u8g2.drawStr(66, 61, line);
}

// Petted: > < eyes, blush, a wiggle and hearts drifting up.
void drawPetted(Stage st, uint32_t t) {
  int wig = (t / 120) % 2 ? 2 : -2;
  drawSelf(64 + wig, 63, st, F_BLUSH, 1);
  for (int i = 0; i < 3; i++) {
    uint32_t p = (t + i * 300) % 900;
    int y = 26 - p / 45, x = 64 + (i - 1) * 34 + (p / 150) % 2;
    if (y > 5) drawHeart(x, y, 3 + (i == 1));
  }
}

// After a good round: a wink and hearts thrown off to the right.
void drawCelebrate(Stage st, uint32_t t) {
  drawSelf(36, 63, st, F_WINK, (t / 200) % 2 * 2);
  for (int i = 0; i < 3; i++) {
    float p = ((t + i * 350) % 1050) / 1050.0f;
    int x = 58 + p * 76, y = 36 - sinf(p * 3.14159f) * 20;
    drawHeart(x, y, 2 + p * 4);
  }
}

// She grew up: sparkles around her new self.
void drawEvolve(Stage st, uint32_t t) {
  drawSelf(64, 63, st, F_HAPPY, (t / 200) % 2 * 2);
  for (int i = 0; i < 6; i++) {
    if ((t / 150 + i) % 3 == 0) continue;
    int x = 64 + cosf(i * 1.047f + t / 900.0f) * 48, y = 38 + sinf(i * 1.047f + t / 900.0f) * 16;
    u8g2.drawHLine(x - 3, y, 7);
    u8g2.drawVLine(x, y - 3, 7);
    paper();
    u8g2.drawPixel(x, y);
    ink();
  }
  u8g2.setFont(u8g2_font_helvB08_tr);
  const char *msg = st == TEEN ? "Ukiyo is a teen!" : "Ukiyo grew up!";
  u8g2.drawStr(64 - u8g2.getStrWidth(msg) / 2, 9, msg);
}

// ---- Treat Catch ----

// Played in portrait: pet.ino turns the screen 90 degrees, so it's 64 wide and 128 tall.
const int GAME_W = 64, GAME_H = 128, GAME_HUD = 17;
const int GAME_HEAD_Y = GAME_H - 8;  // her head peeks up from the bottom edge

struct Drop {
  Item kind;
  float x, y;
  bool live;
};

void drawGame(Stage st, int px, const Drop *drops, int n, int score, int lives, int msLeft, int roundMs, Face face, bool paused) {
  for (int i = 0; i < n; i++)
    if (drops[i].live) drawItem(drops[i].kind, (int)drops[i].x, (int)drops[i].y);
  drawHead(px, GAME_HEAD_Y, st, face);
  paper();
  u8g2.drawBox(0, 0, GAME_W, GAME_HUD);  // HUD over anything falling past it
  ink();
  u8g2.drawHLine(0, GAME_HUD, GAME_W);
  char s[8];
  snprintf(s, sizeof s, "%d", score);
  u8g2.setFont(u8g2_font_helvB08_tr);
  u8g2.drawStr(2, 9, s);
  for (int i = 0; i < lives; i++) drawHeart(58 - i * 10, 5, 2);
  u8g2.drawRFrame(2, 11, GAME_W - 4, 5, 2);
  int f = (GAME_W - 8) * msLeft / roundMs;
  if (f > 0) u8g2.drawHLine(4, 13, f);
  if (paused) {
    paper();
    u8g2.drawRBox(4, 52, 56, 22, 6);
    ink();
    u8g2.drawRFrame(4, 52, 56, 22, 6);
    u8g2.drawRFrame(5, 53, 54, 20, 5);
    u8g2.drawStr(32 - u8g2.getStrWidth("paused") / 2, 67, "paused");
  }
}

// Before Treat Catch, already in portrait: a watch with a turning arrow, "turn me!" and a 3-2-1.
void drawReady(Stage st, uint32_t t, uint32_t ms) {
  int wob = (t / 300) % 2 ? 2 : -2;  // the little watch rocks to say "turn me"
  u8g2.drawRFrame(20 + wob, 22, 24, 15, 3);  // a landscape watch...
  u8g2.drawRFrame(21 + wob, 23, 22, 13, 2);
  for (int i = 0; i < 3; i++) u8g2.drawBox(25 + wob + i * 6, 37, 3, 2);  // ...with its 3 buttons
  u8g2.drawCircle(32, 29, 15, U8G2_DRAW_UPPER_RIGHT);  // turning arrow
  u8g2.drawCircle(32, 29, 16, U8G2_DRAW_UPPER_RIGHT);
  u8g2.drawTriangle(44, 27, 52, 27, 48, 33);
  u8g2.setFont(u8g2_font_helvB08_tr);
  u8g2.drawStr(32 - u8g2.getStrWidth("turn me!") / 2, 58, "turn me!");
  char n[2] = {(char)('3' - t * 3 / ms), 0};
  if (n[0] < '1') n[0] = '1';
  u8g2.setFont(u8g2_font_logisoso28_tn);
  u8g2.drawStr(32 - u8g2.getStrWidth(n) / 2, 98, n);
  drawHead(32, GAME_HEAD_Y, st, F_NORMAL);
}

// The hello on startup: she waves from the left, a speech bubble types itself out.
void drawHello(Stage st, uint32_t t) {
  drawSelf(30, 63, st, (t / 1200) % 4 == 3 ? F_WINK : F_NORMAL, (t / 250) % 2 * 2);
  const Dims &d = DIMS[st];
  int up = (t / 220) % 2 * 3;  // a waving paw beside her head
  blob(30 - d.hrx - 3, 63 - d.bry * 2 - d.hry - up, 3, 3, 1);
  if (t < 300) return;
  int bx = 62, by = 8, bw = 64, bh = 32;  // speech bubble with a tail toward her
  u8g2.drawRFrame(bx, by, bw, bh, 8);
  u8g2.drawRFrame(bx + 1, by + 1, bw - 2, bh - 2, 7);
  outlinedTri(bx + 2, by + bh - 9, bx + 2, by + bh - 2, bx - 7, by + bh + 4, 1);
  paper();
  u8g2.drawVLine(bx, by + bh - 9, 7);
  u8g2.drawVLine(bx + 1, by + bh - 9, 7);
  ink();
  static const char *lines[] = {"hey,", "i'm ukiyo!"};
  int shown = (t - 300) / 70;  // letters typed so far
  u8g2.setFont(u8g2_font_helvB08_tr);
  for (int i = 0; i < 2; i++) {
    char buf[12];
    int n = strlen(lines[i]);
    int k = shown < n ? (shown < 0 ? 0 : shown) : n;
    memcpy(buf, lines[i], k);
    buf[k] = 0;
    u8g2.drawStr(bx + 7, by + 13 + i * 12, buf);
    shown -= n;
  }
  if ((t - 300) / 70 > 15) drawHeart(118, 52, 3);
}

void drawResult(Stage st, int score, int foodGain, int joyGain) {
  drawSelf(30, 63, st, score >= 10 ? F_HAPPY : F_NORMAL, 0);
  char s[20];
  u8g2.setFont(u8g2_font_helvB08_tr);
  snprintf(s, sizeof s, "%d treats!", score);
  u8g2.drawStr(64, 14, s);
  u8g2.setFont(u8g2_font_haxrcorp4089_tr);
  drawItem(ONIGIRI, 70, 30);
  snprintf(s, sizeof s, "+%d", foodGain);
  u8g2.drawStr(80, 34, s);
  drawHeart(70, 47, 3);
  snprintf(s, sizeof s, "+%d", joyGain);
  u8g2.drawStr(80, 51, s);
}
