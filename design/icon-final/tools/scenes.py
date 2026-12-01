"""Month scenes for the Calendars launcher icon.
Copied from design/icon-exploration/round-5/gen5.py, where the twelve months were designed (two takes each);
../gen_final.py picks one take per month, adjusts October and November, and splits every icon into layers.
Fonts: Fredoka from ./fonts (or FONTS=<dir>)."""
import math, os, sys
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.boundsPen import BoundsPen
from fontTools.varLib import instancer

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = sys.argv[1] if len(sys.argv) > 1 else HERE
FONTS = os.environ.get("FONTS", os.path.join(HERE, "fonts"))
MONTHS = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"]
DAYS = [14, 2, 21, 9, 28, 17, 6, 31, 12, 25, 8, 1]          # sample dates shown per month (Dec = today)


class Face:
    def __init__(self, path, wght):
        f = TTFont(path)
        loc = {a.axisTag: a.defaultValue for a in f["fvar"].axes}
        loc["wght"] = wght
        f = instancer.instantiateVariableFont(f, loc)
        self.gs, self.cmap = f.getGlyphSet(), f.getBestCmap()
        _, self.y0, _, self.y1 = self.ink("0")
        self.cap = self.y1 - self.y0

    def ink(self, ch):
        bp = BoundsPen(self.gs)
        self.gs[self.cmap[ord(ch)]].draw(bp)
        return bp.bounds

    def layout(self, s, gap):
        run, items = 0, []
        for ch in s:
            x0, _, x1, _ = self.ink(ch)
            items.append((self.cmap[ord(ch)], run - x0))
            run += (x1 - x0) + gap * self.cap
        return items, run - gap * self.cap

    def d(self, s, cx, cy, cap_px, max_w, gap=0.05):
        sc = cap_px / self.cap
        sc = min(sc, max_w / max(self.layout(str(n), gap)[1] for n in range(1, 32)))
        items, w = self.layout(s, gap)
        left, base = cx - w * sc / 2, cy + (self.y0 + self.y1) / 2 * sc
        pen = SVGPathPen(self.gs)
        for g, off in items:
            self.gs[g].draw(TransformPen(pen, (sc, 0, 0, -sc, left + off * sc, base)))
        return pen.getCommands()


ROUND = Face(os.path.join(FONTS, "Fredoka[wdth,wght].ttf"), 600)

FAR = "M-10,378 C100,342 210,350 300,368 C390,386 452,358 522,352 V522 H-10Z"
NEAR = "M-10,410 C120,388 320,390 522,416 V522 H-10Z"


def rr(x, y, w, h, r, fill, extra=""):
    return f'<rect x="{x:.1f}" y="{y:.1f}" width="{w:.1f}" height="{h:.1f}" rx="{r}" fill="{fill}" {extra}/>'


def circ(x, y, r, fill, extra=""):
    return f'<circle cx="{x:.1f}" cy="{y:.1f}" r="{r:.1f}" fill="{fill}" {extra}/>'


def P(d, fill, extra=""):
    return f'<path fill="{fill}" {extra} d="{d}"/>'


def S(d, color, w, extra=""):
    return f'<path fill="none" stroke="{color}" stroke-width="{w}" stroke-linecap="round" stroke-linejoin="round" {extra} d="{d}"/>'


def leaf(x1, y1, x2, y2, w, fill):
    mx, my = (x1 + x2) / 2, (y1 + y2) / 2
    dx, dy = x2 - x1, y2 - y1
    L = math.hypot(dx, dy)
    px, py = -dy / L * w, dx / L * w
    return P(f"M{x1:.1f},{y1:.1f} Q{mx+px:.1f},{my+py:.1f} {x2:.1f},{y2:.1f} Q{mx-px:.1f},{my-py:.1f} {x1:.1f},{y1:.1f}Z", fill)


def poly(pts, fill):
    return P("M" + " L".join(f"{x:.1f},{y:.1f}" for x, y in pts) + "Z", fill)


# ------------------------------------------------------------------ elements
def sun(x, y, r, c="#FFD25A", rays=True):
    s = circ(x, y, r, c)
    if rays:
        d = "".join(f"M{x+(r+12)*math.cos(math.radians(a)):.1f},{y+(r+12)*math.sin(math.radians(a)):.1f} "
                    f"L{x+(r+26)*math.cos(math.radians(a)):.1f},{y+(r+26)*math.sin(math.radians(a)):.1f} " for a in range(0, 360, 45))
        s += S(d, c, 9)
    return s


def cloud(x, y, k, c="#FFFFFF"):
    return (circ(x - 30 * k, y, 22 * k, c) + circ(x, y - 12 * k, 30 * k, c) + circ(x + 32 * k, y, 22 * k, c)
            + rr(x - 52 * k, y, 104 * k, 22 * k, 11 * k, c))


