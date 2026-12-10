# Printable case for the perfboard watch (one-port layout, kicad/perfboard). Two parts: a shell printed
# face down with flex buttons in its top, and a back plate with its own posts and a hook at 6 o'clock.
#   uv run --with build123d python case/perfboard/case.py
# Writes case/perfboard/build/: fit-test.stl (print first: the shell's top 7 mm), shell.stl, back.stl, and watch.glb + viewer.html to look at.
#
# Coordinates follow the solder map: x = board column direction (0 at c1's edge, 45.72 at c18's),
# row = 0 at the 12 o'clock edge to 38.1 at 6 o'clock, z = up out of the screen with the board's
# underside at 0. Measured values are recorded in MEASUREMENTS.md beside this file: change that first, then the constant here.
import base64
from pathlib import Path
from build123d import (Align, Axis, Box, Color, Compound, Cone, Cylinder, Plane, Polygon, Pos, Rectangle,
                       RectangleRounded, Circle, export_gltf, export_stl, extrude, loft)

OUT = Path(__file__).parent / "build"

# ---- the watch inside, from the solder map (kicad/perfboard/utilwatch-solder-map.html) ----
P = 2.54
XO = 1.27                                              # measured: the first column of holes is 2.54 mm from the left edge, not 1.27
def hx(c): return 1.27 + XO + P * (c - 1)
def hr(r): return 1.27 + P * (r - 1)
BOARD_W, BOARD_H, BOARD_T = 49.5, 40.6, 1.6           # measured after cutting, the larger of each pair: 48.6-49.5 wide (top-bottom), 40.6-40.0 tall (left-right)
OLED_Z, OLED_PCB_T, GLASS_T = 4.0, 1.2, 1.5           # measured: glass top 6.7 at the header end (5.3 at the drooping 12 o'clock end)
FIT = -1.3                                             # second fit test: everything measured from the top edge sat 1.3 mm nearer 12 o'clock than its reading
GLASS = (2.5, 36.8, 10.5 + FIT, 28.9 + FIT)            # the dark screen area: lower edge 28.9, 18.4 tall. The top plate clears the glass by 1.4 mm, so the window can hide its blank border
GLASS_TOP, WIRE_TOP = OLED_Z + OLED_PCB_T + GLASS_T, 8.6   # WIRE_TOP measured: the wires arch over the OLED's joints and won't flatten
WIRES = (0.2, 33.1, 31.0 + FIT, 38.9)                  # that bundle: x0, x1, row0, row1. x1 and row0 measured; nothing hangs past the 6 o'clock edge
BUTTON_ROWS = [9.8 + FIT, 20.0 + FIT, 28.7 + FIT]                      # measured from the top edge: Up, Select, Down (MEASUREMENTS.md)
BUTTON_X, STEM_TOP, STEM_D = 43.2, 7.5, 3.5            # measured from the left edge; 5.8 mm square bodies, stems up
SLIDER_BODY, LEVER_X = (39.7, 48.5), (42.7, 45.6)      # measured from the left edge: metal body, and the lever's whole travel (1.5 wide, slides 1.4)
SLIDER_X, SLIDER_ROW, LEVER_TOP = sum(LEVER_X) / 2, 33.1, 8.7   # body 31.0-35.2 from the top edge, without FIT: with it the lever ground on the slot's 6 o'clock edge
ESP_FACE = -3.54                                       # ESP32's wrist face (header plastic is 2.54 + 1 mm PCB)
USB = (-1.5 + XO, 6.0 + XO, 24.2, 33.2, BOARD_T - 9.0, ESP_FACE)  # USB-C shell: x0, x1, row0, row1, z0, z1. rows and z0 measured (9.0 below the board's top face); x from the hole grid
BATT_TOP, BATT_T = 0.0, 5.0                            # 502030P taped flat to the underside, 4.5 thick. Glass to battery read 9.8 and 10.3: deepest case 5.3 - 10.3 = -5.0 (tilt, swelling)
LOWEST = min(ESP_FACE - 1.1, BATT_TOP - BATT_T)        # the back plate's inside sits under these; the USB shell goes deeper, into a pocket

