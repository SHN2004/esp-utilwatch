"""
UtilWatch MK-II "EVA" case: angular shell with the screen, buttons, slider and OLED wires open through a 7.2 mm face,
and an optional glue-on cap over the wires. Same board and measurements as case.py.
  uv run --with build123d python case/perfboard/case_eva.py
Writes case/perfboard/build/eva/: shell, back, wire shroud, fit test, print plate, and viewer.html with both designs
(run case.py first: the viewer takes the original from build/watch.glb).
"""
import base64
import json
import math
from pathlib import Path
from build123d import (
    Align, Axis, Box, Color, Compound, Cone, Cylinder, Plane, Polygon, Pos,
    Rectangle, Circle, export_gltf, export_stl, extrude, loft, BuildPart, BuildSketch
)

OUT = Path(__file__).parent / "build" / "eva"

# ---- Exact measured watch internals (verbatim from MEASUREMENTS.md / case.py) ----
P = 2.54
XO = 1.27
def hx(c): return 1.27 + XO + P * (c - 1)
def hr(r): return 1.27 + P * (r - 1)

BOARD_W, BOARD_H, BOARD_T = 49.5, 40.6, 1.6
UNDERSIDE_WIRE_DEPTH_LIMIT = 6.6
UNDERSIDE_WIRE_BOTTOM = BOARD_T - UNDERSIDE_WIRE_DEPTH_LIMIT  # -5.0
UNDERSIDE_WIRE_X = (4.0, 44.0)
OLED_Z, OLED_PCB_T, GLASS_T = 4.0, 1.2, 1.5
FIT = -1.3
GLASS = (2.5, 36.8, 10.5 + FIT, 28.9 + FIT)                   # x: 2.5..36.8, row: 9.2..27.6
GLASS_TOP, WIRE_TOP = OLED_Z + OLED_PCB_T + GLASS_T, 8.6      # 6.7, 8.6
WIRES = (0.2, 33.1, 31.0 + FIT, 38.9)                         # x: 0.2..33.1, row: 29.7..38.9
BUTTON_ROWS = [9.8 + FIT, 20.0 + FIT, 28.7 + FIT]             # [8.5, 18.7, 27.4]
BUTTON_X, STEM_TOP, STEM_D = 43.2, 7.5, 3.5
SLIDER_BODY, LEVER_X = (39.7, 48.5), (42.7, 45.6)
SLIDER_X, SLIDER_ROW, LEVER_TOP = sum(LEVER_X) / 2, 33.1, 8.7
ESP_FACE = -3.54
USB = (-1.5 + XO, 6.0 + XO, 24.2, 33.2, BOARD_T - 9.0, ESP_FACE)  # z0 = -7.4
BATT_TOP, BATT_T = 0.0, 5.0
LOWEST = min(ESP_FACE - 1.1, BATT_TOP - BATT_T)               # -5.0
PAD_GAP = [-0.15, 0.15, 0.15]

# ---- Ultra-Compact EVA / Cyberpunk Exoskeleton Parameters ----
GAP = 0.3                   # the printed case.py fits well at 0.3
WALL = 1.20                 # 3 exact 0.4mm perimeters (down from 2.0mm)
TOP_T = 1.20
BACK_T = 1.5                # the USB shell reaches -7.4 anyway, so this costs no thickness; 0.9 let the screw heads pull through
STRAP_W = 20.3
LUG = 4.2                   # compact tapered EVA lugs (down from 6.2mm)
BAR_GAP = 2.5               # spring bar center to body wall
BAR_HOLE, BAR_DEPTH = 1.25, 2.0

TOP_OUT = 7.2               # just 0.5mm above OLED glass (down from 9.3mm!)
TOP_IN = TOP_OUT - TOP_T    # 6.0mm (clears OLED PCB 5.2, buttons 4.85, slider body 5.0)
BACK_IN = LOWEST - 0.3      # -5.3mm (exact 0.3mm underside wire clearance)
BACK_OUT = BACK_IN - BACK_T # -6.8: the USB shell stands 0.6 proud of the back

