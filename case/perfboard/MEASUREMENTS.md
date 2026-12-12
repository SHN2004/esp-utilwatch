# Perfboard watch: as-built measurements

Caliper readings of the real board, used by `case.py`. Update this file first, then the constant it names.

## How to read the numbers

- Hold the board screen up, buttons on the right.
- **Left edge** = the USB side (9 o'clock). **Top edge** = above the OLED (12 o'clock). Neither will be cut.
- **Heights** are from the **underside of the perfboard**: up is positive, down (toward the wrist) is negative.
- **Positions** are from the left edge (x) and the top edge (row), in mm. `case.py` uses the same origin.
- The right side (edge-connector strip) and the bottom (lettered strip) will be cut off, so nothing is measured from them.

## Heights

| What | Value | In `case.py` | Notes |
|---|---|---|---|
| Board thickness | 1.6 | `BOARD_T` | |
| Button stem tip, not pressed | +7.5 | `STEM_TOP` | red cap |
| OLED glass top, wire end (6 o'clock) | +6.7 | `GLASS_TOP` (via `OLED_Z`) | |
| OLED glass top, far end (12 o'clock) | +5.3 | not modelled | the OLED droops 1.4 mm; the window clears it |
| Wires on the OLED pins, highest point | +8.5 to +8.6 | `WIRE_TOP` = 8.6 | can't be flattened; sets the case face height |
| ESP32 outer face | -3.0 to -3.3 | `ESP_FACE` = -3.54 | model is 0.24 deeper; harmless, the battery sets the back |
| ESP32 board alone | 1.2 thick | | |
| USB-C shell bottom | -7.4 | `USB` z0 = `BOARD_T` - 9.0 | read as 9.0 from the board's top face, jaws at the port |

Discarded: 13.9 mm from the glass to the USB bottom. The jaws were about 20 mm apart along the board, so the reading was skewed.

## Buttons

Body is 5.8 mm square. All three line up left to right.

| Reading | Value |
|---|---|
| Left edge to right side of the bodies | 46.1 |
| Top edge to upper side of Up / Select / Down | 6.9 / 17.0 / 25.6 |
| Upper side of Up to lower side of Select | 16.0 |
| Upper side of Select to lower side of Down | 14.5 |
| Upper side of Up to lower side of Down | 24.7 |

Derived centres, in `case.py` as `BUTTON_X` and `BUTTON_ROWS`:

| Button | x (from left edge) | row (from top edge) |
|---|---|---|
| Up | 43.2 | 9.8 |
| Select | 43.2 | 20.0 |
| Down | 43.2 | 28.7 |

- Up to Select is 10.2 mm (4 holes), as planned. Select to Down is 8.7 mm (3.5 holes), not the planned 10.16.
- x is 1.3 mm more than the hole-grid model (41.91), so the left margin of the real board is about half a hole spacing wider than modelled.
- Up and Select sit 2.2 mm further from the top edge than the hole-grid model: about one row lower than the plan (see OLED below: the top margin itself is as modelled).

## OLED

| Reading | Value | In `case.py` |
|---|---|---|
| Top edge to the lower side of the glass | 28.9 | `GLASS` row1 (model had 29.0) |
| Fit-test window upper edge past the OLED glass upper edge | 3.5 | `GLASS` row0 moved 6.0 to 9.5; bottom edges align |
| Fourth fit test: still a band above the dark area | about 1 | `GLASS` row0 = 28.9 - 18.4 = 10.5: the window now frames the dark area, not the whole glass |
| Top edge to the lower side of the blue OLED board | 34.6 | the "OLED" box in `parts_inside` (model had 36.1) |
| Top edge to the upper side of the blue OLED board | 0 (flush) | the "OLED" box starts at row 0 (model had 2.6). Seen on the first fit test: the shell's hold-down rib hit the OLED |
| Left edge to the right side of the glass | 36.8 | `GLASS` x1 (model had 34.2) |
| Glass, left to right | 34.3 | `GLASS` x0 = 36.8 - 34.3 = 2.5 (model had 33.0 wide) |
| Glass, top to bottom | 18.4 | the dark screen area: sets `GLASS` row0 |

In rows the glass is within 0.1 mm of the hole-grid model, so the top margin is as modelled. In x the glass is 1.3 mm right of the model, the same as the buttons: the first column of holes is 2.54 mm from the left edge, not 1.27. `case.py` carries this as `XO` = 1.27, added to every hole-placed part (ESP32, USB, slider, wires, posts). The buttons' 2.2 mm row offset is therefore the buttons themselves: Up and Select sit about one row lower than the plan.

## USB port

| Reading | Value | In `case.py` |
|---|---|---|
| Top edge to the far side of the USB shell (underneath) | 33.2 | `USB` row1 (model had 33.21) |
| USB shell width | 9.0 | `USB` row0 = 33.2 - 9.0 = 24.2 (model had 8.0 wide) |

## Slide switch

| Reading | Value | In `case.py` |
|---|---|---|
| Top edge to upper / lower edge of metal body | 31.0 / 35.2 | `SLIDER_ROW` = 33.1 (centre), no `FIT` |
| Left edge to left / right end of metal body | 39.7 / 48.5 | `SLIDER_BODY`. Sets the inner right wall: the cut must stay right of 48.5 |
| Lever slid left: left edge to its left / right side | 42.7 / 44.2 | `LEVER_X`; lever is 1.5 wide |
| Lever slid right: left edge to its right side | 45.6 | `LEVER_X`; travel 1.4, the slot is centred on 44.15 |
| Underside of board to lever tip | 8.7 | `LEVER_TOP` (model had 8.0) |

The lever moves along x (left to right).

## OLED wire bundle (top side, along 6 o'clock)

| Reading | Value | In `case.py` |
|---|---|---|
| Left edge to the bundle's right end | 33.1 | `WIRES` x1 (photo estimate was 35.3) |
| Top edge to the bundle's upper side | 31.0 | `WIRES` row0 |
| Past the bottom edge | nothing | |

## Underside

| Reading | Value | In `case.py` |
|---|---|---|
| Battery label | 502030P | |
| Battery, itself | 30 x 19.2 x 4.5 | |
| OLED glass far end (+5.3) to battery bottom | 9.8 | bottom at -4.5, so the battery sits flat on the board: `BATT_TOP` = 0 |
| OLED glass to battery, second reading | 10.3 | `BATT_T` = 5.0: the deepest the two readings allow (-5.0), covers tilt and swelling |
| OLED glass (wire end) to USB-C shell bottom | 14.1 | USB bottom at -7.4, as modelled |
| USB-C shell vs left edge | flush | as modelled |

Battery placement under the board (x 4 to 34, rows 0 to 19.2) is still estimated.

## Check on `FIT`

Top edge to the lower side of Up's body: 12.2. That is 0.5 mm less than the original readings give (6.9 + 5.8 = 12.7), not the 1.3 mm `FIT` applies. The third fit test showed the buttons lined up with `FIT` = -1.3, so the fit test wins and `FIT` stays.

## Board outline (cut)

| Reading | Value | In `case.py` |
|---|---|---|
| Left edge to cut edge, near top / near bottom | 48.6 / 49.5 | `BOARD_W` = 49.5: the cut is angled, so the wall clears the wider end |
| Top edge to bottom edge, left / right end | 40.6 / 40.0 | `BOARD_H` = 40.6 |

The board is located by its left and top edges, so the extra room at the narrower corners doesn't let it shift.

## Still to measure

- Underside: board top face to the lowest wire loop or joint (not the battery, ESP32 or USB). Must be 6.6 or less

`case.py` reserves a conservative underside wiring envelope down to the 6.6 mm limit, with 0.3 mm clearance above the back plate, and includes it in the collision check. This is a design limit, not a measurement of the assembled board; measure the real underside before printing if any lead may hang lower.

## Build notes

- First fit test (uncut) did not seat: the 12 o'clock rib ran the full width over rows 0.2 to 2.3, where the OLED board is. The rib is now only on the bare corner above Up (x 38.5 to 46.5).
- The case face is flat at 9.3 mm rather than ridged over the wires: the shell prints face down.
- Second fit test (rib moved) seated. Seen through the face: the three stems sat about 1.3 mm nearer 12 o'clock than their tabs, and about 1.5 mm of blue OLED board showed below the glass in the window. So the readings taken from the top edge (buttons, glass) are about 1.3 mm larger than where the parts sit in the case. Cause not found. `case.py` carries this as `FIT` = -1.3 on `BUTTON_ROWS`, `GLASS` rows and the wire pocket's upper side. To confirm: clamp top edge to the lower side of Up's body (expect about 11.4; 12.7 would mean the original readings were right).
- Same test: a gap stayed between the board's left edge and the left wall. The OLED wires reach further left than the pocket did; the pocket now runs to the left wall (`WIRES` x0 = 0.2).
- Button pads are now 3.0 x 4.4 mm bars instead of 3 mm discs.
- Third fit test: buttons line up. Side photo: the gap from stem to face is about 0.3 mm larger at Up than at Select, and smaller at Down, so the board tilts away from the face at 12 o'clock (estimated from a photo, not measured). Up needed a hard push. `PAD_GAP` now makes Up's pad 0.3 mm longer. `TAB_T` stays 0.8: the user found the bending force fine on Select and Down, only the distance at Up was wrong.
- Fourth fit test (cut board): Up hard to press again. The 12 o'clock rib was taken to hold the face high there; `RIB_SHORT` = 0.5 lowers it (user's call, after 0.3 was suggested). Same test: the slider lever caught the slot, and the plate had to be pushed down over it; the slot now runs 1 mm further toward 6 o'clock.
- Fifth fit test: the lever ground on the slot's 6 o'clock edge and barely reached the face. `FIT` doesn't apply to the slider: the slot is back at the measured 33.1, with 1 mm round the lever's travel and a 45-degree bevel on the face.
- First full print (strong settings): the back plate's 6 o'clock hook snapped. Replaced by two more M2.5 × 5 countersunk screws in the 6 o'clock lugs (four in all). The back plate's centre pad hit a resistor beside the ESP32, so it's gone. Buttons were hard to press even with the board pushed against the face, so stiffness rather than gap: the tabs now hinge at x 49.5, not 47.8 (about 2.6× softer). The slider lever still sits 0.6 mm under the face. The face height is set by the OLED wires, so the lever gets a glued nub instead.
