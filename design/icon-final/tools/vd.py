"""Convert the SVG subset the icon scenes use into an Android VectorDrawable.

Supported: <g>, <path>, <rect> (rx), <circle>, <ellipse>; transform="translate() rotate(a [cx cy]) scale()" on
groups and shapes (each becomes a nested VD <group>); fill / stroke / stroke-width / stroke-linecap /
stroke-linejoin / fill-rule; fill-opacity, stroke-opacity, opacity (-> fillAlpha / strokeAlpha); presentation
attributes inherited from <g>; fill="url(#id)" for linear and radial gradients with gradientUnits="userSpaceOnUse"
(-> aapt:attr gradient). Anything else raises, so nothing is silently dropped.

to_vd(svg_text, comment) -> VectorDrawable XML. The SVG's 512 box (its art coordinates) is placed in the centre
of a 768-unit viewport = 108dp, so 0..512 is the launcher's visible 72dp, the same as the other apps' icons.
Art may extend to -128..640 to fill the whole adaptive canvas (backgrounds must)."""
import re
import xml.etree.ElementTree as ET

SVGNS = "{http://www.w3.org/2000/svg}"
INHERIT = ("fill", "fill-opacity", "fill-rule", "stroke", "stroke-width", "stroke-opacity", "stroke-linecap", "stroke-linejoin")
SHAPE_ATTRS = {"x", "y", "width", "height", "rx", "ry", "cx", "cy", "r", "d", "transform", "opacity"} | set(INHERIT)


def num(v):
    return f"{float(v):.2f}".rstrip("0").rstrip(".")


def argb(c, alpha=1.0):
    c = c.strip()
    m = re.fullmatch(r"#([0-9a-fA-F]{6})", c)
    if not m:
        m3 = re.fullmatch(r"#([0-9a-fA-F]{3})", c)
        if not m3:
            raise ValueError(f"unsupported colour {c}")
        c = "#" + "".join(ch * 2 for ch in m3.group(1))
    return "#FF" + c[1:].upper(), alpha


def rect_d(x, y, w, h, rx, ry=None):
    ry = rx if ry is None else ry
    rx, ry = min(rx, w / 2), min(ry, h / 2)
    if rx <= 0 or ry <= 0:
        return f"M{num(x)},{num(y)}H{num(x+w)}V{num(y+h)}H{num(x)}Z"
    return (f"M{num(x+rx)},{num(y)}H{num(x+w-rx)}A{num(rx)},{num(ry)} 0 0 1 {num(x+w)},{num(y+ry)}V{num(y+h-ry)}"
            f"A{num(rx)},{num(ry)} 0 0 1 {num(x+w-rx)},{num(y+h)}H{num(x+rx)}A{num(rx)},{num(ry)} 0 0 1 {num(x)},{num(y+h-ry)}"
            f"V{num(y+ry)}A{num(rx)},{num(ry)} 0 0 1 {num(x+rx)},{num(y)}Z")


def ellipse_d(cx, cy, rx, ry):
    return (f"M{num(cx-rx)},{num(cy)}A{num(rx)},{num(ry)} 0 1 0 {num(cx+rx)},{num(cy)}"
            f"A{num(rx)},{num(ry)} 0 1 0 {num(cx-rx)},{num(cy)}Z")


def parse_transform(t):
    """-> list of VD group attribute dicts, outermost first"""
    out = []
    for fn, args in re.findall(r"(translate|rotate|scale)\s*\(([^)]*)\)", t or ""):
        a = [float(v) for v in re.split(r"[ ,]+", args.strip()) if v]
        if fn == "translate":
            out.append({"translateX": a[0], "translateY": a[1] if len(a) > 1 else 0})
        elif fn == "scale":
            out.append({"scaleX": a[0], "scaleY": a[1] if len(a) > 1 else a[0]})
        else:
            g = {"rotation": a[0]}
            if len(a) == 3:
                g.update(pivotX=a[1], pivotY=a[2])
            out.append(g)
    rest = re.sub(r"(translate|rotate|scale)\s*\(([^)]*)\)", "", t or "").strip(" ,")
    if rest:
        raise ValueError(f"unsupported transform {t}")
    return out


