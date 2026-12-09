// UtilWatch pocket pet: Ukiyo, a little bat-kitten with a bow and a crescent-moon mark. Her eyes are the home
// screen and show her mood; keep her fed, happy and rested and she grows from kitten to teen
// (1 day) to grown (3 days). She never dies: neglected, she sulks until you make it up to her.
//   Eyes:   UP tap = feed her (a 3 s "turn me!" countdown, then Treat Catch), DOWN tap = pet her, SELECT tap = her stats,
//           hold SELECT = lights out / wake her up
//   Treat Catch (portrait: turn the watch sideways): UP/DOWN move her, catch fish, onigiri and hearts, dodge the chilies.
//           30 s or 3 chilies. SELECT tap = pause, hold SELECT = quit (no reward)
//   Anywhere else: any tap goes back to her eyes.
// On startup she says hi. Left alone, the screen dims and then turns off; the first press only wakes it, and she peeks up.
// Stats are kept in flash, so she survives a reboot.
// Wiring: the perfboard build, buttons on GPIO 9/18/14 to GND, the OLED on 19/20.
// Art preview on the Mac: see tools/pet_preview.cpp.

#include <Arduino.h>
#include <U8g2lib.h>
#include <Preferences.h>
#include "button.h"

#define SDA_PIN 19
#define SCL_PIN 20

U8G2_SH1106_128X64_NONAME_F_HW_I2C u8g2(U8G2_R2, U8X8_PIN_NONE, SCL_PIN, SDA_PIN);  // R2: the OLED is turned around on the perfboard
#include "art.h"

const uint8_t PINS[3] = {9, 18, 14};  // UP (also BOOT), DOWN, SELECT
enum { UP, DOWN, SEL };
Button buttons[3];
const int LEFT_BTN = DOWN;  // in Treat Catch, this one moves her left; swap with DOWN if it feels backwards
const u8g2_cb_t *GAME_ROTATION = U8G2_R1;  // Treat Catch is portrait, held with the buttons at the bottom

const uint32_t MINUTE_MS = 60000;  // one pet minute; set to 1000 to watch her grow up in an hour
const uint32_t TEEN_AT_MIN = 24 * 60, GROWN_AT_MIN = 3 * 24 * 60;
const uint32_t DIM_MS = 20000, OFF_MS = 60000;
const uint8_t BRIGHT_CONTRAST = 255, DIM_CONTRAST = 1;
const uint32_t ROUND_MS = 30000;
const uint32_t PET_COOLDOWN_MS = 20000;  // pets closer together than this still animate but add no joy

struct Pet {
  uint8_t food = 80, joy = 80, energy = 80;
  bool asleep = false;
  uint8_t stage = KITTEN;
  uint32_t ageMin = 0;
} pet;
Preferences prefs;
bool evolvePending;

enum Screen { HELLO, EYES, STATS, PETTED, READY, GAME, RESULT, CELEBRATE, EVOLVE };
const uint32_t READY_MS = 3000;  // the "turn me!" countdown before Treat Catch
bool portrait(Screen s) { return s == READY || s == GAME; }
Screen screen = HELLO;
uint32_t screenAt, lastInputAt, peekAt, lastPetAt;
bool dimmed, off;

void go(Screen s) {
  if (portrait(s) != portrait(screen)) u8g2.setDisplayRotation(portrait(s) ? GAME_ROTATION : U8G2_R2);
  screen = s;
  screenAt = millis();
}

void add(uint8_t &stat, int d) { stat = constrain((int)stat + d, 0, 100); }

void save() { prefs.putBytes("pet", &pet, sizeof pet); }

// ---- time passing ----

// ponytail: time only passes while the watch is on; minutes spent switched off are lost. Sync the
// clock from the phone (as music/ does) and catch up on boot if that matters.
void tickMinute() {
  pet.ageMin++;
  if (pet.asleep) {
    add(pet.energy, 2);  // a full night's sleep is under an hour
    if (pet.energy == 100) pet.asleep = false;
  } else {
    if (pet.ageMin % 4 == 0) add(pet.energy, -1);  // full to empty in ~7 h awake
    if (pet.energy == 0) pet.asleep = true;        // dozes off by herself
  }
  if (pet.ageMin % 6 == 0) add(pet.food, -1);                  // full to empty in ~10 h
  if (pet.ageMin % 5 == 0) add(pet.joy, pet.food ? -1 : -2);  // hungry pets get grumpy faster
  uint8_t st = pet.ageMin >= GROWN_AT_MIN ? GROWN : pet.ageMin >= TEEN_AT_MIN ? TEEN : KITTEN;
  if (st > pet.stage) {
    pet.stage = st;
    evolvePending = true;
  }
  if (pet.ageMin % 10 == 0) save();  // ~150 flash writes a day; NVS spreads the wear
  Serial.printf("age %lu min, food %d joy %d energy %d%s\n", (unsigned long)pet.ageMin, pet.food, pet.joy, pet.energy,
                pet.asleep ? " asleep" : "");
}