def flakes(pts, c="#FFFFFF"):
    return "".join(circ(x, y, r, c) for x, y, r in pts)


def fir(x, base, h, green="#2E6A50", snow=None):
    s = rr(x - h * 0.05, base - h * 0.14, h * 0.1, h * 0.16, 2, "#5A3B24")
    for i, (w, y0, y1) in enumerate(((0.5, 0.12, 0.62), (0.4, 0.4, 0.86), (0.28, 0.66, 1.0))):
        top, bot = base - y1 * h, base - y0 * h
        s += poly([(x, top), (x + w * h / 2 * 1.0, bot), (x - w * h / 2, bot)], green)
        if snow:
            cap = top + (bot - top) * 0.4
            s += poly([(x, top), (x + w * h / 2 * 0.4, cap), (x + w * h * 0.08, cap - 6), (x - w * h * 0.08, cap - 2),
                       (x - w * h / 2 * 0.4, cap)], snow)
    return s


def snowman(x, y):     # y = ground contact
    s = '<ellipse cx="{0}" cy="{1}" rx="44" ry="9" fill="#D9DDF0"/>'.format(x, y)
    s += circ(x, y - 36, 40, "#FFFFFF") + circ(x, y - 96, 28, "#FFFFFF")
    s += S(f"M{x-36},{y-64} L{x-74},{y-92} M{x-60},{y-82} L{x-68},{y-100} M{x+36},{y-64} L{x+72},{y-90}", "#7A5236", 6)
    s += rr(x - 30, y - 74, 60, 13, 6, "#FF8C78") + rr(x + 6, y - 70, 14, 34, 5, "#FF8C78", f'transform="rotate(-12 {x+13} {y-70})"')
    s += circ(x - 10, y - 102, 4, "#1E2A24") + circ(x + 10, y - 102, 4, "#1E2A24")
    s += poly([(x, y - 96), (x + 26, y - 91), (x, y - 88)], "#F2843A")
    s += circ(x, y - 46, 4, "#1E2A24") + circ(x, y - 28, 4, "#1E2A24")
    return s


def snowdrop(x, y, h, lean):
    tipx, tipy = x + lean, y - h
    s = S(f"M{x},{y} Q{x+lean*0.2:.1f},{y-h*0.7:.1f} {tipx},{tipy}", "#3E8F4A", 5)
    s += leaf(x, y, x - 14 + lean * 0.3, y - h * 0.55, 6, "#4FA35A")
    bx, by = tipx + lean * 0.25, tipy + 8
    s += P(f"M{bx-11:.1f},{by:.1f} Q{bx-12:.1f},{by+24:.1f} {bx:.1f},{by+30:.1f} Q{bx+12:.1f},{by+24:.1f} {bx+11:.1f},{by:.1f} Q{bx:.1f},{by-6:.1f} {bx-11:.1f},{by:.1f}Z", "#FFFFFF")
    s += circ(bx, by - 2, 4, "#6FBF6A")
    return s


def daisy(x, y, r):
    s = "".join(f'<ellipse cx="{x+r*0.55*math.cos(math.radians(a)):.1f}" cy="{y+r*0.55*math.sin(math.radians(a)):.1f}" rx="{r*0.42:.1f}" ry="{r*0.18:.1f}" '
                f'transform="rotate({a} {x+r*0.55*math.cos(math.radians(a)):.1f} {y+r*0.55*math.sin(math.radians(a)):.1f})" fill="#FFFFFF"/>' for a in range(0, 360, 40))
    return s + circ(x, y, r * 0.28, "#FFC83D")


def butterfly(x, y, k, c="#FF8C78"):
    s = f'<g transform="translate({x} {y}) rotate(-12) scale({k})">'
    s += '<ellipse cx="-14" cy="-10" rx="16" ry="13" fill="{0}"/><ellipse cx="14" cy="-10" rx="16" ry="13" fill="{0}"/>'.format(c)
    s += '<ellipse cx="-10" cy="10" rx="10" ry="9" fill="#FFC83D"/><ellipse cx="10" cy="10" rx="10" ry="9" fill="#FFC83D"/>'
    s += '<rect x="-3" y="-18" width="6" height="34" rx="3" fill="#2A2A2A"/>'
    s += '<path fill="none" stroke="#2A2A2A" stroke-width="2.5" stroke-linecap="round" d="M-1,-17 Q-6,-28 -10,-30 M1,-17 Q6,-28 10,-30"/></g>'
    return s


def sailboat(x, y):    # y = waterline
    s = P(f"M{x-46},{y-12} H{x+46} L{x+32},{y+10} H{x-32}Z", "#FF8C78")
    s += rr(x - 2, y - 104, 4, 92, 2, "#7A5236")
    s += poly([(x + 4, y - 100), (x + 50, y - 20), (x + 4, y - 20)], "#FFFFFF")
    s += poly([(x - 4, y - 84), (x - 4, y - 20), (x - 40, y - 20)], "#F4F1EA")
    return s