assert (UNDERSIDE_WIRE_BOTTOM - BACK_IN) >= 0.3 - 1e-9

IX0, IX1 = -GAP, max(BOARD_W, SLIDER_BODY[1]) + GAP           # -0.25 .. 49.75
IR0, IR1 = -GAP, BOARD_H + GAP                                # -0.25 .. 40.85
BX0, BX1 = IX0 - WALL, IX1 + WALL                             # -1.45 .. 50.95 (W = 52.4mm)
BR0, BR1 = IR0 - WALL, IR1 + WALL                             # -1.45 .. 42.05 (Body L = 43.5mm)
OR0, OR1 = BR0 - LUG, BR1 + LUG                               # -5.65 .. 46.25 (Total L = 51.9mm)
CX = (BX0 + BX1) / 2                                          # 24.75
CR = (BR0 + BR1) / 2                                          # 20.30

# Tapered EVA shoulder lugs (narrower than body, eliminating the 4 bulky outer corners)
LUG_HALF_ROOT = STRAP_W / 2 + 7.5   # 17.65 -> 35.3mm wide at body root
LUG_HALF_TIP = STRAP_W / 2 + 4.8    # 14.95 -> 29.9mm wide at lug tip
CORNER_CHAMFER = 1.3                # leaves 0.78 mm of wall at the cavity's corners (4.2 cut into the board, 1.9 left 0.28)

# 4 x M2.5 x 5mm countersunk screws tucked cleanly into the lug roots (clear of spring bar holes)
SCREW_DX = STRAP_W / 2 + 3.75       # 0.7 mm clear of the spring bar holes; further out the countersink broke out of the tapered lug
SCREW_DR = 1.2                      # into the lug past the body wall
SCREWS = [(CX - SCREW_DX, BR0 - SCREW_DR), (CX + SCREW_DX, BR0 - SCREW_DR),
          (CX - SCREW_DX, BR1 + SCREW_DR), (CX + SCREW_DX, BR1 + SCREW_DR)]
PILOT_D, SCREW_D, HEAD_D, HEAD_T = 2.1, 2.75, 5.0, 1.15

BAR_ROWS = (BR0 - BAR_GAP, BR1 + BAR_GAP)
BAR_Z = BACK_IN + 2.4               # -2.9mm

BEVEL_TOP, BEVEL_BACK = 0.9, 0.45
RIB_SHORT = 0.5


def bx(x0, x1, r0, r1, z0, z1):
    return Pos((x0 + x1) / 2, -(r0 + r1) / 2, z0) * Box(
        x1 - x0, r1 - r0, z1 - z0, align=(Align.CENTER, Align.CENTER, Align.MIN)
    )


def cyl(x, r, z0, z1, d):
    return Pos(x, -r, z0) * Cylinder(d / 2, z1 - z0, align=(Align.CENTER, Align.CENTER, Align.MIN))


def exo_polygon_pts(inset=0.0):
    """
    Signature EVA-01 / Cyberpunk angular mecha outline:
    Chamfered octagonal body with sleek tapered dual-pylon strap lugs at 12 & 6 o'clock.
    Coordinates in (X, Y) where Y = -row.
    """
    x0, x1 = BX0 + inset, BX1 - inset
    y_top = -BR0 - inset       # 12 o'clock body wall (+Y)
    y_bot = -BR1 + inset       # 6 o'clock body wall (-Y)
    y_ltop = -OR0 - inset      # 12 o'clock lug tip (+Y)
    y_lbot = -OR1 + inset      # 6 o'clock lug tip (-Y)
    c = max(1.0, CORNER_CHAMFER - inset * 0.4)
    lr = LUG_HALF_ROOT - inset * 0.6
    lt = LUG_HALF_TIP - inset * 0.8

    # Trace clockwise starting from top-left lug tip
    return [
        (CX - lt, y_ltop),
        (CX + lt, y_ltop),
        (CX + lr, y_top),
        (x1 - c, y_top),
        (x1, y_top - c),
        (x1, y_bot + c),
        (x1 - c, y_bot),
        (CX + lr, y_bot),
        (CX + lt, y_lbot),
        (CX - lt, y_lbot),
        (CX - lr, y_bot),
        (x0 + c, y_bot),
        (x0, y_bot + c),
        (x0, y_top - c),
        (x0 + c, y_top),
        (CX - lr, y_top),
    ]


