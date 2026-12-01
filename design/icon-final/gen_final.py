"""Calendars launcher icon, final: a month background layer + a date layer, for a launcher icon whose date
changes every day.

python gen_final.py            (needs Python 3 + fontTools; fonts are in tools/fonts)

Writes, next to this file:
  svg/backgrounds/cal-bg-MM-<mon>.svg   12 month scenes, no date (full 108dp canvas: viewBox -128..640)
  svg/dates/cal-date-DD.svg             31 dates (white, with the flat shadow), transparent
  svg/mono/cal-mono-DD.svg              31 dates, number only (Android 13+ themed icons)
  android/res/drawable/ic_cal_bg_MM.xml, ic_cal_date_DD.xml, ic_cal_mono_DD.xml   the same as VectorDrawables
  android/res/mipmap-anydpi-v26/ic_cal_MM_DD.xml   372 adaptive icons = background MM + foreground DD (+ monochrome DD)

Art coordinates: 0..512 is the visible 72dp of the launcher (the same box the explorations were drawn in);
the 768-unit viewport adds the 18dp margin on every side, which backgrounds fill edge to edge."""
import os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
TOOLS = os.path.join(HERE, "tools")
os.environ.setdefault("FONTS", os.path.join(TOOLS, "fonts"))
sys.path.insert(0, TOOLS)
import scenes as SC          # noqa: E402  (month scenes from round 5)
from vd import to_vd         # noqa: E402

MONTHS = SC.MONTHS
L, T, R, B = -140, -140, 652, 652                       # a little past the 108dp canvas (-128..640)

# --- the chosen take per month (round 5), October and November reworked below
PICK = {1: "B", 2: "A", 3: "A", 4: "A", 5: "A", 6: "A", 7: "A", 8: "A", 9: "B", 10: "dark autumn", 11: "B+rain", 12: "B"}

# --- extend the shared horizon, the sea, the April branch and sunflower stems to the full canvas
SC.FAR = f"M{L},378 L-10,378 C100,342 210,350 300,368 C390,386 452,358 522,352 L{R},352 V{B} H{L}Z"
SC.NEAR = f"M{L},410 L-10,410 C120,388 320,390 522,416 L{R},416 V{B} H{L}Z"


def sea(sun_left):
    return (SC.rr(L, 366, R - L, 80, 0, "#2A7CC2") + SC.P(f"M{L},440 L-10,440 C150,424 360,428 522,446 L{R},446 V{B} H{L}Z", "#F3D79E")
            + SC.S("M60,392 h46 M210,410 h70 M150,428 h30" if sun_left else "M300,392 h54 M380,410 h40 M220,426 h30",
                   "#FFFFFF", 5, 'stroke-opacity="0.55"'))


SC.sea = sea
_branch = SC.budding_branch
SC.budding_branch = lambda: _branch().replace('d="M-14,170 C40,150', 'd="M-150,226 Q-80,196 -14,170 C40,150', 1)
SC.sunflower.__defaults__ = (B,)


# --- October: dark autumn, the glowing jack-o'-lantern is the only warm light
def jack_dark(x, y, k):
    g = f'<g transform="translate({x} {y}) scale({k})">'
    g += '<ellipse cx="-30" cy="-36" rx="34" ry="36" fill="#B4500F"/><ellipse cx="30" cy="-36" rx="34" ry="36" fill="#B4500F"/>'
    g += '<ellipse cx="0" cy="-38" rx="30" ry="38" fill="#D0661A"/>'
    g += '<path fill="none" stroke="#8F3D0A" stroke-width="3" stroke-linecap="round" d="M-14,-68 Q-22,-38 -14,-6 M14,-68 Q22,-38 14,-6"/>'
    g += '<path fill="#3E5224" d="M-5,-70 L-3,-92 Q4,-96 8,-90 L5,-70Z"/>'
    g += '<path fill="none" stroke="#3E5224" stroke-width="3" stroke-linecap="round" d="M4,-82 Q20,-92 28,-80 Q32,-72 24,-70"/>'
    # carved face: each opening glows, with a hotter core scaled about its own centre
    shapes = [(SC.poly([(-26, -50), (-10, -50), (-18, -64)], "{c}"), (-18, -54.7)),
              (SC.poly([(10, -50), (26, -50), (18, -64)], "{c}"), (18, -54.7)),
              (SC.poly([(-4, -40), (4, -40), (0, -48)], "{c}"), (0, -42.7)),
              (SC.P("M-34,-30 Q0,-6 34,-30 L28,-18 L18,-24 L10,-14 L0,-22 L-10,-14 L-18,-24 L-28,-18Z", "{c}"), (0, -21))]
    for shape, (cx, cy) in shapes:
        g += shape.replace("{c}", "#FFB547")
        g += f'<g transform="translate({cx} {cy}) scale(0.6) translate({-cx} {-cy})">{shape.replace("{c}", "#FFE7A0")}</g>'
    return g + "</g>"