def sunflower(x, y, r, stem_to=530):
    s = S(f"M{x},{y+r*0.6:.1f} Q{x-6},{(y+stem_to)/2:.1f} {x+2},{stem_to}", "#3E8A3A", r * 0.2)
    s += leaf(x, y + r * 1.5, x - r * 1.3, y + r * 1.1, r * 0.32, "#4C9E45") + leaf(x, y + r * 2.1, x + r * 1.3, y + r * 1.7, r * 0.32, "#4C9E45")
    for a in range(0, 360, 24):
        px, py = x + r * 0.78 * math.cos(math.radians(a)), y + r * 0.78 * math.sin(math.radians(a))
        s += f'<ellipse cx="{px:.1f}" cy="{py:.1f}" rx="{r*0.42:.1f}" ry="{r*0.17:.1f}" transform="rotate({a} {px:.1f} {py:.1f})" fill="#FFC531"/>'
    return s + circ(x, y, r * 0.52, "#6B3E1F") + circ(x, y, r * 0.3, "#55301A")


def grapes(x, y):
    s = S(f"M{x-6},{y-52} Q{x+2},{y-30} {x},{y-16}", "#6B4A2E", 5)
    s += leaf(x - 4, y - 46, x - 52, y - 72, 16, "#5E9B3C") + leaf(x - 2, y - 46, x + 30, y - 82, 14, "#4C8A31")
    rows = [(-24, 0), (0, 0), (24, 0), (-12, 20), (12, 20), (-24, 20), (24, 20), (0, 40), (-12, 58), (12, 40), (0, 76), (-12, 40)]
    for dx, dy in sorted(rows, key=lambda p: -p[1]):
        s += circ(x + dx, y + dy, 13, "#6E3F92") + circ(x + dx - 4, y + dy - 4, 3.5, "#9C6CC2")
    return s


def pumpkin(x, y, k):  # y = bottom
    s = f'<g transform="translate({x} {y}) scale({k})">'
    s += '<ellipse cx="0" cy="2" rx="62" ry="10" fill="#000000" fill-opacity="0.18"/>'
    s += '<ellipse cx="-30" cy="-36" rx="34" ry="36" fill="#E2680F"/><ellipse cx="30" cy="-36" rx="34" ry="36" fill="#E2680F"/>'
    s += '<ellipse cx="0" cy="-38" rx="30" ry="38" fill="#F7882A"/>'
    s += '<path fill="none" stroke="#C9560A" stroke-width="3" stroke-linecap="round" d="M-14,-68 Q-22,-38 -14,-6 M14,-68 Q22,-38 14,-6"/>'
    s += '<path fill="#4F6B2C" d="M-5,-70 L-3,-92 Q4,-96 8,-90 L5,-70Z"/>'
    s += '<path fill="none" stroke="#4F6B2C" stroke-width="3" stroke-linecap="round" d="M4,-82 Q20,-92 28,-80 Q32,-72 24,-70"/></g>'
    return s


def fallen_leaf(x, y, k, c, rot):
    return (f'<g transform="translate({x} {y}) rotate({rot}) scale({k})">'
            + leaf(-18, 12, 20, -14, 12, c) + S("M-24,16 L12,-8", "#000000", 2, 'stroke-opacity="0.25"') + "</g>")


def bare_tree(x, base, c="#4A463E"):
    d = (f"M{x},{base} V{base-120} M{x},{base-60} L{x-38},{base-104} M{x-22},{base-82} L{x-30},{base-124} "
         f"M{x},{base-88} L{x+34},{base-132} M{x+18},{base-108} L{x+40},{base-112} M{x},{base-120} L{x-10},{base-150} M{x},{base-120} L{x+8},{base-148}")
    return S(d, c, 8)


def budding_branch():
    d = "M-14,170 C40,150 90,110 150,88 C180,78 200,70 228,52"
    s = S(d, "#6B4A2E", 13) + S("M92,112 Q100,78 120,58 M48,148 Q40,118 54,96 M170,80 Q190,92 214,96", "#6B4A2E", 7)
    for x1, y1, x2, y2 in ((120, 58, 146, 40), (120, 58, 104, 34), (54, 96, 76, 78), (54, 96, 36, 76), (214, 96, 240, 100),
                           (228, 52, 254, 44), (150, 88, 162, 62), (24, 160, 30, 134)):
        s += leaf(x1, y1, x2, y2, 8, "#A6DE5C")
    for x, y in ((92, 112), (186, 76), (70, 134)):
        s += circ(x, y - 6, 7, "#C9EA8C")
    return s


