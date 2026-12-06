// UtilWatch robot eyes: animated eyes on the OLED, picked with the 3 buttons.
// Based on the CosmoEyes WiFi project, with the web page replaced by the buttons.
//   UP          = Normal / idle (blinks and glances around)
//   DOWN        = click once: look left, click twice: look right (both blink now and then)
//   SELECT      = Sleepy (droopy eyes, floating zzz, an occasional yawn)
//   hold SELECT = Love (beating hearts); Back is a long press of Select, as in the watch firmware
// Wiring: the perfboard build, buttons on GPIO 9/18/14 to GND, the OLED on 19/20.

#include <Arduino.h>
#include <U8g2lib.h>

#define SDA_PIN 19
#define SCL_PIN 20

U8G2_SH1106_128X64_NONAME_F_HW_I2C u8g2(U8G2_R2, U8X8_PIN_NONE, SCL_PIN, SDA_PIN);  // R2: the OLED is turned around on the perfboard

const uint8_t PINS[3] = {9, 18, 14};  // UP (also BOOT), DOWN, SELECT
enum { UP, DOWN, SEL };
const uint32_t DEBOUNCE_MS = 25;
const uint32_t DOUBLE_CLICK_MS = 300;  // second DOWN click within this = look right; a single click waits this long
const uint32_t HOLD_MS = 600;          // SELECT held this long = love

enum Mode { NORMAL, LOOK_LEFT, LOOK_RIGHT, SLEEPY, LOVE };
const char *MODE_NAMES[] = {"normal", "look left", "look right", "sleepy", "love"};
Mode mode = NORMAL;       // what the buttons asked for
Mode drawnMode = NORMAL;  // what the animation is currently running

// Eye geometry (same proportions as the original project, centred on 128x64).
const int EYE_W = 34, EYE_H = 40, EYE_R = 10, EYE_GAP = 12;
const int LEFT_X = (128 - (EYE_W * 2 + EYE_GAP)) / 2;
const int RIGHT_X = LEFT_X + EYE_W + EYE_GAP;
const int EYE_Y = (64 - EYE_H) / 2;

void setMode(Mode m) {
  mode = m;
  Serial.printf("mode: %s\n", MODE_NAMES[m]);
}

// Reads the 3 buttons. DOWN tells one click from two; SELECT tells a tap from a hold.
void pollButtons() {
  static const char *NAMES[] = {"UP", "DOWN", "SELECT"};
  static bool held[3], downPending, holdFired;
  static uint32_t changedAt[3], downClickedAt;
  uint32_t now = millis();

  for (int i = 0; i < 3; i++) {
    bool down = digitalRead(PINS[i]) == LOW;
    if (down == held[i] || now - changedAt[i] <= DEBOUNCE_MS) continue;
    held[i] = down;
    changedAt[i] = now;
    Serial.printf("%s %s\n", NAMES[i], down ? "pressed" : "released");

    if (i == SEL) {
      if (down) holdFired = false;
      else if (!holdFired) setMode(SLEEPY);  // a tap acts on release, so a hold doesn't also count as one
      continue;
    }
    if (!down) continue;
    if (i == DOWN) {
      if (downPending && now - downClickedAt <= DOUBLE_CLICK_MS) {
        downPending = false;
        setMode(LOOK_RIGHT);
      } else {
        downPending = true;  // wait to see if a second click follows
        downClickedAt = now;
      }
    } else {
      downPending = false;
      setMode(NORMAL);
    }
  }
  if (held[SEL] && !holdFired && now - changedAt[SEL] >= HOLD_MS) {
    holdFired = true;
    setMode(LOVE);
  }
  if (downPending && now - downClickedAt > DOUBLE_CLICK_MS) {
    downPending = false;
    setMode(LOOK_LEFT);
  }
}

// Waits ms while still reading the buttons. Returns false as soon as the mode changes.
bool wait(uint32_t ms) {
  uint32_t start = millis();
  while (millis() - start < ms) {
    pollButtons();
    if (mode != drawnMode) return false;
    delay(4);
  }
  return true;
}

// Filled rounded box; the corner radius is clamped so thin shapes (a blink) still draw.
void roundBox(int x, int y, int w, int h, int r) {
  if (h < 3) {
    u8g2.drawBox(x, y, w, max(h, 1));
    return;
  }
  int rMax = min(w, h) / 2 - 1;
  if (r > rMax) r = max(rMax, 0);
  u8g2.drawRBox(x, y, w, h, r);
}

// Draws the two eyes into the buffer (no clear, no send), so other shapes can be added.
void paintEyes(int offsetX, int offsetY, int leftH, int rightH) {
  int lY = EYE_Y + offsetY + (EYE_H - leftH) / 2;
  int rY = EYE_Y + offsetY + (EYE_H - rightH) / 2;
  roundBox(LEFT_X + offsetX, lY, EYE_W, leftH, EYE_R);
  roundBox(RIGHT_X + offsetX, rY, EYE_W, rightH, EYE_R);
}

void drawEyes(int offsetX, int offsetY, int leftH, int rightH) {
  u8g2.clearBuffer();
  paintEyes(offsetX, offsetY, leftH, rightH);
  u8g2.sendBuffer();
}