# ---- the case ----
GAP, WALL, TOP_T, BACK_T = 0.3, 2.0, 1.2, 1.2
TAB_W, TAB_T, TAB_X0, TAB_X1, CUT = 5.0, 0.8, 38.9, 46.5 + XO, 0.6  # flex buttons: a tab cut into the top, hinged at the outer edge
STRAP_W, LUG = 20.3, 6.2                               # 20 mm strap between lugs; how far the lugs reach past the body
BAR_GAP, BAR_HOLE, BAR_DEPTH = 4.1, 1.2, 2.5           # spring bar: centre to body wall (3.2 mm clear for a threaded strap), tip hole, hole depth
TOP_OUT = max(GLASS_TOP + 0.3,                         # the glass stands in the window, 0.3 mm below the face
              STEM_TOP + 0.15 + TAB_T,                 # the button tabs rest on the stems
              WIRE_TOP + 0.1 + 0.6)                    # 0.6 mm of top left over the OLED's wires: they set the height, so the face stays flat to print on
TOP_IN = TOP_OUT - TOP_T
BACK_IN = LOWEST - 0.3
BACK_OUT = min(BACK_IN - BACK_T, USB[4] - 0.3 - 0.4)   # 0.4 mm of plate left under the USB shell's pocket
IX0, IX1 = -GAP, max(BOARD_W, SLIDER_BODY[1]) + GAP
IR0, IR1 = -GAP, BOARD_H + GAP                         # the button wires along 6 o'clock (rows 37-38.9) are now inside the board's edge
OX0, OX1 = IX0 - WALL, IX1 + WALL
OR0, OR1 = IR0 - WALL - LUG, IR1 + WALL + LUG
CX = (OX0 + OX1) / 2
BEVEL_TOP, BEVEL_BACK = 1.2, 0.6                       # 45-degree edges: round the face and the wrist side (both print on the bed)
RIB_SHORT = 0.5                                        # fourth fit test: Up hard to press, the rib held the face high at 12 o'clock. Raise if Up still needs a deep push, lower if it sticks down
PAD_GAP = [-0.15, 0.15, 0.15]                            # pad to stem, per button. Third fit test: Up's stem sat about 0.3 mm lower than the others (the board tilts), so its pad is 0.3 longer
SCREWS = [(x, OR0 + 3.6) for x in (OX0 + 3.6, OX1 - 3.6)]   # M2.5 x 5 countersunk, from the back, in the 12 o'clock lugs
HOOK = (26.0 + XO, 42.0 + XO, 1.0, 2.2)                          # 6 o'clock: x0, x1, lip height above the plate, tongue height
PILOT_D, SCREW_D, HEAD_D, HEAD_T = 2.1, 2.8, 5.2, 1.2   # M2.5 cuts its own thread in the 2.1 mm pilot; 90-degree countersink


def bx(x0, x1, r0, r1, z0, z1):
    """Box between two x, two rows and two heights. Rows run toward 6 o'clock, which is -Y."""
    return Pos((x0 + x1) / 2, -(r0 + r1) / 2, z0) * Box(x1 - x0, r1 - r0, z1 - z0, align=(Align.CENTER, Align.CENTER, Align.MIN))


def cyl(x, r, z0, z1, d):
    return Pos(x, -r, z0) * Cylinder(d / 2, z1 - z0, align=(Align.CENTER, Align.CENTER, Align.MIN))


def outline(z0, z1, top=0.0, bottom=0.0, radius=3.0):
    """The case's plan shape between two heights, with an optional 45-degree bevel on its top or bottom edge."""
    def sec(z, inset):
        return Plane.XY.offset(z) * Pos(CX, -(OR0 + OR1) / 2) * RectangleRounded(OX1 - OX0 - 2 * inset, OR1 - OR0 - 2 * inset, radius - inset)
    zs = ([(z0, bottom)] if bottom else []) + [(z0 + bottom, 0), (z1 - top, 0)] + ([(z1, top)] if top else [])
    return loft([sec(z, i) for z, i in zs], ruled=True)