def outline(z0, z1, top=0.0, bottom=0.0):
    def sec(z, ins):
        return Plane.XY.offset(z) * Polygon(*exo_polygon_pts(ins), align=None)
    zs = ([(z0, bottom)] if bottom else []) + [(z0 + bottom, 0.0), (z1 - top, 0.0)] + ([(z1, top)] if top else [])
    return loft([sec(z, i) for z, i in zs], ruled=True)


def strap_gaps(z0, z1):
    return [
        bx(CX - STRAP_W / 2, CX + STRAP_W / 2, r0, r1, z0, z1)
        for r0, r1 in ((OR0 - 1.0, BR0), (BR1, OR1 + 1.0))
    ]


def bar_holes():
    holes = []
    for r in BAR_ROWS:
        for x0 in (CX - STRAP_W / 2 - BAR_DEPTH, CX + STRAP_W / 2 - 0.01):
            holes.append(
                Pos(x0, -r, BAR_Z)
                * Cylinder(BAR_HOLE / 2, BAR_DEPTH + 0.01, rotation=(0, 90, 0),
                           align=(Align.CENTER, Align.CENTER, Align.MIN))
            )
    return holes


def ramp(end):
    """45-degree sloped lug ramps so the shell prints face-down with ZERO supports."""
    edge = BR0 if end == 12 else BR1
    s = 1 if end == 12 else -1
    y0, run = -edge + s * BEVEL_TOP, LUG + BEVEL_TOP + 1.5
    pts = [(y0, TOP_OUT), (y0 + s * run, TOP_OUT - run),
           (y0 + s * run, TOP_OUT + 1.5), (y0, TOP_OUT + 1.5)]
    tri = Polygon(*(pts if s > 0 else pts[::-1]), align=None)
    return Pos(BX0 - 2, 0, 0) * extrude(Plane.YZ * tri, BX1 - BX0 + 4)


def window():
    """Chamfered HUD visor opening for the OLED glass."""
    x0, x1, r0, r1 = GLASS
    x, r = (x0 + x1) / 2, (r0 + r1) / 2
    w, h = x1 - x0 + 0.6, r1 - r0 + 0.6
    lip = min(TOP_OUT - GLASS_TOP, 0.5)
    lo = Plane.XY.offset(TOP_OUT - lip) * Pos(x, -r) * Rectangle(w, h)
    hi = Plane.XY.offset(TOP_OUT + 0.02) * Pos(x, -r) * Rectangle(w + 2 * lip, h + 2 * lip)
    return bx(x - w / 2, x + w / 2, r - h / 2, r + h / 2, TOP_IN - 0.05, TOP_OUT - lip + 0.02) + loft([lo, hi])


def bevel_rect_cut(x0, x1, r0, r1, z_bot, z_top, bev=0.5):
    """Through-cut with a crisp 45-degree chamfer on the top face (support-free face-down print)."""
    cx, cr = (x0 + x1) / 2, (r0 + r1) / 2
    w, h = x1 - x0, r1 - r0
    base = bx(x0, x1, r0, r1, z_bot, z_top - bev + 0.02)
    lo = Plane.XY.offset(z_top - bev) * Pos(cx, -cr) * Rectangle(w, h)
    hi = Plane.XY.offset(z_top + 0.02) * Pos(cx, -cr) * Rectangle(w + 2 * bev, h + 2 * bev)
    return base + loft([lo, hi])