// Sleepy face: droopy eyes, 0-3 "z"s floating up on the right, and a yawning
// mouth (mouth = 0 means closed).
void drawSleepy(int zs, int mouth, int eyeH) {
  u8g2.clearBuffer();
  paintEyes(0, 6, eyeH, eyeH);
  if (mouth > 0) u8g2.drawFilledEllipse(64, 54, mouth * 2 / 3 + 1, mouth, U8G2_DRAW_ALL);
  if (zs > 0) {
    u8g2.setFont(u8g2_font_6x10_tf);
    u8g2.drawStr(96, 28, "z");
  }
  if (zs > 1) {
    u8g2.setFont(u8g2_font_helvB10_tf);
    u8g2.drawStr(103, 21, "Z");
  }
  if (zs > 2) {
    u8g2.setFont(u8g2_font_helvB14_tf);
    u8g2.drawStr(112, 12, "Z");
  }
  u8g2.sendBuffer();
}

// r is the size of the heart; 8 matches the original resting size.
void drawHeart(int cx, int cy, int r) {
  u8g2.drawDisc(cx - r, cy - r * 3 / 4, r);
  u8g2.drawDisc(cx + r, cy - r * 3 / 4, r);
  u8g2.drawTriangle(cx - (2 * r - 1), cy - r * 3 / 8, cx + (2 * r - 1), cy - r * 3 / 8, cx, cy + 2 * r);
}

void drawHearts(int r) {
  u8g2.clearBuffer();
  drawHeart(LEFT_X + EYE_W / 2, EYE_Y + EYE_H / 2, r);
  drawHeart(RIGHT_X + EYE_W / 2, EYE_Y + EYE_H / 2, r);
  u8g2.sendBuffer();
}

// offsetX keeps the eyes where they are (centre, or off to one side) while they blink.
void blink(int offsetX) {
  for (int h = EYE_H; h >= 4; h -= 10) {
    drawEyes(offsetX, 0, h, h);
    if (!wait(4)) return;
  }
  for (int h = 4; h <= EYE_H; h += 10) {
    drawEyes(offsetX, 0, h, h);
    if (!wait(4)) return;
  }
  drawEyes(offsetX, 0, EYE_H, EYE_H);  // the steps stop a little short of fully open
}

// Glance to a side, pause, and come back (used by the idle animation).
void glance(int dx, int dy, int holdMs) {
  for (int i = 0; i <= 10; i += 2) {
    drawEyes(dx * i / 10, dy * i / 10, EYE_H, EYE_H);
    if (!wait(4)) return;
  }
  if (!wait(holdMs)) return;
  for (int i = 10; i >= 0; i -= 2) {
    drawEyes(dx * i / 10, dy * i / 10, EYE_H, EYE_H);
    if (!wait(4)) return;
  }
}

void runNormal() {
  drawEyes(0, 0, EYE_H, EYE_H);
  if (!wait(700)) return;
  blink(0);
  if (mode != NORMAL) return;
  int r = random(0, 4);
  if (r == 0) glance(-15, 0, 200);
  else if (r == 1) glance(15, 0, 200);
  else if (r == 2) glance(0, -8, 150);
  // r == 3: just blink again
}

// Glides to one side, then keeps looking there and blinks every few seconds
// until another button is pressed.
void runLook(int dx) {
  for (int i = 0; i <= 10; i += 2) {
    drawEyes(dx * i / 10, 0, EYE_H, EYE_H);
    if (!wait(4)) return;
  }
  while (true) {
    if (!wait(random(1500, 3500))) return;
    blink(dx);
  }
}

// One round of: "z"s float up one at a time, then a yawn. Repeats while sleepy.
void runSleepy() {
  const int droopy = EYE_H / 3;
  for (int z = 0; z <= 3; z++) {
    drawSleepy(z, 0, droopy);
    if (!wait(z == 3 ? 900 : 700)) return;
  }
  for (int m = 2; m <= 8; m += 2) {  // mouth opens, eyes squeeze shut
    drawSleepy(3, m, max(4, droopy - m));
    if (!wait(70)) return;
  }
  if (!wait(900)) return;
  for (int m = 6; m >= 0; m -= 2) {  // mouth closes, eyes droop back
    drawSleepy(3, m, max(4, droopy - m));
    if (!wait(70)) return;
  }
}

// One double heartbeat (lub-dub), then a rest. Repeats while in love.
void runLove() {
  static const int BEAT[] = {10, 11, 9, 8, 10, 11, 9, 8};
  for (int r : BEAT) {
    drawHearts(r);
    if (!wait(70)) return;
  }
  drawHearts(8);
  wait(600);
}

void setup() {
  Serial.begin(115200);
  Serial.setTxTimeoutMs(0);  // don't block on prints when nothing is reading the port
  while (!Serial && millis() < 3000) delay(10);
  for (int i = 0; i < 3; i++) pinMode(PINS[i], INPUT_PULLUP);
  u8g2.begin();
  Serial.println("Eyes ready. UP=normal, DOWN=left (x2 = right), SELECT=sleepy, hold SELECT=love");
}

void loop() {
  pollButtons();
  drawnMode = mode;
  switch (mode) {
    case NORMAL: runNormal(); break;
    case LOOK_LEFT: runLook(-18); break;
    case LOOK_RIGHT: runLook(18); break;
    case SLEEPY: runSleepy(); break;
    case LOVE: runLove(); break;
  }
}