def cabin(x, base):
    s = rr(x - 40, base - 56, 80, 56, 3, "#7A4E2C")
    s += rr(x + 14, base - 98, 16, 34, 2, "#5A3B24")
    s += poly([(x - 52, base - 54), (x, base - 96), (x + 52, base - 54)], "#5A3B24")
    s += P(f"M{x-56},{base-50} L{x},{base-102} L{x+56},{base-50} Q{x+44},{base-58} {x+30},{base-56} Q{x},{base-70} {x-30},{base-56} Q{x-44},{base-60} {x-56},{base-50}Z", "#FFFFFF")
    s += rr(x - 26, base - 42, 22, 22, 3, "#FFD27A") + rr(x + 8, base - 40, 18, 40, 3, "#4A2F1A")
    s += circ(x + 26, base - 116, 9, "#FFFFFF", 'fill-opacity="0.5"') + circ(x + 36, base - 136, 12, "#FFFFFF", 'fill-opacity="0.35"')
    return s


def moon(x, y, r, c="#F1E4C8"):
    return f'<g transform="translate({x} {y}) rotate(-28) scale({r})">' + P("M0,-1 A1,1 0 0,0 0,1 A0.55,1 0 0,1 0,-1Z", c) + "</g>"


def stars(pts, c="#F1E4C8"):
    return "".join(circ(x, y, r, c) for x, y, r in pts)



def sled(x, y):        # y = snow line under the runners
    s = S(f"M{x-58},{y} H{x+40} Q{x+62},{y} {x+60},{y-18}", "#7A2E26", 7)
    s += S(f"M{x-40},{y} V{y-22} M{x+20},{y} V{y-22}", "#7A2E26", 6)
    s += rr(x - 56, y - 34, 100, 14, 5, "#E5484D") + rr(x - 50, y - 33, 12, 12, 2, "#C9372F") + rr(x - 20, y - 33, 12, 12, 2, "#C9372F") + rr(x + 10, y - 33, 12, 12, 2, "#C9372F")
    s += S(f"M{x+44},{y-28} Q{x+80},{y-56} {x+96},{y-20}", "#F3E6CC", 3)
    return s


def bullfinch(x, y):   # perched; y = branch line
    s = f'<g transform="translate({x} {y})">'
    s += P("M18,-20 L52,-6 L46,4 Z", "#1E1E22")                                 # tail
    s += '<ellipse cx="0" cy="-22" rx="30" ry="24" fill="#7B8796"/>'              # back
    s += P("M-26,-26 Q-30,4 0,2 Q14,0 18,-12 Q0,-14 -26,-26Z", "#E8564A")         # rosy breast
    s += P("M-6,-34 Q14,-38 26,-22 Q10,-24 -6,-30Z", "#1E1E22")                    # wing tip
    s += circ(-22, -46, 17, "#7B8796") + P("M-39,-48 A17,17 0 0,1 -6,-52 Q-20,-58 -39,-48Z", "#1E1E22")
    s += P("M-38,-46 A17,17 0 0,0 -30,-34 Q-36,-38 -38,-46Z", "#E8564A")
    s += P("M-39,-48 L-50,-44 L-39,-41Z", "#1E1E22") + circ(-28, -48, 2.6, "#1E1E22")
    s += S("M-6,2 l-2,8 M6,2 l2,8", "#3A2A1C", 3) + "</g>"
    return s


def kite(x, y, k=1.0):
    t, r, b, l = (x, y - 46 * k), (x + 36 * k, y), (x, y + 50 * k), (x - 36 * k, y)
    s = poly([t, r, (x, y)], "#FF8C78") + poly([r, b, (x, y)], "#FFC83D") + poly([b, l, (x, y)], "#FF8C78") + poly([l, t, (x, y)], "#FFC83D")
    s += S(f"M{b[0]},{b[1]} q-10,24 6,40 q16,16 4,42", "#FFFFFF", 3)
    for dx, dy in ((-2, 24), (6, 60)):
        bx, by = b[0] + dx, b[1] + dy
        s += poly([(bx - 9, by - 6), (bx, by), (bx - 9, by + 6)], "#7CC4FF") + poly([(bx + 9, by - 6), (bx, by), (bx + 9, by + 6)], "#7CC4FF")
    return s


def bud_tree(x, base):
    d = (f"M{x},{base} V{base-96} M{x},{base-50} Q{x-30},{base-80} {x-50},{base-120} M{x},{base-70} Q{x+30},{base-98} {x+44},{base-136} "
         f"M{x},{base-96} Q{x-6},{base-126} {x+4},{base-152} M{x-30},{base-92} L{x-62},{base-96} M{x+24},{base-98} L{x+58},{base-102}")
    s = S(d, "#6B4A2E", 9)
    for px, py in ((x - 50, base - 120), (x + 44, base - 136), (x + 4, base - 152), (x - 62, base - 96), (x + 58, base - 102),
                   (x - 40, base - 106), (x + 36, base - 120), (x - 4, base - 136)):
        s += leaf(px, py, px + 10, py - 14, 5, "#A6DE5C") + leaf(px, py, px - 12, py - 10, 5, "#8FD14A")
    return s