def strap_gaps(z0, z1):
    """The space between each pair of lugs, where the strap wraps the spring bar."""
    return [bx(CX - STRAP_W / 2, CX + STRAP_W / 2, r0, r1, z0, z1)
            for r0, r1 in ((OR0 - 1, IR0 - WALL), (IR1 + WALL, OR1 + 1))]


BAR_ROWS = (IR0 - WALL - BAR_GAP, IR1 + WALL + BAR_GAP)
BAR_Z = BACK_IN + 2.5                                  # 1.9 mm of lug under the hole: the strap pulls the bar down, across the layers


def bar_holes():
    """Blind holes for the spring bar's tips in each lug's inner face, 20 mm spring bars with 0.8-1.0 mm tips."""
    holes = []
    for r in BAR_ROWS:
        for x0 in (CX - STRAP_W / 2 - BAR_DEPTH, CX + STRAP_W / 2 - 0.01):
            holes.append(Pos(x0, -r, BAR_Z) * Cylinder(BAR_HOLE / 2, BAR_DEPTH + 0.01, rotation=(0, 90, 0), align=(Align.CENTER, Align.CENTER, Align.MIN)))
    return holes


def ramp(end):
    """Cuts the lugs at 45 degrees from the body's top edge, so the shell prints face down with no supports."""
    edge = IR0 - WALL if end == 12 else IR1 + WALL                 # the body's outer wall, as a row
    s = 1 if end == 12 else -1                                     # Y direction outward
    y0, run = -edge + s * BEVEL_TOP, LUG + BEVEL_TOP + 1           # starts BEVEL_TOP in, so it matches the side bevels
    pts = [(y0, TOP_OUT), (y0 + s * run, TOP_OUT - run), (y0 + s * run, TOP_OUT + 1), (y0, TOP_OUT + 1)]
    tri = Polygon(*(pts if s > 0 else pts[::-1]), align=None)      # same winding at both ends, or the cut lands beside the case
    return Pos(OX0 - 1, 0, 0) * extrude(Plane.YZ * tri, OX1 - OX0 + 2)


def window():
    """The screen opening: the whole glass stands in it, 0.3 mm clear all round, with a small 45-degree lip above the glass."""
    x0, x1, r0, r1 = GLASS
    x, r, w, h = (x0 + x1) / 2, (r0 + r1) / 2, x1 - x0 + 0.6, r1 - r0 + 0.6
    lip = min(TOP_OUT - GLASS_TOP, 0.6)                             # straight walls up from the glass, then the lip
    lo = Plane.XY.offset(TOP_OUT - lip) * Pos(x, -r) * Rectangle(w, h)
    hi = Plane.XY.offset(TOP_OUT + 0.01) * Pos(x, -r) * Rectangle(w + 2 * lip, h + 2 * lip)
    return bx(x - w / 2, x + w / 2, r - h / 2, r + h / 2, TOP_IN - 0.01, TOP_OUT - lip + 0.01) + loft([lo, hi])