def shell():
    s = outline(BACK_IN, TOP_OUT, top=BEVEL_TOP)

    s -= bx(IX0, IX1, IR0, IR1, BACK_IN - 1.0, TOP_IN)

    # Sloped lug ramps + strap cutouts + spring bar holes
    s -= ramp(12) + ramp(6)
    for g in strap_gaps(BACK_IN - 1.0, TOP_OUT + 1.0):
        s -= g
    for h in bar_holes():
        s -= h

    # 1. Chamfered OLED HUD window
    s -= window()

    # 2. Open cyberpunk wire bay over the 6 o'clock OLED wire bundle (lets main face drop to 7.2mm!)
    wx0, wx1, wr0, wr1 = WIRES
    s -= bevel_rect_cut(wx0 - 0.3, wx1 + 0.5, wr0 - 0.3, wr1 + 0.3, TOP_IN - 0.5, TOP_OUT, bev=0.45)

    # 3. Exposed Tactile Button Deck (direct click on the 3 red stems, framed by chamfered mecha ribs!)
    for r in BUTTON_ROWS:
        s -= bevel_rect_cut(BUTTON_X - 2.9, BUTTON_X + 2.9, r - 2.9, r + 2.9, TOP_IN - 0.5, TOP_OUT, bev=0.55)

    # 4. Exposed Power Slider Bay (lever pokes 1.5mm proud of face — effortless thumb slide!)
    sx0, sx1 = LEVER_X[0] - 1.1, LEVER_X[1] + 1.1
    sr0, sr1 = SLIDER_ROW - 1.9, SLIDER_ROW + 1.9
    s -= bevel_rect_cut(sx0, sx1, sr0, sr1, TOP_IN - 0.5, TOP_OUT, bev=0.55)

    # 5. Open USB-C side port bay (clears molded plug grip + USB shell)
    ux0, ux1, ur0, ur1, uz0, uz1 = USB
    s -= bx(BX0 - 2.0, IX0 + 0.5, (ur0 + ur1) / 2 - 6.2, (ur0 + ur1) / 2 + 6.2, BACK_IN - 1.0, uz1 + 2.2)

    # 6. Exposed-tech Cyberpunk Side Vent Windows (lightweight + peeks at PCB!)
    # Left wall (9 o'clock, upper half, clear of USB-C which starts at row 24.2)
    s -= bx(BX0 - 2.0, IX0 + 0.5, 5.0, 17.5, -2.5, 3.2)
    # Right wall (3 o'clock, two sleek tactical vents)
    s -= bx(IX1 - 0.5, BX1 + 2.0, 6.0, 16.5, -2.5, 3.2)
    s -= bx(IX1 - 0.5, BX1 + 2.0, 21.0, 31.5, -2.5, 3.2)

    # 7. Engraved EVA-01 / Cyberpunk Panel Lines & HUD Markings on top face (0.35mm deep)
    d = 0.35
    # Upper HUD brow groove above OLED
    s -= bx(3.0, 36.5, 2.2, 2.8, TOP_OUT - d, TOP_OUT + 0.5)
    # Diagonal NERV-style corner accents left/right of HUD brow
    s -= bx(3.0, 9.0, 4.2, 4.7, TOP_OUT - d, TOP_OUT + 0.5)
    s -= bx(30.5, 36.5, 4.2, 4.7, TOP_OUT - d, TOP_OUT + 0.5)
    # Vertical cyber-divider trench separating Screen Zone from Control Deck
    s -= bx(38.1, 38.7, 3.0, 37.5, TOP_OUT - d, TOP_OUT + 0.5)
    # Micro chevron ticks beside the 3 buttons (x=39.4)
    for r in BUTTON_ROWS:
        s -= bx(39.0, 39.7, r - 1.4, r + 1.4, TOP_OUT - d, TOP_OUT + 0.5)

    # 8. Four M2.5 screw pilot holes in the tapered lug roots
    for x, r in SCREWS:
        s -= cyl(x, r, BACK_IN - 1.0, BACK_IN + 5.2, PILOT_D)

    # 9. Board hold-down rib at 12 o'clock (bare corner above Up button, exact measured clearance)
    s += bx(38.5, 46.5, 0.2, 2.3, BOARD_T + RIB_SHORT, TOP_IN + 0.05)

    return s