class Converter:
    def __init__(self, root):
        self.grads = {}
        for g in root.iter():
            tag = g.tag.replace(SVGNS, "")
            if tag in ("linearGradient", "radialGradient"):
                if g.get("gradientUnits") != "userSpaceOnUse":
                    raise ValueError(f"gradient {g.get('id')} must use gradientUnits=userSpaceOnUse")
                stops = []
                for st in g:
                    col = st.get("stop-color", "#000000")
                    stops.append((float(st.get("offset", 0)), argb(col)[0], float(st.get("stop-opacity", 1))))
                self.grads[g.get("id")] = (tag, dict(g.attrib), stops)

    def gradient_xml(self, gid, ind):
        tag, a, stops = self.grads[gid]
        if tag == "linearGradient":
            head = (f'<gradient android:type="linear" android:startX="{num(a.get("x1", 0))}" android:startY="{num(a.get("y1", 0))}" '
                    f'android:endX="{num(a.get("x2", 0))}" android:endY="{num(a.get("y2", 0))}">')
        else:
            head = (f'<gradient android:type="radial" android:centerX="{num(a.get("cx", 0))}" android:centerY="{num(a.get("cy", 0))}" '
                    f'android:gradientRadius="{num(a.get("r", 0))}">')
        items = "".join(f'\n{ind}        <item android:offset="{num(o)}" android:color="#{round(op*255):02X}{c[3:]}"/>' for o, c, op in stops)
        return (f'\n{ind}    <aapt:attr name="android:fillColor">\n{ind}        {head}{items}\n{ind}        </gradient>\n{ind}    </aapt:attr>\n{ind}')

    def path_xml(self, d, st, ind):
        attrs, inner = [], ""
        fill, stroke = st.get("fill", "#000000"), st.get("stroke", "none")
        op = float(st.get("opacity", 1))
        if fill.startswith("url("):
            inner = self.gradient_xml(fill[5:-1], ind)
            if float(st.get("fill-opacity", 1)) * op < 1:
                attrs.append(f'android:fillAlpha="{num(float(st.get("fill-opacity", 1)) * op)}"')
        elif fill != "none":
            attrs.append(f'android:fillColor="{argb(fill)[0]}"')
            fa = float(st.get("fill-opacity", 1)) * op
            if fa < 1:
                attrs.append(f'android:fillAlpha="{num(fa)}"')
        if st.get("fill-rule") == "evenodd":
            attrs.append('android:fillType="evenOdd"')
        if stroke != "none":
            attrs.append(f'android:strokeColor="{argb(stroke)[0]}"')
            attrs.append(f'android:strokeWidth="{num(st.get("stroke-width", 1))}"')
            sa = float(st.get("stroke-opacity", 1)) * op
            if sa < 1:
                attrs.append(f'android:strokeAlpha="{num(sa)}"')
            if st.get("stroke-linecap"):
                attrs.append(f'android:strokeLineCap="{st["stroke-linecap"]}"')
            if st.get("stroke-linejoin"):
                attrs.append(f'android:strokeLineJoin="{st["stroke-linejoin"]}"')
        if fill == "none" and stroke == "none":
            return ""
        attrs.append(f'android:pathData="{" ".join(d.split())}"')
        if inner:
            return f'{ind}<path {" ".join(attrs)}>{inner}</path>\n'
        return f'{ind}<path {" ".join(attrs)}/>\n'

    def walk(self, el, st, ind):
        out = ""
        for ch in el:
            tag = ch.tag.replace(SVGNS, "")
            if tag in ("defs", "linearGradient", "radialGradient", "title", "desc"):
                continue
            a = dict(ch.attrib)
            extra = set(a) - SHAPE_ATTRS
            if extra:
                raise ValueError(f"<{tag}> has unsupported attributes {extra}")
            st2 = dict(st)
            for k in INHERIT:
                if k in a:
                    st2[k] = a[k]
            if "opacity" in a:
                st2["opacity"] = float(st.get("opacity", 1)) * float(a["opacity"])
            groups = parse_transform(a.get("transform"))
            f = lambda k, dflt=0.0: float(a.get(k, dflt))
            if tag == "g":
                body = self.walk(ch, st2, ind + "    " * len(groups))
            elif tag == "path":
                body = self.path_xml(a["d"], st2, ind + "    " * len(groups))
            elif tag == "rect":
                body = self.path_xml(rect_d(f("x"), f("y"), f("width"), f("height"), f("rx"), float(a["ry"]) if "ry" in a else None), st2, ind + "    " * len(groups))
            elif tag == "circle":
                body = self.path_xml(ellipse_d(f("cx"), f("cy"), f("r"), f("r")), st2, ind + "    " * len(groups))
            elif tag == "ellipse":
                body = self.path_xml(ellipse_d(f("cx"), f("cy"), f("rx"), f("ry")), st2, ind + "    " * len(groups))
            else:
                raise ValueError(f"unsupported element <{tag}>")
            for depth in range(len(groups) - 1, -1, -1):
                g = groups[depth]
                gi = ind + "    " * depth
                gattrs = " ".join(f'android:{k}="{num(v)}"' for k, v in g.items())
                body = f"{gi}<group {gattrs}>\n{body}{gi}</group>\n"
            out += body
        return out


def to_vd(svg_text, comment=""):
    root = ET.fromstring(svg_text)
    c = Converter(root)
    body = c.walk(root, {}, "        ")
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            + (f"<!-- {comment} -->\n" if comment else "")
            + '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    xmlns:aapt="http://schemas.android.com/aapt"\n'
            '    android:width="108dp" android:height="108dp"\n'
            '    android:viewportWidth="768" android:viewportHeight="768">\n'
            '    <!-- 512-unit art centred in the 768-unit canvas: art 0..512 = the launcher\'s visible 72dp. -->\n'
            '    <group android:translateX="128" android:translateY="128">\n'
            + body + "    </group>\n</vector>\n")