def blossom_tree(x, base):
    s = S(f"M{x},{base} Q{x+4},{base-60} {x-2},{base-96} M{x},{base-60} L{x+26},{base-84}", "#6B4A2E", 12)
    for cx, cy, r in ((x - 34, base - 118, 40), (x + 30, base - 112, 38), (x, base - 150, 44)):
        s += circ(cx, cy, r, "#F7B6CF")
    for cx, cy in ((x - 40, base - 130), (x + 12, base - 166), (x + 34, base - 118), (x - 10, base - 104), (x + 2, base - 140), (x - 22, base - 158)):
        s += circ(cx, cy, 6, "#FFFFFF") + circ(cx, cy, 2.4, "#F06C9B")
    s += circ(x + 70, base - 60, 5, "#F7B6CF") + circ(x + 92, base - 24, 4, "#F7B6CF")
    return s


def balloon(x, y, k=1.0):
    env = f"M{x-40*k},{y} C{x-40*k},{y-56*k} {x+40*k},{y-56*k} {x+40*k},{y} C{x+40*k},{y+26*k} {x+14*k},{y+44*k} {x+9*k},{y+52*k} H{x-9*k} C{x-14*k},{y+44*k} {x-40*k},{y+26*k} {x-40*k},{y}Z"
    s = P(env, "#FF8C78")
    s += f'<ellipse cx="{x}" cy="{y+2*k}" rx="{15*k}" ry="{50*k}" fill="#FFC83D"/>'
    s += S(f"M{x-8*k},{y+52*k} L{x-7*k},{y+66*k} M{x+8*k},{y+52*k} L{x+7*k},{y+66*k}", "#6B4A2E", 2.5)
    s += rr(x - 10 * k, y + 64 * k, 20 * k, 15 * k, 3, "#8A5A34")
    return s


def parasol(x, y):     # x,y = canopy top; pole runs down-right
    s = S(f"M{x},{y} L{x+16},{y+124}", "#F3F0E8", 6)
    g = f'<g transform="rotate(-12 {x} {y})">'
    for i in range(4):
        a0, a1 = math.pi + i * math.pi / 4, math.pi + (i + 1) * math.pi / 4
        x0, y0 = x + 74 * math.cos(a0), y + 26 + 52 * math.sin(a0)
        x1, y1 = x + 74 * math.cos(a1), y + 26 + 52 * math.sin(a1)
        g += P(f"M{x},{y-6} L{x0:.1f},{y0:.1f} A74,52 0 0,1 {x1:.1f},{y1:.1f}Z", "#FF6B5E" if i % 2 == 0 else "#FFFFFF")
    g += P(f"M{x-74},{y+26} Q{x-55},{y+40} {x-37},{y+26} Q{x-18},{y+40} {x},{y+26} Q{x+18},{y+40} {x+37},{y+26} Q{x+55},{y+40} {x+74},{y+26}Z", "#FF6B5E")
    return s + g + "</g>"


def tent(x, base):
    s = '<ellipse cx="{0}" cy="{1}" rx="90" ry="12" fill="#FFD27A" fill-opacity="0.25"/>'.format(x, base)
    s += poly([(x, base - 92), (x + 70, base), (x - 70, base)], "#F2A33A")
    s += poly([(x, base - 92), (x + 70, base), (x + 30, base)], "#D9822A")
    s += poly([(x, base - 60), (x + 20, base), (x - 20, base)], "#FFD27A")
    s += S(f"M{x},{base-92} L{x-4},{base-106}", "#5A3B24", 4)
    return s


def meteor(x, y, L, a=-28):
    return (f'<g transform="translate({x} {y}) rotate({a})">'
            + P(f"M0,-3 L{L},-0.5 L{L},0.5 L0,3Z", "#FFFFFF", 'fill-opacity="0.8"') + circ(0, 0, 4.5, "#FFFFFF") + "</g>")


def birds_v(x, y, k=1.0):
    pts = [(0, 0), (-26, -16), (-52, -32), (26, -14), (50, -30)]
    return "".join(S(f"M{x+dx*k-9},{y+dy*k-5} Q{x+dx*k-4},{y+dy*k-9} {x+dx*k},{y+dy*k} Q{x+dx*k+4},{y+dy*k-9} {x+dx*k+9},{y+dy*k-5}", "#2E3A44", 4)
                   for dx, dy in pts)