def shell():
    s = outline(BACK_IN, TOP_OUT, top=BEVEL_TOP)
    s -= Pos(0, 0, 0) * bx(IX0, IX1, IR0, IR1, BACK_IN - 1, TOP_IN)
    s -= ramp(12) + ramp(6)
    for g in strap_gaps(BACK_IN - 1, TOP_OUT + 1):
        s -= g
    for h in bar_holes():
        s -= h
    s -= window()
    wx0, wx1, wr0, wr1 = WIRES
    s -= bx(wx0 - 0.5, wx1 + 0.5, wr0 - 0.5, IR1, TOP_IN - 0.01, WIRE_TOP + 0.1)   # pocket over the OLED's joints and their wires
    for r, gap in zip(BUTTON_ROWS, PAD_GAP):                        # flex buttons: U-shaped cut, thinned tab, pad onto the stem
        s -= bx(TAB_X0 - CUT, TAB_X1, r - TAB_W / 2 - CUT, r - TAB_W / 2, TOP_IN - 1, TOP_OUT + 1)
        s -= bx(TAB_X0 - CUT, TAB_X1, r + TAB_W / 2, r + TAB_W / 2 + CUT, TOP_IN - 1, TOP_OUT + 1)
        s -= bx(TAB_X0 - CUT, TAB_X0, r - TAB_W / 2, r + TAB_W / 2, TOP_IN - 1, TOP_OUT + 1)
        s -= bx(TAB_X0, TAB_X1, r - TAB_W / 2, r + TAB_W / 2, TOP_IN - 0.01, TOP_OUT - TAB_T)
        s += bx(BUTTON_X - 1.5, BUTTON_X + 1.5, r - 2.2, r + 2.2, STEM_TOP + gap, TOP_OUT - TAB_T + 0.01)   # pad, 4.4 mm along the rows: still on the stem if the button is 1 mm off
    sx0, sx1, sr0, sr1 = LEVER_X[0] - 1.0, LEVER_X[1] + 1.0, max(SLIDER_ROW - 2.0, 30.5), SLIDER_ROW + 2.0   # 1 mm round the lever's travel; 12 o'clock side stops at Down's tab cut
    s -= bx(sx0, sx1, sr0, sr1, TOP_IN - 1, TOP_OUT + 1)
    bevel = TOP_OUT - LEVER_TOP + 0.3                                # 45-degree edges down to just under the lever tip, so a nail reaches it; none on the 12 o'clock side (Down's tab)
    lo = Plane.XY.offset(TOP_OUT - bevel) * Pos((sx0 + sx1) / 2, -(sr0 + sr1) / 2) * Rectangle(sx1 - sx0, sr1 - sr0)
    hi = Plane.XY.offset(TOP_OUT + 0.01) * Pos((sx0 + sx1) / 2, -(sr0 + sr1 + bevel) / 2) * Rectangle(sx1 - sx0 + 2 * bevel, sr1 - sr0 + bevel)
    s -= loft([lo, hi])
    ux0, ux1, ur0, ur1, uz0, uz1 = USB                              # room for the plug's moulded grip
    s -= Pos(OX0 - 1, -(ur0 + ur1) / 2, (uz0 + uz1) / 2) * Box(IX0 - OX0 + 2, 12.4, 6.6, align=(Align.MIN, Align.CENTER, Align.CENTER))
    for x, r in SCREWS:
        s -= cyl(x, r, BACK_IN - 1, BACK_IN + 6, PILOT_D)
    s += bx(38.5, 46.5, 0.2, 2.3, BOARD_T + RIB_SHORT, TOP_IN)       # rib: holds the board down at 12 o'clock, on the bare corner above Up (the OLED is flush with the top edge)
    # marks on the buttons themselves: up, select, down
    up, down = Polygon((-1.1, -0.9), (1.1, -0.9), (0, 1.0)), Polygon((-1.1, 0.9), (1.1, 0.9), (0, -1.0))
    for r, mark in zip(BUTTON_ROWS, (up, Circle(0.9), down)):
        s -= Pos(BUTTON_X, -r, TOP_OUT - 0.3) * extrude(mark, 1, dir=(0, 0, 1))   # always up and out of the face, whatever the polygon's winding
    x0, x1, lip, tall = HOOK                                         # groove in the 6 o'clock wall for the back plate's hook
    s -= bx(x0 - 0.4, x1 + 0.4, IR1 - 0.1, IR1 + 1.0, BACK_IN + lip - 0.2, BACK_IN + tall + 0.3)  # the wall below it holds the lip
    return s


def back():
    b = outline(BACK_OUT, BACK_IN, bottom=BEVEL_BACK)
    for g in strap_gaps(BACK_OUT - 1, BACK_IN + 1):
        b -= g
    ux0, ux1, ur0, ur1, uz0, uz1 = USB
    b -= bx(OX0 - 1, ux0, (ur0 + ur1) / 2 - 6.2, (ur0 + ur1) / 2 + 6.2, BACK_OUT - 1, BACK_IN + 1)  # the plug's grip reaches 0.8 mm into the wall
    b -= bx(ux0 - 0.01, ux1 + 0.3, ur0 - 0.3, ur1 + 0.3, uz0 - 0.3, BACK_IN + 1)   # pocket: the USB shell hangs lower than everything else
    x0, x1, lip, tall = HOOK                                         # 6 o'clock hook: hooks into the wall's groove, then the plate swings shut
    b += bx(x0, x1, IR1 - 1.0, IR1 - 0.1, BACK_IN, BACK_IN + tall) + bx(x0, x1, IR1 - 0.1, IR1 + 0.8, BACK_IN + lip, BACK_IN + tall)
    b += cyl(hx(1), hr(1), BACK_IN, 0, 2.6) + cyl(hx(18), hr(1), BACK_IN, 0, 2.6)  # posts: push the board up at 12 o'clock
    b += bx(27.5 + XO, 33.5 + XO, 25, 31, BACK_IN, 0)                         # and beside the ESP32, where the spacer was
    for x, r in SCREWS:
        b -= cyl(x, r, BACK_OUT - 1, BACK_IN + 1, SCREW_D) + Pos(x, -r, BACK_OUT - 0.01) * Cone(HEAD_D / 2, SCREW_D / 2, HEAD_T, align=(Align.CENTER, Align.CENTER, Align.MIN))
    return b


