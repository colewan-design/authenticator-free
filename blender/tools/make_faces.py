"""
Card faces for the poster renders, drawn like web/src/three/faces.js draws them at
runtime (same layout, Poppins, fictional demo accounts and codes, real item types).

    python blender/tools/make_faces.py

Writes blender/textures/faces/otp-<n>.png, otp-1-copied.png, cat-<n>.png (RGBA).
"""
import os

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(HERE, "..", "textures", "faces")
FONT = os.path.join(ROOT, "app", "src", "main", "res", "font", "poppins_{}.ttf")
SS = 2  # supersampling

NAVY, MUTED, BLUE = "#0B1F4D", "#7C8AA5", "#1268FF"
ACCOUNTS = [("Northwind Bank", "N", "#2E7D32", "732 372"), ("Acme Mail", "A", "#D84315", "652 178"),
            ("Contoso Cloud", "C", "#5D4037", "742 526")]
CATEGORIES = [("Login", "04", "person", "#1268FF"), ("Credit Card", "00", "card", "#FF8A3D"),
              ("Notes", "01", "note", "#8B5CF6"), ("Identities", "01", "id", "#14B8A6")]


def font(weight, size):
    return ImageFont.truetype(FONT.format(weight), size * SS)


def rgba(hexstr, a=255):
    h = hexstr.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (a,)


def canvas(w, h, radius):
    im = Image.new("RGBA", (w * SS, h * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for y in range(h * SS):  # vertical gradient panel, like the canvas version
        t = y / (h * SS)
        c = tuple(round(a + (b - a) * t) for a, b in zip((255, 255, 255), (241, 247, 255)))
        d.line([(0, y), (w * SS, y)], fill=c + (247,))
    mask = Image.new("L", im.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, w * SS - 1, h * SS - 1], radius * SS, fill=255)
    im.putalpha(mask)
    return im, ImageDraw.Draw(im)


def s(*v):
    return [x * SS for x in v]


def otp(i, copied=False):
    name, letter, color, code = ACCOUNTS[i]
    W, H = 1024, 266
    im, d = canvas(W, H, 56)
    d.ellipse(s(118 - 74, H / 2 - 74, 118 + 74, H / 2 + 74), fill=rgba(color))
    d.text(s(118, H / 2 + 4), letter, font=font("semibold", 76), fill="white", anchor="mm")
    f_name = font("semibold", 48)
    d.text(s(232, 102), name, font=f_name, fill=NAVY, anchor="ls")
    if copied:
        tx = 232 + d.textlength(name, font=f_name) / SS + 24
        d.rounded_rectangle(s(tx, 56, tx + 214, 118), 31 * SS, fill=BLUE)
        d.line(s(tx + 30, 88, tx + 44, 101, tx + 66, 76), fill="white", width=7 * SS, joint="curve")
        d.text(s(tx + 78, 100), "Copied", font=font("semibold", 36), fill="white", anchor="ls")
    f_code = font("bold", 98)
    x = 228
    for ch in code:  # 6 px letter spacing
        d.text(s(x, 216), ch, font=f_code, fill=BLUE if copied else NAVY, anchor="ls")
        x += d.textlength(ch, font=f_code) / SS + 6
    return im.resize((W, H), Image.LANCZOS)


def icon(d, kind, cx, cy, size, color):
    k = size / 24 * SS
    o = (cx * SS - 12 * k, cy * SS - 12 * k)

    def P(*pts):
        return [(o[0] + x * k, o[1] + y * k) for x, y in pts]
    w = round(2 * k)
    c = rgba(color)
    if kind == "person":
        d.ellipse(P((8.4, 5.3), (15.6, 12.5)), outline=c, width=w)
        d.arc(P((5.5, 13), (18.5, 26)), 180, 360, fill=c, width=w)
        d.line(P((5.5, 19.5), (18.5, 19.5)), fill=c, width=w)
    elif kind == "card":
        d.rounded_rectangle(P((3.5, 6.5), (20.5, 17.5)), 2 * k, outline=c, width=w)
        d.line(P((3.5, 10), (20.5, 10)), fill=c, width=w)
        d.line(P((6.5, 14.5), (10.5, 14.5)), fill=c, width=w)
    elif kind == "note":
        d.line(P((6, 3.5), (14, 3.5), (18, 7.5), (18, 20.5), (6, 20.5), (6, 3.5)), fill=c, width=w, joint="curve")
        d.line(P((14, 3.5), (14, 7.5), (18, 7.5)), fill=c, width=w)
        d.line(P((9, 12), (15, 12)), fill=c, width=w)
        d.line(P((9, 15.5), (15, 15.5)), fill=c, width=w)
    else:
        d.rounded_rectangle(P((3.5, 6.5), (20.5, 18.5)), 2 * k, outline=c, width=w)
        d.ellipse(P((6.5, 9), (10.5, 13)), outline=c, width=w)
        d.line(P((13.5, 10.5), (18, 10.5)), fill=c, width=w)
        d.line(P((13.5, 14), (18, 14)), fill=c, width=w)


def category(i):
    label, count, kind, color = CATEGORIES[i]
    W, H = 1024, 256
    im = Image.new("RGBA", (W * SS, H * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle(s(0, 0, W - 1, H - 1), 62 * SS, fill=(255, 255, 255, 245))
    d.rounded_rectangle(s(40, 40, 216, 216), 44 * SS, fill=rgba(color, 31))
    icon(d, kind, 128, 128, 108, color)
    d.text(s(262, 118), label, font=font("semibold", 70), fill=NAVY, anchor="ls")
    d.text(s(262, 192), f"({count})", font=font("medium", 52), fill=MUTED, anchor="ls")
    d.ellipse(s(W - 150, H / 2 - 50, W - 50, H / 2 + 50), fill=(18, 104, 255, 26))
    d.line(s(W - 110, H / 2 - 21, W - 88, H / 2, W - 110, H / 2 + 21), fill=BLUE, width=11 * SS, joint="curve")
    return im.resize((W, H), Image.LANCZOS)


def main():
    os.makedirs(OUT, exist_ok=True)
    for i in range(3):
        otp(i).save(os.path.join(OUT, f"otp-{i + 1}.png"))
    otp(0, copied=True).save(os.path.join(OUT, "otp-1-copied.png"))
    for i in range(4):
        category(i).save(os.path.join(OUT, f"cat-{i + 1}.png"))
    print("faces written to", OUT)


if __name__ == "__main__":
    main()