def october():
    pal = ("#16142A", "#47302E", "#2B201C", "#1B1411")
    defs = ('<radialGradient id="glow" gradientUnits="userSpaceOnUse" cx="356" cy="418" r="180">'
            '<stop offset="0" stop-color="#FFB347" stop-opacity="0.55"/><stop offset="0.45" stop-color="#FF9A3C" stop-opacity="0.2"/>'
            '<stop offset="1" stop-color="#FF9A3C" stop-opacity="0"/></radialGradient>')
    back = (SC.moon(404, 98, 24, "#E9D9B4") + SC.stars([(82, 84, 3), (150, 46, 2.5), (60, 200, 2.5), (452, 210, 2.5), (330, 40, 2.5)], "#E9D9B4")
            + SC.fallen_leaf(92, 128, 1.3, "#A8452B", 30) + SC.fallen_leaf(78, 300, 1.0, "#B97A2E", -40) + SC.fallen_leaf(446, 160, 1.0, "#8E3B26", 70))
    front = (f'<circle cx="356" cy="418" r="180" fill="url(#glow)"/>'
             '<ellipse cx="356" cy="470" rx="120" ry="22" fill="#FFB347" fill-opacity="0.18"/>' + jack_dark(356, 466, 1.7))
    return pal, back, front, defs


# --- November: the red umbrella, bigger and lower, in heavier rain, no puddle
def november():
    pal = SC.PAL[11]
    ux, uy, uk = 328, 444, 1.4
    rain = ""
    for r in range(13):
        for c in range(12):
            x = -60 + c * 64 + (32 if r % 2 else 0) + ((r * 37 + c * 53) % 17 - 8)
            y = -100 + r * 54 + ((r * 11 + c * 29) % 13 - 6)
            if ux - 112 < x < ux + 112 and uy - 118 < y < uy + 30:
                continue                                    # keep the canopy clean
            rain += f"M{x},{y} l-8,24 "
    front = SC.S(rain, "#DCE4EA", 4, 'stroke-opacity="0.6"') + SC.k(SC.umbrella(ux, uy), ux, uy, uk)
    return pal, "", front, ""


def background(m):
    defs = ""
    if m == 10:
        (s0, s1, f1, f2), back, front, defs = october()
    elif m == 11:
        (s0, s1, f1, f2), back, front, defs = november()
    else:
        (s0, s1, f1, f2), back, front, over = SC.take(m, PICK[m])
        assert not over, "a background must not draw over the date"
    defs += (f'<linearGradient id="sky" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="0" y2="512">'
             f'<stop offset="0" stop-color="{s0}"/><stop offset="1" stop-color="{s1}"/></linearGradient>')
    b = f'<rect x="{L}" y="{T}" width="{R-L}" height="{B-T}" fill="url(#sky)"/>' + back
    if f1:
        b += SC.P(SC.FAR, f1) + SC.P(SC.NEAR, f2)
    return b + front, defs


def number(day):
    d = SC.ROUND.d(str(day), 256, 226, 170, 250)
    return re.sub(r"-?\d+\.\d{3,}", lambda m: f"{float(m.group()):.2f}".rstrip("0").rstrip("."), d)


def date_layer(day):
    n = number(day)
    return f'<g transform="translate(0 10)"><path fill="#000000" fill-opacity="0.2" d="{n}"/></g><path fill="#FFFFFF" d="{n}"/>', ""


def mono_layer(day):
    return f'<path fill="#FFFFFF" d="{number(day)}"/>', ""


def svg_doc(body, defs, full=True):
    vb = "-128 -128 768 768" if full else "0 0 512 512"
    size = 768 if full else 512
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{vb}" width="{size}" height="{size}">'
            f'{"<defs>" + defs + "</defs>" if defs else ""}{body}</svg>')


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", newline="\n") as f:
        f.write(text)


ADAPTIVE = """<?xml version="1.0" encoding="utf-8"?>
<!-- Calendars launcher icon for {mon} {day}: month scene + date. Generated by design/icon-final/gen_final.py -->
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_cal_bg_{mm}" />
    <foreground android:drawable="@drawable/ic_cal_date_{dd}" />
    <monochrome android:drawable="@drawable/ic_cal_mono_{dd}" />
</adaptive-icon>
"""

if __name__ == "__main__":
    res = os.path.join(HERE, "android", "res")
    for m in range(1, 13):
        body, defs = background(m)
        write(os.path.join(HERE, "svg", "backgrounds", f"cal-bg-{m:02d}-{MONTHS[m-1]}.svg"), svg_doc(body, defs))
        write(os.path.join(res, "drawable", f"ic_cal_bg_{m:02d}.xml"),
              to_vd(svg_doc(body, defs), f"Calendars launcher background, {MONTHS[m-1].title()} (no date). Generated by design/icon-final/gen_final.py"))
    for d in range(1, 32):
        for kind, fn, label in (("date", date_layer, "date with shadow"), ("mono", mono_layer, "date only, for themed icons")):
            body, defs = fn(d)
            write(os.path.join(HERE, "svg", kind + "s" if kind == "date" else kind, f"cal-{kind}-{d:02d}.svg"), svg_doc(body, defs))
            write(os.path.join(res, "drawable", f"ic_cal_{kind}_{d:02d}.xml"),
                  to_vd(svg_doc(body, defs), f"Calendars launcher foreground: {d}, {label}. Generated by design/icon-final/gen_final.py"))
    for m in range(1, 13):
        for d in range(1, 32):
            write(os.path.join(res, "mipmap-anydpi-v26", f"ic_cal_{m:02d}_{d:02d}.xml"),
                  ADAPTIVE.format(mon=MONTHS[m - 1].title(), day=d, mm=f"{m:02d}", dd=f"{d:02d}"))
    print("12 backgrounds, 31 dates, 31 monochrome dates, 372 adaptive icons")