def round_tree(x, base, r, crown, c2):
    return (S(f"M{x},{base} V{base-r*1.2}", "#6B4A2E", 8) + circ(x, base - r * 1.6, r, crown)
            + P(f"M{x-r*0.9:.1f},{base-r*1.4:.1f} A{r},{r} 0 0,0 {x+r*0.2:.1f},{base-r*0.62:.1f} Q{x-r*0.4:.1f},{base-r*1.1:.1f} {x-r*0.9:.1f},{base-r*1.4:.1f}Z", c2))


def jack(x, y, k):     # carved pumpkin, glowing
    s = pumpkin(x, y, k)
    g = f'<g transform="translate({x} {y}) scale({k})">'
    g += poly([(-26, -50), (-10, -50), (-18, -64)], "#FFD27A") + poly([(10, -50), (26, -50), (18, -64)], "#FFD27A")
    g += poly([(-4, -40), (4, -40), (0, -48)], "#FFD27A")
    g += P("M-34,-30 Q0,-6 34,-30 L28,-18 L18,-24 L10,-14 L0,-22 L-10,-14 L-18,-24 L-28,-18Z", "#FFD27A")
    return s + g + "</g>"


def umbrella(x, y):    # canopy centre
    s = S(f"M{x},{y} V{y+82} Q{x},{y+100} {x+16},{y+98} Q{x+28},{y+96} {x+26},{y+84}", "#2A2A2E", 6)
    s += P(f"M{x-70},{y} A70,62 0 0,1 {x+70},{y} Q{x+52},{y-12} {x+35},{y} Q{x+18},{y-12} {x},{y} Q{x-18},{y-12} {x-35},{y} Q{x-52},{y-12} {x-70},{y}Z", "#E5484D")
    s += P(f"M{x},{y-62} Q{x-22},{y-40} {x-35},{y} Q{x-18},{y-12} {x},{y} Q{x+18},{y-12} {x+35},{y} Q{x+22},{y-40} {x},{y-62}Z", "#C9372F")
    s += S(f"M{x},{y-62} V{y-74}", "#2A2A2E", 5)
    return s


def lit_fir(x, base, h):
    s = fir(x, base, h, "#1F5A40", "#FFFFFF")
    for i, (dx, dy) in enumerate(((-0.12, 0.3), (0.1, 0.22), (0.16, 0.42), (-0.16, 0.5), (0.02, 0.58), (-0.06, 0.72), (0.08, 0.8), (-0.18, 0.2))):
        s += circ(x + dx * h, base - dy * h, 4.5, "#FFD27A" if i % 3 else "#FF8C78")
    top = base - h
    pts = [((11 if k % 2 == 0 else 4.6) * math.cos(math.radians(-90 + k * 36)) + x,
            (11 if k % 2 == 0 else 4.6) * math.sin(math.radians(-90 + k * 36)) + top - 6) for k in range(10)]
    return s + poly(pts, "#FFD27A")


# ------------------------------------------------------------------ the twelve months, two takes each
# Each month has ONE palette (sky top, sky bottom, far hill, near ground) shared by both takes, so any mix of
# A/B picks across the year stays one set. The takes differ only in what is included or how big it is.
PAL = {1: ("#6FA5D8", "#B8D7EF", "#E3EDF7", "#FFFFFF"), 2: ("#8E86D0", "#E7B8CF", "#EEE8F4", "#FFFFFF"),
       3: ("#6DBBE3", "#C6E6F3", "#93CC72", "#74B95A"), 4: ("#5EAEE0", "#BFE4F4", "#8DCF66", "#68B44E"),
       5: ("#4FB0EA", "#B3E2F7", "#7CCB5E", "#5BB44D"), 6: ("#3B9FE6", "#A2D8F6", "#5DBB5C", "#43A24E"),
       7: ("#2F8FDB", "#94D2F4", None, None), 8: ("#2D93E0", "#FFE7A6", "#9CC94F", "#6DAF42"),
       9: ("#5DA9D6", "#D6EAF0", "#A4BF63", "#83A24C"), 10: ("#D9773F", "#F6C27E", "#A85A2A", "#7E4522"),
       11: ("#73828F", "#B5C0C9", "#6E6B60", "#57544A"), 12: ("#121C3E", "#2E4272", "#D8E2EE", "#F4F7FB")}


def k(svg, x, y, f):
    """scale a drawn element about its anchor (x, y)"""
    return f'<g transform="translate({x} {y}) scale({f}) translate({-x} {-y})">{svg}</g>'


def sea(x_sun_side):
    return (rr(-10, 366, 532, 80, 0, "#2A7CC2") + P("M-10,440 C150,424 360,428 522,446 V522 H-10Z", "#F3D79E")
            + S("M60,392 h46 M210,410 h70 M150,428 h30" if x_sun_side else "M300,392 h54 M380,410 h40 M220,426 h30", "#FFFFFF", 5, 'stroke-opacity="0.55"'))