def back():
    b = outline(BACK_OUT, BACK_IN, bottom=BEVEL_BACK)
    for g in strap_gaps(BACK_OUT - 1.0, BACK_IN + 1.0):
        b -= g

    # Open USB-C corner bay (eliminates the 2mm thickness penalty across the entire watch!)
    ux0, ux1, ur0, ur1, uz0, uz1 = USB
    b -= bx(BX0 - 2.0, ux1 + 0.4, ur0 - 0.5, ur1 + 0.5, BACK_OUT - 1.0, BACK_IN + 1.0)
    # Plug grip notch on the left wall
    b -= bx(BX0 - 2.0, ux0 + 0.5, (ur0 + ur1) / 2 - 6.2, (ur0 + ur1) / 2 + 6.2, BACK_OUT - 1.0, BACK_IN + 1.0)

    # Skeletonized cyber-vents on the back plate (weight reduction + tech look, leaving strong X-truss)
    # No slots under the LiPo (x 4-34, rows 0-19.2): its pouch stays covered against the wrist
    # Right-side open electronics window (under the empty solder-joint zone, x: 35..46)
    b -= bx(35.5, 45.5, 7.0, 17.5, BACK_OUT - 1.0, BACK_IN + 1.0)
    b -= bx(35.5, 45.5, 22.0, 32.5, BACK_OUT - 1.0, BACK_IN + 1.0)
    # Lower ESP32 vent slots (keeping center support spine)
    b -= bx(11.5, 21.5, 25.0, 33.5, BACK_OUT - 1.0, BACK_IN + 1.0)

    # Board support posts at 12 o'clock (c1 r1 and c18 r1 — exact measured positions)
    b += cyl(hx(1), hr(1), BACK_IN - 0.05, 0.0, 2.6)
    b += cyl(hx(18), hr(1), BACK_IN - 0.05, 0.0, 2.6)

    # 4 x M2.5 x 5mm countersunk screw holes
    for x, r in SCREWS:
        b -= cyl(x, r, BACK_OUT - 1.0, BACK_IN + 1.0, SCREW_D)
        b -= Pos(x, -r, BACK_OUT - 0.01) * Cone(
            HEAD_D / 2, SCREW_D / 2, min(HEAD_T, BACK_T + 0.2),
            align=(Align.CENTER, Align.CENTER, Align.MIN)
        )
    return b


def wire_shroud():
    """
    Optional cap over the wire bay, glued to the face: the bay's bevelled rim on three sides, the left edge overhangs.
    (The pack's skirt was 0.14 mm thick and its flange was a loose piece, so both are gone.)
    """
    wx0, wx1, wr0, wr1 = WIRES
    ox0, ox1 = BX0 + BEVEL_TOP, wx1 + 0.5 + 0.45 + 1.0               # flush with the face's left edge; 1 mm past the bay's rim
    or0, or1 = GLASS[3] + 0.3 + 0.5 + 0.05, wr1 + 0.3 + 0.45 + 1.0    # stops short of the window's lip
    cx, cr = (ox0 + ox1) / 2, (or0 + or1) / 2
    w, h = ox1 - ox0, or1 - or0
    z_top = WIRE_TOP + 1.0  # 9.6mm peak only over this narrow armored conduit

    lo = Plane.XY.offset(TOP_OUT + 0.04) * Pos(cx, -cr) * Rectangle(w, h)
    mid = Plane.XY.offset(z_top - 0.9) * Pos(cx, -cr) * Rectangle(w, h)
    hi = Plane.XY.offset(z_top) * Pos(cx, -cr) * Rectangle(w - 1.8, h - 1.8)
    hood = loft([lo, mid, hi], ruled=True)

    shroud = hood - bx(wx0 - 0.15, wx1 + 0.95, wr0 - 0.75, wr1 + 0.75, TOP_OUT, WIRE_TOP + 0.15)   # the bay's opening at the face, up past the wires

    # 5 cyberpunk louvered vent slots along the armored spine
    for i in range(5):
        vx = wx0 + 3.2 + i * 5.8
        shroud -= bx(vx, vx + 2.2, wr0 + 2.2, wr1 - 2.2, WIRE_TOP - 0.5, z_top + 1.0)

    return shroud