def fit_plate(sh, uncut=False):
    """The shell from the board's underside up: a short print to drop over the real board first. It sits on the rib, at the real height.
    uncut: for the board before its 3 o'clock and 6 o'clock strips are cut off. No walls on those two sides, so it locates on the left and top edges only."""
    p = sh & bx(OX0 - 1, OX1 + 1, OR0 - 1, OR1 + 1, 0, TOP_OUT + 1)
    if uncut:
        p -= bx(IX1 - 0.01, OX1 + 1, OR0 - 1, OR1 + 1, -1, TOP_IN) + bx(OX0 - 1, OX1 + 1, IR1 - 0.01, OR1 + 1, -1, TOP_IN)
        p -= bx(OX0 - 1, OX1 + 1, IR1 + WALL, OR1 + 1, -1, TOP_OUT + 1)      # and no 6 o'clock lugs
    return p


def parts_inside():
    """The watch's own parts as boxes, to check the case clears them."""
    joints = [bx(hx(c) - 0.9, hx(c) + 0.9, hr(r) - 0.9, hr(r) + 0.9, -1.2, 0)
              for c, r in [(16, 2), (18, 2), (16, 5), (18, 5), (16, 6), (18, 6), (16, 9), (18, 9),
                           (16, 10), (18, 10), (16, 13), (18, 13), (16, 14), (17, 14), (18, 14)]]
    return {
        "board": bx(0, BOARD_W, 0, BOARD_H, 0, BOARD_T),
        "OLED": bx(XO, 37.0, 0, 34.6, OLED_Z, OLED_Z + OLED_PCB_T) + bx(*GLASS, OLED_Z + OLED_PCB_T, GLASS_TOP)
                + bx(hx(6) - 1.27, hx(9) + 1.27, hr(14) - 1.27, hr(14) + 1.27, BOARD_T, OLED_Z),
        "OLED wires": bx(*WIRES, BOARD_T, WIRE_TOP),
        "edge wires": bx(12.5 + XO, 33.0 + XO, 37.0, 38.9, BOARD_T - 0.3, 2.9),   # button wires along the 6 o'clock edge, top side
        "buttons": sum((bx(BUTTON_X - 2.9, BUTTON_X + 2.9, r - 3, r + 3, BOARD_T, 4.85) + cyl(BUTTON_X, r, 4.85, STEM_TOP + g - 0.15, STEM_D)   # each stem drawn where its pad expects it
                        for r, g in zip(BUTTON_ROWS, PAD_GAP)), bx(0, 0.01, 0, 0.01, 0, 0.01)),
        "slider": bx(*SLIDER_BODY, 31.0, 35.2, BOARD_T, 5) + bx(*LEVER_X, SLIDER_ROW - 0.9, SLIDER_ROW + 0.9, 5, LEVER_TOP),
        "row 15 pins": bx(0.6 + XO, 24.8 + XO, hr(15) - 0.5, hr(15) + 0.5, BOARD_T, 3.6),
        "ESP32": bx(XO, 25.6 + XO, 20.21, 38.21, ESP_FACE - 1.1, 0),
        "USB-C": bx(USB[0], USB[1], USB[2], USB[3], USB[4], USB[5]),
        "battery": bx(4, 34.0, 0, 19.2, BATT_TOP - BATT_T, BATT_TOP),   # measured 30 x 19.2; placement under the board still estimated
        "resistors": bx(26.4 + XO, 32.7 + XO, 20.5, 24.7, -2.2, 0),
        "joints": sum(joints[1:], joints[0]),
    }