def take(m, t):
    back = front = over = ""
    if (m, t) == (1, "A"):    # two snowy firs
        front = k(fir(372, 420, 128, "#2E6A50", "#FFFFFF") + fir(318, 428, 78, "#2A5E47", "#FFFFFF"), 350, 428, 1.15)
        back = flakes([(70, 120, 6), (112, 214, 5), (60, 300, 5), (430, 150, 6), (452, 252, 5), (396, 90, 4)])
    elif (m, t) == (1, "B"):  # a red sled and its tracks
        front = S("M210,440 C270,428 330,408 420,390 M210,448 C272,436 334,416 426,398", "#C7D6E6", 4) + k(sled(150, 450), 150, 450, 1.2)
        back = flakes([(420, 110, 6), (450, 200, 5), (80, 140, 5), (60, 250, 4), (400, 290, 4)])
    elif (m, t) == (2, "A"):  # a snowman
        front = k(snowman(150, 448), 150, 448, 1.1)
        back = flakes([(420, 120, 5), (448, 220, 4), (388, 300, 4), (80, 150, 4)])
    elif (m, t) == (2, "B"):  # a bullfinch on a snowy branch, bigger
        back = (S("M530,180 Q440,160 330,182 M400,170 Q384,140 372,124", "#5A3B24", 10)
                + S("M528,172 Q442,152 338,174", "#FFFFFF", 7) + k(bullfinch(398, 166), 398, 166, 1.3))
        back += flakes([(80, 120, 5), (120, 300, 4), (60, 220, 4)])
    elif (m, t) == (3, "A"):  # snowdrops and the last snow
        back = '<ellipse cx="370" cy="374" rx="54" ry="8" fill="#FFFFFF" fill-opacity="0.85"/><ellipse cx="90" cy="368" rx="40" ry="6" fill="#FFFFFF" fill-opacity="0.85"/>'
        front = k(snowdrop(132, 456, 70, 16) + snowdrop(158, 458, 88, 22) + snowdrop(182, 462, 62, 18), 158, 460, 1.3)
    elif (m, t) == (3, "B"):  # snowdrops AND a kite on the March wind
        back = k(kite(414, 96, 0.9), 414, 96, 1.15) + S("M40,130 q30,-10 60,0 t60,0 M70,170 q26,-8 52,0", "#FFFFFF", 5, 'stroke-opacity="0.7"')
        front = k(snowdrop(150, 458, 70, 16) + snowdrop(174, 462, 56, 20), 160, 460, 1.15)
    elif (m, t) == (4, "A"):  # a branch with new leaf buds
        back = budding_branch()
    elif (m, t) == (4, "B"):  # a young tree in bud, an April shower
        back = cloud(96, 104, 0.85, "#EEF3F7") + "".join(S(f"M{x},{y} l-6,18", "#FFFFFF", 5, 'stroke-opacity="0.85"') for x, y in ((70, 150), (104, 176), (56, 206), (122, 134)))
        front = k(bud_tree(384, 410), 384, 410, 1.15)
    elif (m, t) == (5, "A"):  # daisies and a butterfly
        front = k(daisy(130, 446, 22) + daisy(176, 466, 17), 150, 456, 1.2) + k(daisy(370, 452, 22) + daisy(410, 430, 15), 390, 440, 1.2)
        back = butterfly(408, 132, 1.3)
    elif (m, t) == (5, "B"):  # a tree in blossom, bigger
        front = k(blossom_tree(140, 420), 140, 420, 1.15)
    elif (m, t) == (6, "A"):  # midsummer sun and a cloud
        back = sun(404, 106, 40) + cloud(96, 130, 0.9)
    elif (m, t) == (6, "B"):  # sun, cloud AND a hot-air balloon
        back = sun(108, 100, 30) + k(balloon(404, 106, 0.95), 404, 106, 1.05) + cloud(330, 70, 0.55)
    elif (m, t) == (7, "A"):  # the sea, a sailboat
        back = sun(110, 110, 36, rays=False)
        front = sea(True) + k(sailboat(372, 398), 372, 398, 1.15)
    elif (m, t) == (7, "B"):  # the beach, a parasol
        back = sun(404, 106, 38)
        front = sea(False) + k(parasol(150, 350), 150, 350, 1.0)
    elif (m, t) == (8, "A"):  # sunflowers in the field
        back = sun(404, 104, 44, "#FFE27A")
        front = (flakes([(x, 362 + (x % 3) * 4, 6) for x in range(196, 330, 22)], "#FFC531")
                 + sunflower(128, 392, 36) + sunflower(392, 414, 30))
    elif (m, t) == (8, "B"):  # one big sunflower, close up
        back = sun(110, 104, 40, "#FFE27A")
        front = (flakes([(x, 360 + (x % 3) * 4, 6) for x in range(60, 300, 22)], "#FFC531")
                 + sunflower(384, 404, 62))
    elif (m, t) == (9, "A"):  # vine rows and a bunch of grapes
        back = grapes(96, 124)
        front = "".join(S(f"M{x0},{y0} Q{x0+60},{y0-10} {x0+130},{y0+6}", "#6E8C3C", 5) for x0, y0 in ((-20, 396), (150, 400), (320, 404), (-30, 430), (180, 432), (350, 438)))
    elif (m, t) == (9, "B"):  # birds heading south over the first yellow trees
        back = k(birds_v(392, 112, 1.1), 392, 112, 1.2)
        front = round_tree(136, 400, 32, "#E9C24A", "#D8A93A") + round_tree(186, 410, 22, "#B7C24E", "#9FAE40") + round_tree(372, 414, 26, "#E0A93A", "#C98F2C")
    elif (m, t) == (10, "A"):  # pumpkins and two falling leaves
        front = pumpkin(372, 456, 1.15) + pumpkin(280, 466, 0.7)
        back = fallen_leaf(92, 124, 1.3, "#C8432E", 30) + fallen_leaf(132, 300, 1.0, "#F2A33A", -40)
    elif (m, t) == (10, "B"):  # one big jack-o'-lantern, more leaves
        front = jack(356, 466, 1.7)
        back = (fallen_leaf(92, 124, 1.3, "#C8432E", 30) + fallen_leaf(132, 300, 1.0, "#F2A33A", -40)
                + fallen_leaf(430, 120, 1.1, "#F2A33A", 70) + fallen_leaf(110, 410, 1.0, "#C8432E", -10))
    elif (m, t) == (11, "A"):  # fog and a bare tree
        back = bare_tree(392, 396) + fallen_leaf(378, 258, 0.6, "#D98A3A", 20)
        front = (rr(-20, 300, 240, 24, 12, "#DDE3E8", 'fill-opacity="0.7"') + rr(270, 336, 280, 24, 12, "#DDE3E8", 'fill-opacity="0.7"')
                 + rr(60, 372, 300, 22, 11, "#DDE3E8", 'fill-opacity="0.6"'))
        over = rr(130, 250, 250, 18, 9, "#E6EBEF", 'fill-opacity="0.45"')
    elif (m, t) == (11, "B"):  # rain and a red umbrella
        back = "".join(S(f"M{x},{y} l-8,22", "#DCE4EA", 4, 'stroke-opacity="0.75"') for x, y in
                       ((60, 90), (100, 150), (70, 230), (120, 300), (440, 80), (470, 170), (420, 250), (90, 40), (460, 300)))
        front = '<ellipse cx="384" cy="474" rx="64" ry="10" fill="#8C98A2" fill-opacity="0.7"/>' + umbrella(372, 382)
    elif (m, t) == (12, "A"):  # winter night, a lit cabin
        back = moon(400, 104, 30) + stars([(80, 92, 4), (140, 52, 3), (60, 210, 3), (446, 206, 3), (360, 50, 3), (120, 160, 2.5)])
        front = k(cabin(366, 432) + fir(438, 424, 74, "#1F4A3A", "#FFFFFF"), 390, 432, 1.1)
    elif (m, t) == (12, "B"):  # winter night, snowfall, a big fir with lights
        back = stars([(80, 92, 4), (140, 52, 3), (446, 206, 3), (360, 50, 3)]) + flakes([(420, 110, 5), (450, 190, 4), (392, 270, 4), (470, 320, 4), (200, 70, 3)])
        front = lit_fir(140, 440, 196)
    return PAL[m], back, front, over


def month(m, day, t="A"):
    (s0, s1, f1, f2), back, front, over = take(m, t)
    sky = (s0, s1)
    b = '<rect width="512" height="512" fill="url(#sky)"/>' + back
    if f1:
        b += P(FAR, f1) + P(NEAR, f2)
    num = ROUND.d(str(day), 256, 226, 170, 250)
    b += P(num, "#000000", 'fill-opacity="0.2" transform="translate(0 10)"') + front + P(num, "#FFFFFF") + over
    defs = f'<linearGradient id="sky" x1="0" y1="0" x2="0" y2="1"><stop stop-color="{sky[0]}"/><stop offset="1" stop-color="{sky[1]}"/></linearGradient>'
    return b, defs


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    for m in range(1, 13):
        for t in "AB":
            b, defs = month(m, DAYS[m - 1], t)
            with open(os.path.join(OUT, f"calendar-R5-{m:02d}-{MONTHS[m-1]}-{t}.svg"), "w") as f:
                f.write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512"><defs>{defs}</defs>{b}</svg>')
    print("ok")
