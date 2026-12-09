// Renders pet/art.h's screens on the Mac with the real U8g2 C library into one PGM contact
// sheet (2x scale), so the art can be checked without flashing:
//   U8=~/Documents/Arduino/libraries/U8g2/src/clib
//   clang -O1 -c $U8/*.c -I$U8 && clang++ -std=c++17 tools/pet_preview.cpp *.o -I$U8 -o /tmp/pet_preview \
//     && /tmp/pet_preview /tmp/pet.pgm && sips -s format png /tmp/pet.pgm --out /tmp/pet.png
extern "C" {
#include "u8g2.h"
}
#include <cstdio>
#include <vector>

// Just the U8G2 class methods art.h uses, forwarding to the C library.
struct HostU8g2 {
  u8g2_t g;
  void drawBox(int x, int y, int w, int h) { u8g2_DrawBox(&g, x, y, w, h); }
  void drawRBox(int x, int y, int w, int h, int r) { u8g2_DrawRBox(&g, x, y, w, h, r); }
  void drawFrame(int x, int y, int w, int h) { u8g2_DrawFrame(&g, x, y, w, h); }
  void drawRFrame(int x, int y, int w, int h, int r) { u8g2_DrawRFrame(&g, x, y, w, h, r); }
  void drawDisc(int x, int y, int r) { u8g2_DrawDisc(&g, x, y, r, U8G2_DRAW_ALL); }
  void drawCircle(int x, int y, int r, int o = U8G2_DRAW_ALL) { u8g2_DrawCircle(&g, x, y, r, o); }
  void drawFilledEllipse(int x, int y, int rx, int ry) { u8g2_DrawFilledEllipse(&g, x, y, rx, ry, U8G2_DRAW_ALL); }
  void drawTriangle(int a, int b, int c, int d, int e, int f) { u8g2_DrawTriangle(&g, a, b, c, d, e, f); }
  void drawLine(int a, int b, int c, int d) { u8g2_DrawLine(&g, a, b, c, d); }
  void drawHLine(int x, int y, int w) { u8g2_DrawHLine(&g, x, y, w); }
  void drawVLine(int x, int y, int h) { u8g2_DrawVLine(&g, x, y, h); }
  void drawPixel(int x, int y) { u8g2_DrawPixel(&g, x, y); }
  void setDrawColor(int c) { u8g2_SetDrawColor(&g, c); }
  void setFont(const uint8_t *f) { u8g2_SetFont(&g, f); }
  void drawStr(int x, int y, const char *s) { u8g2_DrawStr(&g, x, y, s); }
  int getStrWidth(const char *s) { return u8g2_GetStrWidth(&g, s); }
  void setDisplayRotation(const u8g2_cb_t *r) { u8g2_SetDisplayRotation(&g, r); }
} u8g2;

#include "../pet/art.h"

static uint8_t noop(u8x8_t *, uint8_t, uint8_t, void *) { return 1; }

const int COLS = 4, S = 2, W = 128 * S + 4, H = 64 * S + 4;
static std::vector<uint8_t> sheet;
static int frames;

static bool px(int x, int y) { return u8g2_GetBufferPtr(&u8g2.g)[(y / 8) * 128 + x] >> (y % 8) & 1; }

// Copies the u8g2 buffer into the next cell of the sheet, then clears it. A portrait frame
// (drawn with U8G2_R1) is turned back upright and shown at 1x so it fits the cell.
static void snap(bool portrait = false) {
  int ox = (frames % COLS) * W + 2, oy = (frames / COLS) * H + 2;
  if (portrait) {
    ox += 96;
    for (int y = 0; y < 128; y++)
      for (int x = 0; x < 64; x++) sheet[(oy + y) * W * COLS + ox + x] = px(127 - y, x) ? 25 : 240;  // R1: logical (x,y) is physical (127-y, x)
  } else {
    for (int y = 0; y < 64; y++)
      for (int x = 0; x < 128; x++)
        for (int i = 0; i < S * S; i++) sheet[(oy + y * S + i / S) * W * COLS + ox + x * S + i % S] = px(x, y) ? 25 : 240;
  }
  frames++;
  u8g2_ClearBuffer(&u8g2.g);
}

int main(int argc, char **argv) {
  u8g2_Setup_sh1106_128x64_noname_f(&u8g2.g, U8G2_R0, noop, noop);
  u8g2_SetFontMode(&u8g2.g, 1);
  const int ROWS = 7;
  sheet.assign(W * COLS * H * ROWS, 90);  // grey gutters between cells

  for (int st = 0; st < 3; st++) drawEyesScreen((Stage)st, M_NORMAL, 100, 0, 0, 0, 0), snap();
  drawEyesScreen(GROWN, M_NORMAL, 100, 8, -3, 0, 0), snap();
  Mood moods[] = {M_HAPPY, M_SLEEPY, M_SAD, M_HUNGRY, M_SULK, M_ASLEEP};
  for (Mood m : moods) drawEyesScreen(GROWN, m, 100, 0, 0, 0, 2400), snap();
  drawEyesScreen(TEEN, M_NORMAL, 25, 0, 0, 0, 0), snap();     // mid-blink
  drawEyesScreen(GROWN, M_NORMAL, 100, 0, 0, 28, 0), snap();  // peeking up
  for (int st = 0; st < 3; st++) drawStatus((Stage)st, 80, 45, 20, 1500 + st * 2000, false, 0), snap();
  drawStatus(GROWN, 30, 60, 90, 5000, true, 0), snap();
  drawPetted(GROWN, 300), snap();
  drawPetted(KITTEN, 700), snap();
  drawCelebrate(GROWN, 400), snap();
  drawEvolve(TEEN, 300), snap();
  drawResult(GROWN, 14, 56, 21), snap();
  drawHello(GROWN, 600), snap();
  drawHello(KITTEN, 2600), snap();
  Drop d[] = {{FISH, 14, 30, true}, {ONIGIRI, 40, 60, true}, {HEART, 24, 85, true}, {CHILI, 50, 100, true}};
  u8g2.setDisplayRotation(U8G2_R1);
  drawReady(GROWN, 400, 3000), snap(true);
  drawReady(KITTEN, 2500, 3000), snap(true);
  drawGame(GROWN, 32, d, 4, 7, 3, 20000, 30000, F_NORMAL, false), snap(true);
  drawGame(KITTEN, 20, d, 4, 12, 1, 6000, 30000, F_BLEGH, false), snap(true);
  drawGame(TEEN, 44, d, 4, 3, 2, 15000, 30000, F_HAPPY, true), snap(true);
  u8g2.setDisplayRotation(U8G2_R0);

  FILE *f = fopen(argc > 1 ? argv[1] : "pet.pgm", "wb");
  fprintf(f, "P5 %d %d 255\n", W * COLS, H * ROWS);
  fwrite(sheet.data(), 1, sheet.size(), f);
  fclose(f);
  printf("%d frames\n", frames);
}