def fit_plate(sh):
    """Quick 20-minute fit test: just the top armor deck from board underside up."""
    return sh & bx(BX0 - 2, BX1 + 2, OR0 - 2, OR1 + 2, 0.0, TOP_OUT + 1.0)


def parts_inside():
    joints = [bx(hx(c) - 0.9, hx(c) + 0.9, hr(r) - 0.9, hr(r) + 0.9, -1.2, 0)
              for c, r in [(16, 2), (18, 2), (16, 5), (18, 5), (16, 6), (18, 6), (16, 9), (18, 9),
                           (16, 10), (18, 10), (16, 13), (18, 13), (16, 14), (17, 14), (18, 14)]]
    return {
        "board": bx(0, BOARD_W, 0, BOARD_H, 0, BOARD_T),
        "OLED": bx(XO, 37.0, 0, 34.6, OLED_Z, OLED_Z + OLED_PCB_T)
                + bx(*GLASS, OLED_Z + OLED_PCB_T, GLASS_TOP)
                + bx(hx(6) - 1.27, hx(9) + 1.27, hr(14) - 1.27, hr(14) + 1.27, BOARD_T, OLED_Z),
        "OLED wires": bx(*WIRES, BOARD_T, WIRE_TOP),
        "edge wires": bx(12.5 + XO, 33.0 + XO, 37.0, 38.9, BOARD_T - 0.3, 2.9),
        "buttons": sum(
            (bx(BUTTON_X - 2.9, BUTTON_X + 2.9, r - 3, r + 3, BOARD_T, 4.85)
             + cyl(BUTTON_X, r, 4.85, STEM_TOP + g - 0.15, STEM_D)
             for r, g in zip(BUTTON_ROWS, PAD_GAP)),
            bx(0, 0.01, 0, 0.01, 0, 0.01)
        ),
        "slider": bx(*SLIDER_BODY, 31.0, 35.2, BOARD_T, 5)
                  + bx(*LEVER_X, SLIDER_ROW - 0.9, SLIDER_ROW + 0.9, 5, LEVER_TOP),
        "row 15 pins": bx(0.6 + XO, 24.8 + XO, hr(15) - 0.5, hr(15) + 0.5, BOARD_T, 3.6),
        "ESP32": bx(XO, 25.6 + XO, 20.21, 38.21, ESP_FACE - 1.1, 0),
        "USB-C": bx(USB[0], USB[1], USB[2], USB[3], USB[4], USB[5]),
        "battery": bx(4, 34.0, 0, 19.2, BATT_TOP - BATT_T, BATT_TOP),
        "resistors": bx(26.4 + XO, 32.7 + XO, 20.5, 24.7, -2.2, 0),
        "underside wire envelope": bx(*UNDERSIDE_WIRE_X, 0, BOARD_H, UNDERSIDE_WIRE_BOTTOM, 0),
        "joints": sum(joints[1:], joints[0]),
    }


