// Bench test after step 7: scans I2C, draws an upright test screen, and reads the battery divider.
#include <Arduino.h>
#include <Wire.h>
#include <U8g2lib.h>

#define SDA_PIN 19
#define SCL_PIN 20
#define BAT_PIN 6
U8G2_SH1106_128X64_NONAME_F_HW_I2C u8g2(U8G2_R2, U8X8_PIN_NONE, SCL_PIN, SDA_PIN);
int found = -1;

void setup() {
  Serial.begin(115200);
  delay(1500);
  Wire.begin(SDA_PIN, SCL_PIN);
  for (int a = 1; a < 127; a++) {
    Wire.beginTransmission(a);
    if (Wire.endTransmission() == 0) { Serial.printf("I2C device at 0x%02X\n", a); found = a; }
  }
  if (found < 0) Serial.println("No I2C device: check the four OLED wires (SDA 19, SCL 20, GND, 3V3)");
  u8g2.begin();
}

void loop() {
  uint32_t mv = 0;
  for (int i = 0; i < 16; i++) mv += analogReadMilliVolts(BAT_PIN);
  mv = mv / 16 * 2;
  u8g2.clearBuffer();
  u8g2.drawFrame(0, 0, 128, 64);                       // all four edges should show
  u8g2.drawTriangle(64, 3, 58, 12, 70, 12);            // points to 12 o'clock when upright
  u8g2.setFont(u8g2_font_6x10_tf);
  u8g2.drawStr(34, 26, "OLED OK");
  u8g2.setCursor(10, 42); u8g2.printf("I2C 0x%02X", found);
  u8g2.setCursor(10, 56); u8g2.printf("B+ %lu mV  %lus", mv, millis() / 1000);
  u8g2.sendBuffer();
  Serial.printf("B+ %lu mV\n", mv);
  delay(1000);
}
