"""python tools/preview_final.py   (from design/icon-final; needs rsvg-convert and Pillow)
Composes background + date layers into preview/: year.png (each month on a launcher at a sample date, squircle
and circle), dates.png (all 31 dates on two backgrounds), layers.png (how one icon is built) and
png/cal-MM-<mon>.png (512 px, visible area, sample date)."""
import os, re, subprocess, sys, tempfile
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SV = os.path.join(HERE, "svg")
OUT = os.path.join(HERE, "preview")
MON = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"]
SAMPLE = [14, 2, 21, 9, 28, 17, 6, 31, 12, 25, 8, 1]
SQ = "M256,0 C440.9,0 512,71.1 512,256 C512,440.9 440.9,512 256,512 C71.1,512 0,440.9 0,256 C0,71.1 71.1,0 256,0 Z"
MASK = {"sq": f'<path d="{SQ}"/>', "ci": '<circle cx="256" cy="256" r="256"/>', "full": None}
TMP = tempfile.mkdtemp()
FONT = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 17)
BOLD = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 19)
BG = (34, 36, 40)


def inner(path):
    s = open(path).read()
    return re.sub(r"^<svg[^>]*>", "", s)[:-6]


def compose(m, d, mask="sq", size=512, layers=("bg", "date")):
    parts = []
    if "bg" in layers:
        parts.append(inner(os.path.join(SV, "backgrounds", f"cal-bg-{m:02d}-{MON[m-1]}.svg")))
    if "date" in layers:
        parts.append(inner(os.path.join(SV, "dates", f"cal-date-{d:02d}.svg")))
    body = "".join(parts)
    if mask == "full":   # the whole 108dp canvas
        svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="-128 -128 768 768" width="768" height="768">{body}</svg>'
    else:
        svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">'
               f'<defs><clipPath id="m__">{MASK[mask]}</clipPath></defs><g clip-path="url(#m__)">{body}</g></svg>')
    p = os.path.join(TMP, f"c{m}-{d}-{mask}-{'-'.join(layers)}.svg")
    open(p, "w").write(svg)
    o = p[:-4] + f"-{size}.png"
    subprocess.run(["rsvg-convert", "-w", str(size), "-h", str(size), "-o", o, p], check=True)
    return Image.open(o).convert("RGBA"), p


os.makedirs(os.path.join(OUT, "png"), exist_ok=True)
for m in range(1, 13):
    im, p = compose(m, SAMPLE[m - 1], mask="sq")
    subprocess.run(["rsvg-convert", "-w", "512", "-h", "512", "-o", os.path.join(OUT, "png", f"cal-{m:02d}-{MON[m-1]}.png"),
                    p.replace("-sq-", "-sq-")], check=True)

# year: each month large (squircle), then circle 64 and squircle 40
big, pad, cols = 200, 24, 6
rowh = 30 + big + 10 + 64 + 24
im = Image.new("RGB", (cols * (big + pad) + pad, 2 * rowh + pad), BG)
dr = ImageDraw.Draw(im)
for i in range(12):
    m = i + 1
    x, y = pad + (i % cols) * (big + pad), pad + (i // cols) * rowh
    dr.text((x, y), MON[i].title(), fill=(240, 240, 240), font=BOLD)
    ic, _ = compose(m, SAMPLE[i], "sq", big)
    im.paste(ic, (x, y + 28), ic)
    sx = x
    for size, mk in ((64, "ci"), (40, "sq")):
        t, _ = compose(m, SAMPLE[i], mk, size)
        im.paste(t, (sx, y + 28 + big + 10 + (64 - size) // 2), t)
        sx += size + 10
im.save(os.path.join(OUT, "year.png"))

# dates: 1..31 on a light and a dark background
size, gap, left = 72, 8, 70
im = Image.new("RGB", (left + 16 * (size + gap) + 10, 20 + 4 * (size + gap) + 20), BG)
dr = ImageDraw.Draw(im)
for r, m in enumerate((7, 10)):
    dr.text((10, 20 + r * 2 * (size + gap) + size - 10), MON[m - 1].title(), fill=(228, 228, 228), font=BOLD)
    for d in range(1, 32):
        i = d - 1
        x = left + (i % 16) * (size + gap)
        y = 20 + (r * 2 + i // 16) * (size + gap)
        t, _ = compose(m, d, "sq", size)
        im.paste(t, (x, y), t)
im.save(os.path.join(OUT, "dates.png"))

# layers: background (full 108dp canvas, dashed = visible 72dp) + date = icon
W = 3 * 260 + 4 * 30
im = Image.new("RGB", (W, 326), BG)
dr = ImageDraw.Draw(im)
bg, _ = compose(10, 25, "full", 260, ("bg",))
im.paste(bg, (30, 34), bg)
s = 260 / 768
x0, y0 = 30 + 128 * s, 34 + 128 * s
dr.rectangle([x0, y0, x0 + 512 * s, y0 + 512 * s], outline=(255, 255, 255))
dt, _ = compose(10, 25, "full", 260, ("date",))
chk = Image.new("RGBA", (260, 260), (70, 74, 80, 255))
for yy in range(0, 260, 20):
    for xx in range(0, 260, 20):
        if (xx // 20 + yy // 20) % 2:
            ImageDraw.Draw(chk).rectangle([xx, yy, xx + 19, yy + 19], fill=(58, 62, 68, 255))
chk.alpha_composite(dt)
im.paste(chk, (30 + 290, 34))
ic, _ = compose(10, 25, "sq", 200)
im.paste(ic, (30 + 580 + 30, 64), ic)
for x, t, sub in ((30, "ic_cal_bg_10", "background (box = visible 72dp)"), (320, "ic_cal_date_25", "foreground"),
                  (610, "ic_cal_10_25", "launcher icon")):
    dr.text((x, 6), t, fill=(240, 240, 240), font=FONT)
    dr.text((x, 304), sub, fill=(170, 170, 170), font=ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 13))
dr.text((290 - 18, 160), "+", fill=(240, 240, 240), font=BOLD)
dr.text((580 - 14, 160), "=", fill=(240, 240, 240), font=BOLD)
im.save(os.path.join(OUT, "layers.png"))
print("previews written to", OUT)