def painted(shape, label, rgb, alpha=1.0):
    shape.label, shape.color = label, Color(*rgb, alpha)
    return shape


if __name__ == "__main__":
    OUT.mkdir(exist_ok=True)
    sh, bk = shell(), back()
    inside = parts_inside()
    case = {"shell": sh, "back plate": bk}
    names = list(case)
    for i, a in enumerate(names):                                   # case parts don't run into each other
        for b in names[i + 1:]:
            v = (case[a] & case[b]).volume
            assert v < 0.01, f"{a} / {b} overlap {v:.2f} mm3"
    for a, s in case.items():                                       # or into the watch
        for b, p in inside.items():
            v = (s & p).volume
            assert v < 0.01, f"{a} runs into {b}: {v:.2f} mm3"
    for p in (inside["ESP32"], inside["battery"]):                  # nothing but the USB shell hangs below the back plate's inside
        assert p.bounding_box().min.Z >= BACK_IN
    assert inside["OLED"].bounding_box().max.Z <= TOP_OUT            # the glass stays below the face
    assert sh.is_valid and bk.is_valid

    export_stl(Pos(0, 0, TOP_OUT) * sh.rotate(Axis.X, 180), OUT / "shell.stl")  # face down, as it prints
    export_stl(Pos(0, 0, -BACK_OUT) * bk, OUT / "back.stl")
    export_stl(Compound(children=[Pos(0, 0, TOP_OUT) * sh.rotate(Axis.X, 180),                 # both final parts on one plate, as they print
                                  Pos(OX1 - OX0 + 8, OR0 + OR1, -BACK_OUT) * bk]), OUT / "print-plate.stl")   # flipping mirrors the shell's rows: line the back up beside it
    export_stl(Pos(0, 0, TOP_OUT) * fit_plate(sh).rotate(Axis.X, 180), OUT / "fit-test.stl")
    export_stl(Pos(0, 0, TOP_OUT) * fit_plate(sh, uncut=True).rotate(Axis.X, 180), OUT / "fit-test-uncut.stl")
    (OUT / "button.stl").unlink(missing_ok=True)                    # the buttons are part of the shell now
    view = Compound(label="UtilWatch", children=[
        painted(sh, "Shell", (0.86, 0.88, 0.9)), painted(bk, "Back plate", (0.3, 0.32, 0.35)),
        *[painted(p, n, rgb) for n, p, rgb in [
            ("Perfboard", inside["board"], (0.12, 0.48, 0.33)), ("OLED", inside["OLED"], (0.1, 0.2, 0.55)),
            ("Buttons", inside["buttons"], (0.15, 0.16, 0.18)), ("Slider", inside["slider"], (0.76, 0.78, 0.8)),
            ("ESP32-C6", inside["ESP32"] + inside["USB-C"], (0.08, 0.09, 0.1)), ("LiPo", inside["battery"], (0.73, 0.75, 0.76)),
            ("Resistors", inside["resistors"], (0.85, 0.76, 0.6))]]])
    export_gltf(view, str(OUT / "watch.glb"), binary=True, linear_deflection=0.02, angular_deflection=0.2)
    size = (OX1 - OX0, OR1 - OR0, TOP_OUT - BACK_OUT)
    page = (Path(__file__).parent / "viewer.html").read_text()      # the viewer with the model inside it
    glb = base64.b64encode((OUT / "watch.glb").read_bytes()).decode()
    assert '"/*GLB*/"' in page and "/*DIMS*/" in page
    (OUT / "viewer.html").write_text(page.replace('"/*GLB*/"', '"%s"' % glb).replace("/*DIMS*/", "[%.1f, %.1f, %.1f]" % size))
    print("case %.1f x %.1f x %.1f mm (12-6 o'clock length includes the lugs); nothing overlaps" % (size[0], size[1], size[2]))
    print("screws: 2 x M2.5 x 5 mm countersunk; strap: 2 x 20 mm spring bars")