Mood mood() {
  if (pet.asleep) return M_ASLEEP;
  if (pet.food < 10 && pet.joy < 10) return M_SULK;
  if (pet.food < 25) return M_HUNGRY;
  if (pet.energy < 20) return M_SLEEPY;
  if (pet.joy < 25) return M_SAD;
  return M_NORMAL;
}

// ---- Treat Catch ----

const int MAX_DROPS = 5;
struct Game {
  Drop drops[MAX_DROPS];
  float px;
  int score, hearts, lives;
  uint32_t elapsed, lastStep, nextSpawn, hurtUntil, happyUntil;
  bool paused;
  int foodGain, joyGain;
} game;

void startGame() {
  game = Game();
  game.px = GAME_W / 2;
  game.lives = 3;
  game.lastStep = millis();
  game.nextSpawn = millis() + 600;
  go(GAME);
}

void endGame() {
  game.foodGain = game.score * 5;
  game.joyGain = 5 + game.hearts * 6;  // playing is fun even with a bad score
  add(pet.food, game.foodGain);
  add(pet.joy, game.joyGain);
  add(pet.energy, -5);
  save();
  go(RESULT);
}

void stepGame(uint32_t now) {
  uint32_t dt = min<uint32_t>(now - game.lastStep, 50);
  game.lastStep = now;
  if (game.paused) return;
  game.elapsed += dt;
  int rightBtn = LEFT_BTN == UP ? DOWN : UP;
  int dir = buttons[rightBtn].down - buttons[LEFT_BTN].down;
  int rx = DIMS[pet.stage].hrx;
  game.px = constrain(game.px + dir * 0.09f * dt, rx + 1, GAME_W - rx - 2);

  if (now >= game.nextSpawn) {
    for (Drop &d : game.drops) {
      if (d.live) continue;
      int r = random(100);
      d.kind = r < 40 ? FISH : r < 68 ? ONIGIRI : r < 80 ? HEART : CHILI;
      d.x = random(7, GAME_W - 6);
      d.y = GAME_HUD;
      d.live = true;
      break;
    }
    game.nextSpawn = now + max(300, 900 - (int)(game.elapsed / 40));  // more often as the round goes on
  }
  float speed = 0.05f + game.elapsed * 0.0000017f;  // px per ms: ~2 s to fall at first, twice as fast at the end
  int catchY = GAME_HEAD_Y - DIMS[pet.stage].hry - 2;
  for (Drop &d : game.drops) {
    if (!d.live) continue;
    d.y += speed * dt;
    if (d.y >= catchY && d.y < catchY + 8 && fabsf(d.x - game.px) <= rx + 2) {
      d.live = false;
      if (d.kind == CHILI) {
        game.lives--;
        game.hurtUntil = now + 600;
      } else {
        game.score++;
        game.hearts += d.kind == HEART;
        game.happyUntil = now + 250;
      }
    } else if (d.y > GAME_H + 4) {
      d.live = false;
    }
  }
  if (game.elapsed >= ROUND_MS || game.lives == 0) endGame();
}

// ---- input ----

void onTap(int i) {
  switch (screen) {
    case EYES:
      if (pet.asleep) return;  // shh
      if (i == UP) go(READY);
      if (i == DOWN) {
        if (millis() - lastPetAt > PET_COOLDOWN_MS || !lastPetAt) add(pet.joy, 8);
        lastPetAt = millis();
        go(PETTED);
      }
      if (i == SEL) go(STATS);
      break;
    case GAME:
      if (i == SEL) game.paused = !game.paused;
      break;
    case READY: startGame(); break;  // skip the countdown
    case RESULT: go(game.score >= 10 ? CELEBRATE : EYES); break;
    default: go(EYES);
  }
}

void onHold(int i) {
  if (i != SEL) return;  // UP/DOWN holds only matter in the game, which reads them directly
  if (screen == EYES) {
    pet.asleep = !pet.asleep;
    save();
  } else {
    go(EYES);  // quitting the game this way gives no reward
  }
}

void wake() {
  if (off) {
    u8g2.setPowerSave(0);
    peekAt = millis();
    go(EYES);
  }
  u8g2.setContrast(BRIGHT_CONTRAST);
  dimmed = off = false;
}

void pollButtons() {
  uint32_t now = millis();
  for (int i = 0; i < 3; i++) {
    ButtonEvent e = buttons[i].update(digitalRead(PINS[i]) == LOW, now);
    if (e == NO_EVENT) continue;
    lastInputAt = now;
    if (e == PRESSED && dimmed) {  // this press only wakes the screen
      wake();
      buttons[i].ignored = true;
    }
    if (e == TAPPED) onTap(i);
    if (e == HELD) onHold(i);
  }
}