def painted(shape, label, rgb, alpha=1.0):
    shape.label, shape.color = label, Color(*rgb, alpha)
    return shape


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    assert ((IX0 + IR0) - (BX0 + BR0 + CORNER_CHAMFER)) / math.sqrt(2) >= 0.75, "corner chamfer leaves too little wall"
    sh = shell()
    bk = back()
    ws = wire_shroud()
    inside = parts_inside()

    case_parts = {"shell": sh, "back plate": bk, "wire shroud": ws}
    names = list(case_parts)
    for i, a in enumerate(names):
        for b in names[i + 1:]:
            v = (case_parts[a] & case_parts[b]).volume
            print(f"Overlap {a} / {b}: {v:.4f} mm3")
            assert v < 0.05, f"{a} / {b} overlap {v:.2f} mm3"

    for a, s in case_parts.items():
        for b, p in inside.items():
            v = (s & p).volume
            if v >= 0.01:
                print(f"COLLISION: {a} runs into {b}: {v:.4f} mm3")
            assert v < 0.01, f"{a} runs into {b}: {v:.2f} mm3"

    for n, part in case_parts.items():                             # valid, and one piece each: no loose slivers
        assert part.is_valid and len(part.solids()) == 1, f"{n}: {len(part.solids())} solids"

    w, l, h = BX1 - BX0, OR1 - OR0, TOP_OUT - BACK_OUT
    print(f"case {w:.1f} x {l:.1f} x {h:.1f} mm (face to back); the wires stand to {WIRE_TOP} ({WIRE_TOP + 1.0} with the cap), the USB shell to {USB[4]}")

    # Export printable STLs (oriented for zero-support FDM printing)
    export_stl(Pos(0, 0, TOP_OUT) * sh.rotate(Axis.X, 180), OUT / "shell-eva.stl")
    export_stl(Pos(0, 0, -BACK_OUT) * bk, OUT / "back-eva.stl")
    export_stl(Pos(0, 0, WIRE_TOP + 1.0) * ws.rotate(Axis.X, 180), OUT / "wire-shroud-eva.stl")
    export_stl(Pos(0, 0, TOP_OUT) * fit_plate(sh).rotate(Axis.X, 180), OUT / "fit-test-eva.stl")
    export_stl(
        Compound(children=[
            Pos(0, 0, TOP_OUT) * sh.rotate(Axis.X, 180),
            Pos(w + 6, OR0 + OR1, -BACK_OUT) * bk,
            Pos(w + 6, -(OR1 + 14), WIRE_TOP + 1.0) * ws.rotate(Axis.X, 180),
        ]),
        OUT / "print-plate-eva.stl"
    )

    # Export multi-color EVA-01 GLB for interactive 3D viewer
    view = Compound(label="UtilWatch", children=[        # the viewer finds the case by these names
        painted(sh, "Shell", (0.48, 0.25, 0.78)),       # EVA-01 Unit-01 Purple
        painted(bk, "Back plate", (0.12, 0.13, 0.16)),         # Matte Carbon Black
        painted(ws, "Wire shroud", (0.28, 0.92, 0.22)),     # EVA-01 Neon Acid Green
        *[painted(p, n, rgb) for n, p, rgb in [
            ("Perfboard", inside["board"], (0.10, 0.44, 0.28)),
            ("OLED", inside["OLED"], (0.08, 0.18, 0.52)),
            ("OLED Wires", inside["OLED wires"], (0.95, 0.52, 0.12)),   # EVA Orange Accent
            ("Buttons", inside["buttons"], (0.85, 0.14, 0.18)),         # Red tactile caps!
            ("Slider", inside["slider"], (0.78, 0.80, 0.84)),
            ("ESP32-C6", inside["ESP32"] + inside["USB-C"], (0.09, 0.10, 0.12)),
            ("LiPo", inside["battery"], (0.72, 0.74, 0.78)),
            ("Resistors", inside["resistors"], (0.85, 0.76, 0.60)),
        ]]
    ])
    export_gltf(view, str(OUT / "watch-eva.glb"), binary=True, linear_deflection=0.02, angular_deflection=0.2)
    import case as original                                           # constants only: its geometry is built under its own __main__
    designs = [{"id": "original", "name": "Original", "glb": OUT.parent / "watch.glb",
                "dims": [original.OX1 - original.OX0, original.OR1 - original.OR0, original.TOP_OUT - original.BACK_OUT]},
               {"id": "eva", "name": "EVA compact", "glb": OUT / "watch-eva.glb", "dims": [w, l, h]}]
    for d in designs:
        d["glb"] = base64.b64encode(d["glb"].read_bytes()).decode()
        d["dims"] = [round(v, 1) for v in d["dims"]]
    page = (Path(__file__).parent / "viewer.html").read_text()      # the same viewer as case.py, with both designs inside
    (OUT / "viewer.html").write_text(page.replace("/*DESIGNS*/", json.dumps(designs)))