void pollIdle(uint32_t now) {
  if (screen == GAME && !game.paused) lastInputAt = now;  // no dimming mid-round
  if (!dimmed && now - lastInputAt > DIM_MS) {
    dimmed = true;
    u8g2.setContrast(DIM_CONTRAST);
    if (screen != GAME) go(EYES);
  }
  if (!off && now - lastInputAt > OFF_MS) {
    off = true;
    u8g2.setPowerSave(1);
  }
}

// ---- the eyes: blinks, glances and the odd smile, all from the clock ----

int lookX, lookY;
uint32_t nextLookAt, blinkAt, smileUntil;

void drawEyes(uint32_t now) {
  if (now >= nextLookAt) {
    int r = random(6);
    lookX = r < 2 ? 0 : random(-10, 11);
    lookY = r < 2 ? 0 : random(-5, 6);
    if (r == 5 && pet.joy >= 70) smileUntil = now + 1200;  // a happy pet smiles at you now and then
    nextLookAt = now + random(1500, 4000);
    if (random(3) == 0) blinkAt = now;
  }
  if (now - blinkAt > 3000 + random(2000)) blinkAt = now;
  uint32_t b = now - blinkAt;
  int open = b < 160 ? abs(80 - (int)b) * 100 / 80 : 100;
  int dy = now - peekAt < 500 ? 40 * (500 - (now - peekAt)) / 500 : 0;  // rising up from the bottom
  Mood m = mood();
  if (m == M_NORMAL && now < smileUntil) m = M_HAPPY;
  drawEyesScreen((Stage)pet.stage, m, open, lookX, lookY, dy, now);
}

// ---- main ----

void setup() {
  Serial.begin(115200);
  Serial.setTxTimeoutMs(0);  // don't block on prints when nothing is reading the port
  for (int i = 0; i < 3; i++) pinMode(PINS[i], INPUT_PULLUP);
  u8g2.begin();
  u8g2.setFontMode(1);
  u8g2.sendF("c", 0xA7);  // inverse display: art.h draws ink, which shows black on a white screen
  prefs.begin("ukiyo");
  if (prefs.getBytesLength("pet") == sizeof pet) prefs.getBytes("pet", &pet, sizeof pet);
  randomSeed(esp_random());
  lastInputAt = peekAt = millis();
  Serial.printf("Ukiyo: %s, age %lu min\n", STAGE_NAMES[pet.stage], (unsigned long)pet.ageMin);
}

void loop() {
  uint32_t now = millis();
  static uint32_t minuteAt = now, drawnAt;
  if (now - minuteAt >= MINUTE_MS) {
    minuteAt += MINUTE_MS;
    tickMinute();
  }
  pollButtons();
  pollIdle(now);
  if (evolvePending && screen == EYES) {
    evolvePending = false;
    wake();
    lastInputAt = now;
    go(EVOLVE);
  }
  if (screen == GAME) stepGame(now);

  uint32_t t = now - screenAt;
  if (screen == PETTED && t > 1800) go(EYES);
  if (screen == RESULT && t > 2500) go(game.score >= 10 ? CELEBRATE : EYES);
  if (screen == CELEBRATE && t > 2600) go(EYES);
  if (screen == EVOLVE && t > 3500) go(EYES);
  if (screen == READY && t > READY_MS) startGame();
  if (screen == HELLO && t > 3200) {
    peekAt = now;
    go(EYES);
  }
  if (screen == STATS && t > 8000) go(EYES);

  if (off || now - drawnAt < 33) return;
  drawnAt = now;
  t = now - screenAt;
  Stage st = (Stage)pet.stage;
  u8g2.clearBuffer();
  switch (screen) {
    case EYES: drawEyes(now); break;
    case STATS: drawStatus(st, pet.food, pet.joy, pet.energy, pet.ageMin, pet.asleep, t); break;
    case PETTED: drawPetted(st, t); break;
    case GAME: {
      Face f = now < game.hurtUntil ? F_BLEGH : now < game.happyUntil ? F_HAPPY : F_NORMAL;
      drawGame(st, (int)game.px, game.drops, MAX_DROPS, game.score, game.lives, ROUND_MS - min(game.elapsed, ROUND_MS), ROUND_MS, f,
               game.paused);
      break;
    }
    case RESULT: drawResult(st, game.score, game.foodGain, game.joyGain); break;
    case CELEBRATE: drawCelebrate(st, t); break;
    case EVOLVE: drawEvolve(st, t); break;
    case HELLO: drawHello(st, t); break;
    case READY: drawReady(st, t, READY_MS); break;
  }
  u8g2.sendBuffer();
}
